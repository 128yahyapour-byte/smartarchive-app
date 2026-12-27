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
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import java.io.IOException
import java.util.concurrent.TimeUnit

class MediaAnalyzer(private val context: Context) {
    data class Result(val faceCount: Int, val labels: List<Pair<String, Float>>)

    fun analyze(uriString: String, isVideo: Boolean): Result {
        val uri = Uri.parse(uriString)
        val bitmap = loadSmallBitmap(uri, isVideo)
            ?: return Result(faceCount = 0, labels = emptyList())
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .setMinFaceSize(0.08f)
                .build()
        )
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.50f)
                .build()
        )

        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val faces = Tasks.await(detector.process(image), 45, TimeUnit.SECONDS)
            val labels: List<ImageLabel> = Tasks.await(labeler.process(image), 45, TimeUnit.SECONDS)
            return Result(
                faceCount = faces.size,
                labels = labels
                    .sortedByDescending { it.confidence }
                    .take(8)
                    .map { it.text to it.confidence }
            )
        } finally {
            detector.close()
            labeler.close()
            bitmap.recycle()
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
        while (bounds.outWidth / sampleSize > 960 || bounds.outHeight / sampleSize > 720) {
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
