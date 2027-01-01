package com.smartarchive.tv.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.exifinterface.media.ExifInterface
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.ObjectDetector
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import com.smartarchive.tv.data.DetectedFace
import com.smartarchive.tv.data.FACE_EMBEDDING_MODEL_VERSION
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class MediaAnalyzer(private val context: Context) : Closeable {
    data class Result(val faces: List<DetectedFace>, val labels: List<Pair<String, Float>>)

    private val detectorLazy = lazy {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                // حالت دقیق + نشانه‌های کامل صورت (دو چشم، بینی، گوشه‌های دهان) برای هم‌ترازی
                // استاندارد ArcFace و بیشترین دقت در عکس‌های گروهی و چهره‌های کوچک.
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(0.03f)
                .build()
        )
    }
    private val detector: FaceDetector get() = detectorLazy.value
    private val labelerLazy = lazy {
        ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.35f)
                .build()
        )
    }
    private val labeler: ImageLabeler get() = labelerLazy.value
    private val objectDetectorLazy = lazy {
        ObjectDetection.getClient(
            ObjectDetectorOptions.Builder()
                .setDetectorMode(ObjectDetectorOptions.SINGLE_IMAGE_MODE)
                .enableMultipleObjects()
                .enableClassification()
                .build()
        )
    }
    private val objectDetector: ObjectDetector get() = objectDetectorLazy.value
    private val embedderLazy = lazy { FaceEmbedder(context) }
    private val embedder: FaceEmbedder get() = embedderLazy.value
    private data class RawVisualLabels(
        val imageLabels: List<Pair<String, Float>> = emptyList(),
        val objectLabels: List<Pair<String, Float>> = emptyList()
    )

    fun analyze(uriString: String, isVideo: Boolean, includeLabels: Boolean = true): Result {
        val uri = Uri.parse(uriString)
        if (isVideo) return analyzeVideo(uri, includeLabels)
        val bitmap = loadImageBitmap(uri) ?: return Result(faces = emptyList(), labels = emptyList())
        return try {
            val faces = detectFaces(bitmap)
            Result(
                faces = faces,
                labels = if (includeLabels) classifyImage(bitmap, faces.size) else emptyList()
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun analyzeLabels(uriString: String, isVideo: Boolean, faceCount: Int): List<Pair<String, Float>> {
        val uri = Uri.parse(uriString)
        if (!isVideo) {
            val bitmap = loadImageBitmap(uri) ?: return emptyList()
            return try {
                classifyImage(bitmap, faceCount)
            } finally {
                bitmap.recycle()
            }
        }
        val retriever = MediaMetadataRetriever()
        var rawLabels: RawVisualLabels? = null
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val sampleTimes = if (durationMs > 1_000L) {
                VIDEO_FRAME_FRACTIONS.map { (durationMs * it).toLong() }.distinct()
            } else {
                listOf(0L)
            }
            for (timeMs in sampleTimes) {
                val frame = extractVideoFrame(retriever, timeMs) ?: continue
                try {
                    val frameRaw = collectRawLabels(frame)
                    rawLabels = rawLabels?.let { mergeRawLabels(it, frameRaw) } ?: frameRaw
                } finally {
                    frame.recycle()
                }
            }
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            // Fall back to the provider thumbnail below.
        } finally {
            runCatching { retriever.release() }
        }
        rawLabels?.let { raw ->
            return LabelIntelligence.refine(raw.imageLabels, raw.objectLabels, faceCount)
        }
        val bitmap = loadThumbnailBitmap(uri) ?: return emptyList()
        return try {
            classifyImage(bitmap, faceCount)
        } finally {
            bitmap.recycle()
        }
    }

    override fun close() {
        if (detectorLazy.isInitialized()) runCatching { detector.close() }
        if (labelerLazy.isInitialized()) runCatching { labeler.close() }
        if (objectDetectorLazy.isInitialized()) runCatching { objectDetector.close() }
        if (embedderLazy.isInitialized()) runCatching { embedder.close() }
    }

    private fun analyzeVideo(uri: Uri, includeLabels: Boolean): Result {
        val faces = mutableListOf<DetectedFace>()
        var rawLabels = RawVisualLabels()
        var extractedAnyFrame = false
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val sampleTimes = if (durationMs > 1_000L) {
                VIDEO_FRAME_FRACTIONS.map { (durationMs * it).toLong() }.distinct()
            } else {
                listOf(0L)
            }
            for (timeMs in sampleTimes) {
                val frame = extractVideoFrame(retriever, timeMs) ?: continue
                extractedAnyFrame = true
                try {
                    val frameFaces = detectFaces(frame)
                    mergeFrameFaces(faces, frameFaces)
                    if (includeLabels) {
                        rawLabels = mergeRawLabels(rawLabels, collectRawLabels(frame))
                    }
                } finally {
                    frame.recycle()
                }
            }
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            // Fall back to a provider thumbnail below for video containers the retriever rejects.
        } finally {
            runCatching { retriever.release() }
        }

        if (!extractedAnyFrame) {
            val bitmap = loadThumbnailBitmap(uri) ?: return Result(emptyList(), emptyList())
            return try {
                val fallbackFaces = detectFaces(bitmap)
                Result(
                    faces = fallbackFaces,
                    labels = if (includeLabels) classifyImage(bitmap, fallbackFaces.size) else emptyList()
                )
            } finally {
                bitmap.recycle()
            }
        }
        val refinedLabels = if (includeLabels) {
            LabelIntelligence.refine(rawLabels.imageLabels, rawLabels.objectLabels, faces.size)
        } else {
            emptyList()
        }
        return Result(faces = faces, labels = refinedLabels)
    }

    private fun detectFaces(bitmap: Bitmap): List<DetectedFace> {
        return Tasks.await(detector.process(InputImage.fromBitmap(bitmap, 0)), 60, TimeUnit.SECONDS)
            .mapNotNull { face ->
                val bounds = face.boundingBox
                val leftPx = bounds.left.coerceIn(0, bitmap.width)
                val topPx = bounds.top.coerceIn(0, bitmap.height)
                val rightPx = bounds.right.coerceIn(0, bitmap.width)
                val bottomPx = bounds.bottom.coerceIn(0, bitmap.height)
                if (rightPx <= leftPx || bottomPx <= topPx) return@mapNotNull null

                val left = leftPx.toFloat() / bitmap.width
                val top = topPx.toFloat() / bitmap.height
                val right = rightPx.toFloat() / bitmap.width
                val bottom = bottomPx.toFloat() / bitmap.height
                val leftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
                val rightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
                val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
                val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position
                val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position
                val embedding = embedder.embed(
                    bitmap,
                    RectF(bounds),
                    leftEye,
                    rightEye,
                    nose,
                    mouthLeft,
                    mouthRight
                )
                DetectedFace(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    embedding = embedding,
                    geometry = geometryDescriptor(face, leftEye, rightEye),
                    quality = qualityScore(face, bounds, bitmap),
                    embeddingModel = if (embedding != null) FACE_EMBEDDING_MODEL_VERSION else 0
                )
            }
    }

    private fun geometryDescriptor(face: Face, leftEye: PointF?, rightEye: PointF?): FloatArray? {
        if (leftEye == null || rightEye == null) return null
        val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position ?: return null
        val mouthLeft = face.getLandmark(FaceLandmark.MOUTH_LEFT)?.position ?: return null
        val mouthRight = face.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position ?: return null
        val deltaX = rightEye.x - leftEye.x
        val deltaY = rightEye.y - leftEye.y
        val eyeDistance = hypot(deltaX.toDouble(), deltaY.toDouble()).toFloat()
        if (eyeDistance < 4f) return null
        val cosAngle = deltaX / eyeDistance
        val sinAngle = deltaY / eyeDistance
        val middleX = (leftEye.x + rightEye.x) / 2f
        val middleY = (leftEye.y + rightEye.y) / 2f
        val values = FloatArray(6)
        var index = 0
        for (point in listOf(nose, mouthLeft, mouthRight)) {
            val relativeX = point.x - middleX
            val relativeY = point.y - middleY
            // Rotate into the eye-line frame so head tilt does not affect the shape signature.
            values[index++] = (relativeX * cosAngle + relativeY * sinAngle) / eyeDistance
            values[index++] = (-relativeX * sinAngle + relativeY * cosAngle) / eyeDistance
        }
        return values
    }

    private fun qualityScore(face: Face, bounds: Rect, bitmap: Bitmap): Float {
        val yaw = abs(face.headEulerAngleY)
        val pitch = abs(face.headEulerAngleX)
        val pose = (1f - (yaw / 65f).coerceIn(0f, 1f) * 0.55f) *
            (1f - (pitch / 45f).coerceIn(0f, 1f) * 0.45f)
        val faceSize = max(bounds.width(), bounds.height()).toFloat()
        val shortSide = min(bitmap.width, bitmap.height).toFloat().coerceAtLeast(1f)
        val sizeFactor = (faceSize / (shortSide * 0.18f)).coerceIn(0.15f, 1f)
        val eyeProbabilities = listOfNotNull(face.leftEyeOpenProbability, face.rightEyeOpenProbability)
        val eyeOpen = if (eyeProbabilities.isEmpty()) {
            0.85f
        } else {
            val average = eyeProbabilities.average().toFloat().coerceIn(0f, 1f)
            0.7f + 0.3f * average
        }
        return (pose * 0.5f + sizeFactor * 0.3f + eyeOpen * 0.2f).coerceIn(0.01f, 1f)
    }

    private fun mergeFrameFaces(existing: MutableList<DetectedFace>, incoming: List<DetectedFace>) {
        incoming.forEach { candidate ->
            val matchIndex = existing.indexOfFirst { current -> isSameVideoFace(current, candidate) }
            if (matchIndex < 0) {
                existing.add(candidate)
            } else if (candidate.quality > existing[matchIndex].quality) {
                existing[matchIndex] = candidate
            }
        }
    }

    private fun isSameVideoFace(first: DetectedFace, second: DetectedFace): Boolean {
        val firstEmbedding = first.embedding
        val secondEmbedding = second.embedding
        if (firstEmbedding != null && secondEmbedding != null) {
            return cosineSimilarity(firstEmbedding, secondEmbedding) >= VIDEO_FACE_MATCH_SIMILARITY
        }
        return intersectionOverUnion(first, second) >= VIDEO_FACE_MATCH_IOU
    }

    private fun cosineSimilarity(first: FloatArray, second: FloatArray): Float {
        if (first.size != second.size || first.isEmpty()) return 0f
        var dot = 0.0
        var firstNorm = 0.0
        var secondNorm = 0.0
        for (i in first.indices) {
            dot += first[i] * second[i]
            firstNorm += first[i] * first[i]
            secondNorm += second[i] * second[i]
        }
        val denominator = sqrt(firstNorm) * sqrt(secondNorm)
        return if (denominator > 1e-8) (dot / denominator).toFloat() else 0f
    }

    private fun intersectionOverUnion(first: DetectedFace, second: DetectedFace): Float {
        val width = (min(first.right, second.right) - max(first.left, second.left)).coerceAtLeast(0f)
        val height = (min(first.bottom, second.bottom) - max(first.top, second.top)).coerceAtLeast(0f)
        val intersection = width * height
        val firstArea = (first.right - first.left) * (first.bottom - first.top)
        val secondArea = (second.right - second.left) * (second.bottom - second.top)
        val union = firstArea + secondArea - intersection
        return if (union > 0f) intersection / union else 0f
    }

    private fun mergeRawLabels(first: RawVisualLabels, second: RawVisualLabels): RawVisualLabels =
        RawVisualLabels(
            imageLabels = first.imageLabels + second.imageLabels,
            objectLabels = first.objectLabels + second.objectLabels
        )

    private fun classifyImage(bitmap: Bitmap, faceCount: Int): List<Pair<String, Float>> {
        val raw = collectRawLabels(bitmap)
        return LabelIntelligence.refine(raw.imageLabels, raw.objectLabels, faceCount)
    }

    private fun collectRawLabels(bitmap: Bitmap): RawVisualLabels {
        val imageLabels = try {
            labelImage(bitmap)
        } catch (_: Throwable) {
            emptyList()
        }
        val objectLabels = try {
            detectObjects(bitmap)
        } catch (_: Throwable) {
            emptyList()
        }
        return RawVisualLabels(imageLabels, objectLabels)
    }

    private fun detectObjects(bitmap: Bitmap): List<Pair<String, Float>> {
        return Tasks.await(objectDetector.process(InputImage.fromBitmap(bitmap, 0)), 20, TimeUnit.SECONDS)
            .flatMap { detectedObject -> detectedObject.labels }
            .sortedByDescending { it.confidence }
            .take(16)
            .map { it.text to it.confidence }
    }

    private fun labelImage(bitmap: Bitmap): List<Pair<String, Float>> {
        return Tasks.await(labeler.process(InputImage.fromBitmap(bitmap, 0)), 20, TimeUnit.SECONDS)
            .sortedByDescending { it.confidence }
            .take(15)
            .map { it.text to it.confidence }
    }

    private fun loadImageBitmap(uri: Uri): Bitmap? {
        val decoded = try {
            decodeSampledImage(uri)
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            val fallback = try {
                loadThumbnailBitmap(uri)
            } catch (fallbackError: SecurityException) {
                throw fallbackError
            } catch (_: IOException) {
                null
            }
            return fallback ?: throw error
        }
        if (decoded != null) return decoded
        return loadThumbnailBitmap(uri)
    }

    private fun loadThumbnailBitmap(uri: Uri): Bitmap? {
        return try {
            context.contentResolver.loadThumbnail(uri, Size(MAX_IMAGE_SIDE, MAX_IMAGE_SIDE), null)
                ?.let { toSoftwareBitmap(it) }
        } catch (error: SecurityException) {
            throw error
        } catch (error: IOException) {
            throw error
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeSampledImage(uri: Uri): Bitmap? {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: throw IOException("Could not open image")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (max(bounds.outWidth, bounds.outHeight) / sampleSize > MAX_IMAGE_SIDE) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val imageStream = resolver.openInputStream(uri) ?: throw IOException("Could not reopen image")
        val decoded = imageStream.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        val orientation = try {
            resolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        return applyExifOrientation(toSoftwareBitmap(decoded), orientation)
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (transformed !== bitmap) bitmap.recycle()
        return transformed
    }

    private fun toSoftwareBitmap(bitmap: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && bitmap.config == Bitmap.Config.HARDWARE) {
            val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            if (copy != null) {
                bitmap.recycle()
                return copy
            }
        }
        return bitmap
    }

    private fun extractVideoFrame(retriever: MediaMetadataRetriever, timeMs: Long): Bitmap? {
        val timeUs = timeMs * 1000L
        val scaled = try {
            retriever.getScaledFrameAtTime(
                timeUs,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                MAX_VIDEO_SIDE,
                MAX_VIDEO_SIDE
            )
        } catch (_: Exception) {
            null
        }
        if (scaled != null) return toSoftwareBitmap(scaled)

        val full = try {
            retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } ?: return null
        val software = toSoftwareBitmap(full)
        val longSide = max(software.width, software.height)
        if (longSide <= MAX_VIDEO_SIDE) return software
        val scale = MAX_VIDEO_SIDE.toFloat() / longSide
        val width = (software.width * scale).toInt().coerceAtLeast(1)
        val height = (software.height * scale).toInt().coerceAtLeast(1)
        val resized = Bitmap.createScaledBitmap(software, width, height, true)
        if (resized !== software) software.recycle()
        return resized
    }

    companion object {
        private const val MAX_IMAGE_SIDE = 2048
        private const val MAX_VIDEO_SIDE = 1280
        private val VIDEO_FRAME_FRACTIONS = listOf(0.15f, 0.50f, 0.85f)
        private const val VIDEO_FACE_MATCH_SIMILARITY = 0.55f
        private const val VIDEO_FACE_MATCH_IOU = 0.40f
    }
}
