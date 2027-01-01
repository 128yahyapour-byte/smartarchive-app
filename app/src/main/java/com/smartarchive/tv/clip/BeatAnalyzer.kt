package com.smartarchive.tv.clip

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** منحنی انرژی، تمپو و شبکهٔ ضربان یک آهنگ؛ نتیجهٔ تحلیل ضربان برای ساختن نقشهٔ برش. */
data class AudioAnalysis(
    val durationMs: Long,
    val bpm: Int,
    val beats: List<Long>,
    val bassHits: List<Long>,
    val energyCurve: List<Float>,
    val frameCount: Int
)

/**
 * تحلیل ضربان آهنگ روی دستگاه: خواندن تدریجی PCM با MediaExtractor و MediaCodec
 * (کل فایل هرگز در حافظه بارگذاری نمی‌شود)، محاسبهٔ محفظهٔ انرژی، فلاکس طیفی،
 * ضربه‌های بیس از باند پایین، تمپو با خودهمبستگی و ساخت شبکهٔ ضربان.
 */
object BeatAnalyzer {

    private const val TARGET_SAMPLE_RATE = 11025
    private const val FFT_SIZE = 512
    private const val HOP_SIZE = 128 // حدود ۱۱٫۶ میلی‌ثانیه در ۱۱۰۲۵ هرتز
    private const val MAX_BEATS = 6000
    private const val MAX_CURVE_POINTS = 720

