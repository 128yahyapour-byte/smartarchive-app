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
    val pendingScan: Int,
    /** چهره‌های شناسایی‌شده تا این لحظه (برای نمایش پیشرفت تحلیل افراد). */
    val faces: Int = 0,
    /** گروه‌های افرادی که چهره‌هایشان گروه‌بندی شده است. */
    val people: Int = 0
)

data class SourceProgressRow(
    val label: String,
    val sourceUri: String,
    val mediaCount: Int,
    val pendingCount: Int
)

data class MediaPage(
    val entries: List<MediaEntry>,
    val hasMore: Boolean
)

data class DetectedFace(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val embedding: FloatArray? = null,
    val geometry: FloatArray? = null,
    val quality: Float = 0f,
    val embeddingModel: Int = 0
)

const val FACE_EMBEDDING_MODEL_VERSION = 2
const val FACE_EMBEDDING_DIMENSIONS = 512
const val VISUAL_LABEL_MODEL_VERSION = 2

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
    val preview: PersonFace?,
    val averageConfidence: Float = 0f
)

data class PeoplePage(
    val people: List<PersonCluster>,
    val hasMore: Boolean
)

data class PersonFacesPage(
    val faces: List<PersonFace>,
    val hasMore: Boolean
)



data class SearchCriteria(
    val query: String = "",
    val personId: Long? = null,
    val label: String? = null,
    val dateKey: String = "all",
    val dateFrom: Long? = null,
    val dateUntil: Long? = null,
    val mediaType: String = "all"
)

data class SearchPersonOption(
    val id: Long,
    val name: String,
    val mediaCount: Int
)

data class SearchLabelOption(
    val label: String,
    val mediaCount: Int
)

data class SearchDateOption(
    val key: String,
    val label: String,
    val fromInclusive: Long?,
    val untilExclusive: Long?
)

data class SearchOptions(
    val people: List<SearchPersonOption> = emptyList(),
    val labels: List<SearchLabelOption> = emptyList(),
    val dates: List<SearchDateOption> = emptyList()
)

data class SearchMediaResult(
    val entry: MediaEntry,
    val matchedTags: List<String>,
    val matchedPeople: List<String>,
    val matchedByFileName: Boolean
)

data class SearchMediaPage(
    val results: List<SearchMediaResult>,
    val hasMore: Boolean
)



data class VideoScene(
    val id: Long,
    val videoUri: String,
    val timestampMs: Long,
    val thumbnailPath: String
)

data class VideoScenePage(
    val scenes: List<VideoScene>,
    val hasMore: Boolean
)

data class VideoSceneVideo(
    val media: MediaEntry,
    val sceneCount: Int,
    val complete: Boolean,
    val nextSampleMs: Long,
    val error: String
)

data class VideoSceneVideosPage(
    val videos: List<VideoSceneVideo>,
    val hasMore: Boolean
)

data class VideoSceneProgress(
    val totalVideos: Int = 0,
    val completedVideos: Int = 0,
    val sceneCount: Int = 0,
    val paused: Boolean = false
)

data class VideoSceneTask(
    val videoUri: String,
    val durationMs: Long,
    val nextSampleMs: Long,
    val lastSceneMs: Long,
    val previousSignature: ByteArray?
)

data class SimilarityMediaTask(
    val mediaUri: String,
    val mimeType: String
)

data class MemoryYear(
    val year: Int,
    val count: Int,
    val previewUri: String?
)

data class CameraGroup(
    val name: String,
    val count: Int,
    val previewUri: String?
)

data class MemoryYearPage(
    val years: List<MemoryYear>,
    val hasMore: Boolean
)

data class SimilarGroupKey(
    val kind: String,
    val id: String
)

data class SimilaritySceneTask(
    val sceneId: Long,
    val mediaUri: String,
    val timestampMs: Long,
    val thumbnailPath: String
)

data class SimilarityProgress(
    val totalMedia: Int = 0,
    val indexedMedia: Int = 0,
    val totalScenes: Int = 0,
    val indexedScenes: Int = 0
)

data class SimilarMediaItem(
    val media: MediaEntry,
    val sceneId: Long? = null,
    val timestampMs: Long = 0L,
    val thumbnailPath: String? = null,
    val exactHash: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null
)

data class SimilarMediaGroup(
    val id: String,
    val kind: String,
    val items: List<SimilarMediaItem>
)

data class SimilarMediaGroupsPage(
    val groups: List<SimilarMediaGroup>,
    val hasMore: Boolean
)



data class SlideshowSource(
    val kind: String,
    val collectionId: Long? = null,
    val criteria: SearchCriteria = SearchCriteria()
) {
    val key: String
        get() = when (kind) {
            "collection" -> "collection:${collectionId ?: -1L}"
            "search" -> "search:" + listOf(
                criteria.query,
                criteria.personId?.toString(),
                criteria.label,
                criteria.dateKey,
                criteria.dateFrom?.toString(),
                criteria.dateUntil?.toString(),
                criteria.mediaType
            ).joinToString("") { value -> value?.let { "1${it.length}:$it" } ?: "0:" }
            else -> "gallery"
        }

    companion object {
        fun gallery() = SlideshowSource("gallery")
        fun collection(id: Long) = SlideshowSource("collection", collectionId = id)
        fun search(criteria: SearchCriteria) = SlideshowSource("search", criteria = criteria)
        fun favorites() = SlideshowSource("favorites")
    }
}

data class SlideshowState(
    val sourceKey: String,
    val currentPosition: Int,
    val mediaUri: String,
    val intervalSeconds: Int,
    val randomOrder: Boolean
)

data class SlideshowPage(
    val entries: List<MediaEntry>,
    val totalCount: Int
)
