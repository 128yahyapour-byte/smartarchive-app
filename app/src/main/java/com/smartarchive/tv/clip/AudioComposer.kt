package com.smartarchive.tv.clip

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipCut
import com.smartarchive.tv.data.ClipItem
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/**
 * ترکیب صدای کلیپ: موسیقی انتخابی (با برش/تکرار برای هم‌طول‌شدن، بلندی و محو تدریجی
 * ابتدا و انتها) و در صورت فعال‌بودن، صدای ویدیوها با بلندی کمتر؛ خروجی AAC ۱۹۲kbps.
 * صدا تدریجی و تکه‌تکه خوانده می‌شود تا حافظهٔ دستگاه ۲ گیگابایتی درگیر نشود.
 */
class AudioComposer(
    private val context: Context,
    private val config: ClipConfig,
    private val items: List<ClipItem>,
    private val cuts: List<ClipCut>,
    private val totalMs: Long,
    private val openingMs: Long
) {
    private val sampleRate = ClipRenderer.AUDIO_SAMPLE_RATE
    private val chunkFrames = 2048
    private val videoAudioGain = 0.45f

    private var musicSource: PcmStreamSource? = null
    private var videoSource: PcmStreamSource? = null
    private var videoSourceUri = ""

    init {
        if (config.musicUri.isNotBlank()) {
            musicSource = runCatching { PcmStreamSource(context, Uri.parse(config.musicUri)) }.getOrNull()
        }
    }

    /** فقط فرمت ترک را می‌سازد (یک تکهٔ سکوت می‌فرستد تا فرمت اعلام شود)؛ نمونه‌ها بعداً نوشته می‌شوند. */
    fun fetchFormat(encoder: MediaCodec, muxer: MediaMuxer): Int {
        val info = MediaCodec.BufferInfo()
        // تکهٔ سکوت برای برانگیختن اعلام فرمت
        val silence = ByteBuffer.allocateDirect(chunkFrames * 4).order(ByteOrder.LITTLE_ENDIAN)
        repeat(chunkFrames * 2) { silence.putShort(0) }
        silence.flip()
        var index = encoder.dequeueInputBuffer(20_000L)
        if (index >= 0) {
            val buffer = encoder.getInputBuffer(index)
            if (buffer != null) {
                buffer.clear()
                buffer.put(silence)
                encoder.queueInputBuffer(index, 0, silence.capacity(), 0, 0)
            }
        }
        var tries = 0
        while (tries < 200) {
            val out = encoder.dequeueOutputBuffer(info, 10_000L)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) return muxer.addTrack(encoder.outputFormat)
            if (out >= 0) encoder.releaseOutputBuffer(out, false)
            tries++
        }
        return -1
    }

    /**
     * نوشتن کل صدای کلیپ در مکسر (پس از start). برمی‌گرداند درصد پیشرفت.
     */
    fun writeAll(
        encoder: MediaCodec,
        muxer: MediaMuxer,
        track: Int,
        onProgress: (Int) -> Unit
    ) {
        if (track < 0) {
            // بدون ترک صدا: کل صدا را با ورودی سکوت کامل می‌کنیم تا رمزگذار بسته شود.
            finishEncoder(encoder)
            return
        }
        val info = MediaCodec.BufferInfo()
        val totalSamples = (totalMs * sampleRate / 1000L).coerceAtLeast(1L)
        var absoluteSample = 0L
        var lastProgress = -1
        var inputDone = false

        while (absoluteSample < totalSamples || !inputDone) {
            val frames = min(chunkFrames.toLong(), max(0L, totalSamples - absoluteSample)).toInt()
            val pcm = buildPcmChunk(absoluteSample, frames)
            var queued = false
            while (!queued) {
                val index = encoder.dequeueInputBuffer(20_000L)
                if (index >= 0) {
                    val buffer = encoder.getInputBuffer(index) ?: continue
                    buffer.clear()
                    buffer.put(pcm)
                    val presentationUs = absoluteSample * 1_000_000L / sampleRate
                    val flags = if (frames == 0) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                    encoder.queueInputBuffer(index, 0, pcm.capacity(), presentationUs, flags)
                    if (frames == 0) inputDone = true
                    queued = true
                }
            }
            absoluteSample += frames
            drain(encoder, muxer, track, info)
            val percent = (absoluteSample * 100L / totalSamples).toInt().coerceIn(0, 100)
            if (percent != lastProgress) {
                lastProgress = percent
                onProgress(percent)
            }
            if (inputDone && absoluteSample >= totalSamples) break
        }
        drain(encoder, muxer, track, info, blockMs = 30_000L)
        runCatching { encoder.stop() }
    }

    private fun finishEncoder(encoder: MediaCodec) {
        var index = encoder.dequeueInputBuffer(20_000L)
        if (index >= 0) {
            encoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
        }
        val info = MediaCodec.BufferInfo()
        while (true) {
            val out = encoder.dequeueOutputBuffer(info, 30_000L)
            if (out < 0 && out != MediaCodec.INFO_TRY_AGAIN_LATER) continue
            if (out < 0) break
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                encoder.releaseOutputBuffer(out, false)
                break
            }
            encoder.releaseOutputBuffer(out, false)
        }
        runCatching { encoder.stop() }
    }

    private fun drain(encoder: MediaCodec, muxer: MediaMuxer, track: Int, info: MediaCodec.BufferInfo, blockMs: Long = 0L) {
        var waitMs = blockMs
        while (true) {
            val out = encoder.dequeueOutputBuffer(info, waitMs)
            if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED || out == MediaCodec.INFO_TRY_AGAIN_LATER) return
            if (out < 0) return
            if (info.size > 0 && track >= 0) {
                val buffer = encoder.getOutputBuffer(out)
                if (buffer != null) {
                    buffer.position(info.offset)
                    buffer.limit(info.offset + info.size)
                    muxer.writeSampleData(track, buffer, info)
                }
            }
            encoder.releaseOutputBuffer(out, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            waitMs = 0L
        }
    }

    /** یک تکه PCM استریو ۱۶بیتی از زمان مطلق کلیپ می‌سازد: موسیقی + صدای ویدیو. */
    private fun buildPcmChunk(absoluteSample: Long, frames: Int): ByteBuffer {
        val buffer = ByteBuffer.allocateDirect(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        if (frames <= 0) return buffer
        val clipTimeMs = absoluteSample * 1000L / sampleRate
        val fade = fadeGain(clipTimeMs, totalMs, 1200L, config.musicFade)

        // موسیقی: با گذاشت/تکرار برای هم‌طول‌شدن با کلیپ
        val music = musicSource
        val musicSamples = ShortArray(frames)
        if (music != null && config.musicGain > 0.01f) {
            music.read(absoluteSample, musicSamples)
        }

        // صدای ویدیو: فقط وقتی نمای جاری ویدیویی است و کاربر آن را فعال کرده
        val videoSamples = ShortArray(frames)
        if (config.useVideoAudio) {
            val bodyTime = clipTimeMs - openingMs
            if (bodyTime >= 0L) {
                val cut = cuts.lastOrNull { it.startMs <= bodyTime }
                if (cut != null && cut.isVideo) {
                    val item = items.getOrNull(cut.itemIndex)
                    if (item != null) {
                        val source = ensureVideoSource(item)
                        if (source != null) {
                            val offsetUs = (cut.sourceStartMs + (bodyTime - cut.startMs)) * 1000L
                            source.readAt(offsetUs, videoSamples)
                        }
                    }
                }
            }
        }

        val musicGain = logGain(config.musicGain) * fade
        for (frame in 0 until frames) {
            val musicValue = musicSamples[frame] / 32768f * musicGain
            val videoValue = videoSamples[frame] / 32768f * videoAudioGain * fade
            val mixed = (musicValue + videoValue).coerceIn(-1f, 1f)
            val value = (mixed * 32767f).toInt().coerceIn(-32768, 32767).toShort()
            buffer.putShort(value) // چپ
            buffer.putShort(value) // راست (کپی برای استریو)
        }
        buffer.flip()
        return buffer
    }

    private fun ensureVideoSource(item: ClipItem): PcmStreamSource? {
        if (videoSource != null && videoSourceUri == item.mediaUri) return videoSource
        videoSource?.close()
        videoSource = runCatching { PcmStreamSource(context, Uri.parse(item.mediaUri)) }.getOrNull()
        videoSourceUri = if (videoSource != null) item.mediaUri else ""
        return videoSource
    }

    fun release() {
        musicSource?.close()
        musicSource = null
        videoSource?.close()
        videoSource = null
    }
}

