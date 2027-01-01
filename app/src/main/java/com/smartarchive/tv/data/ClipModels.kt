package com.smartarchive.tv.data

import org.json.JSONArray
import org.json.JSONObject

/** نوع منبع کلیپ: مجموعه، علاقه‌مندی‌ها، خاطرات، جست‌وجو یا کل گالری. */
data class ClipSource(
    val kind: String,
    val collectionId: Long? = null,
    val personId: Long? = null,
    val placeId: Long? = null,
    val memoryYear: Int? = null,
    val criteria: SearchCriteria = SearchCriteria()
) {
    val label: String
        get() = when (kind) {
            "collection" -> "مجموعه"
            "favorites" -> "علاقه‌مندی‌ها"
            "memories" -> "در همین روز"
            "place" -> "مکان"
            "search" -> "جست‌وجو"
            else -> "کل آرشیو"
        }

    fun asSlideshowSource(): SlideshowSource = when (kind) {
        "collection" -> SlideshowSource.collection(collectionId ?: -1L)
        "search" -> SlideshowSource.search(criteria)
        "favorites" -> SlideshowSource.favorites()
        else -> SlideshowSource.gallery()
    }

    companion object {
        fun gallery() = ClipSource("gallery")
        fun collection(id: Long) = ClipSource("collection", collectionId = id)
        fun favorites() = ClipSource("favorites")
        fun memories(year: Int) = ClipSource("memories", memoryYear = year)
        fun place(id: Long) = ClipSource("place", placeId = id)
        fun search(criteria: SearchCriteria) = ClipSource("search", criteria = criteria)
    }
}

/** نمای رنگی سینمایی کلیپ. */
enum class ClipLook(val label: String) {
    NONE("بدون تغییر"),
    ORANGE_TEAL("نارنجی-فیروزه‌ای"),
    WARM_FILM("فیلم گرم"),
    MONO("سیاه‌وسفید پرکنتراست")
}

/** گذر بین دو نما. */
enum class ClipTransition(val label: String) {
    CUT("برش ساده"),
    CROSSFADE("محو متقاطع"),
    LIGHT_WIPE("وایپ نوری"),
    LIGHT_LEAK("نشتی نور"),
    BURN("سوختن نگاتیو"),
    SLIDE("لغزش سریع"),
    ZOOM_PUNCH("ضربهٔ زوم")
}

/** حرکت آرام دوربین روی عکس. */
enum class ClipMotion(val label: String) {
    AUTO("خودکار"),
    NONE("بدون حرکت"),
    ZOOM_IN("زوم ورودی"),
    ZOOM_OUT("زوم خروجی"),
    PAN_LEFT("پن به چپ"),
    PAN_RIGHT("پن به راست")
}

/** تنظیمات عنوان و نوشتهٔ روی کلیپ. */
data class ClipCaptions(
    val openingTitle: String = "",
    val openingSubtitle: String = "",
    val endingTitle: String = "",
    val endingSubtitle: String = "",
    val perMediaLabels: Boolean = false,
    val perMediaDate: Boolean = false
) {
    fun toJson(): String = JSONObject().apply {
        put("openingTitle", openingTitle)
        put("openingSubtitle", openingSubtitle)
        put("endingTitle", endingTitle)
        put("endingSubtitle", endingSubtitle)
        put("perMediaLabels", perMediaLabels)
        put("perMediaDate", perMediaDate)
    }.toString()

    companion object {
        fun fromJson(text: String): ClipCaptions = try {
            val root = JSONObject(text)
            ClipCaptions(
                openingTitle = root.optString("openingTitle"),
                openingSubtitle = root.optString("openingSubtitle"),
                endingTitle = root.optString("endingTitle"),
                endingSubtitle = root.optString("endingSubtitle"),
                perMediaLabels = root.optBoolean("perMediaLabels", false),
                perMediaDate = root.optBoolean("perMediaDate", false)
            )
        } catch (_: Exception) {
            ClipCaptions()
        }
    }
}

/** یک رسانهٔ داخل کلیپ (عکس یا ویدیو با برش دلخواه). */
data class ClipItem(
    val mediaUri: String,
    val name: String,
    val mimeType: String,
    val dateTaken: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val labels: List<String> = emptyList()
) {
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    val shotLengthMs: Long
        get() = if (isVideo) {
            val end = if (trimEndMs > 0L) trimEndMs else durationMs
            (end - trimStartMs).coerceAtLeast(0L)
        } else 0L
}

