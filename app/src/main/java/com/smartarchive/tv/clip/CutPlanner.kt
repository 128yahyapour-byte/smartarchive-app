package com.smartarchive.tv.clip

import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipCut
import com.smartarchive.tv.data.ClipItem
import com.smartarchive.tv.data.ClipMotion
import com.smartarchive.tv.data.ClipTransition
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * نقشهٔ برش کلیپ: مرز هر تصویر روی نزدیک‌ترین ضربان، شمار برش از انرژی همان بازهٔ
 * آهنگ (بازهٔ پرانرژی = برش تند، بازهٔ آرام = نمای بلند) و ضربهٔ بیس قوی = تعویض تصویر.
 */
object CutPlanner {

    fun plan(
        config: ClipConfig,
        items: List<ClipItem>,
        analysis: AudioAnalysis?,
        mediaEnergyCurve: List<Float>? = null
    ): List<ClipCut> {
        val sourceItems = if (config.includeVideos) items else items.filterNot { it.isVideo }
        if (sourceItems.isEmpty()) return emptyList()
        val rng = java.util.Random(20270101L)
        val useBeats = config.beatSync && analysis != null && analysis.beats.size >= 4
        val transitionBase = config.transition
        val cuts = ArrayList<ClipCut>(sourceItems.size)
        var timeMs = 0L
        var beatCursor = 0
        var bassCursor = 0
        var curveCursor = 0

        if (useBeats) {
            val analysisSafe = analysis!!
            val beatGap = if (analysisSafe.bpm > 0) 60_000f / analysisSafe.bpm else 500f
            val bassSet = HashSet<Long>(analysisSafe.bassHits)
            val beats = analysisSafe.beats
            var nextBeatIndex = 0
            for (index in sourceItems.indices) {
                val item = sourceItems[index]
                val isVideo = item.isVideo
                var duration: Long
                var snapped = false
                var sourceStart = 0L

                if (isVideo) {
                    // ویدیو با سرعت واقعی پخش می‌شود؛ فقط آغاز آن روی نزدیک‌ترین ضربان می‌نشیند.
                    duration = item.shotLengthMs
                    if (duration <= 0L) duration = max(800L, (beatGap * 4).toLong())
                    val boundary = timeMs + duration
                    nextBeatIndex = nextBeatIndex.coerceAtLeast(nearestBeatIndex(beats, boundary))
                    sourceStart = item.trimStartMs
                } else {
                    // طول نمای عکس از انرژی محلی آهنگ گرفته می‌شود.
                    val localEnergy = energyAt(analysisSafe.energyCurve, curveCursor, analysisSafe.frameCount)
                    curveCursor += 1
                    val beatsInShot = when {
                        localEnergy > 0.62f -> 2 + rng.nextInt(2)          // ۰٫۲–۰٫۶ ثانیه در تمپوی معمول
                        localEnergy > 0.35f -> 3 + rng.nextInt(3)          // ۰٫۶–۱٫۲ ثانیه
                        else -> 6 + rng.nextInt(6)                          // نماهای بلند در بازهٔ آرام
                    }
                    val rawDuration = (beatGap * beatsInShot).toLong().coerceIn(280L, 4200L)
                    var boundary = timeMs + rawDuration

                    // هر ضربهٔ بیس قوی در مسیر، تصویر را همان‌جا عوض می‌کند.
                    var forced = false
                    while (bassCursor < analysisSafe.bassHits.size && analysisSafe.bassHits[bassCursor] < timeMs) bassCursor++
                    if (bassCursor < analysisSafe.bassHits.size) {
                        val bass = analysisSafe.bassHits[bassCursor]
                        if (bass in (timeMs + 160)..(timeMs + rawDuration * 2)) {
                            boundary = bass
                            forced = true
                            bassCursor++
                        }
                    }

                    if (!forced) {
                        while (nextBeatIndex < beats.size && beats[nextBeatIndex] <= timeMs) nextBeatIndex++
                        // جست‌وجوی نزدیک‌ترین ضربان به مرز نامی
                        var bestIndex = -1
                        var bestDistance = Long.MAX_VALUE
                        var scan = nextBeatIndex
                        while (scan < beats.size && beats[scan] <= boundary + beatGap * 2) {
                            val distance = abs(beats[scan] - boundary)
                            if (distance < bestDistance) {
                                bestDistance = distance
                                bestIndex = scan
                            }
                            scan++
                        }
                        if (bestIndex >= 0 && bestDistance <= beatGap * 0.6f) {
                            val candidate = beats[bestIndex]
                            if (candidate > timeMs + 200L) {
                                boundary = candidate
                                snapped = true
                                nextBeatIndex = bestIndex + 1
                            }
                        }
                    }
                    duration = (boundary - timeMs).coerceIn(260L, 4800L)
                    if (duration < 300L) duration = 300L
                }

                val transition = if (index == 0) ClipTransition.CUT else {
                    chooseTransition(transitionBase, item, sourceItems[index - 1], bassSet.contains(timeMs), localEnergyAt(
                        analysisSafe.energyCurve,
                        curveCursor,
                        analysisSafe.frameCount
                    ), rng)
                }
                cuts.add(
                    ClipCut(
                        itemIndex = index,
                        mediaUri = item.mediaUri,
                        name = item.name,
                        isVideo = isVideo,
                        startMs = timeMs,
                        durationMs = duration,
                        transitionIn = transition,
                        motion = resolveMotion(config.motion, item, rng),
                        snappedToBeat = snapped,
                        sourceStartMs = sourceStart
                    )
                )
                timeMs += duration
                while (beatCursor < beats.size && beats[beatCursor] <= timeMs) beatCursor++
            }
        } else {
            // بدون هم‌نوازی ریتمی: نماهای ثابت با گذر ملایم.
            val baseDuration = 2500L
            for (index in sourceItems.indices) {
                val item = sourceItems[index]
                val duration = if (item.isVideo) max(item.shotLengthMs, 800L) else baseDuration + rng.nextLong(1200)
                cuts.add(
                    ClipCut(
                        itemIndex = index,
                        mediaUri = item.mediaUri,
                        name = item.name,
                        isVideo = item.isVideo,
                        startMs = timeMs,
                        durationMs = duration,
                        transitionIn = if (index == 0) ClipTransition.CUT else transitionBase,
                        motion = resolveMotion(config.motion, item, rng),
                        snappedToBeat = false,
                        sourceStartMs = item.trimStartMs
                    )
                )
                timeMs += duration
            }
        }

        return cuts
    }

