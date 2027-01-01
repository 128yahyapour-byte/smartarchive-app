package com.smartarchive.tv.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartarchive.tv.data.ArchiveCollection
import com.smartarchive.tv.data.ArchiveCounts
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.ArrangeFolder
import com.smartarchive.tv.data.ArrangeMoveErrorsPage
import com.smartarchive.tv.data.ArrangePreviewPage
import com.smartarchive.tv.data.ArrangeRules
import com.smartarchive.tv.data.ArrangeUiState
import com.smartarchive.tv.data.BackupSelectionPage
import com.smartarchive.tv.data.BackupState
import com.smartarchive.tv.data.CleanupFileStatusPage
import com.smartarchive.tv.data.CleanupRunsPage
import com.smartarchive.tv.data.CleanupTotals
import com.smartarchive.tv.data.CameraGroup
import com.smartarchive.tv.data.DriveSpaceRow
import com.smartarchive.tv.data.BackupVerificationProgress
import com.smartarchive.tv.data.DuplicateCleanupEligibility
import com.smartarchive.tv.data.DuplicateCleanupState
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaLocation
import com.smartarchive.tv.data.MediaPage
import com.smartarchive.tv.data.MediaTimelineBuilder
import com.smartarchive.tv.data.MediaTimelineItem
import com.smartarchive.tv.data.MemoryYear
import com.smartarchive.tv.data.PersonCluster
import com.smartarchive.tv.data.PersonFacesPage
import com.smartarchive.tv.data.PlaceProgress
import com.smartarchive.tv.data.PlaceSuggestionsPage
import com.smartarchive.tv.data.PlacesPage
import com.smartarchive.tv.data.RestoreItem
import com.smartarchive.tv.data.RestoreManifest
import com.smartarchive.tv.data.RestoreProgress
import com.smartarchive.tv.data.RestoreSessionSummary
import com.smartarchive.tv.data.SearchCriteria
import com.smartarchive.tv.data.SearchMediaResult
import com.smartarchive.tv.data.SearchOptions
import com.smartarchive.tv.data.SimilarMediaGroupsPage
import com.smartarchive.tv.data.SimilarGroupKey
import com.smartarchive.tv.data.SimilarityProgress
import com.smartarchive.tv.data.SourceProgressRow
import com.smartarchive.tv.data.SavedSearch
import com.smartarchive.tv.data.SlideshowPage
import com.smartarchive.tv.data.SlideshowSource
import com.smartarchive.tv.data.SlideshowState
import com.smartarchive.tv.data.VideoScenePage
import com.smartarchive.tv.data.VideoSceneProgress
import com.smartarchive.tv.data.VideoSceneVideosPage
import com.smartarchive.tv.processing.ArchiveScheduler
import com.smartarchive.tv.processing.AppUpdater
import com.smartarchive.tv.processing.ArrangePlanner
import com.smartarchive.tv.processing.ArrangeScheduler
import com.smartarchive.tv.processing.AutoBackupScheduler
import com.smartarchive.tv.processing.BackupRestore
import com.smartarchive.tv.processing.BackupScheduler
import com.smartarchive.tv.processing.CameraScheduler
import com.smartarchive.tv.processing.DeviceBooster
import com.smartarchive.tv.processing.ProcessingKeeperService
import com.smartarchive.tv.processing.DriveHealth
import com.smartarchive.tv.processing.MemoriesScheduler
import com.smartarchive.tv.processing.DuplicateCleanup
import com.smartarchive.tv.processing.LocationResolver
import com.smartarchive.tv.processing.PlacesScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.CancellationException

data class ArchiveUiState(
    val isInitialLoading: Boolean = true,
    val loadError: String = "",
    val heavyProcessingEnabled: Boolean = true,
    val media: List<MediaEntry> = emptyList(),
    val mediaTimeline: List<MediaTimelineItem> = emptyList(),
    val mediaHasMore: Boolean = false,
    val collections: List<ArchiveCollection> = emptyList(),
    val people: List<PersonCluster> = emptyList(),
    val peopleHasMore: Boolean = false,
    val peopleRevision: Int = 0,
    val searchOptions: SearchOptions = SearchOptions(),
    val searchCriteria: SearchCriteria = SearchCriteria(),
    val searchResults: List<SearchMediaResult> = emptyList(),
    val searchHasMore: Boolean = false,
    val searchLoading: Boolean = false,
    val videoSceneProgress: VideoSceneProgress = VideoSceneProgress(),
    val similarityProgress: SimilarityProgress = SimilarityProgress(),
    val backup: BackupState = BackupState(),
    val restoreManifest: RestoreManifest? = null,
    val restoreSessions: List<RestoreSessionSummary>? = null,
    val restoreProgress: RestoreProgress? = null,
    val restoreMessage: String = "",
    val backupVerification: BackupVerificationProgress? = null,
    val placeProgress: PlaceProgress = PlaceProgress(),
    val screensaverEnabled: Boolean = false,
    val screensaverCollectionId: Long? = null,
    val autoBackupEnabled: Boolean = false,
    val autoBackupIntervalDays: Int = 7,
    val memoriesPending: Int = 0,
    val camerasPending: Int = 0,
    val updatePhase: String = "idle",
    val updateProgress: Int = 0,
    val updateVersionName: String = "",
    val updateMessage: String = "",
    val updateReadyFile: String = "",
    val sensitiveUris: Set<String> = emptySet(),
    val favoriteUris: Set<String> = emptySet(),
    val duplicateCleanup: DuplicateCleanupState = DuplicateCleanupState(),
    val duplicateEligibilityRevision: Int = 0,
    val treeSources: List<Pair<String, String>> = emptyList(),
    val sourceProgress: List<SourceProgressRow> = emptyList(),
    val scanningSourceLabel: String = "",
    val dashboardDrives: List<DriveSpaceRow> = emptyList(),
    val lastBackupAt: Long = 0,
    val lastVerifyAt: Long = 0,
    val cleanupTotals: CleanupTotals? = null,
    val counts: ArchiveCounts = ArchiveCounts(0, 0, 0),
    val savedSearches: List<SavedSearch> = emptyList(),
    val message: String = ""
)

class ArchiveViewModel(application: Application) : AndroidViewModel(application) {
    private val database = ArchiveDatabase(application)
    private var searchJob: Job? = null
    private val _state = MutableStateFlow(ArchiveUiState())
    val state: StateFlow<ArchiveUiState> = _state
    private val refreshMutex = Mutex()
    private val mediaMutex = Mutex()
    private val peopleMutex = Mutex()
    private val searchMoreMutex = Mutex()
    private val searchOptionsMutex = Mutex()
    private val mediaTimelineBuilder = MediaTimelineBuilder()
    @Volatile private var searchOptionsDirty = true
    @Volatile private var searchOptionsLoadedAt = 0L
    @Volatile private var peopleLoadedAt = 0L