    fun analyze(context: Context, uri: Uri, sensitivity: Float): AudioAnalysis {
        val pcm = PcmReader.read(context, uri, TARGET_SAMPLE_RATE)
        if (pcm.samples.size < FFT_SIZE * 2) {
            return AudioAnalysis(0L, 0, emptyList(), emptyList(), emptyList(), 0)
        }

        val envelope = FloatArray(pcm.frames + 1)
        var lowEnergyCursor = 0
        val lowBand = FloatArray(pcm.frames + 1)
        var frame = 0
        var windowStart = 0
        while (windowStart + FFT_SIZE <= pcm.samples.size && frame < pcm.frames) {
            var rms = 0f
            var count = 0
            val until = min(windowStart + HOP_SIZE, pcm.samples.size)
            var i = windowStart
            while (i < until) {
                val v = pcm.samples[i]
                rms += v * v
                count++
                i++
            }
            envelope[frame] = sqrt(if (count > 0) rms / count else 0f)
            lowEnergyCursor = frame
            frame++
            windowStart += HOP_SIZE
        }
        val usedFrames = frame
        if (usedFrames < 32) {
            return AudioAnalysis(0L, 0, emptyList(), emptyList(), emptyList(), 0)
        }

        // طیف فلاکس: تغییر انرژی بین فریم‌های متوالی + باند پایین برای بیس.
        val flux = FloatArray(usedFrames)
        val lowFlux = FloatArray(usedFrames)
        val previousSpectrum = FloatArray(FFT_SIZE / 2)
        val spectrum = FloatArray(FFT_SIZE / 2)
        val re = FloatArray(FFT_SIZE)
        val im = FloatArray(FFT_SIZE)
        var prevLowEnergy = 0f
        var maxFlux = 1e-9f
        var maxLowFlux = 1e-9f
        var f = 0
        while (f + FFT_SIZE <= pcm.samples.size && f / HOP_SIZE < usedFrames) {
            for (i in 0 until FFT_SIZE) {
                val index = f + i
                re[i] = if (index < pcm.samples.size) pcm.samples[index] else 0f
                im[i] = 0f
            }
            applyHannWindow(re)
            fft(re, im)
            var totalFlux = 0f
            var lowFluxSum = 0f
            for (bin in 1 until FFT_SIZE / 2) {
                val magnitude = sqrt(re[bin] * re[bin] + im[bin] * im[bin]) / FFT_SIZE.toFloat()
                spectrum[bin] = magnitude
                val delta = magnitude - previousSpectrum[bin]
                if (delta > 0f) {
                    totalFlux += delta
                    if (bin <= 6) lowFluxSum += delta // ~۲۴ تا ۱۵۰ هرتز در ۱۱۰۲۵ هرتز
                }
                previousSpectrum[bin] = magnitude
            }
            val frameIndex = f / HOP_SIZE
            flux[frameIndex] = totalFlux
            lowFlux[frameIndex] = lowFluxSum
            if (totalFlux > maxFlux) maxFlux = totalFlux
            if (lowFluxSum > maxLowFlux) maxLowFlux = lowFluxSum
            f += HOP_SIZE
        }

        // نرمال‌سازی و میانگین متحرک کوتاه تا پیک‌ها پایدارتر شوند.
        normalize(flux, maxFlux)
        normalize(lowFlux, maxLowFlux)
        smooth(flux, 3)
        smooth(lowFlux, 3)

        // آستانهٔ تطبیقی: حساسیت بالا = ضربان‌های بیشتر.
        val thresholdFactor = 1.6f - sensitivity * 1.1f // از ۱٫۶ (کم‌حساس) تا ۰٫۵ (پرحساس)
        val beats = ArrayList<Long>()
        val lookback = 12
        for (i in 1 until usedFrames - 1) {
            val value = flux[i]
            if (value <= flux[i - 1] || value < flux[i + 1]) continue
            var average = 0f
            val start = max(0, i - lookback)
            var n = 0
            for (j in start until i) {
                average += flux[j]
                n++
            }
            average /= max(1, n)
            if (value > average * (1f + thresholdFactor * 0.55f) + 0.02f) {
                beats.add(frameToMs(i))
            }
        }
        val bassHits = ArrayList<Long>()
        for (i in 1 until usedFrames - 1) {
            val value = lowFlux[i]
            if (value <= lowFlux[i - 1] || value < lowFlux[i + 1]) continue
            if (value > 0.55f - sensitivity * 0.25f) {
                bassHits.add(frameToMs(i))
            }
        }
        removeCloseHits(bassHits, 140)

        // تمپو با خودهمبستگی فلاکس در بازهٔ ۶۰ تا ۱۸۰ BPM.
        val frameMs = TARGET_SAMPLE_RATE.toFloat() / HOP_SIZE
        val minLag = max(4, (60_000f / 180f / frameMs).toInt())
        val maxLag = min(usedFrames / 2, (60_000f / 60f / frameMs).toInt())
        var bestLag = -1
        var bestScore = -1f
        if (maxLag > minLag) {
            for (lag in minLag..maxLag) {
                var score = 0f
                for (i in 0 until usedFrames - lag) {
                    score += flux[i] * flux[i + lag]
                }
                score /= (usedFrames - lag).toFloat()
                // وزن ملایم به تمپوی میان‌گین (~۱۲۰ BPM) تا خطا به تمپوهای مضرب کم برنگردد.
                val bpmCandidate = 60_000f / (lag * frameMs)
                score *= 1f - (abs(bpmCandidate - 115f) / 260f).coerceIn(0f, 0.4f)
                if (score > bestScore) {
                    bestScore = score
                    bestLag = lag
                }
            }
        }
        var bpm = 0
        var beatsFinal: List<Long> = beats
        if (bestLag > 0) {
            bpm = (60_000f / (bestLag * frameMs)).toInt()
            bpm = when {
                bpm in 60..190 -> bpm
                bpm in 30..95 -> bpm * 2
                bpm > 190 -> bpm / 2
                else -> bpm
            }
            beatsFinal = snapBeatsToGrid(beats, bpm)
        }

        // منحنی انرژی فشرده برای نمایش و برنامه‌ریزی سرعت برش.
        val energyCurve = ArrayList<Float>(MAX_CURVE_POINTS)
        val step = max(1, usedFrames / MAX_CURVE_POINTS)
        var cursor = 0
        while (cursor < usedFrames) {
            var peak = 0f
            val until = min(cursor + step, usedFrames)
            for (i in cursor until until) peak = max(peak, flux[i])
            energyCurve.add(peak)
            cursor += step
        }

        val durationMs = pcm.samples.size * 1000L / TARGET_SAMPLE_RATE
        return AudioAnalysis(
            durationMs = durationMs,
            bpm = bpm,
            beats = beatsFinal.take(MAX_BEATS),
            bassHits = bassHits.take(MAX_BEATS),
            energyCurve = energyCurve,
            frameCount = usedFrames
        )
    }