/** منبع PCM یک‌کانالهٔ جریانی از یک فایل صوتی/ویدیویی، با پرش و تکرار. */
private class PcmStreamSource(
    private val contextRef: Context,
    private val uriRef: Uri
) : AutoCloseable {
    private val sampleRate = ClipRenderer.AUDIO_SAMPLE_RATE
    private var extractor: MediaExtractor? = null
    private var decoder: MediaCodec? = null
    private var format: MediaFormat? = null
    private var durationUs = 0L
    private val queue = ArrayDeque<Short>()
    private var queueStartUs = 0L // زمان نمونهٔ اول صف
    private var nextTargetUs = 0L
    private var finished = false
    private val floatPcm: Boolean

    init {
        open(0L)
        val fmt = format
        floatPcm = fmt?.containsKey("pcm-encoding") == true &&
            fmt.getInteger("pcm-encoding") == 4 // ENCODING_PCM_FLOAT
    }

    private fun open(seekUs: Long) {
        closeDecoder()
        val newExtractor = MediaExtractor()
        newExtractor.setDataSource(contextRef, uriRef, null)
        var trackIndex = -1
        var trackFormat: MediaFormat? = null
        for (i in 0 until newExtractor.trackCount) {
            val candidate = newExtractor.getTrackFormat(i)
            if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                trackIndex = i
                trackFormat = candidate
                break
            }
        }
        if (trackIndex < 0 || trackFormat == null) {
            runCatching { newExtractor.release() }
            throw IllegalStateException("ترک صوتی پیدا نشد")
        }
        newExtractor.selectTrack(trackIndex)
        if (seekUs > 0L) newExtractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
        val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: throw IllegalStateException("کدک صوتی نامشخص")
        durationUs = trackFormat.getLong(MediaFormat.KEY_DURATION, 0L)
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(trackFormat, null, null, 0)
        codec.start()
        extractor = newExtractor
        decoder = codec
        format = trackFormat
        queue.clear()
        queueStartUs = if (seekUs > 0L) seekUs else 0L
        nextTargetUs = 0L
        finished = false
    }

    /** خواندن mono از زمان مطلق کلیپ (موسیقی): پرش، تکرار و پایان آهنگ را مدیریت می‌کند. */
    fun read(targetUs: Long, out: ShortArray) {
        var index = 0
        while (index < out.size) {
            var sourceTime = targetUs + index * 1_000_000L / sampleRate
            if (durationUs > 0 && sourceTime >= durationUs) {
                // آهنگ تمام شد: از ابتدا تکرار کن
                restartAt(0L)
                sourceTime = 0L
            }
            if (sourceTime < queueStartUs - 200_000L) {
                restartAt(sourceTime)
            } else if (sourceTime > queueStartUs + queue.size * 1_000_000L / sampleRate + 500_000L) {
                skipTo(sourceTime)
            }
            index += fillFromQueue(sourceTime, out, index)
        }
        nextTargetUs = targetUs + out.size * 1_000_000L / sampleRate
    }

    /** خواندن از زمان مطلقِ فایل منبع (صدای ویدیو با آغاز دلخواه). */
    fun readAt(sourceTimeUs: Long, out: ShortArray) {
        if (sourceTimeUs < queueStartUs - 200_000L) {
            restartAt(sourceTimeUs)
        } else if (sourceTimeUs > queueStartUs + queue.size * 1_000_000L / sampleRate + 500_000L) {
            skipTo(sourceTimeUs)
        }
        var index = 0
        var time = sourceTimeUs
        while (index < out.size) {
            index += fillFromQueue(time, out, index)
            time += 1_000_000L / sampleRate
        }
        nextTargetUs = sourceTimeUs + out.size * 1_000_000L / sampleRate
    }

    private fun fillFromQueue(timeUs: Long, out: ShortArray, index: Int): Int {
        val rate = sampleRate
        // نمونهٔ درخواستی باید از queueStartUs شروع شود؛ اگر جلوتر است، صف را جلو ببر
        val desiredStart = timeUs
        val drop = ((desiredStart - queueStartUs) * rate / 1_000_000L).toInt()
        if (drop > 0) {
            repeat(min(drop, queue.size)) { queue.removeFirst() }
            queueStartUs += drop * 1_000_000L / rate
        }
        var filled = 0
        var decodeAttempts = 0
        while (filled < out.size - index) {
            if (queue.isEmpty()) {
                if (finished) {
                    for (i in index + filled until out.size) out[i] = 0
                    filled = out.size - index
                    break
                }
                decodeAttempts++
                if (decodeAttempts > 120) {
                    // رمزگشا نمونه تولید نمی‌کند: بقیهٔ این تکه سکوت شود تا حلقه گیر نکند
                    for (i in index + filled until out.size) out[i] = 0
                    filled = out.size - index
                    break
                }
                if (!decodeMore()) continue
                continue
            }
            decodeAttempts = 0
            out[index + filled] = queue.removeFirst()
            filled++
        }
        return filled
    }

    private fun restartAt(targetUs: Long) {
        try {
            open(targetUs)
        } catch (_: Exception) {
            finished = true
        }
    }

    private fun skipTo(targetUs: Long) {
        // همهٔ نمونه‌های تا زمان هدف را می‌ریزیم
        val targetSamples = targetUs * sampleRate / 1_000_000L
        var currentSamples = queueStartUs * sampleRate / 1_000_000L + queue.size
        var guard = 0
        while (currentSamples < targetSamples && guard < 100_000) {
            if (!decodeMore() && queue.isEmpty()) break
            currentSamples = queueStartUs * sampleRate / 1_000_000L + queue.size
            guard++
        }
        val drop = (targetSamples - queueStartUs * sampleRate / 1_000_000L).toInt()
        if (drop > 0) {
            repeat(min(drop, queue.size)) { queue.removeFirst() }
            queueStartUs += drop * 1_000_000L / sampleRate
        }
    }

    private fun decodeMore(): Boolean {
        val codec = decoder ?: return false
        val extract = extractor ?: return false
        if (finished) return false
        val info = MediaCodec.BufferInfo()
        var guard = 0
        while (queue.size < 8192 && guard < 24) {
            guard++
            var fed = false
            val inIndex = codec.dequeueInputBuffer(4_000L)
            if (inIndex >= 0) {
                val buffer = codec.getInputBuffer(inIndex)
                if (buffer != null) {
                    val size = extract.readSampleData(buffer, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(inIndex, 0, size, extract.sampleTime, 0)
                        extract.advance()
                    }
                }
                fed = true
            }
            val outIndex = codec.dequeueOutputBuffer(info, 4_000L)
            when {
                outIndex >= 0 -> {
                    val outBuffer = codec.getOutputBuffer(outIndex)
                    if (outBuffer != null && info.size > 0) {
                        val channels = format?.getInteger(MediaFormat.KEY_CHANNEL_COUNT) ?: 1
                        val samples = extractMono(outBuffer, info, channels, floatPcm)
                        if (queue.isEmpty()) queueStartUs = info.presentationTimeUs
                        samples.forEach { queue.add(it) }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        finished = true
                        return false
                    }
                    return true
                }
                outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    format = codec.outputFormat
                }
                else -> if (!fed) guard += 8
            }
        }
        return true
    }

    private fun extractMono(buffer: ByteBuffer, info: MediaCodec.BufferInfo, channels: Int, isFloat: Boolean): ShortArray {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        if (isFloat) {
            val floats = FloatArray(info.size / 4)
            buffer.asFloatBuffer().get(floats)
            buffer.position(info.offset)
            val frames = floats.size / channels
            val result = ShortArray(frames)
            for (frame in 0 until frames) {
                var sum = 0f
                for (c in 0 until channels) sum += floats[frame * channels + c]
                val value = (sum / channels) * 32767f
                result[frame] = value.toInt().coerceIn(-32768, 32767).toShort()
            }
            return result
        }
        val shorts = ShortArray(info.size / 2)
        buffer.asShortBuffer().get(shorts)
        buffer.position(info.offset)
        val frames = shorts.size / channels
        val result = ShortArray(frames)
        for (frame in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += shorts[frame * channels + c].toInt()
            result[frame] = (sum / channels).coerceIn(-32768, 32767).toShort()
        }
        return result
    }

    private fun closeDecoder() {
        runCatching { decoder?.stop() }
        runCatching { decoder?.release() }
        decoder = null
        runCatching { extractor?.release() }
        extractor = null
    }

    override fun close() {
        closeDecoder()
        queue.clear()
    }
}
