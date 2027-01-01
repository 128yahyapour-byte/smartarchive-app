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
import org.tensorflow.lite.DataType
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
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * استانداردترین روش تشخیص هویت چهره: مدل ArcFace R100 آموزش‌دیده روی MS1MV3
 * (InsightFace) به‌صورت TFLite کوانتایز INT8. چهره با تبدیل شباهت پنج‌نقطه‌ای
 * ArcFace روی ۱۱۲×۱۱۲ هم‌تراز می‌شود و بردار ۵۱۲بعدی نرمال‌شده برمی‌گرداند.
 */
class FaceEmbedder(private val context: Context) : Closeable {
    private var interpreter: Interpreter? = null
    private var loadFailed = false
    private var inputUint8 = true
    private var inputScale = 2f / 255f
    private var inputZeroPoint = 127
    private var inputNchw = false
    private var outputUint8 = true
    private var outputScale = 1f / 127.5f
    private var outputZeroPoint = 127

    fun embed(
        bitmap: Bitmap,
        bounds: RectF,
        leftEye: PointF?,
        rightEye: PointF?,
        nose: PointF?,
        mouthLeft: PointF?,
        mouthRight: PointF?
    ): FloatArray? {
        val model = interpreter() ?: return null
        val aligned = alignFace(bitmap, bounds, leftEye, rightEye, nose, mouthLeft, mouthRight) ?: return null
        return try {
            val input = prepareInput(aligned)
            val outputBuffer = if (outputUint8) {
                ByteBuffer.allocateDirect(OUTPUT_DIMENSIONS).order(ByteOrder.nativeOrder())
            } else {
                ByteBuffer.allocateDirect(OUTPUT_DIMENSIONS * 4).order(ByteOrder.nativeOrder())
            }
            model.run(input, outputBuffer)
            outputBuffer.rewind()
            val embedding = FloatArray(OUTPUT_DIMENSIONS)
            if (outputUint8) {
                for (index in embedding.indices) {
                    val raw = outputBuffer.get().toInt() and 0xFF
                    embedding[index] = (raw - outputZeroPoint) * outputScale
                }
            } else {
                outputBuffer.asFloatBuffer().get(embedding)
            }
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
            copyAssetIfNeeded(modelFile)
            val mapped = FileInputStream(modelFile).channel.use { channel ->
                channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
            }
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 4)
            val options = Interpreter.Options().apply {
                setNumThreads(threads)
                setUseXNNPACK(true)
            }
            val created = Interpreter(mapped, options)
            val inputTensor = created.getInputTensor(0)
            val outputTensor = created.getOutputTensor(0)
            val outputShape = outputTensor.shape()
            if (outputShape.isEmpty() || outputShape.last() != OUTPUT_DIMENSIONS) {
                created.close()
                loadFailed = true
                return null
            }
            val inputShape = inputTensor.shape()
            if (inputShape.size != 4) {
                created.close()
                loadFailed = true
                return null
            }
            inputNchw = inputShape[1] == 3 && inputShape[3] != 3
            when (inputTensor.dataType()) {
                DataType.UINT8 -> {
                    inputUint8 = true
                    val q = inputTensor.quantizationParams()
                    inputScale = q.scale.takeIf { it > 0f } ?: (2f / 255f)
                    inputZeroPoint = q.zeroPoint
                }
                DataType.FLOAT32 -> inputUint8 = false
                else -> {
                    created.close()
                    loadFailed = true
                    return null
                }
            }
            when (outputTensor.dataType()) {
                DataType.UINT8 -> {
                    outputUint8 = true
                    val q = outputTensor.quantizationParams()
                    outputScale = q.scale.takeIf { it > 0f } ?: (1f / 127.5f)
                    outputZeroPoint = q.zeroPoint
                }
                DataType.FLOAT32 -> outputUint8 = false
                else -> {
                    created.close()
                    loadFailed = true
                    return null
                }
            }
            created.also { interpreter = it }
        } catch (_: Throwable) {
            loadFailed = true
            null
        }
    }

    private fun copyAssetIfNeeded(target: File) {
        if (target.isFile && target.length() == MODEL_EXPECTED_BYTES) return
        target.parentFile?.mkdirs()
        if (target.exists()) target.delete()
        context.assets.open(MODEL_ASSET).use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output) }
        }
    }

    private fun prepareInput(aligned: Bitmap): ByteBuffer {
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        aligned.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val channelCount = INPUT_SIZE * INPUT_SIZE
        if (inputUint8) {
            val buffer = ByteBuffer.allocateDirect(channelCount * 3).order(ByteOrder.nativeOrder())
            val bytes = ByteArray(channelCount * 3)
            for (index in pixels.indices) {
                val pixel = pixels[index]
                val blue = quantizeChannel(pixel and 0xFF)
                val green = quantizeChannel((pixel shr 8) and 0xFF)
                val red = quantizeChannel((pixel shr 16) and 0xFF)
                if (inputNchw) {
                    bytes[index] = blue
                    bytes[channelCount + index] = green
                    bytes[channelCount * 2 + index] = red
                } else {
                    val base = index * 3
                    bytes[base] = blue
                    bytes[base + 1] = green
                    bytes[base + 2] = red
                }
            }
            buffer.put(bytes)
            buffer.rewind()
            return buffer
        }
        val buffer = ByteBuffer.allocateDirect(channelCount * 3 * 4).order(ByteOrder.nativeOrder())
        val values = FloatArray(channelCount * 3)
        for (index in pixels.indices) {
            val pixel = pixels[index]
            val blue = normalizeChannel(pixel and 0xFF)
            val green = normalizeChannel((pixel shr 8) and 0xFF)
            val red = normalizeChannel((pixel shr 16) and 0xFF)
            if (inputNchw) {
                values[index] = blue
                values[channelCount + index] = green
                values[channelCount * 2 + index] = red
            } else {
                val base = index * 3
                values[base] = blue
                values[base + 1] = green
                values[base + 2] = red
            }
        }
        buffer.asFloatBuffer().put(values)
        buffer.rewind()
        return buffer
    }

    /** ورودی استاندارد InsightFace: کانال‌ها به ترتیب BGR و نرمال‌سازی (x-127.5)/127.5. */
    private fun normalizeChannel(channel: Int): Float = (channel - 127.5f) / 127.5f

    private fun quantizeChannel(channel: Int): Byte {
        val normalized = normalizeChannel(channel)
        val value = (normalized / inputScale + inputZeroPoint).roundToInt().coerceIn(0, 255)
        return value.toByte()
    }

    private fun alignFace(
        bitmap: Bitmap,
        bounds: RectF,
        leftEye: PointF?,
        rightEye: PointF?,
        nose: PointF?,
        mouthLeft: PointF?,
        mouthRight: PointF?
    ): Bitmap? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val output = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val matrix = Matrix()

        val eyes = listOfNotNull(leftEye, rightEye).sortedBy { it.x }
        val mouth = listOfNotNull(mouthLeft, mouthRight).sortedBy { it.x }
        val eyeLeft = eyes.getOrNull(0)
        val eyeRight = eyes.getOrNull(1)

        if (eyeLeft != null && eyeRight != null && nose != null && mouth.size == 2) {
            val src = arrayOf(
                floatArrayOf(eyeLeft.x, eyeLeft.y),
                floatArrayOf(eyeRight.x, eyeRight.y),
                floatArrayOf(nose.x, nose.y),
                floatArrayOf(mouth[0].x, mouth[0].y),
                floatArrayOf(mouth[1].x, mouth[1].y)
            )
            val transform = similarityTransform(src, REFERENCE_5_POINTS)
            if (transform != null) {
                matrix.setValues(transform)
                canvas.drawBitmap(bitmap, matrix, paint)
                return output
            }
        }
        if (eyeLeft != null && eyeRight != null) {
            val deltaX = eyeRight.x - eyeLeft.x
            val deltaY = eyeRight.y - eyeLeft.y
            val eyeDistance = hypot(deltaX.toDouble(), deltaY.toDouble()).toFloat()
            if (eyeDistance >= MIN_EYE_DISTANCE) {
                val refLeft = REFERENCE_5_POINTS[0]
                val refRight = REFERENCE_5_POINTS[1]
                val refDeltaX = refRight[0] - refLeft[0]
                val refDeltaY = refRight[1] - refLeft[1]
                val refDistance = hypot(refDeltaX.toDouble(), refDeltaY.toDouble()).toFloat()
                val scale = refDistance / eyeDistance
                val srcAngle = atan2(deltaY.toDouble(), deltaX.toDouble())
                val dstAngle = atan2(refDeltaY.toDouble(), refDeltaX.toDouble())
                val degrees = Math.toDegrees(dstAngle - srcAngle).toFloat()
                matrix.postTranslate(-eyeLeft.x, -eyeLeft.y)
                matrix.postRotate(degrees)
                matrix.postScale(scale, scale)
                matrix.postTranslate(refLeft[0], refLeft[1])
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

    /**
     * حل کمترین مربعات تبدیل شباهت (چرخش + مقیاس + جابه‌جایی) که نقاط مبدأ را
     * روی قالب استاندارد ArcFace می‌نشاند.
     */
    private fun similarityTransform(src: Array<FloatArray>, dst: Array<FloatArray>): FloatArray? {
        if (src.size != dst.size || src.isEmpty()) return null
        var srcMeanX = 0.0
        var srcMeanY = 0.0
        var dstMeanX = 0.0
        var dstMeanY = 0.0
        for (index in src.indices) {
            srcMeanX += src[index][0]
            srcMeanY += src[index][1]
            dstMeanX += dst[index][0]
            dstMeanY += dst[index][1]
        }
        val count = src.size.toDouble()
        srcMeanX /= count
        srcMeanY /= count
        dstMeanX /= count
        dstMeanY /= count
        var denominator = 0.0
        var numeratorA = 0.0
        var numeratorB = 0.0
        for (index in src.indices) {
            val sx = src[index][0] - srcMeanX
            val sy = src[index][1] - srcMeanY
            val dx = dst[index][0] - dstMeanX
            val dy = dst[index][1] - dstMeanY
            denominator += sx * sx + sy * sy
            numeratorA += dx * sx + dy * sy
            numeratorB += dy * sx - dx * sy
        }
        if (denominator < 1e-6) return null
        val a = (numeratorA / denominator).toFloat()
        val b = (numeratorB / denominator).toFloat()
        val tx = (dstMeanX - (a * srcMeanX - b * srcMeanY)).toFloat()
        val ty = (dstMeanY - (b * srcMeanX + a * srcMeanY)).toFloat()
        return floatArrayOf(a, -b, tx, b, a, ty, 0f, 0f, 1f)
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
        private const val MODEL_ASSET = "models/arcface_r100_int8.tflite"
        private const val MODEL_FILE = "models/arcface_r100_int8.tflite"
        private const val MODEL_EXPECTED_BYTES = 65_882_880L
        private const val INPUT_SIZE = 112
        private const val OUTPUT_DIMENSIONS = FACE_EMBEDDING_DIMENSIONS
        private const val MIN_EYE_DISTANCE = 4f
        private const val FALLBACK_CROP_MARGIN = 1.35f

        /** قالب استاندارد ArcFace 112×112 برای پنج نقطه: دو چشم، نوک بینی، دو گوشهٔ دهان. */
        private val REFERENCE_5_POINTS = arrayOf(
            floatArrayOf(38.2946f, 51.6963f),
            floatArrayOf(73.5318f, 51.5014f),
            floatArrayOf(56.0252f, 71.7366f),
            floatArrayOf(41.5493f, 92.3655f),
            floatArrayOf(70.7299f, 92.2041f)
        )
    }
}
