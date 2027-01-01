package com.smartarchive.tv.data

import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure decision rules for matching a face embedding against stored exemplars. Kept independent
 * of Android so thresholds, age-gap relaxation, and geometry gating can be unit tested.
 */
object FaceMatchPolicy {
    // آستانه‌های کسینوسی برای بردارهای ArcFace R100 (MS1MV3) کوانتایز؛ سخت‌گیرانه‌تر از
    // مدل FaceNet قبلی‌اند تا ادغام اشتباه افراد کم شود و بازبینی دستی همیشه ممکن بماند.
    const val BASE_STRONG_SIMILARITY = 0.56f
    const val BASE_POSSIBLE_SIMILARITY = 0.42f
    const val STRONG_RELAXATION_PER_YEAR = 0.004f
    const val POSSIBLE_RELAXATION_PER_YEAR = 0.006f
    const val MAX_STRONG_RELAXATION = 0.04f
    const val MAX_POSSIBLE_RELAXATION = 0.06f
    const val RELAXED_MISSING_GEOMETRY_MARGIN = 0.01f
    const val GEOMETRY_SCALE = 0.40f
    const val MIN_RELAXED_GEOMETRY_SIMILARITY = 0.62f

    enum class MatchLevel { NONE, POSSIBLE, STRONG }

    data class Thresholds(val strong: Float, val possible: Float)

    fun ageGapYears(firstDate: Long, secondDate: Long): Int {
        if (firstDate <= 0L || secondDate <= 0L) return 0
        val firstYear = Instant.ofEpochMilli(firstDate).atZone(ZoneOffset.UTC).year
        val secondYear = Instant.ofEpochMilli(secondDate).atZone(ZoneOffset.UTC).year
        return kotlin.math.abs(firstYear - secondYear)
    }

    fun thresholds(gapYears: Int): Thresholds {
        val gap = gapYears.coerceIn(0, 40)
        val strong = BASE_STRONG_SIMILARITY - min(MAX_STRONG_RELAXATION, gap * STRONG_RELAXATION_PER_YEAR)
        val possible = BASE_POSSIBLE_SIMILARITY - min(MAX_POSSIBLE_RELAXATION, gap * POSSIBLE_RELAXATION_PER_YEAR)
        return Thresholds(strong, possible)
    }

    fun geometrySimilarity(first: FloatArray?, second: FloatArray?): Float {
        if (first == null || second == null || first.size != second.size || first.isEmpty()) return 0f
        var squaredDistance = 0.0
        for (i in first.indices) {
            val delta = first[i] - second[i]
            squaredDistance += delta * delta
        }
        return exp(-sqrt(squaredDistance).toFloat() / GEOMETRY_SCALE).toFloat()
    }

    fun evaluate(
        similarity: Float,
        gapYears: Int,
        geometry: FloatArray?,
        exemplarGeometry: FloatArray?
    ): MatchLevel {
        if (!similarity.isFinite()) return MatchLevel.NONE
        val limits = thresholds(gapYears)
        if (similarity >= limits.strong) return MatchLevel.STRONG
        if (similarity < limits.possible) return MatchLevel.NONE
        if (similarity < BASE_POSSIBLE_SIMILARITY) {
            if (geometry != null && exemplarGeometry != null) {
                return if (geometrySimilarity(geometry, exemplarGeometry) >= MIN_RELAXED_GEOMETRY_SIMILARITY) {
                    MatchLevel.POSSIBLE
                } else {
                    MatchLevel.NONE
                }
            }
            if (similarity < limits.possible + RELAXED_MISSING_GEOMETRY_MARGIN) return MatchLevel.NONE
        }
        return MatchLevel.POSSIBLE
    }
}
