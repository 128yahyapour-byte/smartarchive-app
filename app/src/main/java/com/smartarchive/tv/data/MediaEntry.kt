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
    val labels: List<String> = emptyList(),
    val facesIndexed: Boolean = false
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

data class DetectedFace(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class PersonFace(
    val id: Long,
    val mediaUri: String,
    val mediaName: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val personId: Long,
    val confidence: Float,
    val reviewed: Boolean
)

data class PersonCluster(
    val id: Long,
    val name: String,
    val faceCount: Int,
    val reviewCount: Int,
    val preview: PersonFace?
)

data class PeoplePage(
    val people: List<PersonCluster>,
    val hasMore: Boolean
)

data class PersonFacesPage(
    val faces: List<PersonFace>,
    val hasMore: Boolean
)