    /** چیدن ضربان‌های خام روی شبکهٔ باکشی‌شده از تمپو تا فاصله‌ها یکنواخت‌تر شوند. */
    private fun snapBeatsToGrid(raw: List<Long>, bpm: Int): List<Long> {
        if (bpm <= 0 || raw.isEmpty()) return raw
        val beatMs = 60_000.0 / bpm
        val grid = ArrayList<Long>(raw.size)
        var phase = raw.first().toDouble()
        var rawIndex = 0
        val end = raw.last().toDouble() + beatMs
        while (phase <= end && grid.size < MAX_BEATS) {
            while (rawIndex < raw.size && raw[rawIndex] < phase - beatMs * 0.55) rawIndex++
            val nearestRaw = raw.getOrNull(rawIndex)?.toDouble()
            val snapped = if (nearestRaw != null && abs(nearestRaw - phase) <= beatMs * 0.22) {
                rawIndex++
                nearestRaw
            } else {
                phase
            }
            grid.add(snapped.toLong())
            phase += beatMs
        }
        return grid
    }

    private fun removeCloseHits(hits: MutableList<Long>, minGapMs: Long) {
        if (hits.isEmpty()) return
        val cleaned = ArrayList<Long>(hits.size)
        var last = Long.MIN_VALUE
        for (value in hits) {
            if (value - last >= minGapMs) {
                cleaned.add(value)
                last = value
            }
        }
        hits.clear()
        hits.addAll(cleaned)
    }

    private fun frameToMs(frameIndex: Int): Long = frameIndex * HOP_SIZE * 1000L / TARGET_SAMPLE_RATE

    private fun normalize(values: FloatArray, max: Float) {
        if (max <= 1e-9f) return
        for (i in values.indices) values[i] = (values[i] / max).coerceIn(0f, 1f)
    }

    private fun smooth(values: FloatArray, radius: Int) {
        if (values.size < radius * 2 + 1) return
        val copy = values.copyOf()
        for (i in values.indices) {
            var sum = 0f
            var count = 0
            for (j in max(0, i - radius)..min(values.size - 1, i + radius)) {
                sum += copy[j]
                count++
            }
            values[i] = sum / count
        }
    }

    private fun applyHannWindow(re: FloatArray) {
        val n = re.size
        for (i in 0 until n) {
            re[i] *= (0.5 - 0.5 * cos(2.0 * PI * i / (n - 1))).toFloat()
        }
    }