/** تنظیمات کامل یک کلیپ. */
data class ClipConfig(
    val source: ClipSource = ClipSource.gallery(),
    val orderDate: Boolean = true,
    val includeVideos: Boolean = true,
    val useVideoAudio: Boolean = false,
    val musicUri: String = "",
    val musicName: String = "",
    val musicGain: Float = 0.8f,
    val musicFade: Boolean = true,
    val beatSync: Boolean = true,
    val beatSensitivity: Float = 0.5f,
    val transition: ClipTransition = ClipTransition.CROSSFADE,
    val transitionMs: Int = 500,
    val motion: ClipMotion = ClipMotion.AUTO,
    val look: ClipLook = ClipLook.ORANGE_TEAL,
    val lookIntensity: Float = 0.7f,
    val vignette: Boolean = true,
    val grain: Boolean = false,
    val letterbox: Boolean = true,
    val captions: ClipCaptions = ClipCaptions(),
    val destinationTreeUri: String = "",
    val destinationLabel: String = "",
    /** برش‌های دستی تدوین‌شده در خط زمان؛ اگر خالی باشد نقشهٔ برش در زمان ساخت محاسبه می‌شود. */
    val manualCuts: List<ClipCut> = emptyList()
) {
    fun toJson(): String = JSONObject().apply {
        put("sourceKind", source.kind)
        source.collectionId?.let { put("collectionId", it) }
        source.personId?.let { put("personId", it) }
        source.placeId?.let { put("placeId", it) }
        source.memoryYear?.let { put("memoryYear", it) }
        if (source.kind == "search") {
            put("criteria", JSONObject().apply {
                put("query", source.criteria.query)
                source.criteria.personId?.let { put("personId", it) }
                source.criteria.label?.let { put("label", it) }
                put("dateKey", source.criteria.dateKey)
                source.criteria.dateFrom?.let { put("dateFrom", it) }
                source.criteria.dateUntil?.let { put("dateUntil", it) }
                put("mediaType", source.criteria.mediaType)
            })
        }
        put("orderDate", orderDate)
        put("includeVideos", includeVideos)
        put("useVideoAudio", useVideoAudio)
        put("musicUri", musicUri)
        put("musicName", musicName)
        put("musicGain", musicGain.toDouble())
        put("musicFade", musicFade)
        put("beatSync", beatSync)
        put("beatSensitivity", beatSensitivity.toDouble())
        put("transition", transition.name)
        put("transitionMs", transitionMs)
        put("motion", motion.name)
        put("look", look.name)
        put("lookIntensity", lookIntensity.toDouble())
        put("vignette", vignette)
        put("grain", grain)
        put("letterbox", letterbox)
        put("captions", captions.toJson())
        put("destinationTreeUri", destinationTreeUri)
        put("destinationLabel", destinationLabel)
        if (manualCuts.isNotEmpty()) {
            put("manualCuts", JSONArray().apply {
                manualCuts.forEach { put(JSONObject(it.toJson())) }
            })
        }
    }.toString()

    companion object {
        fun fromJson(text: String): ClipConfig = try {
            val root = JSONObject(text)
            val captions = ClipCaptions.fromJson(root.optString("captions"))
            val criteriaObject = root.optJSONObject("criteria")
            val criteria = if (criteriaObject != null) SearchCriteria(
                query = criteriaObject.optString("query", ""),
                personId = if (criteriaObject.has("personId")) criteriaObject.optLong("personId") else null,
                label = criteriaObject.optString("label", "").takeIf { it.isNotBlank() },
                dateKey = criteriaObject.optString("dateKey", "all"),
                dateFrom = if (criteriaObject.has("dateFrom")) criteriaObject.optLong("dateFrom") else null,
                dateUntil = if (criteriaObject.has("dateUntil")) criteriaObject.optLong("dateUntil") else null,
                mediaType = criteriaObject.optString("mediaType", "all")
            ) else SearchCriteria()
            ClipConfig(
                source = ClipSource(
                    kind = root.optString("sourceKind", "gallery"),
                    collectionId = root.optLong("collectionId", -1L).takeIf { it >= 0 },
                    personId = root.optLong("personId", -1L).takeIf { it >= 0 },
                    placeId = root.optLong("placeId", -1L).takeIf { it >= 0 },
                    memoryYear = root.optInt("memoryYear", -1).takeIf { it >= 0 },
                    criteria = criteria
                ),
                orderDate = root.optBoolean("orderDate", true),
                includeVideos = root.optBoolean("includeVideos", true),
                useVideoAudio = root.optBoolean("useVideoAudio", false),
                musicUri = root.optString("musicUri"),
                musicName = root.optString("musicName"),
                musicGain = root.optDouble("musicGain", 0.8).toFloat().coerceIn(0f, 1f),
                musicFade = root.optBoolean("musicFade", true),
                beatSync = root.optBoolean("beatSync", true),
                beatSensitivity = root.optDouble("beatSensitivity", 0.5).toFloat().coerceIn(0f, 1f),
                transition = root.optString("transition", "CROSSFADE")
                    .let { name -> ClipTransition.entries.firstOrNull { it.name == name } ?: ClipTransition.CROSSFADE },
                transitionMs = root.optInt("transitionMs", 500).coerceIn(150, 900),
                motion = root.optString("motion", "AUTO")
                    .let { name -> ClipMotion.entries.firstOrNull { it.name == name } ?: ClipMotion.AUTO },
                look = root.optString("look", "ORANGE_TEAL")
                    .let { name -> ClipLook.entries.firstOrNull { it.name == name } ?: ClipLook.ORANGE_TEAL },
                lookIntensity = root.optDouble("lookIntensity", 0.7).toFloat().coerceIn(0f, 1f),
                vignette = root.optBoolean("vignette", true),
                grain = root.optBoolean("grain", false),
                letterbox = root.optBoolean("letterbox", true),
                captions = captions,
                destinationTreeUri = root.optString("destinationTreeUri"),
                destinationLabel = root.optString("destinationLabel"),
                manualCuts = root.optJSONArray("manualCuts")?.let { array ->
                    (0 until array.length()).mapNotNull { index ->
                        array.optJSONObject(index)?.let { item -> ClipCut.fromJson(item.toString()) }
                    }
                } ?: emptyList()
            )
        } catch (_: Exception) {
            ClipConfig()
        }
    }
}

