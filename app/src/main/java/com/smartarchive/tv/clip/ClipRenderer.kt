package com.smartarchive.tv.clip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipCut
import com.smartarchive.tv.data.ClipItem
import com.smartarchive.tv.data.ClipLook
import com.smartarchive.tv.data.ClipMotion
import com.smartarchive.tv.data.ClipTransition
import java.io.FileDescriptor
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class ClipCanceledException : Exception("ساخت کلیپ لغو شد")

data class ClipRenderResult(
    val totalDurationMs: Long,
    val frameCount: Int
)

/**
 * رندر فریم‌به‌فریم کلیپ روی دستگاه: H.264 High Profile با نرخ بیت بالا (کیفیت بر سرعت
 * اولویت دارد و هیچ فریمی حذف نمی‌شود)، گذرهای سینمایی، ظاهر رنگی، حرکت آرام دوربین،
 * کارت عنوان آغازین/پایانی و نوشتهٔ فارسی روی تصویر؛ صدا با AudioComposer ترکیب می‌شود.
 */
class ClipRenderer(
    private val context: Context,
    private val config: ClipConfig,
    private val items: List<ClipItem>,
    private val cuts: List<ClipCut>,
    private val analysis: AudioAnalysis?,
    private val outputFd: FileDescriptor,
    private val onProgress: (percent: Int, phase: String) -> Unit,
    private val isCanceled: () -> Boolean
) {
    private val width = 1920
    private val height = 1080
    private val frameRate = 30
    private val videoBitrate = 20_000_000
    private val transitionMs = config.transitionMs.toLong().coerceIn(150L, 900L)
    private val hasOpening = config.captions.openingTitle.isNotBlank()
    private val hasEnding = config.captions.endingTitle.isNotBlank()
    private val openingMs = if (hasOpening) 3200L else 0L
    private val endingMs = if (hasEnding) 3200L else 0L
    private val bodyStartMs = openingMs
    private val bodyDurationMs = CutPlanner.totalDurationMs(cuts)
    private val totalMs = openingMs + bodyDurationMs + endingMs
    private val totalFrames = (totalMs * frameRate / 1000L).toInt().coerceAtLeast(1)

    private var grainBitmap: Bitmap? = null
    private val imageCache = LinkedHashMap<String, Bitmap>()
    private var currentBodyTimeMs = -1L
    private val retrievers = HashMap<String, MediaMetadataRetriever>()

    fun render(): ClipRenderResult {
        onProgress(0, "آماده‌سازی رمزگذار")
        if (config.grain) grainBitmap = buildGrainBitmap()

        val videoEncoder = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(outputFd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        val audioEncoder = MediaCodec.createEncoderByType("audio/mp4a-latm")
        val composer = AudioComposer(context, config, items, cuts, totalMs, openingMs)
        var videoTrack = -1
        var audioTrack = -1
        try {
            val videoFormat = MediaFormat.createVideoFormat("video/avc", width, height).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface
                )
                setInteger(MediaFormat.KEY_BIT_RATE, videoBitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, frameRate)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                setInteger(MediaFormat.KEY_PROFILE, 8) // AVCProfileHigh
                setInteger(
                    MediaFormat.KEY_BITRATE_MODE,
                    android.media.MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                )
            }
            videoEncoder.configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = videoEncoder.createInputSurface()
            videoEncoder.start()

            // ۱) گرفتن فرمت خروجی رمزگذار ویدیو برای افزودن ترک به مکسر
            val videoFormatOut = pumpVideoFormat(videoEncoder)
                ?: throw IllegalStateException("رمزگذار ویدیو فرمت خود را اعلام نکرد")
            videoTrack = muxer.addTrack(videoFormatOut)

            // ۲) آماده‌سازی ترک صدا (فقط فرمت؛ نمونه‌ها بعد از شروع مکسر نوشته می‌شوند)
            audioEncoder.configure(
                MediaFormat.createAudioFormat("audio/mp4a-latm", AUDIO_SAMPLE_RATE, 2).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, 2)
                    setInteger(MediaFormat.KEY_BIT_RATE, 192_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
                },
                null, null, MediaCodec.CONFIGURE_FLAG_ENCODE
            )
            audioEncoder.start()
            audioTrack = composer.fetchFormat(audioEncoder, muxer)

            // ۳) از این پس نوشتن نمونه‌ها مجاز است
            muxer.start()

            // ۴) حلقهٔ رندر: هیچ فریمی حذف نمی‌شود
            var frameIndex = 0
            var lastProgress = -1
            while (frameIndex < totalFrames) {
                if (isCanceled()) throw ClipCanceledException()
                val timeMs = frameIndex * 1000L / frameRate
                val canvas = inputSurface.lockHardwareCanvas()
                if (canvas == null) {
                    Thread.sleep(8)
                    continue
                }
                try {
                    drawFrame(canvas, timeMs)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drainVideoSamples(videoEncoder, muxer, videoTrack, 0L)
                frameIndex++
                val percent = (frameIndex * 80L / totalFrames).toInt()
                if (percent != lastProgress) {
                    lastProgress = percent
                    onProgress(percent, "رندر تصاویر و گذرها")
                }
            }
            drainVideoSamples(videoEncoder, muxer, videoTrack, 16_000L)
            videoEncoder.signalEndOfInputStream()
            drainVideoSamples(videoEncoder, muxer, videoTrack, 16_000L)
            runCatching { videoEncoder.stop() }

            // ۵) صدا: موسیقی + صدای ویدیوها با AAC در همان فایل
            onProgress(82, "ترکیب صدا")
            composer.writeAll(audioEncoder, muxer, audioTrack) { percent ->
                if (isCanceled()) throw ClipCanceledException()
                onProgress(82 + (percent * 15 / 100), "ترکیب صدا")
            }
            onProgress(99, "پایان‌بندی فایل")
            return ClipRenderResult(totalMs, totalFrames)
        } finally {
            runCatching { composer.release() }
            runCatching { videoEncoder.release() }
            runCatching { audioEncoder.release() }
            runCatching { muxer.release() }
            releaseMedia()
        }
    }

    private fun pumpVideoFormat(encoder: MediaCodec): MediaFormat? {
        val info = MediaCodec.BufferInfo()
        var tries = 0
        while (tries < 200) {
            val index = encoder.dequeueOutputBuffer(info, 10_000L)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> return encoder.outputFormat
                index >= 0 -> encoder.releaseOutputBuffer(index, false)
            }
            tries++
        }
        return null
    }

    private fun drainVideoSamples(encoder: MediaCodec, muxer: MediaMuxer, track: Int, initialBlockMs: Long) {
        val info = MediaCodec.BufferInfo()
        var blockMs = initialBlockMs
        while (true) {
            val index = encoder.dequeueOutputBuffer(info, blockMs)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) continue
            if (index < 0) return
            val buffer = encoder.getOutputBuffer(index)
            if (buffer == null || info.size <= 0) {
                encoder.releaseOutputBuffer(index, false)
                continue
            }
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            if (track >= 0) muxer.writeSampleData(track, buffer, info)
            encoder.releaseOutputBuffer(index, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            blockMs = 0L
        }
    }

    // ---------- رسم فریم‌ها ----------

    private fun drawFrame(canvas: Canvas, timeMs: Long) {
        canvas.drawColor(Color.BLACK)
        when {
            timeMs < openingMs -> {
                currentBodyTimeMs = -1L
                drawTitleCard(canvas, timeMs / max(1L, openingMs).toFloat(), opening = true)
            }
            timeMs >= bodyStartMs + bodyDurationMs -> {
                currentBodyTimeMs = -1L
                drawTitleCard(
                    canvas,
                    (timeMs - bodyStartMs - bodyDurationMs) / max(1L, endingMs).toFloat(),
                    opening = false
                )
            }
            else -> {
                currentBodyTimeMs = timeMs - bodyStartMs
                drawBodyFrame(canvas, currentBodyTimeMs)
            }
        }
        applyOverlays(canvas)
    }

    private fun drawTitleCard(canvas: Canvas, progress: Float, opening: Boolean) {
        val title = if (opening) config.captions.openingTitle else config.captions.endingTitle
        val subtitle = if (opening) config.captions.openingSubtitle else config.captions.endingSubtitle
        val gradient = LinearGradient(
            0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(),
            Color.rgb(16, 24, 39), Color.rgb(6, 10, 17), Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), Paint().apply { shader = gradient })
        val fade = ((progress - 0.04f) / 0.18f).coerceIn(0f, 1f) *
            ((1f - progress) / 0.22f).coerceIn(0f, 1f)
        val scale = 0.985f + 0.03f * progress
        canvas.save()
        canvas.scale(scale, scale, canvas.width / 2f, canvas.height / 2f)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = canvas.height * 0.072f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textAlign = Paint.Align.CENTER
            alpha = (fade * 255).toInt()
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(148, 163, 184)
            textSize = canvas.height * 0.04f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            alpha = (fade * 210).toInt()
        }
        val centerY = canvas.height * if (subtitle.isBlank()) 0.5f else 0.46f
        canvas.drawText(title, canvas.width / 2f, centerY, titlePaint)
        if (subtitle.isNotBlank()) {
            canvas.drawText(subtitle, canvas.width / 2f, centerY + canvas.height * 0.08f, subtitlePaint)
        }
        canvas.restore()
    }

    private fun drawBodyFrame(canvas: Canvas, bodyTimeMs: Long) {
        var cutIndex = cuts.indexOfLast { it.startMs <= bodyTimeMs }
        if (cutIndex < 0) cutIndex = 0
        val cut = cuts[cutIndex]
        val shotTime = bodyTimeMs - cut.startMs

        val inTransition = cutIndex > 0 && cut.transitionIn != ClipTransition.CUT && shotTime < transitionMs
        if (inTransition && cutIndex > 0) {
            val previous = cuts[cutIndex - 1]
            val previousTime = (previous.durationMs - (transitionMs - shotTime)).coerceIn(0L, previous.durationMs)
            drawShot(canvas, previous, previousTime, previous.durationMs, previous.motion, 1f)
            drawTransition(canvas, cut, shotTime, shotTime / transitionMs.toFloat())
        } else {
            drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, 1f)
        }
    }

    private fun drawTransition(canvas: Canvas, cut: ClipCut, shotTime: Long, progressRaw: Float) {
        val alpha = progressRaw.coerceIn(0f, 1f)
        when (cut.transitionIn) {
            ClipTransition.CROSSFADE -> drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, alpha)
            ClipTransition.SLIDE -> {
                canvas.save()
                canvas.translate(canvas.width * (1f - alpha), 0f)
                drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, 1f)
                canvas.restore()
            }
            ClipTransition.LIGHT_WIPE -> {
                val edge = canvas.width * 0.12f
                val boundary = canvas.width * alpha
                canvas.save()
                canvas.clipRect(boundary, 0f, canvas.width.toFloat(), canvas.height.toFloat())
                drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, 1f)
                canvas.restore()
                val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        boundary - edge, 0f, boundary + edge, 0f,
                        intArrayOf(
                            Color.argb(0, 255, 240, 200),
                            Color.argb(190, 255, 240, 200),
                            Color.argb(0, 255, 240, 200)
                        ),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), glow)
            }
            ClipTransition.LIGHT_LEAK -> {
                drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, alpha)
                val leak = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        canvas.width * 0.85f, canvas.height * 0.12f,
                        canvas.width * (0.3f + 0.5f * alpha),
                        Color.argb(((1 - alpha) * 150).toInt(), 255, 190, 120),
                        Color.argb(0, 255, 190, 120),
                        Shader.TileMode.CLAMP
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), leak)
            }
            ClipTransition.BURN -> {
                if (alpha < 0.5f) {
                    canvas.drawRect(
                        0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(),
                        Paint().apply { color = Color.argb(((alpha / 0.5f) * 255).toInt(), 255, 250, 240) }
                    )
                } else {
                    val back = (alpha - 0.5f) / 0.5f
                    drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, 1f)
                    canvas.drawRect(
                        0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(),
                        Paint().apply { color = Color.argb(((1f - back) * 235).toInt(), 255, 250, 240) }
                    )
                }
            }
            ClipTransition.ZOOM_PUNCH -> {
                val punch = 1f + 0.14f * (1f - alpha)
                canvas.save()
                canvas.scale(punch, punch, canvas.width / 2f, canvas.height / 2f)
                drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, alpha)
                canvas.restore()
                if (alpha < 0.35f) {
                    canvas.drawRect(
                        0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(),
                        Paint().apply { color = Color.argb(((1f - alpha / 0.35f) * 120).toInt(), 255, 255, 255) }
                    )
                }
            }
            else -> drawShot(canvas, cut, shotTime, cut.durationMs, cut.motion, alpha)
        }
    }

    /** رسم یک نما با حرکت آرام دوربین و ظاهر رنگی سینمایی. */
    private fun drawShot(
        canvas: Canvas,
        cut: ClipCut,
        shotTimeMs: Long,
        shotDurationMs: Long,
        motion: ClipMotion,
        alpha: Float
    ) {
        val item = items.getOrNull(cut.itemIndex) ?: return
        val bitmap = obtainBitmap(item, cut, shotTimeMs) ?: return
        val progress = if (shotDurationMs > 0) (shotTimeMs.toFloat() / shotDurationMs).coerceIn(0f, 1f) else 0f

        val base = coverScale(bitmap.width, bitmap.height, canvas.width, canvas.height)
        val extra = 1.085f
        val overflow = base * extra
        var scale = base
        var translateX = 0f
        var translateY = 0f
        when (motion) {
            ClipMotion.ZOOM_IN -> scale = base * (1f + (extra - 1f) * progress)
            ClipMotion.ZOOM_OUT -> scale = overflow * (1f - (extra - 1f) * progress)
            ClipMotion.PAN_LEFT, ClipMotion.PAN_RIGHT -> {
                scale = overflow
                val range = (overflow * bitmap.width - canvas.width) / 2f
                translateX = if (motion == ClipMotion.PAN_LEFT) {
                    -range * (1f - 2f * progress)
                } else {
                    range * (1f - 2f * progress)
                }
                translateY = -(overflow * bitmap.height - canvas.height) / 2f
            }
            ClipMotion.NONE, ClipMotion.AUTO -> scale = base
        }

        val matrix = Matrix()
        matrix.setScale(scale, scale)
        matrix.postTranslate(
            (canvas.width - bitmap.width * scale) / 2f + translateX,
            (canvas.height - bitmap.height * scale) / 2f + translateY
        )

        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        paint.alpha = (alpha * 255).toInt()
        if (config.look != ClipLook.NONE) {
            paint.colorFilter = ColorMatrixColorFilter(gradeMatrix(config.look, config.lookIntensity))
        }
        canvas.drawBitmap(bitmap, matrix, paint)
    }

    /** ماتریس رنگ نمای سینمایی؛ شدت با ترکیب خطی ماتریس همانی و نمای هدف تنظیم می‌شود. */
    private fun gradeMatrix(look: ClipLook, intensity: Float): ColorMatrix {
        val target = when (look) {
            ClipLook.ORANGE_TEAL -> ColorMatrix(floatArrayOf(
                1.08f, 0.02f, 0f, 0f, 8f,
                0f, 1.0f, 0.02f, 0f, 0f,
                0f, 0.02f, 0.94f, 0f, 6f,
                0f, 0f, 0f, 1f, 0f
            )).apply { postConcat(ColorMatrix().apply { setSaturation(1.14f) }) }
            ClipLook.WARM_FILM -> ColorMatrix(floatArrayOf(
                1.07f, 0.03f, 0f, 0f, 14f,
                0f, 1.0f, 0.02f, 0f, 6f,
                0f, 0.02f, 0.92f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )).apply { postConcat(ColorMatrix().apply { setSaturation(0.95f) }) }
            ClipLook.MONO -> ColorMatrix(floatArrayOf(
                1.16f, 0f, 0f, 0f, -14f,
                0f, 1.16f, 0f, 0f, -14f,
                0f, 0f, 1.16f, 0f, -14f,
                0f, 0f, 0f, 1f, 0f
            )).apply { postConcat(ColorMatrix().apply { setSaturation(0f) }) }
            ClipLook.NONE -> ColorMatrix()
        }
        if (intensity >= 0.99f) return target
        val weight = intensity.coerceIn(0f, 1f)
        val src = target.array
        val identity = ColorMatrix().array
        val out = FloatArray(20)
        for (i in out.indices) out[i] = identity[i] * (1f - weight) + src[i] * weight
        return ColorMatrix(out)
    }

    private fun applyOverlays(canvas: Canvas) {
        if (config.vignette) {
            val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    canvas.width / 2f, canvas.height / 2f,
                    canvas.width * 0.42f,
                    Color.argb(0, 0, 0, 0),
                    Color.argb(118, 0, 0, 0),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat(), vignette)
        }
        if (config.grain) {
            val grain = grainBitmap
            if (grain != null) {
                val grainPaint = Paint().apply { alpha = 18 }
                val offsetX = Random.Default.nextInt(grain.width)
                val offsetY = Random.Default.nextInt(grain.height)
                canvas.save()
                canvas.translate(-offsetX.toFloat(), -offsetY.toFloat())
                var x = 0
                while (x <= canvas.width) {
                    var y = 0
                    while (y <= canvas.height) {
                        canvas.drawBitmap(grain, x.toFloat(), y.toFloat(), grainPaint)
                        y += grain.height
                    }
                    x += grain.width
                }
                canvas.restore()
            }
        }
        if (config.letterbox) {
            val barHeight = canvas.height * 0.052f
            canvas.drawRect(0f, 0f, canvas.width.toFloat(), barHeight, Paint().apply { color = Color.BLACK })
            canvas.drawRect(
                0f, canvas.height - barHeight, canvas.width.toFloat(), canvas.height.toFloat(),
                Paint().apply { color = Color.BLACK }
            )
        }
        drawPerMediaCaption(canvas)
    }

    /** نوشتهٔ فارسی روی تصویر: برچسب و تاریخ هر رسانه (راست‌به‌چپ با فونت دستگاه). */
    private fun drawPerMediaCaption(canvas: Canvas) {
        if (!config.captions.perMediaLabels && !config.captions.perMediaDate) return
        val now = currentBodyTimeMs
        if (now < 0L) return
        var cutIndex = cuts.indexOfLast { it.startMs <= now }
        if (cutIndex < 0) return
        val cut = cuts[cutIndex]
        val item = items.getOrNull(cut.itemIndex) ?: return
        val lines = buildList {
            if (config.captions.perMediaLabels && item.labels.isNotEmpty()) add(item.labels.take(3).joinToString("، "))
            if (config.captions.perMediaDate && item.dateTaken > 0) add(formatCaptionDate(item.dateTaken))
        }
        if (lines.isEmpty()) return
        val fadeIn = min(1f, (now - cut.startMs) / 700f)
        val fadeOut = min(1f, (cut.startMs + cut.durationMs - now) / 700f)
        val alpha = (min(fadeIn, fadeOut).coerceIn(0f, 1f) * 230).toInt()
        if (alpha <= 2) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = canvas.height * 0.036f
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
            setShadowLayer(canvas.height * 0.008f, 0f, 0f, Color.argb(200, 0, 0, 0))
            this.alpha = alpha
        }
        var y = canvas.height - canvas.height * (if (config.letterbox) 0.078f else 0.05f)
        lines.forEach { line ->
            canvas.drawText(line, canvas.width - canvas.width * 0.045f, y, paint)
            y -= paint.textSize * 1.5f
        }
    }

    // ---------- بارگذاری تصاویر و فریم ویدیو ----------

    private fun obtainBitmap(item: ClipItem, cut: ClipCut, shotTimeMs: Long): Bitmap? =
        if (item.isVideo) videoFrame(item, cut.sourceStartMs + shotTimeMs) else imageBitmap(item)

    /** حداکثر دو عکس تمام‌اندازه در حافظه: نمای جاری و نمای در حال گذر. */
    private fun imageBitmap(item: ClipItem): Bitmap? {
        imageCache[item.mediaUri]?.let { return it }
        val loaded = decodeImage(item) ?: return null
        while (imageCache.size >= 2) {
            val firstKey = imageCache.keys.firstOrNull() ?: break
            imageCache.remove(firstKey)?.let { if (!it.isRecycled) it.recycle() }
        }
        imageCache[item.mediaUri] = loaded
        return loaded
    }

    private fun decodeImage(item: ClipItem): Bitmap? {
        val uri = Uri.parse(item.mediaUri)
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return null
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                // اندازهٔ کامل نزدیک هدف خوانده می‌شود و فیلتر باکیفیت بعداً اعمال می‌شود.
                inSampleSize = chooseSampleSize(bounds.outWidth, bounds.outHeight, width, height)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            } ?: return null
            scaleToCover(raw, width, height)
        }.getOrNull()
    }

    private fun scaleToCover(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scale = max(targetW.toFloat() / source.width, targetH.toFloat() / source.height)
        val scaledWidth = (source.width * scale).toInt()
        val scaledHeight = (source.height * scale).toInt()
        if (scaledWidth == source.width && scaledHeight == source.height) return source
        val scaled = Bitmap.createScaledBitmap(source, scaledWidth, scaledHeight, true)
        if (scaled !== source && !source.isRecycled) source.recycle()
        return scaled
    }

    private fun chooseSampleSize(sourceW: Int, sourceH: Int, targetW: Int, targetH: Int): Int {
        if (sourceW <= 0 || sourceH <= 0) return 1
        var sample = 1
        while (sourceW / (sample * 2) >= targetW * 2 && sourceH / (sample * 2) >= targetH * 2) {
            sample *= 2
        }
        return sample
    }

    private fun videoFrame(item: ClipItem, timeMs: Long): Bitmap? {
        val retriever = retrieverFor(item.mediaUri) ?: return null
        return runCatching {
            retriever.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST)
        }.getOrNull()?.let { frame -> scaleToCover(frame, width, height) }
    }

    private fun retrieverFor(mediaUri: String): MediaMetadataRetriever? {
        retrievers[mediaUri]?.let { return it }
        val retriever = MediaMetadataRetriever()
        return runCatching {
            retriever.setDataSource(context, Uri.parse(mediaUri))
            retrievers[mediaUri] = retriever
            retriever
        }.getOrNull()
    }

    private fun buildGrainBitmap(): Bitmap {
        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ALPHA_8)
        val random = Random(1234)
        val pixels = IntArray(size * size)
        for (i in pixels.indices) {
            pixels[i] = Color.argb((random.nextFloat() * 255f).toInt(), 255, 255, 255)
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        return bitmap
    }

    private fun releaseMedia() {
        imageCache.values.forEach { if (!it.isRecycled) it.recycle() }
        imageCache.clear()
        grainBitmap?.let { if (!it.isRecycled) it.recycle() }
        grainBitmap = null
        retrievers.values.forEach { runCatching { it.release() } }
        retrievers.clear()
    }

    private fun coverScale(sourceW: Int, sourceH: Int, targetW: Int, targetH: Int): Float {
        if (sourceW <= 0 || sourceH <= 0) return 1f
        return max(targetW.toFloat() / sourceW, targetH.toFloat() / sourceH)
    }

    companion object {
        const val AUDIO_SAMPLE_RATE = 44_100

        /** بررسی پشتیبانی رمزگذار سخت‌افزاری از اندازهٔ بزرگ‌تر (برای پیشنهاد ۱۴۴۰p/۴K). */
        fun supportsHardwareSize(targetW: Int, targetH: Int): Boolean {
            val list = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS)
            for (info in list.codecInfos) {
                if (!info.isEncoder) continue
                val caps = runCatching { info.getCapabilitiesForType("video/avc") }.getOrNull() ?: continue
                val videoCaps = caps.videoCapabilities ?: continue
                if (runCatching { videoCaps.isSizeSupported(targetW, targetH) }.getOrDefault(false)) return true
            }
            return false
        }
    }
}

private fun formatCaptionDate(time: Long): String =
    android.text.format.DateFormat.format("yyyy/MM/dd", java.util.Date(time)).toString()
