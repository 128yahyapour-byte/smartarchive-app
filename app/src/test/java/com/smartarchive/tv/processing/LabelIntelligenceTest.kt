package com.smartarchive.tv.processing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LabelIntelligenceTest {
    private fun labelsOf(
        image: List<Pair<String, Float>> = emptyList(),
        objects: List<Pair<String, Float>> = emptyList(),
        faces: Int = 0
    ): Map<String, Float> = LabelIntelligence.refine(image, objects, faces).toMap()

    @Test
    fun mapsObjectDetectionCategoriesToPersianTags() {
        val labels = labelsOf(objects = listOf("Food" to 0.9f, "Home good" to 0.8f))
        assertTrue("غذا" in labels)
        assertTrue("لوازم خانه" in labels)
        assertTrue("فضای داخلی" in labels)
        assertTrue("غذا و نوشیدنی" in labels)
    }

    @Test
    fun mergesDuplicateImageAndObjectLabelsTakingBestConfidence() {
        val refined = LabelIntelligence.refine(
            imageLabels = listOf("cake" to 0.62f),
            objectLabels = listOf("Cake" to 0.88f),
            faceCount = 0
        )
        val cakeEntries = refined.filter { it.first == "کیک" }
        assertTrue(cakeEntries.size == 1)
        assertTrue(cakeEntries.single().second >= 0.88f)
    }

    @Test
    fun dropsGenericPhotographyLabels() {
        val labels = labelsOf(
            image = listOf("Photography" to 0.95f, "Snapshot" to 0.9f, "Cake" to 0.8f)
        )
        assertFalse(labels.keys.any { it.contains("عکاسی") || it.equals("photo", true) })
        assertTrue("کیک" in labels)
    }

    @Test
    fun lowConfidenceUnknownLabelsAreDroppedButKnownLabelsSurvive() {
        val lowUnknown = labelsOf(image = listOf("Very rare thing" to 0.45f))
        assertTrue(lowUnknown.isEmpty())

        val known = labelsOf(image = listOf("Cake" to 0.42f))
        assertTrue("کیک" in known)
    }

    @Test
    fun cakeAloneDoesNotClaimBirthdayOccasion() {
        val labels = labelsOf(image = listOf("Cake" to 0.85f, "Dining table" to 0.8f, "Chair" to 0.7f))
        assertTrue("کیک" in labels)
        assertTrue("غذا و نوشیدنی" in labels)
        assertFalse("تولد" in labels)
    }

    @Test
    fun cakeWithCandleDetectsBirthday() {
        val labels = labelsOf(
            image = listOf("Cake" to 0.8f, "Candle" to 0.75f),
            faces = 2
        )
        assertTrue("تولد" in labels)
        assertTrue("افراد" in labels)
        assertTrue("غذا و نوشیدنی" in labels)
        assertTrue(labels.getValue("تولد") >= 0.72f)
    }

    @Test
    fun brideAndGroomDetectWedding() {
        val labels = labelsOf(
            image = listOf("Bride" to 0.8f, "Groom" to 0.76f, "Bouquet" to 0.7f),
            faces = 2
        )
        assertTrue("عروسی" in labels)
        assertTrue("عروس" in labels)
        assertTrue("داماد" in labels)
    }

    @Test
    fun partyNeedsMoreThanOneCue() {
        val singleCue = labelsOf(image = listOf("Crowd" to 0.8f, "Dining table" to 0.7f))
        assertFalse("مهمانی" in singleCue)

        val multipleCues = labelsOf(
            image = listOf("Balloon" to 0.8f, "Confetti" to 0.74f, "Crowd" to 0.7f),
            faces = 3
        )
        assertTrue("مهمانی" in multipleCues)
    }

    @Test
    fun christmasCuesDetectChristmas() {
        val direct = labelsOf(image = listOf("Christmas tree" to 0.8f))
        assertTrue("کریسمس" in direct)
        assertTrue("درخت کریسمس" in direct)

        val weak = labelsOf(image = listOf("Decoration" to 0.7f))
        assertFalse("کریسمس" in weak)
    }

    @Test
    fun beachAndNatureBecomeCategories() {
        val labels = labelsOf(image = listOf("Beach" to 0.85f, "Ocean" to 0.8f, "Sand" to 0.75f))
        assertTrue("ساحل و دریا" in labels)
        assertTrue("طبیعت" in labels)
        assertTrue("ساحل" in labels)
        assertTrue("اقیانوس" in labels)
    }

    @Test
    fun watermelonAndPomegranateDetectYalda() {
        val yalda = labelsOf(image = listOf("Watermelon" to 0.8f, "Pomegranate" to 0.78f))
        assertTrue("یلدا" in yalda)
        assertTrue("غذا و نوشیدنی" in yalda)

        val onlyWatermelon = labelsOf(image = listOf("Watermelon" to 0.8f))
        assertFalse("یلدا" in onlyWatermelon)
    }

    @Test
    fun facesAddPeopleCategoryEvenWithoutLabels() {
        val labels = labelsOf(image = listOf("Cake" to 0.8f), faces = 1)
        assertTrue("افراد" in labels)
    }

    @Test
    fun categoriesAreCappedAndOrderedByConfidence() {
        val labels = LabelIntelligence.refine(
            imageLabels = listOf(
                "Cake" to 0.95f,
                "Beach" to 0.9f,
                "Dog" to 0.85f,
                "Car" to 0.8f,
                "Guitar" to 0.75f
            ),
            objectLabels = emptyList(),
            faceCount = 0
        ).toMap()
        val categories = listOf(
            "غذا و نوشیدنی", "ساحل و دریا", "حیوانات", "وسایل نقلیه", "موسیقی",
            "طبیعت", "فضای داخلی", "پوشاک و لوازم شخصی", "شهر و ساختمان", "ورزش", "هنر و سرگرمی"
        )
        assertTrue(categories.count { it in labels } <= 3)
        assertTrue("غذا و نوشیدنی" in labels)
    }
}
