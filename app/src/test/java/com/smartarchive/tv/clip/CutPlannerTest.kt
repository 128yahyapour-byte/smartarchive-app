package com.smartarchive.tv.clip

import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CutPlannerTest {
    private fun photo(uri: String, date: Long) = ClipItem(
        mediaUri = uri,
        name = uri,
        mimeType = "image/jpeg",
        dateTaken = date,
        durationMs = 0L,
        width = 4000,
        height = 3000
    )

    private fun video(uri: String, date: Long, duration: Long) = ClipItem(
        mediaUri = uri,
        name = uri,
        mimeType = "video/mp4",
        dateTaken = date,
        durationMs = duration,
        width = 1920,
        height = 1080
    )

    @Test
    fun excludesVideosWhenDisabled() {
        val items = listOf(photo("p1", 1), video("v1", 2, 5000), photo("p2", 3))
        val cuts = CutPlanner.plan(ClipConfig(includeVideos = false, beatSync = false), items, null)
        assertEquals(2, cuts.size)
        assertTrue(cuts.none { it.isVideo })
        assertTrue(cuts.all { it.durationMs > 0L })
    }

    @Test
    fun keepsVideosWhenEnabled() {
        val items = listOf(photo("p1", 1), video("v1", 2, 5000))
        val cuts = CutPlanner.plan(ClipConfig(includeVideos = true, beatSync = false), items, null)
        assertEquals(2, cuts.size)
        assertTrue(cuts.any { it.isVideo && it.mediaUri == "v1" })
    }

    @Test
    fun emptyWhenOnlyVideosAreExcluded() {
        val items = listOf(video("v1", 1, 5000))
        val cuts = CutPlanner.plan(ClipConfig(includeVideos = false, beatSync = false), items, null)
        assertTrue(cuts.isEmpty())
    }
}
