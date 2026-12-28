package com.smartarchive.tv.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import com.smartarchive.tv.data.FACE_EMBEDDING_DIMENSIONS
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Produces an age-tolerant identity embedding for an aligned 160x160 face crop using the
 * bundled FaceNet-512 TFLite model. The model runs fully on-device and is loaded from private
 * storage once per batch so memory can be released between worker runs.
 */
class FaceEmbedder(private val context: Context) : Closeable {
    private var interpreter: Interpreter? = null
    private var loadFailed = false

    fun embed(bitmap: Bitmap, bounds: RectF, leftEye: PointF?, rightEye: PointF?): FloatArray? {
        val model = interpreter() ?: return null
        val aligned = alignFace(bitmap, bounds, leftEye, rightEye) ?: return null
        return try {
            val input = FloatArray(INPUT_SIZE * INPUT_SIZE * 3)
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            aligned.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            var sum = 0.0
            var index = 0
            for (pixel in pixels) {
                val red = ((pixel shr 16) and 0xFF).toFloat()
                val green = ((pixel shr 8) and 0xFF).toFloat()
                val blue = (pixel and 0xFF).toFloat()
                input[index++] = red
                input[index++] = green
                input[index++] = blue
                sum += red + green + blue
            }
            // FaceNet is trained on zero-mean, unit-variance standardized crops.
            val mean = (sum / input.size).toFloat()
            var variance = 0.0
            for (value in input) {
                val delta = value - mean
                variance += delta * delta
            }
            val minimumStd = 1f / sqrt(input.size.toFloat()).toFloat()
            val std = max(sqrt(variance / input.size).toFloat(), minimumStd)
            for (i in input.indices) input[i] = (input[i] - mean) / std

            val inputBuffer = ByteBuffer.allocateDirect(input.size * 4)
                .order(ByteOrder.nativeOrder())
            inputBuffer.asFloatBuffer().put(input)
            inputBuffer.rewind()
            val outputBuffer = ByteBuffer.allocateDirect(FACE_EMBEDDING_DIMENSIONS * 4)
                .order(ByteOrder.nativeOrder())
            model.run(inputBuffer, outputBuffer)
            outputBuffer.rewind()
            val embedding = FloatArray(FACE_EMBEDDING_DIMENSIONS)
            outputBuffer.asFloatBuffer().get(embedding)
            if (!normalize(embedding)) return null
            embedding
        } catch (_: Throwable) {
            null
        } finally {
            aligned.recycle()
        }
    }

    @Synchronized
    private fun interpreter(): Interpreter? {
        interpreter?.let { return it }
        if (loadFailed) return null
        return try {
            val modelFile = File(context.filesDir, MODEL_FILE)
            if (!modelFile.exists() || modelFile.length() == 0L) {
                modelFile.parentFile?.mkdirs()
                context.assets.open(MODEL_ASSET).use { input ->
                    FileOutputStream(modelFile).use { output -> input.copyTo(output) }
                }
            }
            val mapped = FileInputStream(modelFile).channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
            val options = Interpreter.Options().apply {
                setNumThreads(2)
                setUseXNNPACK(true)
            }
            Interpreter(mapped, options).also { interpreter = it }
        } catch (_: Throwable) {
            loadFailed = true
            null
        }
    }

    private fun alignFace(bitmap: Bitmap, bounds: RectF, leftEye: PointF?, rightEye: PointF?): Bitmap? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val output = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val matrix = Matrix()

        if (leftEye != null && rightEye != null) {
            val deltaX = rightEye.x - leftEye.x
            val deltaY = rightEye.y - leftEye.y
            val eyeDistance = hypot(deltaX.toDouble(), deltaY.toDouble()).toFloat()
            if (eyeDistance >= MIN_EYE_DISTANCE) {
                val angle = Math.toDegrees(atan2(deltaY.toDouble(), deltaX.toDouble())).toFloat()
                val scale = (INPUT_SIZE * TARGET_EYE_DISTANCE_RATIO) / eyeDistance
                val middleX = (leftEye.x + rightEye.x) / 2f
                val middleY = (leftEye.y + rightEye.y) / 2f
                matrix.postTranslate(-middleX, -middleY)
                matrix.postRotate(-angle)
                matrix.postScale(scale, scale)
                matrix.postTranslate(INPUT_SIZE * 0.5f, INPUT_SIZE * EYE_LINE_RATIO)
                canvas.drawBitmap(bitmap, matrix, paint)
                return output
            }
        }

        val faceWidth = (bounds.right - bounds.left).coerceAtLeast(1f)
        val faceHeight = (bounds.bottom - bounds.top).coerceAtLeast(1f)
        val cropSize = max(faceWidth, faceHeight) * FALLBACK_CROP_MARGIN
        val centerX = (bounds.left + bounds.right) / 2f
        val centerY = (bounds.top + bounds.bottom) / 2f
        val scale = INPUT_SIZE / cropSize
        matrix.postTranslate(-(centerX - cropSize / 2f), -(centerY - cropSize / 2f))
        matrix.postScale(scale, scale)
        canvas.drawBitmap(bitmap, matrix, paint)
        return output
    }

    private fun normalize(values: FloatArray): Boolean {
        var sum = 0.0
        for (value in values) {
            if (!value.isFinite()) return false
            sum += value * value
        }
        val norm = sqrt(sum).toFloat()
        if (norm <= 1e-8f) return false
        for (i in values.indices) values[i] = values[i] / norm
        return true
    }

    override fun close() {
        interpreter?.close()
        interpreter = null
    }

    companion object {
        private const val MODEL_ASSET = "models/facenet_512.tflite"
        private const val MODEL_FILE = "models/facenet_512.tflite"
        private const val INPUT_SIZE = 160
        private const val TARGET_EYE_DISTANCE_RATIO = 0.28f
        private const val EYE_LINE_RATIO = 0.38f
        private const val FALLBACK_CROP_MARGIN = 1.35f
        private const val MIN_EYE_DISTANCE = 4f
    }
}