/** نتیجهٔ تحلیل ضربان یک فایل صوتی؛ در پایگاه داده به‌ازای هر آهنگ ذخیره می‌شود. */
data class BeatAnalysis(
    val durationMs: Long,
    val bpm: Int,
    val beats: List<Long>,
    val bassHits: List<Long>,
    val energyCurve: List<Float>,
    val sensitivityUsed: Float
) {
    val beatCount: Int get() = beats.size

    fun toJson(): String = JSONObject().apply {
        put("durationMs", durationMs)
        put("bpm", bpm)
        put("sensitivityUsed", sensitivityUsed.toDouble())
        put("beats", JSONArray(beats))
        put("bassHits", JSONArray(bassHits))
        put("energy", JSONArray().apply { energyCurve.forEach { put(it.toDouble()) } })
    }.toString()

    companion object {
        fun fromJson(text: String): BeatAnalysis? = try {
            val root = JSONObject(text)
            val beats = root.optJSONArray("beats")?.let { array ->
                (0 until array.length()).map { array.optLong(it) }
            } ?: emptyList()
            val bass = root.optJSONArray("bassHits")?.let { array ->
                (0 until array.length()).map { array.optLong(it) }
            } ?: emptyList()
            val energy = root.optJSONArray("energy")?.let { array ->
                (0 until array.length()).map { array.optDouble(it).toFloat() }
            } ?: emptyList()
            if (beats.isEmpty()) null else BeatAnalysis(
                durationMs = root.optLong("durationMs"),
                bpm = root.optInt("bpm"),
                beats = beats,
                bassHits = bass,
                energyCurve = energy,
                sensitivityUsed = root.optDouble("sensitivityUsed", 0.5).toFloat()
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** یک نمای (شات) در نقشهٔ برش کلیپ. */
data class ClipCut(
    val itemIndex: Int,
    val mediaUri: String,
    val name: String,
    val isVideo: Boolean,
    val startMs: Long,
    val durationMs: Long,
    val transitionIn: ClipTransition,
    val motion: ClipMotion,
    val snappedToBeat: Boolean,
    val sourceStartMs: Long
) {
    fun toJson(): String = JSONObject().apply {
        put("itemIndex", itemIndex)
        put("mediaUri", mediaUri)
        put("name", name)
        put("isVideo", isVideo)
        put("startMs", startMs)
        put("durationMs", durationMs)
        put("transitionIn", transitionIn.name)
        put("motion", motion.name)
        put("snappedToBeat", snappedToBeat)
        put("sourceStartMs", sourceStartMs)
    }.toString()

    companion object {
        fun fromJson(text: String): ClipCut? = try {
            val root = JSONObject(text)
            ClipCut(
                itemIndex = root.optInt("itemIndex"),
                mediaUri = root.optString("mediaUri"),
                name = root.optString("name"),
                isVideo = root.optBoolean("isVideo"),
                startMs = root.optLong("startMs"),
                durationMs = root.optLong("durationMs"),
                transitionIn = root.optString("transitionIn", "CROSSFADE")
                    .let { name -> ClipTransition.entries.firstOrNull { it.name == name } ?: ClipTransition.CROSSFADE },
                motion = root.optString("motion", "AUTO")
                    .let { name -> ClipMotion.entries.firstOrNull { it.name == name } ?: ClipMotion.AUTO },
                snappedToBeat = root.optBoolean("snappedToBeat"),
                sourceStartMs = root.optLong("sourceStartMs")
            )
        } catch (_: Exception) {
            null
        }
    }
}

/** یک کار ساخت کلیپ (صف/در حال اجرا/تمام‌شده). */
data class ClipJobRow(
    val id: Long,
    val createdMs: Long,
    val status: String,
    val progress: Int,
    val phase: String,
    val outputName: String,
    val outputSizeBytes: Long,
    val durationMs: Long,
    val error: String,
    val itemCount: Int
) {
    val isActive: Boolean
        get() = status == "queued" || status == "running" || status == "cancel_requested"
}

data class SavedSearch(
    val id: Long,
    val name: String,
    val criteria: SearchCriteria,
    val createdMs: Long
)