    /** FFT کوچک رادیکس-۲ بدون وابستگی خارجی. */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var len = 2
        while (len <= n) {
            val angle = -2.0 * PI / len
            val wRe = cos(angle).toFloat()
            val wIm = sin(angle).toFloat()
            var i = 0
            while (i < n) {
                var curRe = 1f
                var curIm = 0f
                val half = len / 2
                for (k in 0 until half) {
                    val aRe = re[i + k]
                    val aIm = im[i + k]
                    val bRe = re[i + k + half] * curRe - im[i + k + half] * curIm
                    val bIm = re[i + k + half] * curIm + im[i + k + half] * curRe
                    re[i + k] = aRe + bRe
                    im[i + k] = aIm + bIm
                    re[i + k + half] = aRe - bRe
                    im[i + k + half] = aIm - bIm
                    val nextRe = curRe * wRe - curIm * wIm
                    curIm = curRe * wIm + curIm * wRe
                    curRe = nextRe
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** خواندن تدریجی فایل صوتی به PCM یک‌کاناله با نرخ نمونهٔ هدف. */
    private class PcmReader private constructor(
        val samples: FloatArray
    ) {
        /** شمار پنجره‌های کامل FFT که از نمونه‌ها ساخته می‌شود. */
        val frames: Int
            get() = if (samples.size < FFT_SIZE) 0 else (samples.size - FFT_SIZE) / HOP_SIZE + 1

        companion object {
            fun read(context: Context, uri: Uri, targetRate: Int): PcmReader {
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(context, uri, null)
                    var trackIndex = -1
                    var format: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val candidate = extractor.getTrackFormat(i)
                        if (candidate.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                            trackIndex = i
                            format = candidate
                            break
                        }
                    }
                    if (trackIndex < 0 || format == null) return PcmReader(FloatArray(0))
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: return PcmReader(FloatArray(0))
                    extractor.selectTrack(trackIndex)
                    val sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    val decoder = MediaCodec.createDecoderByType(mime)
                    decoder.configure(format, null, null, 0)
                    decoder.start()

                    val chunks = ArrayList<ShortArray>(64)
                    var totalShorts = 0
                    var sawEos = false
                    val bufferInfo = MediaCodec.BufferInfo()
                    // سقف ایمن: حداکثر ۳ دقیقه آهنگ تحلیل شود تا حافظهٔ دستگاه محدود نماند.
                    val maxShorts = targetRate * 60 * 3
                    var inputDone = false
                    var idleRounds = 0
                    while (!sawEos && totalShorts < maxShorts) {
                        if (!inputDone) {
                            val inIndex = decoder.dequeueInputBuffer(10_000L)
                            if (inIndex >= 0) {
                                val inputBuffer = decoder.getInputBuffer(inIndex)
                                if (inputBuffer == null) {
                                    decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    val size = extractor.readSampleData(inputBuffer, 0)
                                    if (size < 0) {
                                        decoder.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        inputDone = true
                                    } else {
                                        decoder.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                                        extractor.advance()
                                    }
                                }
                            }
                        }
                        val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                        when {
                            outIndex >= 0 -> {
                                idleRounds = 0
                                val outBuffer = decoder.getOutputBuffer(outIndex)
                                if (outBuffer != null && bufferInfo.size > 0) {
                                    outBuffer.order(ByteOrder.LITTLE_ENDIAN)
                                    val shorts = ShortArray(bufferInfo.size / 2)
                                    outBuffer.asShortBuffer().get(shorts)
                                    val downmixed = downmix(shorts, channels)
                                    chunks.add(downmixed)
                                    totalShorts += downmixed.size
                                }
                                decoder.releaseOutputBuffer(outIndex, false)
                                if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) sawEos = true
                            }
                            outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                idleRounds = 0
                            }
                            else -> {
                                idleRounds++
                                if (idleRounds > 60) sawEos = true
                            }
                        }
                    }
                    try {
                        decoder.stop()
                    } catch (_: Exception) {
                    }
                    decoder.release()

                    val combined = ShortArray(totalShorts)
                    var offset = 0
                    for (chunk in chunks) {
                        System.arraycopy(chunk, 0, combined, offset, chunk.size)
                        offset += chunk.size
                    }
                    val resampled = resample(combined, sourceRate, targetRate)
                    val floats = FloatArray(resampled.size)
                    for (i in floats.indices) floats[i] = resampled[i] / 32768f
                    return PcmReader(floats)
                } finally {
                    runCatching { extractor.release() }
                }
            }

            private fun downmix(shorts: ShortArray, channels: Int): ShortArray {
                if (channels <= 1) return shorts
                val frames = shorts.size / channels
                val result = ShortArray(frames)
                for (frame in 0 until frames) {
                    var sum = 0
                    for (c in 0 until channels) sum += shorts[frame * channels + c].toInt()
                    result[frame] = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                return result
            }

            private fun resample(input: ShortArray, from: Int, to: Int): ShortArray {
                if (from == to || input.isEmpty()) return input
                val ratio = from.toDouble() / to
                val outputLength = (input.size / ratio).toInt()
                val result = ShortArray(outputLength)
                for (i in result.indices) {
                    val sourceIndex = i * ratio
                    val left = sourceIndex.toInt().coerceAtMost(input.size - 1)
                    val right = (left + 1).coerceAtMost(input.size - 1)
                    val fraction = sourceIndex - left
                    val value = input[left] * (1 - fraction) + input[right] * fraction
                    result[i] = value.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                return result
            }
        }
    }
}

/** کمکی محاسباتی مشترک برای مشتاق‌سازی صدا. */
internal fun fadeGain(clipTimeMs: Long, totalMs: Long, fadeMs: Long, enabled: Boolean): Float {
    if (!enabled || fadeMs <= 0L) return 1f
    val fadeIn = if (clipTimeMs < fadeMs) clipTimeMs.toFloat() / fadeMs else 1f
    val remaining = totalMs - clipTimeMs
    val fadeOut = if (remaining < fadeMs) remaining.toFloat() / fadeMs else 1f
    return min(fadeIn, fadeOut).coerceIn(0f, 1f)
}

internal fun logGain(value: Float): Float = if (value <= 0f) 0f else min(1f, (ln(1.0 + value * 9.0) / ln(10.0)).toFloat())
