package com.smartarchive.tv.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.smartarchive.tv.data.DetectedFace
import java.io.IOException
import java.util.concurrent.TimeUnit

class MediaAnalyzer(private val context: Context) {
    data class Result(val faces: List<DetectedFace>, val labels: List<Pair<String, Float>>)

    fun analyze(uriString: String, isVideo: Boolean, includeLabels: Boolean = true): Result {
        val uri = Uri.parse(uriString)
        val bitmap = loadSmallBitmap(uri, isVideo)
            ?: return Result(faces = emptyList(), labels = emptyList())
        return try {
            Result(
                faces = detectFaces(bitmap),
                labels = if (includeLabels) labelImage(bitmap) else emptyList()
            )
        } finally {
            bitmap.recycle()
        }
    }

    private fun detectFaces(bitmap: Bitmap): List<DetectedFace> {
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .setMinFaceSize(0.08f)
                .build()
        )
        return try {
            Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)), 45, TimeUnit.SECONDS)
                .mapNotNull { face ->
                    val bounds = face.boundingBox
                    val left = bounds.left.coerceIn(0, bitmap.width).toFloat() / bitmap.width
                    val top = bounds.top.coerceIn(0, bitmap.height).toFloat() / bitmap.height
                    val right = bounds.right.coerceIn(0, bitmap.width).toFloat() / bitmap.width
                    val bottom = bounds.bottom.coerceIn(0, bitmap.height).toFloat() / bitmap.height
                    if (right > left && bottom > top) DetectedFace(left, top, right, bottom) else null
                }
        } finally {
            detector.close()
        }
    }

    private fun labelImage(bitmap: Bitmap): List<Pair<String, Float>> {
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.50f)
                .setMaxResultCount(8)
                .build()
        )
        return try {
            Tasks.await(labeler.process(InputImage.fromBitmap(bitmap, 0)), 45, TimeUnit.SECONDS)
                .sortedByDescending { it.confidence }
                .take(8)
                .map { it.text to it.confidence }
        } finally {
            labeler.close()
        }
    }

    private fun loadSmallBitmap(uri: Uri, isVideo: Boolean): Bitmap? {
        try {
            return context.contentResolver.loadThumbnail(uri, Size(640, 480), null)
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            if (isVideo) return loadVideoFrame(uri)
        }
        return decodeSampledImage(uri)
    }

    private fun decodeSampledImage(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: throw IOException("Could not open image")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 640 || bounds.outHeight / sampleSize > 480) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val imageStream = resolver.openInputStream(uri) ?: throw IOException("Could not reopen image")
        return imageStream.use { BitmapFactory.decodeStream(it, null, options) }
    }

    private fun loadVideoFrame(uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.getScaledFrameAtTime(
                0L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                640,
                480
            )
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }
}
