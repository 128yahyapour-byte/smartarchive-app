package com.smartarchive.tv.data

data class MediaEntry(
    val uri: String,
    val name: String,
    val mimeType: String,
    val dateTaken: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val source: String,
    val faceCount: Int,
    val analyzed: Boolean,
    val analysisError: String = "",
    val labels: List<String> = emptyList()
) {
    val isVideo: Boolean
        get() = mimeType.startsWith("video/")
}

data class ArchiveCollection(
    val id: Long,
    val name: String,
    val itemCount: Int
)

data class ArchiveCounts(
    val media: Int,
    val pendingAnalysis: Int,
    val pendingScan: Int
)

data class MediaPage(
    val entries: List<MediaEntry>,
    val hasMore: Boolean
)