    fun refresh(resetMedia: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            refreshMutex.withLock { refreshInternal(resetMedia = resetMedia) }
        }
    }

    fun refreshPeriodic() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!refreshMutex.tryLock()) return@launch
            try {
                refreshInternal(resetMedia = false)
            } finally {
                refreshMutex.unlock()
            }
        }
    }

    private suspend fun refreshInternal(resetMedia: Boolean) {
        // Phase 1: only the queries needed to paint the gallery and header.
        val firstPage: MediaPage
        val collections: List<ArchiveCollection>
        val counts: ArchiveCounts
        val sensitiveUris: Set<String>
        val favoriteUris: Set<String>
        val screensaverEnabled: Boolean
        val screensaverCollectionId: Long?
        val autoBackupEnabled: Boolean
        val autoBackupIntervalDays: Int
        val treeSources: List<Pair<String, String>>
        val backup: BackupState
        val savedSearches: List<SavedSearch>
        val heavyProcessingEnabled: Boolean
        try {
            firstPage = database.mediaPage(limit = MEDIA_PAGE_SIZE)
            collections = database.collections()
            counts = database.counts()
            sensitiveUris = database.sensitiveUris().toSet()
            favoriteUris = database.favoriteUris().toSet()
            screensaverEnabled = database.screensaverEnabled()
            screensaverCollectionId = database.screensaverCollectionId()
            autoBackupEnabled = database.autoBackupEnabled()
            autoBackupIntervalDays = database.autoBackupIntervalDays()
            treeSources = database.folderSources()
            backup = database.backupState()
            savedSearches = database.savedSearches()
            heavyProcessingEnabled = database.heavyProcessingEnabled()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            _state.update {
                it.copy(
                    isInitialLoading = false,
                    loadError = error.message ?: "بارگذاری آرشیو انجام نشد"
                )
            }
            return
        }

        mediaMutex.withLock {
            val latest = _state.value
            val replaceMedia = resetMedia || latest.media.isEmpty()
            val mergedMedia = if (replaceMedia) {
                firstPage.entries
            } else {
                mergeFirstPage(latest.media, firstPage.entries)
            }
            val timeline = if (mergedMedia === latest.media) {
                latest.mediaTimeline
            } else {
                mediaTimelineBuilder.reset()
                mediaTimelineBuilder.appendAll(mergedMedia)
                mediaTimelineBuilder.snapshot()
            }
            val mediaHasMore = when {
                replaceMedia -> firstPage.hasMore
                mergedMedia !== latest.media && firstPage.entries.size >= MEDIA_PAGE_SIZE -> true
                else -> latest.mediaHasMore
            }
            _state.update { state ->
                state.copy(
                    isInitialLoading = false,
                    loadError = "",
                    media = mergedMedia,
                    mediaTimeline = timeline,
                    mediaHasMore = mediaHasMore,
                    collections = collections,
                    counts = counts,
                    sensitiveUris = sensitiveUris,
                    favoriteUris = favoriteUris,
                    screensaverEnabled = screensaverEnabled,
                    screensaverCollectionId = screensaverCollectionId,
                    autoBackupEnabled = autoBackupEnabled,
                    autoBackupIntervalDays = autoBackupIntervalDays,
                    treeSources = treeSources,
                    backup = backup,
                    savedSearches = savedSearches,
                    heavyProcessingEnabled = heavyProcessingEnabled
                )
            }
        }

        // Phase 2: slower progress/status queries; the gallery is already on screen.
        try {
            val videoSceneProgress = database.videoSceneProgress()
            val similarityProgress = database.similarityProgress()
            val placeProgress = database.placeProgress()
            val memoriesPending = database.memoriesPendingCount()
            val camerasPending = database.camerasPendingCount()
            val sourceProgress = database.sourceProgress().map { row ->
                row.copy(label = sourceLabelOf(row.sourceUri, treeSources))
            }
            val backupDestination = database.backupDestination()
            val dashboardDrives = buildList {
                treeSources.forEach { (uri, label) ->
                    add(DriveSpaceRow(label, uri, DriveHealth.freeBytesOf(getApplication(), uri)))
                }
                backupDestination.takeIf { it.isNotBlank() }?.let { destination ->
                    if (none { it.sourceUri == destination }) {
                        add(
                            DriveSpaceRow(
                                "مقصد پشتیبان",
                                destination,
                                DriveHealth.freeBytesOf(getApplication(), destination)
                            )
                        )
                    }
                }
            }
            val scanningSourceLabel = when {
                !heavyProcessingEnabled -> ""
                counts.pendingScan <= 0 -> ""
                else -> {
                    val scanningUri = database.nextUnscannedSource()
                    if (scanningUri != null) sourceLabelOf(scanningUri, treeSources) else "حافظهٔ دستگاه"
                }
            }
            val lastBackupAt = database.lastBackupFinishedMs()
            val lastVerifyAt = database.lastVerifyAtMs()
            val cleanupTotals = database.cleanupTotals()
            _state.update { state ->
                state.copy(
                    videoSceneProgress = videoSceneProgress,
                    similarityProgress = similarityProgress,
                    placeProgress = placeProgress,
                    memoriesPending = memoriesPending,
                    camerasPending = camerasPending,
                    sourceProgress = sourceProgress,
                    scanningSourceLabel = scanningSourceLabel,
                    dashboardDrives = dashboardDrives,
                    lastBackupAt = lastBackupAt,
                    lastVerifyAt = lastVerifyAt,
                    cleanupTotals = cleanupTotals
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // The gallery and header are already usable; background status will retry later.
        }
    }

    /** Keeps already-loaded pages while refreshing the head of the timeline. */
    private fun mergeFirstPage(current: List<MediaEntry>, firstPage: List<MediaEntry>): List<MediaEntry> {
        if (firstPage.isEmpty()) return current
        if (firstPage.size <= current.size) {
            var samePrefix = true
            for (index in firstPage.indices) {
                if (current[index] != firstPage[index]) {
                    samePrefix = false
                    break
                }
            }
            if (samePrefix) return current
        }
        val firstUris = HashSet<String>(firstPage.size * 2)
        firstPage.forEach { firstUris.add(it.uri) }
        val merged = ArrayList<MediaEntry>(firstPage.size + current.size)
        merged.addAll(firstPage)
        for (entry in current) {
            if (entry.uri !in firstUris) merged.add(entry)
        }
        return merged
    }

    fun refreshSearchOptions(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (!searchOptionsMutex.tryLock()) return@launch
            try {
                val now = System.currentTimeMillis()
                if (!force && !searchOptionsDirty && now - searchOptionsLoadedAt < 30_000L) return@launch
                val options = database.searchOptions()
                searchOptionsLoadedAt = System.currentTimeMillis()
                searchOptionsDirty = false
                _state.update { it.copy(searchOptions = options) }
            } finally {
                searchOptionsMutex.unlock()
            }
        }
    }

    fun openPeople() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!peopleMutex.tryLock()) return@launch
            try {
                val now = System.currentTimeMillis()
                if (now - peopleLoadedAt < 5_000L && _state.value.people.isNotEmpty()) return@launch
                val page = database.peoplePage(limit = PEOPLE_PAGE_SIZE)
                peopleLoadedAt = now
                _state.update { state ->
                    state.copy(people = page.people, peopleHasMore = page.hasMore)
                }
            } finally {
                peopleMutex.unlock()
            }
        }
    }

    suspend fun loadMoreMedia() = withContext(Dispatchers.IO) {
        if (!mediaMutex.tryLock()) return@withContext
        try {
            val current = _state.value
            if (!current.mediaHasMore) return@withContext
            val last = current.media.lastOrNull()
            val page = if (last == null) {
                database.mediaPage(limit = MEDIA_PAGE_SIZE)
            } else {
                database.mediaPageAfter(last.dateTaken, last.uri, limit = MEDIA_PAGE_SIZE)
            }
            if (page.entries.isEmpty()) {
                _state.update { it.copy(mediaHasMore = false) }
                return@withContext
            }
            mediaTimelineBuilder.appendAll(page.entries)
            val timeline = mediaTimelineBuilder.snapshot()
            val media = current.media + page.entries
            _state.update { state ->
                state.copy(
                    media = media,
                    mediaTimeline = timeline,
                    mediaHasMore = page.hasMore
                )
            }
        } finally {
            mediaMutex.unlock()
        }
    }

    suspend fun loadMorePeople() = withContext(Dispatchers.IO) {
        if (!peopleMutex.tryLock()) return@withContext
        try {
            val current = _state.value
            if (!current.peopleHasMore) return@withContext
            val page = database.peoplePage(offset = current.people.size, limit = PEOPLE_PAGE_SIZE)
            if (page.people.isEmpty()) {
                _state.update { it.copy(peopleHasMore = false) }
                return@withContext
            }
            _state.update { state ->
                state.copy(
                    people = state.people + page.people,
                    peopleHasMore = page.hasMore
                )
            }
        } finally {
            peopleMutex.unlock()
        }
    }

    fun search(criteria: SearchCriteria) {
        _state.update {
            it.copy(
                searchCriteria = criteria,
                searchResults = emptyList(),
                searchHasMore = false,
                searchLoading = true
            )
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            delay(250)
            val page = database.searchMedia(criteria, limit = SEARCH_PAGE_SIZE)
            val latest = _state.value
            if (latest.searchCriteria == criteria) {
                _state.update { state ->
                    if (state.searchCriteria == criteria) {
                        state.copy(
                            searchResults = page.results.distinctBy { it.entry.uri },
                            searchHasMore = page.hasMore,
                            searchLoading = false
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    suspend fun loadMoreSearch() = withContext(Dispatchers.IO) {
        if (!searchMoreMutex.tryLock()) return@withContext
        try {
            val current = _state.value
            if (current.searchHasMore && !current.searchLoading) {
                val page = database.searchMedia(
                    current.searchCriteria,
                    offset = current.searchResults.size,
                    limit = SEARCH_PAGE_SIZE
                )
                _state.update { state ->
                    if (state.searchCriteria == current.searchCriteria) {
                        state.copy(
                            searchResults = (state.searchResults + page.results).distinctBy { it.entry.uri },
                            searchHasMore = page.hasMore && page.results.isNotEmpty()
                        )
                    } else {
                        state
                    }
                }
            }
        } finally {
            searchMoreMutex.unlock()
        }
    }

    fun correctLabels(mediaUri: String, corrections: Map<String, String?>) {
        viewModelScope.launch(Dispatchers.IO) {
            database.correctLabels(mediaUri, corrections)
            val options = database.searchOptions()
            searchOptionsLoadedAt = System.currentTimeMillis()
            searchOptionsDirty = false
            _state.update { it.copy(searchOptions = options) }
            search(_state.value.searchCriteria)
        }
    }

    suspend fun personFaces(personId: Long, offset: Int): PersonFacesPage = withContext(Dispatchers.IO) {
        database.personFacesPage(personId, offset)
    }

    fun renamePerson(personId: Long, name: String) = updatePeople { database.renamePerson(personId, name) }

    fun mergePeople(sourcePersonId: Long, targetPersonId: Long) =
        updatePeople { database.mergePeople(sourcePersonId, targetPersonId) }

    fun splitFaces(faceIds: List<Long>) = updatePeople { database.splitFaces(faceIds) }

    fun moveFaces(faceIds: List<Long>, targetPersonId: Long) =
        updatePeople { database.moveFaces(faceIds, targetPersonId) }

    fun reviewFaces(faceIds: List<Long>) = updatePeople { database.reviewFaces(faceIds) }

    private fun updatePeople(update: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            peopleMutex.withLock {
                update()
                searchOptionsDirty = true
                val current = _state.value
                val page = database.peoplePage(limit = current.people.size.coerceAtLeast(PEOPLE_PAGE_SIZE))
                peopleLoadedAt = System.currentTimeMillis()
                _state.update { state ->
                    state.copy(
                        people = page.people,
                        peopleHasMore = page.hasMore,
                        peopleRevision = state.peopleRevision + 1
                    )
                }
            }
        }
    }

    fun resumeConfiguredSources() {
        viewModelScope.launch(Dispatchers.IO) {
            refreshMutex.withLock { refreshInternal(resetMedia = true) }
            val processingEnabled = database.heavyProcessingEnabled()
            if (processingEnabled && database.hasMediaStoreSource() && hasMediaReadPermission()) {
                database.resumeMediaStoreScan()
            }
            if (processingEnabled && database.hasSources()) {
                ArchiveScheduler.schedule(getApplication())
            }
            if (_state.value.backup.isActive) BackupScheduler.schedule(getApplication())
            if (processingEnabled && (_state.value.placeProgress.isWorking || database.pendingPlacesWork())) {
                PlacesScheduler.schedule(getApplication())
            }
            if (database.arrangeConfirmedPlan() != null) ArrangeScheduler.schedule(getApplication())
            if (processingEnabled && _state.value.camerasPending > 0) CameraScheduler.schedule(getApplication())
            if (processingEnabled && database.memoriesPendingCount() > 0) MemoriesScheduler.schedule(getApplication())
        }
    }

    fun startMediaStoreIndexing() {
        viewModelScope.launch(Dispatchers.IO) {
            database.addMediaStoreSource()
            val hadMedia = runCatching { database.counts().media > 0 }.getOrDefault(false)
            if (!hadMedia) database.resetScanCheckpoints()
            // حتی اگر آرشیو پر باشد، اسکن افزایشی از آخرین شناسه ادامه می‌یابد تا
            // عکس‌ها و ویدیوهای تازه‌ای که به دستگاه اضافه شده‌اند پیدا شوند.
            database.resumeMediaStoreScan()
            if (database.heavyProcessingEnabled()) ArchiveScheduler.schedule(getApplication())
            refresh()
        }
    }

    /** شروع هم‌زمان فهرست‌سازی رسانه‌های دستگاه و حالت پردازش سنگین (از صفحهٔ خوش‌آمدگویی). */
    fun startScanAndProcessing() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.setHeavyProcessingEnabled(true)
                _state.update { it.copy(heavyProcessingEnabled = true) }
                database.addMediaStoreSource()
                val hadMedia = runCatching { database.counts().media > 0 }.getOrDefault(false)
                if (!hadMedia) database.resetScanCheckpoints()
                database.resumeMediaStoreScan()
                DeviceBooster.freeBackgroundApps(getApplication())
                DeviceBooster.boostCurrentProcess()
                ProcessingKeeperService.start(getApplication())
                ArchiveScheduler.schedule(getApplication())
                if (database.pendingPlacesWork()) PlacesScheduler.schedule(getApplication())
                if (database.camerasPendingCount() > 0) CameraScheduler.schedule(getApplication())
                if (database.memoriesPendingCount() > 0) MemoriesScheduler.schedule(getApplication())
                refresh()
            } catch (_: Exception) {
            }
        }
    }

    /** Called once after startup when media permission is available: starts the first scan if empty. */
    fun startInitialMediaScanIfNeeded() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!database.heavyProcessingEnabled()) return@launch
                val counts = database.counts()
                if (database.hasMediaStoreSource() && hasMediaReadPermission()) {
                    database.resumeMediaStoreScan()
                    if (counts.media == 0 && counts.pendingScan == 0) database.resetScanCheckpoints()
                    ArchiveScheduler.schedule(getApplication())
                    refresh()
                    return@launch
                }
                when {
                    counts.media == 0 && counts.pendingScan == 0 -> {
                        database.addMediaStoreSource()
                        database.resetScanCheckpoints()
                        database.resumeMediaStoreScan()
                        ArchiveScheduler.schedule(getApplication())
                        refresh()
                    }
                    counts.pendingScan > 0 || database.hasPendingWork() -> {
                        ArchiveScheduler.schedule(getApplication())
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun hasMediaReadPermission(): Boolean {
        val app = getApplication<Application>()
        return when {
            Build.VERSION.SDK_INT >= 34 ->
                app.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                    app.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
                    app.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
            Build.VERSION.SDK_INT >= 33 ->
                app.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
                    app.checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            else -> app.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    /**
     * حالت پردازش سنگین: همهٔ کارهای پس‌زمینه فعال می‌شوند، برنامه‌های پس‌زمینهٔ دیگر
     * بسته می‌شوند و بخش کاربری تا پایان یا توقف پردازش قفل می‌ماند.
     */
    fun startHeavyProcessing() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.setHeavyProcessingEnabled(true)
                _state.update { it.copy(heavyProcessingEnabled = true) }
                if (hasMediaReadPermission()) {
                    if (!database.hasSources()) {
                        database.addMediaStoreSource()
                        if (database.counts().media == 0) database.resetScanCheckpoints()
                    }
                    if (database.hasMediaStoreSource()) database.resumeMediaStoreScan()
                }
                DeviceBooster.freeBackgroundApps(getApplication())
                DeviceBooster.boostCurrentProcess()
                ProcessingKeeperService.start(getApplication())
                if (database.hasSources() || database.counts().media > 0) {
                    ArchiveScheduler.schedule(getApplication())
                }
                if (database.pendingPlacesWork()) PlacesScheduler.schedule(getApplication())
                if (database.camerasPendingCount() > 0) CameraScheduler.schedule(getApplication())
                if (database.memoriesPendingCount() > 0) MemoriesScheduler.schedule(getApplication())
                if (database.arrangeConfirmedPlan() != null) ArrangeScheduler.schedule(getApplication())
                refresh()
            } catch (_: Exception) {
            }
        }
    }

    /** توقف کامل پردازش سنگین تا هنگام کار با برنامه، سرعت دستگاه آزاد بماند. */
    fun stopHeavyProcessing() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.setHeavyProcessingEnabled(false)
                ProcessingKeeperService.stop(getApplication())
                ArchiveScheduler.cancel(getApplication())
                PlacesScheduler.cancel(getApplication())
                CameraScheduler.cancel(getApplication())
                MemoriesScheduler.cancel(getApplication())
                _state.update { it.copy(heavyProcessingEnabled = false) }
                refresh()
            } catch (_: Exception) {
            }
        }
    }

    /** به‌روزرسانی سبک پیشرفت برای پنجرهٔ «در حال پردازش» بدون بازخوانی کل گالری. */
    fun refreshProcessingProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val counts = database.counts()
                val sources = database.folderSources()
                val enabled = database.heavyProcessingEnabled()
                val scanningLabel = if (enabled && counts.pendingScan > 0) {
                    val uri = database.nextUnscannedSource()
                    if (uri != null) sourceLabelOf(uri, sources) else "حافظهٔ دستگاه"
                } else {
                    ""
                }
                _state.update {
                    it.copy(
                        counts = counts,
                        scanningSourceLabel = scanningLabel,
                        heavyProcessingEnabled = enabled
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    fun addFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            // خطا در افزودن منبع نباید کل برنامه را ببندد.
            try {
                val treeId = DocumentsContract.getTreeDocumentId(treeUri)
                val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
                val label = treeId.substringAfterLast(':').ifBlank { "پوشهٔ انتخاب‌شده" }
                database.addFolderSource(treeUri.toString(), label, rootUri.toString())
                invalidateDuplicateCleanupEligibility()
                ArchiveScheduler.schedule(getApplication())
                refresh()
            } catch (_: Exception) {
            }
        }
    }

    fun createCollection(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.createCollection(name)
            refresh()
        }
    }

    fun addToCollection(collectionId: Long, mediaUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.addToCollection(collectionId, mediaUri)
            refresh()
        }
    }

    /** افزودن گروهی چند رسانهٔ انتخاب‌شده به یک مجموعه. */
    fun addManyToCollection(collectionId: Long, mediaUris: List<String>) {
        if (mediaUris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            database.addManyToCollection(collectionId, mediaUris)
            refresh()
        }
    }

    fun saveSearchFilter(name: String, criteria: SearchCriteria) {
        viewModelScope.launch(Dispatchers.IO) {
            database.createSavedSearch(name, criteria)
            _state.update { it.copy(savedSearches = database.savedSearches()) }
        }
    }

    fun deleteSearchFilter(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.deleteSavedSearch(id)
            _state.update { it.copy(savedSearches = database.savedSearches()) }
        }
    }

    suspend fun mediaInCollection(collectionId: Long, offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.mediaInCollectionPage(collectionId, offset)
    }

    suspend fun videoSceneVideos(offset: Int): VideoSceneVideosPage = withContext(Dispatchers.IO) {
        database.videoSceneVideosPage(offset)
    }

    suspend fun videoScenes(videoUri: String, offset: Int): VideoScenePage = withContext(Dispatchers.IO) {
        database.videoScenesPage(videoUri, offset)
    }

    suspend fun similarMediaGroups(offset: Int): SimilarMediaGroupsPage = withContext(Dispatchers.IO) {
        database.similarMediaGroupsPage(offset)
    }

    suspend fun similarGroupKeyFor(mediaUri: String): SimilarGroupKey? = withContext(Dispatchers.IO) {
        database.similarGroupKeyForMedia(mediaUri)
    }

    suspend fun checkDuplicateCleanupEligibility(
        entries: List<MediaEntry>
    ): Map<String, DuplicateCleanupEligibility> = withContext(Dispatchers.IO) {
        entries.distinctBy { it.uri }.associate { entry ->
            entry.uri to DuplicateCleanup.checkEligibility(getApplication(), entry)
        }
    }

    fun invalidateDuplicateCleanupEligibility() {
        val current = _state.value
        _state.value = current.copy(duplicateEligibilityRevision = current.duplicateEligibilityRevision + 1)
    }

    fun prepareDuplicateCleanup(entries: List<MediaEntry>, destinationTreeUri: Uri) {
        if (_state.value.duplicateCleanup.isBusy) return
        viewModelScope.launch(Dispatchers.IO) {
            val total = entries.distinctBy { it.uri }.size
            _state.value = _state.value.copy(
                duplicateCleanup = DuplicateCleanupState(phase = "backing_up", total = total)
            )
            try {
                val plan = DuplicateCleanup.prepareBackup(
                    getApplication(),
                    database,
                    entries,
                    destinationTreeUri
                ) { done, itemTotal, currentFile ->
                    val current = _state.value
                    _state.value = current.copy(
                        duplicateCleanup = current.duplicateCleanup.copy(
                            done = done,
                            total = itemTotal,
                            currentFile = currentFile
                        )
                    )
                }
                _state.value = _state.value.copy(
                    duplicateCleanup = DuplicateCleanupState(
                        phase = "confirm",
                        done = plan.files.size,
                        total = plan.files.size,
                        plan = plan
                    )
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    duplicateCleanup = DuplicateCleanupState(
                        phase = "failed",
                        total = total,
                        message = error.message ?: "نسخهٔ پشتیبان آماده نشد؛ هیچ فایلی حذف نشده است"
                    )
                )
            }
        }
    }

    fun confirmDuplicateCleanup() {
        val plan = _state.value.duplicateCleanup.plan ?: return
        viewModelScope.launch(Dispatchers.IO) {
            if (_state.value.duplicateCleanup.phase != "confirm") return@launch
            _state.value = _state.value.copy(
                duplicateCleanup = DuplicateCleanupState(
                    phase = "deleting",
                    total = plan.files.size,
                    plan = plan
                )
            )
            val runId = database.startCleanupRun(plan.backupFolderName, plan.backupFolderUri, plan.files.size)
            var deletedCount = 0
            var failedCount = 0
            var freedBytes = 0L
            try {
                val result = DuplicateCleanup.deleteAfterConfirmation(
                    getApplication(),
                    database,
                    plan,
                    { done, total, currentFile ->
                        val current = _state.value
                        _state.value = current.copy(
                            duplicateCleanup = current.duplicateCleanup.copy(
                                done = done,
                                total = total,
                                currentFile = currentFile
                            )
                        )
                    }
                ) { file, status, error ->
                    if (status == "deleted") {
                        deletedCount++
                        freedBytes += file.sizeBytes
                    } else {
                        failedCount++
                    }
                    database.recordCleanupFileStatus(runId, file.mediaUri, file.name, file.sizeBytes, status, error)
                }
                database.finishCleanupRun(
                    runId,
                    result.deletedCount,
                    result.failedCount,
                    result.freedBytes,
                    "done"
                )
                val counts = database.counts()
                val similarityProgress = database.similarityProgress()
                _state.value = _state.value.copy(
                    counts = counts,
                    similarityProgress = similarityProgress,
                    duplicateCleanup = DuplicateCleanupState(
                        phase = "complete",
                        done = plan.files.size,
                        total = plan.files.size,
                        result = result,
                        plan = plan
                    )
                )
                refresh(resetMedia = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                database.finishCleanupRun(runId, deletedCount, failedCount, freedBytes, "failed")
                _state.value = _state.value.copy(
                    duplicateCleanup = DuplicateCleanupState(
                        phase = "failed",
                        total = plan.files.size,
                        plan = plan,
                        message = error.message ?: "حذف امن کامل نشد؛ نسخهٔ پشتیبان روی USB باقی مانده است"
                    )
                )
            }
        }
    }

    fun dismissDuplicateCleanup() {
        _state.value = _state.value.copy(duplicateCleanup = DuplicateCleanupState())
    }

    suspend fun cleanupRuns(offset: Int): CleanupRunsPage = withContext(Dispatchers.IO) {
        database.cleanupRuns(offset, 20)
    }

    suspend fun cleanupRunFiles(runId: Long, offset: Int): CleanupFileStatusPage = withContext(Dispatchers.IO) {
        database.cleanupRunFilePage(runId, offset, 60)
    }

    suspend fun slideshowPage(
        source: SlideshowSource,
        offset: Int,
        limit: Int,
        randomOrder: Boolean
    ): SlideshowPage = withContext(Dispatchers.IO) {
        database.slideshowPage(source, offset, limit, randomOrder)
    }

    suspend fun slideshowState(sourceKey: String): SlideshowState? = withContext(Dispatchers.IO) {
        database.slideshowState(sourceKey)
    }

    suspend fun slideshowPosition(source: SlideshowSource, mediaUri: String, randomOrder: Boolean): Int? =
        withContext(Dispatchers.IO) { database.slideshowPosition(source, mediaUri, randomOrder) }

    fun saveSlideshowState(
        sourceKey: String,
        currentPosition: Int,
        mediaUri: String,
        intervalSeconds: Int,
        randomOrder: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                database.saveSlideshowState(sourceKey, currentPosition, mediaUri, intervalSeconds, randomOrder)
            } catch (error: android.database.sqlite.SQLiteException) {
                android.util.Log.w("Slideshow", "Could not save playback position", error)
            }
        }
    }

    fun setVideoSceneProcessingPaused(paused: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setVideoSceneProcessingPaused(paused)
            if (!paused) ArchiveScheduler.enqueueNextBatch(getApplication(), analysisStep = true)
            refresh()
        }
    }

    fun refreshBackupState() {
        viewModelScope.launch(Dispatchers.IO) {
            val backup = database.backupState()
            _state.value = _state.value.copy(backup = backup)
        }
    }

    fun refreshPlaceProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            val placeProgress = database.placeProgress()
            _state.value = _state.value.copy(placeProgress = placeProgress)
        }
    }

    fun startPlaceScan() {
        viewModelScope.launch(Dispatchers.IO) {
            if (database.heavyProcessingEnabled() && database.pendingPlacesWork()) {
                PlacesScheduler.schedule(getApplication())
            }
        }
    }

    suspend fun placesPage(offset: Int): PlacesPage = withContext(Dispatchers.IO) {
        database.placesPage(offset, limit = 24)
    }

    suspend fun placeMedia(placeId: Long, offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.placeMediaPage(placeId, offset)
    }

    suspend fun placeSuggestions(placeId: Long, offset: Int): PlaceSuggestionsPage = withContext(Dispatchers.IO) {
        database.placeSuggestionsPage(placeId, offset)
    }

    /**
     * موقعیت دقیق یک رسانه برای نمایش در جزئیات: مختصات واقعی همان فایل از EXIF، همراه
     * با نشانی فارسی (از Geocoder دستگاه، سرویس OpenStreetMap یا فهرست آفلاین شهرها).
     */
    suspend fun mediaLocation(mediaUri: String): MediaLocation? = withContext(Dispatchers.IO) {
        val base = runCatching { database.mediaLocationBase(mediaUri) }.getOrNull()
            ?: return@withContext null
        val latitude = base.latitude
        val longitude = base.longitude
        if (latitude == null || longitude == null) {
            val name = base.placeName?.takeIf { it.isNotBlank() } ?: return@withContext null
            return@withContext MediaLocation(
                name = name,
                address = base.placeAddress.orEmpty(),
                latitude = null,
                longitude = null,
                precise = false,
                fromPlaceSuggestion = true
            )
        }
        val resolved = runCatching {
            LocationResolver.resolve(getApplication<Application>(), database, latitude, longitude)
        }.getOrNull()
        MediaLocation(
            name = resolved?.name?.takeIf { it.isNotBlank() } ?: base.placeName.orEmpty(),
            address = resolved?.address?.takeIf { it.isNotBlank() } ?: base.placeAddress.orEmpty(),
            latitude = latitude,
            longitude = longitude,
            precise = resolved?.precise == true,
            fromPlaceSuggestion = false
        )
    }

    suspend fun acceptPlaceSuggestion(mediaUri: String) = withContext(Dispatchers.IO) {
        database.acceptPlaceSuggestion(mediaUri)
        val progress = database.placeProgress()
        _state.update { it.copy(placeProgress = progress) }
    }

    suspend fun dismissPlaceSuggestion(mediaUri: String) = withContext(Dispatchers.IO) {
        database.dismissPlaceSuggestion(mediaUri)
        val progress = database.placeProgress()
        _state.update { it.copy(placeProgress = progress) }
    }

    fun refreshScreensaverSettings() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(
                screensaverEnabled = database.screensaverEnabled(),
                screensaverCollectionId = database.screensaverCollectionId(),
                autoBackupEnabled = database.autoBackupEnabled(),
                autoBackupIntervalDays = database.autoBackupIntervalDays()
            )
        }
    }

    fun setScreensaverEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setScreensaverEnabled(enabled)
            refreshScreensaverSettings()
        }
    }

    fun setScreensaverCollection(collectionId: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setScreensaverCollection(collectionId)
            refreshScreensaverSettings()
        }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setAutoBackupEnabled(enabled)
            if (enabled) {
                AutoBackupScheduler.schedule(getApplication(), database.autoBackupIntervalDays())
            } else {
                AutoBackupScheduler.cancel(getApplication())
            }
            refreshScreensaverSettings()
        }
    }

    fun setAutoBackupInterval(days: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setAutoBackupIntervalDays(days)
            if (database.autoBackupEnabled()) {
                AutoBackupScheduler.schedule(getApplication(), days)
            }
            refreshScreensaverSettings()
        }
    }

    fun toggleMediaSensitive(mediaUri: String, sensitive: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.markMediaSensitive(mediaUri, sensitive)
            val sensitiveUris = database.sensitiveUris().toSet()
            _state.update { it.copy(sensitiveUris = sensitiveUris) }
        }
    }

    fun toggleMediaFavorite(mediaUri: String, favorite: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            database.markMediaFavorite(mediaUri, favorite)
            val favoriteUris = database.favoriteUris().toSet()
            _state.update { it.copy(favoriteUris = favoriteUris) }
        }
    }

    suspend fun favoritesPage(offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.favoriteMediaPage(offset)
    }

    suspend fun manualTags(mediaUri: String): List<String> = withContext(Dispatchers.IO) {
        database.manualTagsForMedia(mediaUri)
    }

    fun addManualTag(mediaUri: String, label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.addManualTag(mediaUri, label)
            searchOptionsDirty = true
        }
    }

    fun removeManualTag(mediaUri: String, label: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.removeManualTag(mediaUri, label)
            searchOptionsDirty = true
        }
    }

    fun refreshMemoriesProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(memoriesPending = database.memoriesPendingCount())
        }
    }

    fun startMemoriesScan() {
        viewModelScope.launch(Dispatchers.IO) {
            if (database.heavyProcessingEnabled() && database.memoriesPendingCount() > 0) {
                MemoriesScheduler.schedule(getApplication())
            }
        }
    }

    suspend fun memoryYears(): List<MemoryYear> = withContext(Dispatchers.IO) {
        database.memoryYears()
    }

    suspend fun memoryMedia(year: Int, offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.memoryMediaPage(year, offset)
    }

    fun refreshCamerasProgress() {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(camerasPending = database.camerasPendingCount())
        }
    }

    fun startCameraScan() {
        viewModelScope.launch(Dispatchers.IO) {
            if (database.heavyProcessingEnabled() && database.camerasPendingCount() > 0) {
                CameraScheduler.schedule(getApplication())
            }
        }
    }

    suspend fun cameraGroups(): List<CameraGroup> = withContext(Dispatchers.IO) {
        database.cameraGroups()
    }

    suspend fun cameraMedia(camera: String, offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.cameraMediaPage(camera, offset)
    }

    fun checkForAppUpdate() {
        if (_state.value.updatePhase == "checking" || _state.value.updatePhase == "downloading") return
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(updatePhase = "checking", updateMessage = "", updateReadyFile = "")
            try {
                val url = AppUpdater.storedUpdateUrl(getApplication())
                val result = AppUpdater.checkForUpdate(getApplication(), url)
                if (result.upToDate) {
                    _state.value = _state.value.copy(
                        updatePhase = "up_to_date",
                        updateVersionName = result.versionName,
                        updateMessage = "هم‌اکنون نسخهٔ ${AppUpdater.currentVersionName(getApplication())} نصب است"
                    )
                } else {
                    _state.value = _state.value.copy(
                        updatePhase = "available",
                        updateVersionName = result.versionName,
                        updateMessage = "نسخهٔ ${result.versionName} آمادهٔ نصب است"
                    )
                }            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    updatePhase = "error",
                    updateMessage = error.message ?: "بررسی نسخهٔ جدید انجام نشد"
                )
            }
        }
    }

    fun downloadAndInstallUpdate() {
        val phase = _state.value.updatePhase
        if (phase != "available" && phase != "error" && phase != "downloaded") return
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(updatePhase = "downloading", updateProgress = 0)
            try {
                val url = AppUpdater.storedUpdateUrl(getApplication())
                val current = AppUpdater.currentVersionCode(getApplication())
                // همهٔ منابع (دامنهٔ اصلی و رلهٔ GitHub) به‌ترتیب تازگی امتحان می‌شوند؛
                // اگر دانلود از یکی شکست خورد، منبع بعدی جایگزین می‌شود.
                val candidates = AppUpdater.updateCandidates(getApplication(), url)
                    .filter { it.versionCode > current }
                if (candidates.isEmpty()) {
                    throw java.io.IOException("نسخهٔ جدیدی روی سرور پیدا نشد؛ بعداً تلاش کنید")
                }
                val totalSources = candidates.size
                var chosen: AppUpdater.CheckResult? = null
                var apkFile: java.io.File? = null
                var lastError: Exception? = null
                for ((index, candidate) in candidates.withIndex()) {
                    val downloadUrls = candidate.partUrls.ifEmpty { listOf(candidate.apkUrl) }
                    try {
                        apkFile = AppUpdater.downloadApk(
                            getApplication(),
                            downloadUrls,
                            candidate.sha256,
                            candidate.versionCode
                        ) { percent ->
                            _state.value = _state.value.copy(
                                updateProgress = ((index * 100 + percent) / totalSources).coerceIn(0, 100)
                            )
                        }
                        chosen = candidate
                        break
                    } catch (error: kotlinx.coroutines.CancellationException) {
                        throw error
                    } catch (error: Exception) {
                        lastError = error
                    }
                }
                val apk = apkFile
                val result = chosen
                if (apk == null || result == null) {
                    throw (lastError ?: java.io.IOException("دانلود نسخهٔ جدید انجام نشد"))
                }
                _state.value = _state.value.copy(
                    updatePhase = "downloaded",
                    updateReadyFile = apk.absolutePath,
                    updateVersionName = result.versionName
                )
                AppUpdater.launchInstall(getApplication(), apk)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    updatePhase = "error",
                    updateMessage = error.message ?: "دانلود نسخهٔ جدید انجام نشد"
                )
            }
        }
    }

    fun setUpdateUrl(url: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setUpdateUrl(url.trim())
        }
    }

    /** نام نمایشی هر منبع: حافظهٔ دستگاه یا برچسب پوشهٔ انتخاب‌شده روی USB. */
    private fun sourceLabelOf(sourceUri: String, sources: List<Pair<String, String>>): String = when {
        sourceUri == ArchiveDatabase.MEDIA_STORE_SOURCE -> "حافظهٔ دستگاه"
        else -> sources.firstOrNull { it.first == sourceUri }?.second
            ?: runCatching {
                DocumentsContract.getTreeDocumentId(Uri.parse(sourceUri)).substringAfterLast(':')
            }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: "منبع خارجی"
    }

    private val _arrangeState = MutableStateFlow(ArrangeUiState())
    val arrangeState: StateFlow<ArrangeUiState> = _arrangeState

    fun refreshArrangePlans() {
        viewModelScope.launch(Dispatchers.IO) {
            val plans = database.arrangePlans()
            _arrangeState.value = _arrangeState.value.copy(
                plans = plans,
                revision = _arrangeState.value.revision + 1
            )
        }
    }

    fun buildArrangePlan(rules: ArrangeRules) {
        if (_arrangeState.value.building) return
        _arrangeState.value = _arrangeState.value.copy(
            building = true, buildDone = 0, buildTotal = 0, buildError = ""
        )
        viewModelScope.launch(Dispatchers.IO) {
            var planId: Long? = null
            var finished = false
            try {
                // پیش‌نمایش نیمه‌کاره‌ای که بر اثر بسته‌شدن برنامه جا مانده پاک می‌شود.
                database.pendingBuildingArrangePlan()?.let { database.discardArrangePlan(it.id) }
                val scopeLabel = rules.scopeSourceUri?.let { uri ->
                    database.folderSources().firstOrNull { it.first == uri }?.second ?: "منبع انتخاب‌شده"
                } ?: "همهٔ منابع درختی"
                val total = database.arrangeCandidateCount(rules.scopeSourceUri)
                _arrangeState.value = _arrangeState.value.copy(buildTotal = total)
                val createdPlanId = database.createArrangePlan(
                    rules.scopeSourceUri, scopeLabel, rules.suffixTag, rules.suffixPlace
                )
                planId = createdPlanId
                val counters = HashMap<String, Int>()
                var offset = 0
                while (true) {
                    val page = database.arrangeSourcePage(rules.scopeSourceUri, offset, ARRANGE_PAGE)
                    if (page.isEmpty()) break
                    val rows = ArrangePlanner.assign(page, rules, counters)
                    if (rows.isNotEmpty()) database.addArrangePlanItems(createdPlanId, rows)
                    offset += page.size
                    _arrangeState.value = _arrangeState.value.copy(buildDone = offset)
                }
                val folders = counters.entries
                    .sortedBy { it.key }
                    .flatMap { (base, count) ->
                        val folderCount =
                            (count + ArrangePlanner.MAX_FILES_PER_FOLDER - 1) / ArrangePlanner.MAX_FILES_PER_FOLDER
                        (1..folderCount).map { index ->
                            val portion = if (index < folderCount) {
                                ArrangePlanner.MAX_FILES_PER_FOLDER
                            } else {
                                count - (folderCount - 1) * ArrangePlanner.MAX_FILES_PER_FOLDER
                            }
                            ArrangeFolder(ArrangePlanner.folderName(base, index), portion)
                        }
                    }
                database.finishArrangePlan(createdPlanId, folders, counters.values.sum())
                finished = true
            } catch (error: Exception) {
                planId?.let { id -> runCatching { database.discardArrangePlan(id) } }
                _arrangeState.value = _arrangeState.value.copy(
                    buildError = error.message ?: "ساخت پیش‌نمایش انجام نشد"
                )
            } finally {
                if (!finished) planId?.let { id -> runCatching { database.discardArrangePlan(id) } }
                _arrangeState.value = _arrangeState.value.copy(building = false)
                refreshArrangePlans()
            }
        }
    }

    fun discardArrangePlan(planId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.discardArrangePlan(planId)
            refreshArrangePlans()
        }
    }

    suspend fun arrangePreview(planId: Long, offset: Int): ArrangePreviewPage = withContext(Dispatchers.IO) {
        database.arrangePreviewPage(planId, offset, ARRANGE_PREVIEW_PAGE)
    }

    fun confirmArrangePlan(planId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.confirmArrangePlan(planId)
            database.clearArrangePlanError(planId)
            refreshArrangePlans()
            ArrangeScheduler.schedule(getApplication())
        }
    }

    fun resumeArrangePlan(planId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            database.clearArrangePlanError(planId)
            refreshArrangePlans()
            ArrangeScheduler.schedule(getApplication())
        }
    }

    suspend fun arrangeMoveErrors(planId: Long, offset: Int): ArrangeMoveErrorsPage = withContext(Dispatchers.IO) {
        database.arrangeMoveErrors(planId, offset, 40)
    }

    fun setBackupDestination(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            database.setBackupDestination(treeUri.toString())
            _state.value = _state.value.copy(backup = database.backupState())
        }
    }

    fun startBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            database.requestBackup()
            _state.value = _state.value.copy(
                backup = database.backupState(),
                restoreMessage = ""
            )
            BackupScheduler.schedule(getApplication())
        }
    }

    fun cancelBackup() {
        viewModelScope.launch(Dispatchers.IO) {
            database.cancelBackup()
            _state.value = _state.value.copy(backup = database.backupState())
        }
    }

    fun toggleBackupSelection(mediaUri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.toggleBackupSelection(mediaUri)
        }
    }

    fun clearBackupSelection() {
        viewModelScope.launch(Dispatchers.IO) {
            database.clearBackupSelection()
        }
    }

    suspend fun backupSelectionPage(offset: Int): BackupSelectionPage = withContext(Dispatchers.IO) {
        database.backupSelectionPage(offset, limit = 60)
    }

    fun loadRestoreSessions(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val sessions = BackupRestore.listSessions(getApplication(), treeUri)
                when {
                    sessions.isEmpty() -> _state.value = _state.value.copy(
                        restoreManifest = null,
                        restoreSessions = emptyList(),
                        restoreProgress = null,
                        restoreMessage = "در این درایو جلسه‌ای با manifest معتبر پیدا نشد",
                        backupVerification = null
                    )
                    sessions.size == 1 -> selectRestoreSessionInternal(sessions.first())
                    else -> _state.value = _state.value.copy(
                        restoreManifest = null,
                        restoreSessions = sessions,
                        restoreProgress = null,
                        restoreMessage = "",
                        backupVerification = null
                    )
                }
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    restoreManifest = null,
                    restoreSessions = null,
                    restoreProgress = null,
                    restoreMessage = error.message ?: "خواندن نسخهٔ پشتیبان انجام نشد",
                    backupVerification = null
                )
            }
        }
    }

    fun selectRestoreSession(summary: RestoreSessionSummary) {
        viewModelScope.launch(Dispatchers.IO) {
            selectRestoreSessionInternal(summary)
        }
    }

    fun dismissRestoreSessions() {
        _state.value = _state.value.copy(restoreSessions = null)
    }

    private suspend fun selectRestoreSessionInternal(summary: RestoreSessionSummary) {
        try {
            val manifest = BackupRestore.readManifest(
                getApplication(),
                Uri.parse(summary.dirUri)
            )
            _state.value = _state.value.copy(
                restoreManifest = manifest,
                restoreSessions = null,
                restoreProgress = null,
                restoreMessage = if (manifest.items.isEmpty()) "در این جلسه فایلی برای بازیابی نیست" else "",
                backupVerification = null
            )
        } catch (error: Exception) {
            _state.value = _state.value.copy(
                restoreManifest = null,
                restoreSessions = null,
                restoreProgress = null,
                restoreMessage = error.message ?: "خواندن جلسهٔ پشتیبان انجام نشد",
                backupVerification = null
            )
        }
    }

    fun verifyBackup(backupTreeUri: String) {
        if (_state.value.backupVerification?.isRunning == true) return
        _state.value = _state.value.copy(
            backupVerification = BackupVerificationProgress(isRunning = true)
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = BackupRestore.verifyBackup(getApplication(), Uri.parse(backupTreeUri)) { progress ->
                    _state.value = _state.value.copy(backupVerification = progress)
                }
                if (result.error.isBlank()) {
                    database.setLastVerifyAtMs(System.currentTimeMillis())
                    _state.value = _state.value.copy(lastVerifyAt = System.currentTimeMillis())
                }
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    backupVerification = BackupVerificationProgress(
                        isRunning = false,
                        error = error.message ?: "بررسی سلامت نسخهٔ پشتیبان انجام نشد"
                    )
                )
            }
        }
    }

    fun restoreFiles(backupTreeUri: String, destinationUri: Uri, items: List<RestoreItem>) {
        viewModelScope.launch(Dispatchers.IO) {
            _state.value = _state.value.copy(
                restoreProgress = RestoreProgress(
                    total = items.size, done = 0, currentLabel = "", restored = 0, skipped = 0, failed = 0
                ),
                restoreMessage = ""
            )
            try {
                val result = BackupRestore.restore(
                    getApplication(),
                    Uri.parse(backupTreeUri),
                    destinationUri,
                    items
                ) { progress ->
                    _state.value = _state.value.copy(restoreProgress = progress)
                }
                _state.value = _state.value.copy(
                    restoreProgress = null,
                    restoreMessage = "بازیابی کامل شد: ${result.restored} فایل بازیابی شد" +
                        (if (result.skipped > 0) " · ${result.skipped} فایل هم‌نام در مقصد بود و رد شد" else "") +
                        (if (result.failed > 0) " · ${result.failed} فایل ناموفق" else "")
                )
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    restoreProgress = null,
                    restoreMessage = error.message ?: "بازیابی انجام نشد"
                )
            }
        }
    }

    companion object {
        const val MEDIA_PAGE_SIZE = 300
        const val PEOPLE_PAGE_SIZE = 200
        const val SEARCH_PAGE_SIZE = 48
        const val ARRANGE_PAGE = 500
        const val ARRANGE_PREVIEW_PAGE = 60
    }

    override fun onCleared() {
        database.close()
        super.onCleared()
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (!modelClass.isAssignableFrom(ArchiveViewModel::class.java)) {
                throw IllegalArgumentException("Unknown ViewModel class")
            }
            @Suppress("UNCHECKED_CAST")
            return ArchiveViewModel(application) as T
        }
    }
}
