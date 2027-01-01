package com.smartarchive.tv.ui

import android.app.Application
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartarchive.tv.clip.AudioAnalysis
import com.smartarchive.tv.clip.BeatAnalyzer
import com.smartarchive.tv.clip.ClipRenderScheduler
import com.smartarchive.tv.clip.ClipRenderWorker
import com.smartarchive.tv.clip.CutPlanner
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.ClipConfig
import com.smartarchive.tv.data.ClipCut
import com.smartarchive.tv.data.ClipItem
import com.smartarchive.tv.data.ClipJobRow
import com.smartarchive.tv.data.ClipSource
import com.smartarchive.tv.data.ClipTransition
import com.smartarchive.tv.data.MediaPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ClipUiState(
    val draft: ClipConfig = ClipConfig(),
    val items: List<ClipItem> = emptyList(),
    val candidateCount: Int = 0,
    val loadingItems: Boolean = false,
    val beat: AudioAnalysis? = null,
    val beatLoading: Boolean = false,
    val beatMessage: String = "",
    val cuts: List<ClipCut> = emptyList(),
    val jobs: List<ClipJobRow> = emptyList(),
    val message: String = ""
)

/** مغز بخش کلیپ: منبع، ترتیب، ریتم، ظاهر، عنوان، مقصد و ساخت در پس‌زمینه. */
class ClipViewModel(application: Application) : AndroidViewModel(application) {
    private val database = ArchiveDatabase(application)
    private val _state = MutableStateFlow(ClipUiState())
    val state: StateFlow<ClipUiState> = _state
    private var beatJob: Job? = null
    private var jobsPollJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val draft = database.clipDraft()?.let { (configJson, itemsJson) ->
                val config = ClipConfig.fromJson(configJson)
                val items = ClipRenderWorker.itemsFromJson(itemsJson)
                config to items
            }
            draft?.let { (config, items) ->
                _state.update { it.copy(draft = config, items = items) }
            }
            runCatching {
                database.clipJobs().filter { it.status == "cancel_requested" }.forEach { job ->
                    database.finishClipJob(job.id, "canceled", "", "", 0L, 0L, "ساخت کلیپ لغو شد")
                }
            }
            refreshJobs()
            if (draft != null) {
                if (draft.first.musicUri.isNotBlank() && draft.first.beatSync) {
                    analyzeMusicInternal(draft.first, fromCacheOnly = true)
                }
                rebuildPlan(resetManualCuts = false)
            }
        }
    }

    private fun saveDraft() {
        val current = _state.value
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                database.saveClipDraft(current.draft.toJson(), ClipRenderWorker.itemsToJson(current.items))
            }
        }
    }

    fun setMessage(message: String) {
        _state.update { it.copy(message = message) }
    }

    // ---------- منبع و ترتیب ----------

    fun setSource(source: ClipSource) {
        updateDraft { it.copy(source = source) }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loadingItems = true) }
            try {
                val items = loadItemsFromSource(source)
                _state.update { state ->
                    state.copy(
                        items = items,
                        candidateCount = items.size,
                        loadingItems = false,
                        message = if (items.isEmpty()) "در این منبع رسانه‌ای یافت نشد" else ""
                    )
                }
                rebuildPlan()
                saveDraft()
            } catch (error: Exception) {
                _state.update {
                    it.copy(loadingItems = false, message = error.message ?: "خواندن منبع انجام نشد")
                }
            }
        }
    }

    /** استفاده از منبع بدون انتخاب خودکار (مثلاً از نتیجهٔ جست‌وجو). */
    fun useSource(source: ClipSource) = setSource(source)

    /** کلیپ خودکار: انتخاب منبع و بلافاصله انتخاب بهترین رسانه‌ها. */
    fun autoClipFromSource(source: ClipSource, count: Int = 70) {
        updateDraft { it.copy(source = source) }
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(loadingItems = true) }
            try {
                val items = loadItemsFromSource(source)
                _state.update { it.copy(items = items, candidateCount = items.size, loadingItems = false) }
                autoPickInternal(count)
            } catch (error: Exception) {
                _state.update {
                    it.copy(loadingItems = false, message = error.message ?: "خواندن منبع انجام نشد")
                }
            }
        }
    }

    private suspend fun loadItemsFromSource(source: ClipSource): List<ClipItem> {
        val sensitive = runCatching { database.sensitiveUris().toSet() }.getOrDefault(emptySet())
        val collected = ArrayList<com.smartarchive.tv.data.MediaEntry>()
        var offset = 0
        var guard = 0
        while (guard < 12 && collected.size < 500) {
            guard++
            val page: MediaPage = when (source.kind) {
                "memories" -> database.memoryMediaPage(source.memoryYear ?: 0, offset)
                "place" -> database.placeMediaPage(source.placeId ?: 0, offset)
                else -> database.slideshowPage(
                    source.asSlideshowSource(),
                    offset = offset,
                    limit = 200,
                    randomOrder = false
                ).let { MediaPage(it.entries, offset + it.entries.size < it.totalCount) }
            }
            collected.addAll(page.entries)
            if (!page.hasMore) break
            offset += page.entries.size
        }
        val filtered = collected.filter { it.uri !in sensitive }
        val labels = runCatching { database.labelsFor(filtered.map { it.uri }) }.getOrDefault(emptyMap())
        return filtered.map { entry ->
            val durationMs = if (entry.isVideo && entry.durationMs <= 0L) {
                videoDurationMs(entry.uri)
            } else {
                entry.durationMs
            }
            ClipItem(
                mediaUri = entry.uri,
                name = entry.name,
                mimeType = entry.mimeType,
                dateTaken = entry.dateTaken,
                durationMs = durationMs,
                width = entry.width,
                height = entry.height,
                labels = labels[entry.uri] ?: emptyList()
            )
        }
    }

    /** مدت ویدیو را برای فایل‌های فهرست‌شده از پوشه (که MediaStore مدت را نمی‌دهد) می‌خواند. */
    private fun videoDurationMs(uriString: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(getApplication(), Uri.parse(uriString))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun setOrderDate(orderDate: Boolean) {
        updateDraft { it.copy(orderDate = orderDate) }
        viewModelScope.launch(Dispatchers.IO) {
            val current = _state.value
            val sorted = if (orderDate) {
                current.items.sortedByDescending { it.dateTaken }
            } else {
                current.items.shuffled()
            }
            _state.update { it.copy(items = sorted) }
            rebuildPlan()
            saveDraft()
        }
    }

    fun removeItem(mediaUri: String) {
        _state.update { state -> state.copy(items = state.items.filterNot { it.mediaUri == mediaUri }) }
        viewModelScope.launch(Dispatchers.IO) {
            rebuildPlan()
            saveDraft()
        }
    }

    /** تنظیم بازهٔ برش یک ویدیو با کنترل تلویزیون (ثانیه به ثانیه). */
    fun trimItem(mediaUri: String, deltaStartMs: Long, deltaEndMs: Long) {
        _state.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.mediaUri != mediaUri || !item.isVideo || item.durationMs <= 0L) {
                        item
                    } else {
                        val duration = item.durationMs
                        val currentStart = item.trimStartMs.coerceIn(0L, (duration - 1000L).coerceAtLeast(0L))
                        val requestedEnd = if (item.trimEndMs > 0L) item.trimEndMs else duration
                        val currentEnd = requestedEnd.coerceIn(
                            (currentStart + 1000L).coerceAtMost(duration),
                            duration
                        )
                        var start = currentStart
                        var end = currentEnd
                        if (deltaStartMs != 0L) {
                            start = (start + deltaStartMs).coerceIn(0L, (end - 1000L).coerceAtLeast(0L))
                        }
                        if (deltaEndMs != 0L) {
                            end = (end + deltaEndMs).coerceIn(
                                (start + 1000L).coerceAtMost(duration),
                                duration
                            )
                        }
                        item.copy(trimStartMs = start, trimEndMs = end)
                    }
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            rebuildPlan()
            saveDraft()
        }
    }

    fun moveItem(mediaUri: String, delta: Int) {
        _state.update { state ->
            val index = state.items.indexOfFirst { it.mediaUri == mediaUri }
            if (index < 0) return@update state
            val target = (index + delta).coerceIn(0, state.items.size - 1)
            val mutable = state.items.toMutableList()
            val item = mutable.removeAt(index)
            mutable.add(target, item)
            state.copy(items = mutable)
        }
        viewModelScope.launch(Dispatchers.IO) {
            rebuildPlan()
            saveDraft()
        }
    }

    /**
     * ساخت خودکار کلیپ: از میان رسانه‌های منبع، بدون تکراری‌های مشابه و با ترتیب
     * زمانی، تعدادی عکس/ویدیوی منتخب با کیفیت بهتر انتخاب می‌شود.
     */
    fun autoPick(count: Int = 70) {
        viewModelScope.launch(Dispatchers.IO) {
            autoPickInternal(count)
        }
    }

    private fun autoPickInternal(count: Int) {
        val current = _state.value
        val duplicates = runCatching { database.similarDuplicateUris() }.getOrDefault(emptySet())
        val filtered = current.items.filter { it.uriKey() !in duplicates }
        val clean = if (filtered.isEmpty()) current.items else filtered
        val ranked = clean.sortedWith(
            compareByDescending<ClipItem> { it.width.toLong() * it.height }
                .thenByDescending { it.dateTaken }
        )
        val picked = if (ranked.size <= count) {
            ranked.sortedByDescending { it.dateTaken }
        } else {
            // پراکندگی یکنواخت روی خط زمانی تا کلیپ همهٔ دوره‌ها را بپوشاند
            val step = ranked.size.toDouble() / count
            (0 until count).mapNotNull { index ->
                ranked.getOrNull((index * step).toInt())
            }.sortedByDescending { it.dateTaken }
        }
        _state.update { it.copy(items = picked, message = "کلیپ خودکار از ${picked.size} رسانهٔ منتخب آماده شد") }
        rebuildPlan()
        saveDraft()
    }

    // ---------- موسیقی و ضربان ----------

    fun setMusic(uri: Uri?, name: String) {
        updateDraft { it.copy(musicUri = uri?.toString() ?: "", musicName = name) }
        if (uri == null) {
            _state.update { it.copy(beat = null, beatMessage = "") }
            rebuildPlan()
            saveDraft()
            return
        }
        analyzeMusicInternal(_state.value.draft, fromCacheOnly = false)
    }

    fun setBeatSensitivity(value: Float) {
        updateDraft { it.copy(beatSensitivity = value) }
        beatJob?.cancel()
        beatJob = viewModelScope.launch(Dispatchers.IO) {
            delay(450)
            analyzeMusicInternal(_state.value.draft, fromCacheOnly = false)
        }
    }

    fun setBeatSync(enabled: Boolean) {
        updateDraft { it.copy(beatSync = enabled) }
        rebuildPlan()
        saveDraft()
    }

    private fun analyzeMusicInternal(config: ClipConfig, fromCacheOnly: Boolean) {
        beatJob?.cancel()
        if (config.musicUri.isBlank()) return
        beatJob = viewModelScope.launch(Dispatchers.IO) {
            _state.update { it.copy(beatLoading = true, beatMessage = "در حال تحلیل ریتم آهنگ…") }
            try {
                val uri = Uri.parse(config.musicUri)
                val key = musicKey(uri)
                if (fromCacheOnly) {
                    val cached = runCatching { database.beatAnalysis(key) }.getOrNull()
                    if (cached == null) {
                        _state.update { it.copy(beatLoading = false, beatMessage = "") }
                        return@launch
                    }
                    _state.update {
                        it.copy(
                            beat = toAnalysis(cached),
                            beatLoading = false,
                            beatMessage = if (cached.bpm > 0) "${cached.bpm} ضرب در دقیقه · ${cached.beatCount} ضربان" else ""
                        )
                    }
                } else {
                    val analysis = BeatAnalyzer.analyze(getApplication(), uri, config.beatSensitivity)
                    if (analysis.bpm > 0) {
                        runCatching {
                            database.saveBeatAnalysis(
                                key,
                                com.smartarchive.tv.data.BeatAnalysis(
                                    durationMs = analysis.durationMs,
                                    bpm = analysis.bpm,
                                    beats = analysis.beats,
                                    bassHits = analysis.bassHits,
                                    energyCurve = analysis.energyCurve,
                                    sensitivityUsed = config.beatSensitivity
                                ).toJson()
                            )
                        }
                    }
                    _state.update {
                        it.copy(
                            beat = analysis.takeIf { a -> a.bpm > 0 },
                            beatLoading = false,
                            beatMessage = if (analysis.bpm > 0) {
                                "${analysis.bpm} ضرب در دقیقه · ${analysis.beats.size} ضربان · ${analysis.bassHits.size} ضربهٔ بیس"
                            } else {
                                "ضربان قابل تشخیصی در این آهنگ پیدا نشد؛ برش با ریتم ثابت انجام می‌شود"
                            }
                        )
                    }
                }
                rebuildPlan(resetManualCuts = !fromCacheOnly)
            } catch (error: Exception) {
                _state.update {
                    it.copy(beatLoading = false, beatMessage = error.message ?: "تحلیل آهنگ انجام نشد")
                }
            }
        }
    }

    private fun musicKey(uri: Uri): String {
        val size = runCatching {
            getApplication<Application>().contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
        }.getOrDefault(0L)
        return "$uri|$size"
    }

    // ---------- نقشهٔ برش ----------

    fun rebuildPlan(resetManualCuts: Boolean = true) {
        _state.update { state ->
            val manual = if (!resetManualCuts) state.draft.manualCuts else emptyList()
            val cuts = if (manual.isNotEmpty()) {
                manual
            } else {
                CutPlanner.plan(state.draft, state.items, state.beat)
            }
            val draft = if (resetManualCuts) state.draft.copy(manualCuts = emptyList()) else state.draft
            state.copy(cuts = cuts, draft = draft)
        }
    }

    /** جابه‌جایی مرز یک نمای عکس چند ضربان عقب/جلو با چفت‌شدن به ضربان. */
    fun moveCutBoundary(cutIndex: Int, deltaBeats: Int) {
        _state.update { state ->
            val cuts = state.cuts.toMutableList()
            if (cutIndex !in cuts.indices || cutIndex == 0) return@update state
            val beatGap = state.beat?.let { if (it.bpm > 0) 60_000f / it.bpm else 500f } ?: 500f
            val shift = (deltaBeats * beatGap).toLong()
            val previous = cuts[cutIndex - 1]
            val current = cuts[cutIndex]
            val newPreviousDuration = (previous.durationMs + shift).coerceIn(280L, 6000L)
            val actualShift = newPreviousDuration - previous.durationMs
            val newCurrentDuration = (current.durationMs - actualShift).coerceAtLeast(300L)
            cuts[cutIndex - 1] = previous.copy(durationMs = newPreviousDuration, snappedToBeat = false)
            cuts[cutIndex] = current.copy(
                startMs = previous.startMs + newPreviousDuration,
                durationMs = newCurrentDuration,
                snappedToBeat = false
            )
            // مرزهای بعدی زمان شروع تازه می‌گیرند
            var time = cuts[cutIndex].startMs + cuts[cutIndex].durationMs
            for (i in cutIndex + 1 until cuts.size) {
                cuts[i] = cuts[i].copy(startMs = time)
                time += cuts[i].durationMs
            }
            state.copy(cuts = cuts, draft = state.draft.copy(manualCuts = cuts.toList()))
        }
        saveDraft()
    }

    fun setCutTransition(cutIndex: Int, transition: ClipTransition) {
        _state.update { state ->
            val cuts = state.cuts.toMutableList()
            if (cutIndex in cuts.indices) {
                cuts[cutIndex] = cuts[cutIndex].copy(transitionIn = transition)
            }
            state.copy(cuts = cuts, draft = state.draft.copy(manualCuts = cuts.toList()))
        }
        saveDraft()
    }

    // ---------- تنظیمات ظاهر و مقصد ----------

    fun updateDraft(update: (ClipConfig) -> ClipConfig) {
        _state.update { it.copy(draft = update(it.draft)) }
        saveDraft()
    }

    fun setTransition(transition: ClipTransition) = updateDraft { it.copy(transition = transition) }
    fun setTransitionMs(value: Int) = updateDraft { it.copy(transitionMs = value.coerceIn(150, 900)) }
    fun setLook(look: com.smartarchive.tv.data.ClipLook) = updateDraft { it.copy(look = look) }
    fun setLookIntensity(value: Float) = updateDraft { it.copy(lookIntensity = value.coerceIn(0f, 1f)) }
    fun setMotion(motion: com.smartarchive.tv.data.ClipMotion) = updateDraft { it.copy(motion = motion) }
    fun setVignette(enabled: Boolean) = updateDraft { it.copy(vignette = enabled) }
    fun setGrain(enabled: Boolean) = updateDraft { it.copy(grain = enabled) }
    fun setLetterbox(enabled: Boolean) = updateDraft { it.copy(letterbox = enabled) }
    fun setIncludeVideos(enabled: Boolean) {
        updateDraft { it.copy(includeVideos = enabled) }
        rebuildPlan()
    }
    fun setUseVideoAudio(enabled: Boolean) = updateDraft { it.copy(useVideoAudio = enabled) }
    fun setMusicGain(value: Float) = updateDraft { it.copy(musicGain = value.coerceIn(0f, 1f)) }
    fun setMusicFade(enabled: Boolean) = updateDraft { it.copy(musicFade = enabled) }
    fun setCaptions(captions: com.smartarchive.tv.data.ClipCaptions) = updateDraft { it.copy(captions = captions) }
    fun setDestination(treeUri: Uri?) = updateDraft {
        val label = treeUri?.let { uri ->
            runCatching {
                android.provider.DocumentsContract.getTreeDocumentId(uri).substringAfterLast(':')
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: "پوشهٔ انتخاب‌شده"
        } ?: ""
        it.copy(
            destinationTreeUri = treeUri?.toString() ?: "",
            destinationLabel = label
        )
    }

    // ---------- ساخت و کارها ----------

    fun startRender() {
        val current = _state.value
        if (current.items.isEmpty()) {
            _state.update { it.copy(message = "اول منبع و رسانه‌های کلیپ را انتخاب کن") }
            return
        }
        val effectiveItems = if (current.draft.includeVideos) current.items else current.items.filterNot { it.isVideo }
        if (effectiveItems.isEmpty()) {
            _state.update { it.copy(message = "با کنار گذاشتن ویدیوها، رسانه‌ای برای ساخت کلیپ نمی‌ماند") }
            return
        }
        if (current.jobs.any { it.isActive }) {
            _state.update { it.copy(message = "یک کلیپ در حال ساخت است؛ ابتدا آن را لغو کن یا صبر کن تمام شود") }
            return
        }
        if (!current.draft.includeVideos && current.items.any { it.isVideo }) {
            _state.update { it.copy(message = "ویدیوها از این کلیپ کنار گذاشته می‌شوند") }
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val jobId = database.createClipJob(
                    current.draft.toJson(),
                    ClipRenderWorker.itemsToJson(effectiveItems),
                    effectiveItems.size
                )
                if (jobId > 0) {
                    ClipRenderScheduler.enqueue(getApplication(), jobId)
                    _state.update { it.copy(message = "ساخت کلیپ در صف پس‌زمینه قرار گرفت") }
                    refreshJobs()
                    startJobsPolling()
                } else {
                    _state.update { it.copy(message = "ثبت کار ساخت انجام نشد") }
                }
            } catch (error: Exception) {
                _state.update { it.copy(message = error.message ?: "شروع ساخت انجام نشد") }
            }
        }
    }

    fun cancelRender(jobId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.requestClipJobCancel(jobId)
            ClipRenderScheduler.cancel(getApplication())
            refreshJobs()
            // اگر کارگر پیش از شروع لغو شده باشد، وضعیت را نهایی کن.
            delay(2_500)
            val status = runCatching { database.clipJob(jobId)?.third }.getOrNull()
            if (status == "cancel_requested") {
                database.finishClipJob(jobId, "canceled", "", "", 0L, 0L, "ساخت کلیپ لغو شد")
                refreshJobs()
            }
        }
    }

    fun deleteJob(jobId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.deleteClipJob(jobId)
            refreshJobs()
        }
    }

    fun refreshJobs() {
        viewModelScope.launch(Dispatchers.IO) {
            val jobs = runCatching { database.clipJobs() }.getOrDefault(emptyList())
            _state.update { it.copy(jobs = jobs) }
        }
    }

    private fun startJobsPolling() {
        if (jobsPollJob != null) return
        jobsPollJob = viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                delay(3000)
                val jobs = runCatching { database.clipJobs() }.getOrDefault(emptyList())
                _state.update { it.copy(jobs = jobs) }
                if (jobs.none { it.isActive }) break
            }
        }
    }

    private fun ClipItem.uriKey(): String = mediaUri

    private fun toAnalysis(cached: com.smartarchive.tv.data.BeatAnalysis): AudioAnalysis = AudioAnalysis(
        durationMs = cached.durationMs,
        bpm = cached.bpm,
        beats = cached.beats,
        bassHits = cached.bassHits,
        energyCurve = cached.energyCurve,
        frameCount = 0
    )

    companion object {
        fun Factory(application: Application) = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                ClipViewModel(application) as T
        }
    }
}
