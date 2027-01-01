package com.smartarchive.tv.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaceMatchPolicyTest {
    @Test
    fun noAgeGapUsesBaseThresholds() {
        val thresholds = FaceMatchPolicy.thresholds(0)
        assertEquals(0.56f, thresholds.strong, 0.0001f)
        assertEquals(0.42f, thresholds.possible, 0.0001f)
        assertEquals(
            FaceMatchPolicy.MatchLevel.STRONG,
            FaceMatchPolicy.evaluate(0.57f, 0, null, null)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.POSSIBLE,
            FaceMatchPolicy.evaluate(0.46f, 0, null, null)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.NONE,
            FaceMatchPolicy.evaluate(0.41f, 0, null, null)
        )
    }

    @Test
    fun largeAgeGapRelaxesThresholdsConservatively() {
        val thresholds = FaceMatchPolicy.thresholds(20)
        assertEquals(0.52f, thresholds.strong, 0.001f)
        assertEquals(0.36f, thresholds.possible, 0.001f)

        val goodGeometry = floatArrayOf(0f, 0.8f, -0.3f, 1.2f, 0.3f, 1.2f)
        val similarGeometry = floatArrayOf(0f, 0.82f, -0.31f, 1.19f, 0.29f, 1.21f)
        val badGeometry = floatArrayOf(1f, 0f, 1f, 1f, -1f, 0f)

        assertEquals(
            FaceMatchPolicy.MatchLevel.STRONG,
            FaceMatchPolicy.evaluate(0.53f, 20, badGeometry, goodGeometry)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.POSSIBLE,
            FaceMatchPolicy.evaluate(0.40f, 20, similarGeometry, goodGeometry)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.NONE,
            FaceMatchPolicy.evaluate(0.40f, 20, badGeometry, goodGeometry)
        )
    }

    @Test
    fun missingGeometryNeedsExtraMarginWhenAgeRelaxed() {
        assertEquals(
            FaceMatchPolicy.MatchLevel.POSSIBLE,
            FaceMatchPolicy.evaluate(0.385f, 20, null, null)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.POSSIBLE,
            FaceMatchPolicy.evaluate(0.385f, 20, floatArrayOf(0f), null)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.NONE,
            FaceMatchPolicy.evaluate(0.365f, 20, null, null)
        )
    }

    @Test
    fun basePossibleMatchDoesNotRequireGeometry() {
        val badGeometry = floatArrayOf(1f, 0f, 1f, 1f, -1f, 0f)
        assertEquals(
            FaceMatchPolicy.MatchLevel.POSSIBLE,
            FaceMatchPolicy.evaluate(0.45f, 20, badGeometry, badGeometry)
        )
    }

    @Test
    fun geometrySimilarityIsSymmetricAndBounded() {
        val first = floatArrayOf(0f, 0.8f, -0.3f, 1.2f)
        val second = floatArrayOf(0.01f, 0.79f, -0.29f, 1.2f)
        val near = FaceMatchPolicy.geometrySimilarity(first, second)
        assertTrue(near > 0.9f)
        assertEquals(near, FaceMatchPolicy.geometrySimilarity(second, first), 0.0001f)
        assertEquals(0f, FaceMatchPolicy.geometrySimilarity(first, null), 0.0001f)
        val far = FaceMatchPolicy.geometrySimilarity(first, floatArrayOf(1f, 0f, 1f, 1f))
        assertTrue(far < 0.2f)
    }

    @Test
    fun ageGapUsesCaptureYearsAndIgnoresMissingDates() {
        val twoThousandTen = 1_262_304_000_000L
        val twoThousandTwenty = 1_577_836_800_000L
        assertEquals(10, FaceMatchPolicy.ageGapYears(twoThousandTen, twoThousandTwenty))
        assertEquals(0, FaceMatchPolicy.ageGapYears(0L, twoThousandTwenty))
        assertEquals(0, FaceMatchPolicy.ageGapYears(twoThousandTen, 0L))
    }

    @Test
    fun nonFiniteSimilarityIsRejected() {
        assertEquals(
            FaceMatchPolicy.MatchLevel.NONE,
            FaceMatchPolicy.evaluate(Float.NaN, 0, null, null)
        )
        assertEquals(
            FaceMatchPolicy.MatchLevel.NONE,
            FaceMatchPolicy.evaluate(Float.POSITIVE_INFINITY, 0, null, null)
        )
    }
}