    fun totalDurationMs(cuts: List<ClipCut>): Long {
        var total = 0L
        for (cut in cuts) total += cut.durationMs
        // کارد عنوان آغازین/پایانی جداگانه در رندر اضافه می‌شود؛ اینجا فقط بدنهٔ کلیپ.
        return total
    }

    private fun nearestBeatIndex(beats: List<Long>, targetMs: Long): Int {
        if (beats.isEmpty()) return 0
        var best = 0
        var bestDistance = Long.MAX_VALUE
        for ((index, beat) in beats.withIndex()) {
            val distance = abs(beat - targetMs)
            if (distance < bestDistance) {
                bestDistance = distance
                best = index
            }
            if (beat > targetMs + 4000) break
        }
        return best
    }

    private fun energyAt(curve: List<Float>, index: Int, frameCount: Int): Float {
        if (curve.isEmpty()) return 0.4f
        val clamped = min(index, curve.size - 1)
        return curve[clamped].coerceIn(0f, 1f)
    }

    private fun localEnergyAt(curve: List<Float>, index: Int, frameCount: Int): Float = energyAt(curve, index, frameCount)

    private fun chooseTransition(
        base: ClipTransition,
        current: ClipItem,
        previous: ClipItem,
        onBass: Boolean,
        energy: Float,
        rng: Random
    ): ClipTransition = when {
        current.isVideo || previous.isVideo -> ClipTransition.CROSSFADE
        onBass -> ClipTransition.ZOOM_PUNCH
        base == ClipTransition.CUT -> ClipTransition.CUT
        base != ClipTransition.CROSSFADE -> base
        energy > 0.55f -> when (rng.nextInt(4)) {
            0 -> ClipTransition.SLIDE
            1 -> ClipTransition.LIGHT_WIPE
            2 -> ClipTransition.BURN
            else -> ClipTransition.CROSSFADE
        }
        else -> when (rng.nextInt(6)) {
            0 -> ClipTransition.LIGHT_LEAK
            1 -> ClipTransition.CROSSFADE
            else -> ClipTransition.CROSSFADE
        }
    }

    private fun resolveMotion(config: ClipMotion, item: ClipItem, rng: Random): ClipMotion = when (config) {
        ClipMotion.NONE -> ClipMotion.NONE
        ClipMotion.ZOOM_IN -> ClipMotion.ZOOM_IN
        ClipMotion.ZOOM_OUT -> ClipMotion.ZOOM_OUT
        ClipMotion.PAN_LEFT -> ClipMotion.PAN_LEFT
        ClipMotion.PAN_RIGHT -> ClipMotion.PAN_RIGHT
        ClipMotion.AUTO -> if (item.isVideo) ClipMotion.NONE else when (rng.nextInt(4)) {
            0 -> ClipMotion.ZOOM_IN
            1 -> ClipMotion.ZOOM_OUT
            2 -> ClipMotion.PAN_LEFT
            else -> ClipMotion.PAN_RIGHT
        }
    }
}

private typealias Random = java.util.Random
