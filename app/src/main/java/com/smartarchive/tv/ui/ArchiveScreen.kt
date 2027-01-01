package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.smartarchive.tv.R
import com.smartarchive.tv.data.ArchiveCollection
import com.smartarchive.tv.data.ArchiveCounts
import com.smartarchive.tv.data.CameraGroup
import com.smartarchive.tv.data.ArrangeMoveErrorsPage
import com.smartarchive.tv.data.ArrangePreviewPage
import com.smartarchive.tv.data.ArrangeRules
import com.smartarchive.tv.data.ArrangeUiState
import com.smartarchive.tv.data.BackupSelectionPage
import com.smartarchive.tv.data.BackupState
import com.smartarchive.tv.data.CleanupFileStatusPage
import com.smartarchive.tv.data.CleanupRunsPage
import com.smartarchive.tv.data.BackupVerificationProgress
import com.smartarchive.tv.data.ClipSource
import com.smartarchive.tv.data.DuplicateCleanupEligibility
import com.smartarchive.tv.data.DuplicateCleanupState
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaLocation
import com.smartarchive.tv.data.MediaPage
import com.smartarchive.tv.data.formatPersianLatLng
import com.smartarchive.tv.data.toPersianDigits
import com.smartarchive.tv.data.MediaTimelineBuilder
import com.smartarchive.tv.data.MediaTimelineItem
import com.smartarchive.tv.data.PersonCluster
import com.smartarchive.tv.data.PersonFace
import com.smartarchive.tv.data.PersonFacesPage
import com.smartarchive.tv.data.PlaceProgress
import com.smartarchive.tv.data.PlaceSuggestionsPage
import com.smartarchive.tv.data.PlacesPage
import com.smartarchive.tv.data.RestoreItem
import com.smartarchive.tv.data.RestoreManifest
import com.smartarchive.tv.data.RestoreProgress
import com.smartarchive.tv.data.RestoreSessionSummary
import com.smartarchive.tv.data.MemoryYear
import com.smartarchive.tv.data.SavedSearch
import com.smartarchive.tv.data.SearchCriteria
import com.smartarchive.tv.data.SimilarGroupKey
import com.smartarchive.tv.data.SearchMediaResult
import com.smartarchive.tv.data.SearchOptions
import com.smartarchive.tv.data.SimilarMediaGroup
import com.smartarchive.tv.data.SimilarMediaGroupsPage
import com.smartarchive.tv.data.SimilarMediaItem
import com.smartarchive.tv.data.SimilarityProgress
import com.smartarchive.tv.data.SlideshowPage
import com.smartarchive.tv.data.SlideshowSource
import com.smartarchive.tv.data.SlideshowState
import com.smartarchive.tv.data.VideoScene
import com.smartarchive.tv.data.VideoScenePage
import com.smartarchive.tv.data.VideoSceneProgress
import com.smartarchive.tv.data.VideoSceneVideo
import com.smartarchive.tv.data.VideoSceneVideosPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ArchiveScreen(
    state: ArchiveUiState,
    canReadMedia: Boolean,
    canReadMediaLocation: Boolean,
    onRequestMediaPermission: () -> Unit,
    onChooseFolder: () -> Unit,
    onStartIndexing: () -> Unit,
    onCreateCollection: (String) -> Unit,
    onAddToCollection: (Long, String) -> Unit,
    onLoadMoreMedia: suspend () -> Unit,
    loadCollection: suspend (Long, Int) -> MediaPage,
    onLoadMorePeople: suspend () -> Unit,
    onOpenPeople: () -> Unit,
    loadPersonFaces: suspend (Long, Int) -> PersonFacesPage,
    onRenamePerson: (Long, String) -> Unit,
    onMergePeople: (Long, Long) -> Unit,
    onSplitFaces: (List<Long>) -> Unit,
    onMoveFaces: (List<Long>, Long) -> Unit,
    onReviewFaces: (List<Long>) -> Unit,
    searchOptions: SearchOptions,
    searchCriteria: SearchCriteria,
    searchResults: List<SearchMediaResult>,
    searchHasMore: Boolean,
    searchLoading: Boolean,
    onSearch: (SearchCriteria) -> Unit,
    onOpenSearch: () -> Unit,
    onLoadMoreSearch: suspend () -> Unit,
    onCorrectLabels: (String, Map<String, String?>) -> Unit,
    videoSceneProgress: VideoSceneProgress,
    loadVideoSceneVideos: suspend (Int) -> VideoSceneVideosPage,
    loadVideoScenes: suspend (String, Int) -> VideoScenePage,
    onSetVideoSceneProcessingPaused: (Boolean) -> Unit,
    similarityProgress: SimilarityProgress,
    loadSimilarMediaGroups: suspend (Int) -> SimilarMediaGroupsPage,
    duplicateCleanup: DuplicateCleanupState,
    duplicateEligibilityRevision: Int,
    checkDuplicateCleanupEligibility: suspend (List<MediaEntry>) -> Map<String, DuplicateCleanupEligibility>,
    onPickDuplicateBackupDestination: ((Uri) -> Unit) -> Unit,
    onPrepareDuplicateCleanup: (List<MediaEntry>, Uri) -> Unit,
    onConfirmDuplicateCleanup: () -> Unit,
    onDismissDuplicateCleanup: () -> Unit,
    loadSlideshowPage: suspend (SlideshowSource, Int, Int, Boolean) -> SlideshowPage,
    loadSlideshowState: suspend (String) -> SlideshowState?,
    findSlideshowPosition: suspend (SlideshowSource, String, Boolean) -> Int?,
    saveSlideshowState: (String, Int, String, Int, Boolean) -> Unit,
    backupState: BackupState,
    restoreManifest: RestoreManifest?,
    restoreSessions: List<RestoreSessionSummary>?,
    restoreProgress: RestoreProgress?,
    restoreMessage: String,
    backupVerification: BackupVerificationProgress?,
    onPickBackupDestination: () -> Unit,
    onStartBackup: () -> Unit,
    onCancelBackup: () -> Unit,
    onClearBackupSelection: () -> Unit,
    onToggleBackupSelection: (String) -> Unit,
    loadBackupSelectionPage: suspend (Int) -> BackupSelectionPage,
    onPickRestoreSource: () -> Unit,
    onPickRestoreSession: (RestoreSessionSummary) -> Unit,
    onDismissRestoreSessions: () -> Unit,
    onPickRestoreDestination: ((Uri) -> Unit) -> Unit,
    onRestore: (String, Uri, List<RestoreItem>) -> Unit,
    onVerifyBackup: (String) -> Unit,
    onRefreshBackup: () -> Unit,
    placeProgress: PlaceProgress,
    loadPlaces: suspend (Int) -> PlacesPage,
    loadPlaceMedia: suspend (Long, Int) -> MediaPage,
    loadPlaceSuggestions: suspend (Long, Int) -> PlaceSuggestionsPage,
    loadMediaLocation: suspend (String) -> MediaLocation?,
    onAcceptPlaceSuggestion: suspend (String) -> Unit,
    onDismissPlaceSuggestion: suspend (String) -> Unit,
    onOpenPlaces: () -> Unit,
    onRefreshPlaces: () -> Unit,
    onSetScreensaverEnabled: (Boolean) -> Unit,
    onSetScreensaverCollection: (Long?) -> Unit,
    onSetAutoBackup: (Boolean) -> Unit,
    onSetAutoBackupInterval: (Int) -> Unit,
    onCheckAppUpdate: () -> Unit,
    onDownloadInstallUpdate: () -> Unit,
    onToggleMediaSensitive: (String, Boolean) -> Unit,
    onToggleMediaFavorite: (String, Boolean) -> Unit,
    loadFavorites: suspend (Int) -> MediaPage,
    loadManualTags: suspend (String) -> List<String>,
    onAddManualTag: (String, String) -> Unit,
    onRemoveManualTag: (String, String) -> Unit,
    loadMemoryYears: suspend () -> List<MemoryYear>,
    loadMemoryMedia: suspend (Int, Int) -> MediaPage,
    onOpenMemories: () -> Unit,
    onRefreshMemories: () -> Unit,
    loadCameraGroups: suspend () -> List<CameraGroup>,
    loadCameraMedia: suspend (String, Int) -> MediaPage,
    onOpenCameras: () -> Unit,
    onRefreshCameras: () -> Unit,
    loadSimilarGroupKey: suspend (String) -> SimilarGroupKey?,
    arrangeState: ArrangeUiState,
    onBuildArrangePlan: (ArrangeRules) -> Unit,
    onDiscardArrangePlan: (Long) -> Unit,
    onOpenArrange: () -> Unit,
    loadArrangePreview: suspend (Long, Int) -> ArrangePreviewPage,
    onConfirmArrange: (Long) -> Unit,
    onResumeArrange: (Long) -> Unit,
    onRefreshArrange: () -> Unit,
    loadArrangeMoveErrors: suspend (Long, Int) -> ArrangeMoveErrorsPage,
    loadCleanupRuns: suspend (Int) -> CleanupRunsPage,
    loadCleanupRunFiles: suspend (Long, Int) -> CleanupFileStatusPage,
    onOpenCleanupHistory: () -> Unit,
    onRefresh: () -> Unit,
    onStartScanAndProcessing: () -> Unit,
    onStartHeavyProcessing: () -> Unit,
    onStopHeavyProcessing: () -> Unit,
    onRefreshProcessingProgress: () -> Unit,
    clipViewModel: ClipViewModel,
    onPickClipMusic: () -> Unit,
    onPickClipDestination: (((Uri) -> Unit) -> Unit),
    onAddManyToCollection: (Long, List<String>) -> Unit,
    onSaveSavedSearch: (String, SearchCriteria) -> Unit,
    onDeleteSavedSearch: (Long) -> Unit
) {
    var section by remember { mutableStateOf(ArchiveSection.Gallery) }
    val showCollections = section == ArchiveSection.Collections
    val showPeople = section == ArchiveSection.People
    val showSearch = section == ArchiveSection.Search
    val showVideoScenes = section == ArchiveSection.Scenes
    val showSimilarMedia = section == ArchiveSection.Similar
    val showBackup = section == ArchiveSection.Backup
    val showPlaces = section == ArchiveSection.Places
    val showSettings = section == ArchiveSection.Settings
    val showArrange = section == ArchiveSection.Arrange
    val showCleanupHistory = section == ArchiveSection.History
    val showDashboard = section == ArchiveSection.Dashboard
    val showFavorites = section == ArchiveSection.Favorites
    val showMemories = section == ArchiveSection.Memories
    val showCameras = section == ArchiveSection.Cameras
    val showFileManager = section == ArchiveSection.Files
    var pendingSimilarKey by remember { mutableStateOf<SimilarGroupKey?>(null) }
    val screenScope = rememberCoroutineScope()
    var slideshowSource by remember { mutableStateOf<SlideshowSource?>(null) }
    var currentPerson by remember { mutableStateOf<PersonCluster?>(null) }
    var currentCollection by remember { mutableStateOf<ArchiveCollection?>(null) }
    var collectionMedia by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var collectionTimeline by remember { mutableStateOf<List<MediaTimelineItem>>(emptyList()) }
    val collectionTimelineBuilder = remember { MediaTimelineBuilder() }
    var collectionHasMore by remember { mutableStateOf(false) }
    var collectionLoading by remember { mutableStateOf(false) }
    var selectedMedia by remember { mutableStateOf<MediaEntry?>(null) }
    var selectedMediaPositionMs by remember { mutableStateOf(0L) }
    var showCreateCollection by remember { mutableStateOf(false) }
    var collectionTarget by remember { mutableStateOf<MediaEntry?>(null) }
    var processingMode by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showMultiAdd by remember { mutableStateOf(false) }
    val contentFocus = remember { FocusRequester() }

    fun selectSection(target: ArchiveSection) {
        section = target
        currentPerson = null
        currentCollection = null
    }

    fun toggleSelect(entry: MediaEntry) {
        selectedUris = if (entry.uri in selectedUris) selectedUris - entry.uri else selectedUris + entry.uri
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedUris = emptySet()
    }

    fun startAutoClipForPerson(personId: Long) {
        clipViewModel.autoClipFromSource(
            ClipSource.search(SearchCriteria(personId = personId))
        )
        selectSection(ArchiveSection.Clip)
    }

    fun startAutoClipForMemories(year: Int) {
        clipViewModel.autoClipFromSource(ClipSource.memories(year))
        selectSection(ArchiveSection.Clip)
    }

    fun openClipFromSearch() {
        clipViewModel.useSource(ClipSource.search(state.searchCriteria))
        selectSection(ArchiveSection.Clip)
    }

    fun enterProcessingMode() {
        onStartHeavyProcessing()
        processingMode = true
    }

    fun startScanAndProcessingMode() {
        onStartScanAndProcessing()
        processingMode = true
    }

    fun stopProcessingMode() {
        processingMode = false
        onStopHeavyProcessing()
    }

    fun openMedia(entry: MediaEntry, positionMs: Long = 0L) {
        selectedMediaPositionMs = positionMs.coerceAtLeast(0L)
        selectedMedia = entry
    }

    fun startMemoriesSlideshow(year: Int) {
        val calendar = java.util.Calendar.getInstance()
        calendar.set(year, calendar.get(java.util.Calendar.MONTH), calendar.get(java.util.Calendar.DAY_OF_MONTH), 0, 0, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        val from = calendar.timeInMillis
        calendar.add(java.util.Calendar.DAY_OF_MONTH, 1)
        slideshowSource = SlideshowSource.search(
            SearchCriteria(dateFrom = from, dateUntil = calendar.timeInMillis, mediaType = "all")
        )
    }

    fun navigateToSection(target: String) {
        selectSection(ArchiveSection.fromKey(target))
    }

    var dismissedVersion by remember { mutableStateOf("") }
    if (state.updatePhase == "available" && !processingMode && !showSettings && slideshowSource == null &&
        dismissedVersion != state.updateVersionName) {
        AlertDialog(
            onDismissRequest = { dismissedVersion = state.updateVersionName },
            title = { Text("به‌روزرسانی آرشیو") },
            text = { Text(state.updateMessage) },
            confirmButton = {
                TextButton(onClick = {
                    dismissedVersion = state.updateVersionName
                    navigateToSection("settings")
                    onDownloadInstallUpdate()
                }) { Text("دانلود و نصب") }
            },
            dismissButton = {
                TextButton(onClick = { dismissedVersion = state.updateVersionName }) { Text("بعداً") }
            }
        )
    }
    LaunchedEffect(Unit) {
        if (state.updatePhase == "idle") onCheckAppUpdate()
    }
    LaunchedEffect(processingMode) {
        while (processingMode) {
            onRefreshProcessingProgress()
            delay(2_000)
        }
    }
    LaunchedEffect(currentCollection?.id) {
        val collectionId = currentCollection?.id
        if (collectionId == null) {
            collectionMedia = emptyList()
            collectionTimeline = emptyList()
            collectionHasMore = false
            collectionLoading = false
        } else {
            collectionLoading = true
            try {
                val page = loadCollection(collectionId, 0)
                val timeline = withContext(Dispatchers.Default) {
                    collectionTimelineBuilder.reset()
                    collectionTimelineBuilder.appendAll(page.entries)
                    collectionTimelineBuilder.snapshot()
                }
                collectionMedia = page.entries
                collectionTimeline = timeline
                collectionHasMore = page.hasMore
            } finally {
                collectionLoading = false
            }
        }
    }
    LaunchedEffect(showPeople, state.counts.pendingAnalysis) {
        if (showPeople) onOpenPeople()
    }
    LaunchedEffect(showSearch, state.counts.pendingAnalysis) {
        if (showSearch) onOpenSearch()
    }
    LaunchedEffect(state.peopleRevision, currentPerson?.id) {
        if (currentPerson != null && state.people.none { it.id == currentPerson?.id }) currentPerson = null
    }
    LaunchedEffect(section, currentCollection?.id, currentPerson?.id, state.isInitialLoading, state.media.isEmpty(), state.loadError) {
        if (state.isInitialLoading || selectedMedia != null) return@LaunchedEffect
        delay(220)
        runCatching { contentFocus.requestFocus() }
    }
    BackHandler(
        enabled = selectedMedia == null && (currentPerson != null || currentCollection != null || section != ArchiveSection.Gallery)
    ) {
        when {
            currentPerson != null -> currentPerson = null
            currentCollection != null -> currentCollection = null
            section != ArchiveSection.Gallery -> selectSection(ArchiveSection.Gallery)
        }
    }

    val topPendingSource = state.sourceProgress
        .filter { it.pendingCount > 0 }
        .maxByOrNull { it.pendingCount }
    val headerTitle: String
    val headerSubtitle: String
    when {
        section == ArchiveSection.Collections && currentCollection != null -> {
            headerTitle = currentCollection?.name.orEmpty()
            headerSubtitle = "${currentCollection?.itemCount ?: 0} فایل در این مجموعه"
        }
        section == ArchiveSection.People && currentPerson != null -> {
            val person = state.people.firstOrNull { it.id == currentPerson?.id } ?: currentPerson
            headerTitle = person?.name?.ifBlank { "گروه بی‌نام #${person.id}" }.orEmpty()
            headerSubtitle = "${person?.faceCount ?: 0} چهره · ${person?.reviewCount ?: 0} نیازمند بازبینی"
        }
        else -> {
            headerTitle = section.title
            headerSubtitle = when {
                !state.heavyProcessingEnabled &&
                    (state.counts.pendingScan + state.counts.pendingAnalysis) > 0 ->
                    "پردازش موقتاً متوقف است · برای ادامه «حالت پردازش» را انتخاب کن"
                state.scanningSourceLabel.isNotBlank() ->
                    "در حال فهرست‌سازی «${state.scanningSourceLabel}» · ${state.counts.pendingScan} پوشه مانده"
                state.counts.pendingAnalysis > 0 ->
                    "در حال آماده‌سازی آرشیو · ${state.counts.pendingAnalysis} فایل مانده" +
                        (topPendingSource?.let { " · بیشتر از «${it.label}»" } ?: "")
                else -> section.subtitle
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(listOf(AppBackgroundAlt, AppBackground, AppBackground)))
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            AppNavigationRail(
                selected = section,
                onSelect = ::selectSection,
                mediaCount = state.counts.media,
                pendingCount = state.counts.pendingScan + state.counts.pendingAnalysis,
                scanning = state.scanningSourceLabel.isNotBlank(),
                processingPaused = !state.heavyProcessingEnabled
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 26.dp, end = 32.dp, top = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                AppTopBar(
                    title = headerTitle,
                    subtitle = headerSubtitle,
                    pendingCount = state.counts.pendingScan + state.counts.pendingAnalysis,
                    scanning = state.scanningSourceLabel.isNotBlank()
                ) {
                    when (section) {
                        ArchiveSection.Gallery -> {
                            if (!canReadMedia) {
                                TvButton(
                                    text = "اجازهٔ دسترسی",
                                    onClick = onRequestMediaPermission,
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            }
                            if (state.counts.media > 0) {
                                TvButton(
                                    text = "نمایش اسلایدی",
                                    onClick = { slideshowSource = SlideshowSource.gallery() },
                                    style = TvButtonStyle.Secondary,
                                    dense = true
                                )
                            }
                            TvButton(
                                text = "افزودن پوشه",
                                onClick = onChooseFolder,
                                style = TvButtonStyle.Secondary,
                                dense = true
                            )
                            TvButton(
                                text = if (selectionMode) "لغو انتخاب" else "انتخاب چندتایی",
                                onClick = { if (selectionMode) exitSelectionMode() else selectionMode = true },
                                style = TvButtonStyle.Secondary,
                                dense = true
                            )
                            if (selectionMode && selectedUris.isNotEmpty()) {
                                TvButton(
                                    text = "افزودن ${selectedUris.size} به مجموعه",
                                    onClick = { showMultiAdd = true },
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            }
                            TvButton(
                                text = if (state.heavyProcessingEnabled) "حالت پردازش" else "شروع پردازش",
                                onClick = { enterProcessingMode() },
                                style = TvButtonStyle.Primary,
                                dense = true
                            )
                        }
                        ArchiveSection.Search -> {
                            TvButton(
                                text = if (selectionMode) "لغو انتخاب" else "انتخاب چندتایی",
                                onClick = { if (selectionMode) exitSelectionMode() else selectionMode = true },
                                style = TvButtonStyle.Secondary,
                                dense = true
                            )
                            if (selectionMode && selectedUris.isNotEmpty()) {
                                TvButton(
                                    text = "افزودن ${selectedUris.size} به مجموعه",
                                    onClick = { showMultiAdd = true },
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            }
                        }
                        ArchiveSection.Collections -> {
                            if (currentCollection == null) {
                                TvButton(
                                    text = "مجموعهٔ جدید",
                                    onClick = { showCreateCollection = true },
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            } else {
                                TvButton(
                                    text = "بازگشت",
                                    onClick = { currentCollection = null },
                                    style = TvButtonStyle.Secondary,
                                    dense = true
                                )
                                TvButton(
                                    text = "نمایش اسلایدی",
                                    onClick = { currentCollection?.let { slideshowSource = SlideshowSource.collection(it.id) } },
                                    enabled = (currentCollection?.itemCount ?: 0) > 0,
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            }
                        }
                        ArchiveSection.Places -> {
                            if (!canReadMediaLocation) {
                                TvButton(
                                    text = "اجازهٔ مکان عکس‌ها",
                                    onClick = onRequestMediaPermission,
                                    style = TvButtonStyle.Secondary,
                                    dense = true
                                )
                            }
                        }
                        ArchiveSection.People -> {
                            if (currentPerson != null) {
                                TvButton(
                                    text = "بازگشت به افراد",
                                    onClick = { currentPerson = null },
                                    style = TvButtonStyle.Secondary,
                                    dense = true
                                )
                                TvButton(
                                    text = "کلیپ خودکار",
                                    onClick = {
                                        currentPerson?.let { person -> startAutoClipForPerson(person.id) }
                                    },
                                    style = TvButtonStyle.Primary,
                                    dense = true
                                )
                            }
                        }
                        ArchiveSection.Memories -> {
                            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                            TvButton(
                                text = "کلیپ خودکار از سال پیش",
                                onClick = { startAutoClipForMemories(year - 1) },
                                style = TvButtonStyle.Secondary,
                                dense = true
                            )
                        }
                        else -> { }
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {

            when (section) {
                ArchiveSection.People -> if (currentPerson != null) {
                    val person = state.people.firstOrNull { it.id == currentPerson?.id } ?: currentPerson!!
                    PersonDetailView(
                        person = person,
                        people = state.people,
                        revision = state.peopleRevision,
                        loadFaces = loadPersonFaces,
                        onBack = { currentPerson = null },
                        onRename = onRenamePerson,
                        onMerge = onMergePeople,
                        onSplit = onSplitFaces,
                        onMove = onMoveFaces,
                        onReview = onReviewFaces
                    )
                } else {
                    PeopleView(
                        people = state.people,
                        hasMore = state.peopleHasMore,
                        pendingAnalysis = state.counts.pendingAnalysis,
                        onLoadMore = onLoadMorePeople,
                        onSelect = { currentPerson = it }
                    )
                }
                ArchiveSection.Search -> SearchView(
                    options = searchOptions,
                    criteria = searchCriteria,
                    results = searchResults,
                    hasMore = searchHasMore,
                    loading = searchLoading,
                    onSearch = onSearch,
                    onLoadMore = onLoadMoreSearch,
                    onOpen = { openMedia(it) },
                    onCorrectLabels = onCorrectLabels,
                    onStartSlideshow = { slideshowSource = SlideshowSource.search(searchCriteria) },
                    selectionMode = selectionMode,
                    selectedUris = selectedUris,
                    onToggleSelect = ::toggleSelect,
                    savedSearches = state.savedSearches,
                    onSaveSavedSearch = { name -> onSaveSavedSearch(name, searchCriteria) },
                    onDeleteSavedSearch = onDeleteSavedSearch,
                    onStartClip = ::openClipFromSearch
                )
                ArchiveSection.Scenes -> VideoScenesView(
                    progress = videoSceneProgress,
                    loadVideos = loadVideoSceneVideos,
                    loadScenes = loadVideoScenes,
                    onSetPaused = onSetVideoSceneProcessingPaused,
                    modalOpen = selectedMedia != null,
                    onOpenScene = { entry, positionMs -> openMedia(entry, positionMs) }
                )
                ArchiveSection.Similar -> SimilarMediaView(
                    progress = similarityProgress,
                    loadGroups = loadSimilarMediaGroups,
                    duplicateCleanup = duplicateCleanup,
                    eligibilityRevision = duplicateEligibilityRevision,
                    checkEligibility = checkDuplicateCleanupEligibility,
                    onPickBackupDestination = onPickDuplicateBackupDestination,
                    onPrepareCleanup = onPrepareDuplicateCleanup,
                    onConfirmCleanup = onConfirmDuplicateCleanup,
                    onDismissCleanup = onDismissDuplicateCleanup,
                    onOpen = { entry, positionMs -> openMedia(entry, positionMs) },
                    initialGroup = pendingSimilarKey,
                    onInitialHandled = { pendingSimilarKey = null }
                )
                ArchiveSection.Clip -> ClipSectionView(
                    clip = clipViewModel,
                    collections = state.collections,
                    onPickMusic = onPickClipMusic,
                    onPickDestination = onPickClipDestination
                )
                ArchiveSection.Backup -> BackupView(
                    backup = backupState,
                    restoreManifest = restoreManifest,
                    restoreSessions = restoreSessions,
                    restoreProgress = restoreProgress,
                    restoreMessage = restoreMessage,
                    backupVerification = backupVerification,
                    onPickDestination = onPickBackupDestination,
                    onStart = onStartBackup,
                    onCancel = onCancelBackup,
                    onClearSelection = onClearBackupSelection,
                    onToggleSelection = onToggleBackupSelection,
                    loadSelectionPage = loadBackupSelectionPage,
                    onPickRestoreSource = onPickRestoreSource,
                    onPickRestoreSession = onPickRestoreSession,
                    onDismissRestoreSessions = onDismissRestoreSessions,
                    onPickRestoreDestination = onPickRestoreDestination,
                    onRestore = onRestore,
                    onVerifyBackup = onVerifyBackup,
                    onRefresh = onRefreshBackup
                )
                ArchiveSection.Places -> PlacesView(
                    progress = placeProgress,
                    loadPlaces = loadPlaces,
                    loadPlaceMedia = loadPlaceMedia,
                    loadPlaceSuggestions = loadPlaceSuggestions,
                    onAcceptSuggestion = onAcceptPlaceSuggestion,
                    onDismissSuggestion = onDismissPlaceSuggestion,
                    onOpen = { entry -> openMedia(entry) },
                    onStarted = onOpenPlaces,
                    onRefresh = onRefreshPlaces
                )
                ArchiveSection.Settings -> SettingsView(
                    enabled = state.screensaverEnabled,
                    collectionId = state.screensaverCollectionId,
                    collections = state.collections,
                    onSetEnabled = onSetScreensaverEnabled,
                    onSetCollection = onSetScreensaverCollection,
                    autoBackupEnabled = state.autoBackupEnabled,
                    autoBackupIntervalDays = state.autoBackupIntervalDays,
                    backupDestinationSet = state.backup.destTreeUri.isNotBlank(),
                    onSetAutoBackup = onSetAutoBackup,
                    onSetAutoBackupInterval = onSetAutoBackupInterval,
                    updatePhase = state.updatePhase,
                    updateProgress = state.updateProgress,
                    updateVersionName = state.updateVersionName,
                    updateMessage = state.updateMessage,
                    onCheckUpdate = onCheckAppUpdate,
                    onDownloadInstallUpdate = onDownloadInstallUpdate
                )
                ArchiveSection.Arrange -> ArrangeView(
                    state = arrangeState,
                    treeSources = state.treeSources,
                    onBuild = onBuildArrangePlan,
                    onDiscard = onDiscardArrangePlan,
                    loadPreview = loadArrangePreview,
                    onOpened = onOpenArrange,
                    onConfirm = onConfirmArrange,
                    onResumeRun = onResumeArrange,
                    onRefresh = onRefreshArrange,
                    loadMoveErrors = loadArrangeMoveErrors
                )
                ArchiveSection.History -> CleanupHistoryView(
                    loadRuns = loadCleanupRuns,
                    loadRunFiles = loadCleanupRunFiles,
                    onOpened = onOpenCleanupHistory
                )
                ArchiveSection.Files -> FileManagerView(treeSources = state.treeSources)
                ArchiveSection.Dashboard -> DashboardView(
                    counts = state.counts,
                    videoSceneProgress = state.videoSceneProgress,
                    similarityProgress = state.similarityProgress,
                    backup = state.backup,
                    placeProgress = state.placeProgress,
                    arrangeState = arrangeState,
                    drives = state.dashboardDrives,
                    lastBackupAt = state.lastBackupAt,
                    lastVerifyAt = state.lastVerifyAt,
                    cleanupTotals = state.cleanupTotals,
                    onNavigate = ::navigateToSection
                )
                ArchiveSection.Favorites -> FavoritesView(
                    loadFavorites = loadFavorites,
                    favoriteCount = state.favoriteUris.size,
                    onOpen = { entry -> openMedia(entry) },
                    onStartSlideshow = { slideshowSource = SlideshowSource.favorites() }
                )
                ArchiveSection.Memories -> MemoriesView(
                    pendingCount = state.memoriesPending,
                    loadYears = loadMemoryYears,
                    loadYearMedia = loadMemoryMedia,
                    onOpen = { entry -> openMedia(entry) },
                    onStartSlideshow = { year -> startMemoriesSlideshow(year) },
                    onStarted = onOpenMemories,
                    onRefresh = onRefreshMemories
                )
                ArchiveSection.Cameras -> CameraView(
                    pendingCount = state.camerasPending,
                    loadGroups = loadCameraGroups,
                    loadCameraMedia = loadCameraMedia,
                    onOpen = { entry -> openMedia(entry) },
                    onStarted = onOpenCameras,
                    onRefresh = onRefreshCameras
                )
                ArchiveSection.Collections -> {
                    if (currentCollection == null) {
                        CollectionsView(
                            collections = state.collections,
                            onSelect = { collection -> currentCollection = collection },
                            onCreate = { showCreateCollection = true },
                            focusRequester = contentFocus
                        )
                    } else if (collectionLoading && collectionMedia.isEmpty()) {
                        SectionLoadingState("در حال باز کردن مجموعه…")
                    } else if (collectionMedia.isEmpty()) {
                        EmptySectionState(
                            title = "این مجموعه هنوز رسانه‌ای ندارد",
                            message = "از جزئیات هر عکس یا ویدیو، آن را به این مجموعه اضافه کن."
                        )
                    } else {
                        val collectionId = currentCollection?.id
                        MediaTimeline(
                            timelineItems = collectionTimeline,
                            hasMore = collectionHasMore,
                            listKey = collectionId,
                            onLoadMore = {
                                if (collectionId != null) {
                                    val page = loadCollection(collectionId, collectionMedia.size)
                                    val newMedia = collectionMedia + page.entries
                                    val newTimeline = withContext(Dispatchers.Default) {
                                        collectionTimelineBuilder.appendAll(page.entries)
                                        collectionTimelineBuilder.snapshot()
                                    }
                                    collectionMedia = newMedia
                                    collectionTimeline = newTimeline
                                    collectionHasMore = page.hasMore
                                }
                            },
                            onOpen = { openMedia(it) },
                            firstItemFocusRequester = contentFocus
                        )
                    }
                }
                ArchiveSection.Gallery -> when {
                    state.isInitialLoading && state.media.isEmpty() -> GalleryLoadingState()
                    state.loadError.isNotBlank() && state.media.isEmpty() -> GalleryErrorState(
                        message = state.loadError,
                        onRetry = onRefresh,
                        focusRequester = contentFocus
                    )
                    state.media.isEmpty() -> GalleryOnboardingState(
                        canReadMedia = canReadMedia,
                        canReadMediaLocation = canReadMediaLocation,
                        counts = state.counts,
                        scanning = state.scanningSourceLabel.isNotBlank(),
                        onRequestPermission = onRequestMediaPermission,
                        onChooseFolder = onChooseFolder,
                        onStartScanAndProcess = { startScanAndProcessingMode() },
                        onRefresh = onRefresh,
                        focusRequester = contentFocus
                    )
                    else -> MediaTimeline(
                        timelineItems = state.mediaTimeline,
                        hasMore = state.mediaHasMore,
                        listKey = null,
                        onLoadMore = onLoadMoreMedia,
                        onOpen = { openMedia(it) },
                        firstItemFocusRequester = contentFocus,
                        selectionMode = selectionMode,
                        selectedUris = selectedUris,
                        onToggleSelect = ::toggleSelect
                    )
                }
            }
                }
            }
        }
    }

    if (showCreateCollection) {
        CreateCollectionDialog(
            onDismiss = { showCreateCollection = false },
            onCreate = { name ->
                onCreateCollection(name)
                showCreateCollection = false
            }
        )
    }

    selectedMedia?.let { entry ->
        var manualTagRevision by remember(entry.uri) { mutableStateOf(0) }
        val manualLabels by produceState<List<String>>(initialValue = emptyList(), entry.uri, manualTagRevision) {
            value = loadManualTags(entry.uri)
        }
        var similarLookupBusy by remember(entry.uri) { mutableStateOf(false) }
        var similarLookupMessage by remember(entry.uri) { mutableStateOf("") }
        MediaDetailDialog(
            entry = entry,
            collections = state.collections,
            initialPositionMs = selectedMediaPositionMs,
            sensitive = entry.uri in state.sensitiveUris,
            onDismiss = {
                selectedMedia = null
                selectedMediaPositionMs = 0L
            },
            onAddToCollection = { collectionTarget = entry },
            onToggleSensitive = { sensitive ->
                onToggleMediaSensitive(entry.uri, sensitive)
            },
            favorite = entry.uri in state.favoriteUris,
            onToggleFavorite = { favorite ->
                onToggleMediaFavorite(entry.uri, favorite)
            },
            manualLabels = manualLabels,
            loadLocation = loadMediaLocation,
            onAddManualTag = { label ->
                onAddManualTag(entry.uri, label)
                manualTagRevision += 1
            },
            onRemoveManualTag = { label ->
                onRemoveManualTag(entry.uri, label)
                manualTagRevision += 1
            },
            similarLookupBusy = similarLookupBusy,
            similarLookupMessage = similarLookupMessage,
            onFindSimilar = {
                if (!similarLookupBusy) {
                    similarLookupBusy = true
                    similarLookupMessage = ""
                    screenScope.launch {
                        try {
                            val key = loadSimilarGroupKey(entry.uri)
                            if (key == null) {
                                similarLookupMessage = "گروه مشابه‌ای برای این رسانه ثبت نشده است؛ پس از تحلیل دوباره امتحان کن."
                            } else {
                                pendingSimilarKey = key
                                selectedMedia = null
                                selectedMediaPositionMs = 0L
                                selectSection(ArchiveSection.Similar)
                            }
                        } finally {
                            similarLookupBusy = false
                        }
                    }
                }
            }
        )
    }

    collectionTarget?.let { entry ->
        AddToCollectionDialog(
            collections = state.collections,
            onDismiss = { collectionTarget = null },
            onSelect = { id ->
                onAddToCollection(id, entry.uri)
                collectionTarget = null
            }
        )
    }

    if (showMultiAdd) {
        AddManyToCollectionDialog(
            collections = state.collections,
            count = selectedUris.size,
            onDismiss = { showMultiAdd = false },
            onSelect = { id ->
                onAddManyToCollection(id, selectedUris.toList())
                showMultiAdd = false
                exitSelectionMode()
            }
        )
    }

    slideshowSource?.let { source ->
        SlideshowDialog(
            source = source,
            loadPage = loadSlideshowPage,
            loadState = loadSlideshowState,
            findPosition = findSlideshowPosition,
            saveState = saveSlideshowState,
            onDismiss = { slideshowSource = null }
        )
    }

    if (processingMode) {
        ProcessingModeOverlay(
            state = state,
            onStop = { stopProcessingMode() },
            onContinueInBackground = { processingMode = false }
        )
    }
}

private enum class ArchiveSection(
    val key: String,
    val label: String,
    val title: String,
    val subtitle: String,
    val glyph: NavGlyphKind
) {
    Gallery("gallery", "گالری", "گالری رسانه‌ها", "همهٔ عکس‌ها و ویدیوها در خط زمانی", NavGlyphKind.Gallery),
    Search("search", "جست‌وجو", "جست‌وجوی هوشمند", "بر اساس نام، فرد، برچسب، تاریخ و نوع", NavGlyphKind.Search),
    Collections("collections", "مجموعه‌ها", "مجموعه‌ها", "آلبوم‌های شخصی و نمایش اسلایدی", NavGlyphKind.Collections),
    People("people", "افراد", "افراد", "گروه‌بندی و نام‌گذاری چهره‌ها", NavGlyphKind.People),
    Favorites("favorites", "علاقه‌مندی‌ها", "علاقه‌مندی‌ها", "لحظه‌های برگزیدهٔ تو", NavGlyphKind.Favorites),
    Memories("memories", "خاطرات", "خاطرات", "روزهای به‌یادماندنی سال‌های گذشته", NavGlyphKind.Memories),
    Cameras("cameras", "دوربین‌ها", "دوربین‌ها", "رسانه‌ها به تفکیک دستگاه", NavGlyphKind.Cameras),
    Places("places", "مکان‌ها", "مکان‌ها", "مرور لحظه‌ها بر اساس موقعیت", NavGlyphKind.Places),
    Scenes("scenes", "صحنه‌های ویدیو", "صحنه‌های ویدیو", "لحظه‌های کلیدی ویدیوها", NavGlyphKind.Scenes),
    Similar("similar", "تکراری و مشابه", "تکراری و مشابه", "یافتن کپی‌ها و لحظه‌های مشابه", NavGlyphKind.Similar),
    Clip("clip", "کلیپ", "استودیو کلیپ", "کلیپ سینمایی با ریتم آهنگ", NavGlyphKind.Clip),
    Files("files", "فایل‌ها", "پوشه‌ها و فایل‌ها", "مرور منبع‌های ذخیره‌سازی", NavGlyphKind.Files),
    Arrange("arrange", "چینش", "چینش خودکار", "مرتب‌سازی فایل‌ها در پوشه‌ها", NavGlyphKind.Arrange),
    Backup("backup", "پشتیبان", "پشتیبان و بازیابی", "پشتیبان‌گیری روی USB و بررسی سلامت", NavGlyphKind.Backup),
    Dashboard("dashboard", "داشبورد", "داشبورد آرشیو", "نگاه کلی به وضعیت آرشیو", NavGlyphKind.Dashboard),
    History("history", "تاریخچهٔ پاک‌سازی", "تاریخچهٔ پاک‌سازی", "گزارش حذف‌های امن انجام‌شده", NavGlyphKind.History),
    Settings("settings", "تنظیمات", "تنظیمات", "نمایش‌آور، پشتیبان خودکار و به‌روزرسانی", NavGlyphKind.Settings);

    companion object {
        fun fromKey(key: String?): ArchiveSection =
            entries.firstOrNull { it.key == key } ?: Gallery
    }
}

@Composable
private fun ProcessingModeOverlay(
    state: ArchiveUiState,
    onStop: () -> Unit,
    onContinueInBackground: () -> Unit
) {
    val view = LocalView.current
    val stopFocus = remember { FocusRequester() }
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(Unit) {
        delay(180)
        runCatching { stopFocus.requestFocus() }
    }
    val pendingScan = state.counts.pendingScan
    val pendingAnalysis = state.counts.pendingAnalysis
    val scanning = state.scanningSourceLabel.isNotBlank()
    val hasPending = scanning || pendingScan > 0 || pendingAnalysis > 0
    Dialog(
        onDismissRequest = { },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF07101D), AppBackground, Color(0xFF04070C))
                    )
                )
                .padding(horizontal = 32.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            AppCard(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                borderColor = AppAccent.copy(alpha = 0.35f),
                background = Brush.verticalGradient(listOf(AppSurface, AppBackgroundAlt))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 30.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = AppAccent,
                            strokeWidth = 4.dp,
                            trackColor = AppBorder,
                            modifier = Modifier.size(84.dp)
                        )
                        Image(
                            painter = painterResource(R.drawable.ic_archive),
                            contentDescription = null,
                            colorFilter = ColorFilter.tint(AppAccent),
                            modifier = Modifier.size(34.dp),
                            contentScale = ContentScale.Fit
                        )
                    }
                    Text(
                        text = "نرم‌افزار در حال پردازش است",
                        color = AppText,
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "برای اینکه اسکن و تحلیل با تمام سرعت انجام شود، بخش‌های برنامه موقتاً قفل شده‌اند و تمام توان پردازنده و حافظهٔ دستگاه به پردازش اختصاص می‌یابد؛ برنامه‌های بیکار به‌تدریج از حافظه بیرون می‌روند.",
                        color = AppMuted,
                        fontSize = 14.sp,
                        lineHeight = 22.sp,
                        textAlign = TextAlign.Center
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatusPill(
                            text = "${toPersianDigits(state.counts.media.toString())} رسانه",
                            dotColor = AppAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (pendingAnalysis > 0) {
                                "${toPersianDigits(pendingAnalysis.toString())} در صف تحلیل"
                            } else {
                                "تحلیل کامل"
                            },
                            dotColor = if (pendingAnalysis > 0) AppGold else AppAccent,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = if (pendingScan > 0) {
                                "${toPersianDigits(pendingScan.toString())} منبع در صف اسکن"
                            } else {
                                "اسکن کامل"
                            },
                            dotColor = if (pendingScan > 0) AppGold else AppAccent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StatusPill(
                            text = "${toPersianDigits(state.counts.faces.toString())} چهرهٔ شناسایی‌شده",
                            dotColor = if (state.counts.faces > 0) AppAccent else AppMuted,
                            modifier = Modifier.weight(1f)
                        )
                        StatusPill(
                            text = "${toPersianDigits(state.counts.people.toString())} گروه افراد",
                            dotColor = if (state.counts.people > 0) AppAccent else AppMuted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    when {
                        scanning -> Text(
                            text = "در حال فهرست‌سازی «${state.scanningSourceLabel}» · ${toPersianDigits(pendingScan.toString())} پوشه مانده" +
                                if (state.counts.faces > 0) {
                                    " · ${toPersianDigits(state.counts.faces.toString())} چهره تا این لحظه"
                                } else {
                                    ""
                                },
                            color = AppAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                        hasPending -> Text(
                            text = if (state.counts.faces > 0) {
                                "پردازش ادامه دارد؛ ${toPersianDigits(state.counts.faces.toString())} چهره شناسایی شده و بخش «افراد» به‌تدریج پر می‌شود."
                            } else {
                                "پردازش در پس‌زمینه ادامه دارد؛ چهره‌ها و برچسب‌ها به‌تدریج آماده می‌شوند."
                            },
                            color = AppMuted,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center
                        )
                        else -> Text(
                            text = "همهٔ کارهای سنگین تمام شده‌اند؛ می‌توانید از حالت پردازش خارج شوید.",
                            color = AppAccent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TvButton(
                            text = "توقف پردازش و خروج",
                            onClick = onStop,
                            style = TvButtonStyle.Primary,
                            focusRequester = stopFocus,
                            modifier = Modifier.weight(1f)
                        )
                        TvButton(
                            text = "خروج و ادامه در پس‌زمینه",
                            onClick = onContinueInBackground,
                            style = TvButtonStyle.Secondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Text(
                        text = "با «توقف پردازش» کارهای سنگین کاملاً متوقف می‌شوند تا هنگام استفاده از برنامه، سرعت دستگاه حفظ شود.",
                        color = AppMuted.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun AppNavigationRail(
    selected: ArchiveSection,
    onSelect: (ArchiveSection) -> Unit,
    mediaCount: Int,
    pendingCount: Int,
    scanning: Boolean,
    processingPaused: Boolean
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected) {
        val index = ArchiveSection.entries.indexOf(selected)
        if (index >= 0) runCatching { listState.animateScrollToItem(index) }
    }
    Column(
        modifier = Modifier
            .width(212.dp)
            .fillMaxHeight()
            .background(Brush.verticalGradient(listOf(AppSurface.copy(alpha = 0.96f), AppBackgroundAlt.copy(alpha = 0.98f))))
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(Brush.linearGradient(listOf(AppAccent, AppAccentBlue))),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_archive),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(AppBackground),
                    modifier = Modifier.size(24.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Column {
                Text("آرشیو هوشمند", color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text("عکس و ویدیو", color = AppMuted, fontSize = 11.sp, maxLines = 1)
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(AppSurfaceRaised.copy(alpha = 0.55f))
                .border(1.dp, AppBorder.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (scanning || pendingCount > 0) AppGold else AppAccent)
                )
                Text("$mediaCount رسانه", color = AppText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                text = when {
                    scanning -> "در حال فهرست‌سازی…"
                    processingPaused && pendingCount > 0 -> "پردازش موقتاً متوقف است"
                    pendingCount > 0 -> "$pendingCount مورد در صف تحلیل"
                    else -> "محلی و خصوصی"
                },
                color = if (pendingCount > 0 || scanning) AppGold else AppMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(3.dp),
            contentPadding = PaddingValues(vertical = 2.dp)
        ) {
            items(ArchiveSection.entries.toList(), key = { it.key }) { item ->
                AppNavItem(item = item, selected = item == selected, onClick = { onSelect(item) })
            }
        }
        Text(
            text = "همه‌چیز روی همین دستگاه می‌ماند",
            color = AppMuted.copy(alpha = 0.8f),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
    }
}

@Composable
private fun AppNavItem(item: ArchiveSection, selected: Boolean, onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(targetValue = if (focused) 1.035f else 1f, label = "navItemScale")
    val shape = RoundedCornerShape(12.dp)
    val contentColor = when {
        selected -> AppAccent
        focused -> AppText
        else -> AppMuted
    }
    val background = when {
        selected -> Brush.horizontalGradient(listOf(AppAccent.copy(alpha = 0.2f), AppAccentBlue.copy(alpha = 0.06f)))
        focused -> Brush.horizontalGradient(listOf(AppSurfaceRaised, AppSurface.copy(alpha = 0.8f)))
        else -> Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background, shape)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) AppAccent else Color.Transparent,
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AppAccent)
            )
        }
        NavGlyph(kind = item.glyph, color = contentColor, size = 18.dp)
        Text(
            text = item.label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun AppTopBar(
    title: String,
    subtitle: String,
    pendingCount: Int,
    scanning: Boolean,
    actions: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(AppSurface.copy(alpha = 0.9f))
            .border(1.dp, AppBorder.copy(alpha = 0.75f), RoundedCornerShape(20.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = AppText,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = AppMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (scanning || pendingCount > 0) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .padding(top = 5.dp)
                        .width(200.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50)),
                    color = AppAccent,
                    trackColor = AppBorder
                )
            }
        }
        if (pendingCount > 0) {
            StatusPill(text = "در صف: $pendingCount", dotColor = AppGold)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions
        )
    }
}

@Composable
private fun GalleryLoadingState() {
    val transition = rememberInfiniteTransition(label = "galleryLoading")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(animation = tween(900), repeatMode = RepeatMode.Reverse),
        label = "pulse"
    )
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp, modifier = Modifier.size(22.dp))
            Text("در حال آماده‌سازی آرشیو…", color = AppText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        repeat(2) { block ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .width(150.dp)
                        .height(20.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AppSurfaceRaised.copy(alpha = pulse))
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(4) { index ->
                        val tint = if ((block + index) % 2 == 0) AppSurfaceRaised else AppSurface
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(116.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(tint.copy(alpha = pulse))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryErrorState(
    message: String,
    onRetry: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    AppCard(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AppDanger.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text("!", color = AppDanger, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Text("بارگذاری آرشیو انجام نشد", color = AppText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                text = message.ifBlank { "خطای نامشخص در خواندن پایگاه داده" },
                color = AppMuted,
                fontSize = 14.sp,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            TvButton(text = "تلاش دوباره", onClick = onRetry, focusRequester = focusRequester)
        }
    }
}

@Composable
private fun GalleryOnboardingState(
    canReadMedia: Boolean,
    canReadMediaLocation: Boolean,
    counts: ArchiveCounts,
    scanning: Boolean,
    onRequestPermission: () -> Unit,
    onChooseFolder: () -> Unit,
    onStartScanAndProcess: () -> Unit,
    onRefresh: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    AppCard(
        modifier = Modifier.fillMaxSize(),
        shape = RoundedCornerShape(24.dp),
        background = Brush.linearGradient(listOf(AppSurface, AppBackgroundAlt))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(AppAccent, AppAccentBlue))),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_archive),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(AppBackground),
                        modifier = Modifier.size(36.dp),
                        contentScale = ContentScale.Fit
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("آرشیو رسانه‌هایت را زنده کن", color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "عکس‌ها و ویدیوهای دستگاه و USB را محلی و خصوصی مرتب کن؛ تحلیل چهره، جست‌وجو و صحنه‌های ویدیو خودکار انجام می‌شود.",
                        color = AppMuted,
                        fontSize = 14.sp,
                        lineHeight = 21.sp
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FeaturePill(text = "چهره‌ها و افراد", dotColor = AppAccent, modifier = Modifier.weight(1f))
                FeaturePill(text = "جست‌وجوی هوشمند", dotColor = AppAccentBlue, modifier = Modifier.weight(1f))
                FeaturePill(text = "صحنه‌های ویدیو", dotColor = AppGold, modifier = Modifier.weight(1f))
                FeaturePill(text = "پشتیبان USB", dotColor = AppAccent, modifier = Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OnboardingStep(
                    modifier = Modifier.weight(1f),
                    number = "۱",
                    title = if (canReadMedia) "دسترسی آماده است" else "اجازهٔ دسترسی",
                    body = if (canReadMedia) {
                        "دسترسی به رسانه‌ها فعال است؛ می‌توانی همین حالا فهرست‌سازی را شروع کنی."
                    } else {
                        "به عکس‌ها و ویدیوها اجازه بده یا پوشهٔ USB را انتخاب کن."
                    }
                )
                OnboardingStep(
                    modifier = Modifier.weight(1f),
                    number = "۲",
                    title = "اسکن خودکار",
                    body = "فهرست‌سازی و تحلیل چهره و برچسب در پس‌زمینه ادامه پیدا می‌کند."
                )
                OnboardingStep(
                    modifier = Modifier.weight(1f),
                    number = "۳",
                    title = "مرور و جست‌وجو",
                    body = "در خط زمانی، مجموعه‌ها، افراد، مکان‌ها و صحنه‌های ویدیو بگرد."
                )
            }
            if (counts.media > 0) {
                Text(
                    text = "${counts.media} رسانه پیدا شده؛ نمایش در جریان است…",
                    color = AppAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    !canReadMedia -> TvButton(
                        text = "اجازهٔ دسترسی به رسانه‌ها",
                        onClick = onRequestPermission,
                        focusRequester = focusRequester
                    )
                    else -> TvButton(
                        text = if (scanning || counts.pendingScan > 0) "ادامهٔ فهرست‌سازی و پردازش" else "شروع فهرست‌سازی و پردازش",
                        onClick = onStartScanAndProcess,
                        focusRequester = focusRequester
                    )
                }
                TvButton(
                    text = "افزودن پوشه یا USB",
                    onClick = onChooseFolder,
                    style = TvButtonStyle.Secondary
                )
                TvButton(
                    text = "بازخوانی",
                    onClick = onRefresh,
                    style = TvButtonStyle.Ghost
                )
            }
            if (canReadMedia && !canReadMediaLocation) {
                Text(
                    text = "نمایش مکان عکس‌ها پس از فعال‌کردن اجازهٔ مکان رسانه‌ها در دسترس می‌شود.",
                    color = AppMuted,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun FeaturePill(text: String, dotColor: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(AppBackgroundAlt.copy(alpha = 0.65f))
            .border(1.dp, AppBorder.copy(alpha = 0.8f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = text,
            color = AppText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OnboardingStep(modifier: Modifier = Modifier, number: String, title: String, body: String) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(AppBackgroundAlt.copy(alpha = 0.6f))
            .border(1.dp, AppBorder.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(AppAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(number, color = AppAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Text(
                text = title,
                color = AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(text = body, color = AppMuted, fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
private fun SectionLoadingState(message: String) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(12.dp))
        Text(message, color = AppMuted, fontSize = 16.sp)
    }
}

@Composable
private fun EmptySectionState(title: String, message: String) {
    AppCard(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(AppAccentBlue.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                NavGlyph(kind = NavGlyphKind.Gallery, color = AppAccentBlue, size = 26.dp)
            }
            Spacer(Modifier.height(14.dp))
            Text(title, color = AppText, fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(message, color = AppMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun CollectionsView(
    collections: List<ArchiveCollection>,
    onSelect: (ArchiveCollection) -> Unit,
    onCreate: () -> Unit,
    focusRequester: FocusRequester? = null
) {
    if (collections.isEmpty()) {
        AppCard(modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(24.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    NavGlyph(kind = NavGlyphKind.Collections, color = AppAccent, size = 30.dp)
                }
                Spacer(Modifier.height(14.dp))
                Text("هنوز مجموعه‌ای نساخته‌ای", color = AppText, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "مجموعه‌ها آلبوم‌های شخصی تو هستند؛ از جزئیات هر عکس یا ویدیو آن را به یک مجموعه اضافه کن.",
                    color = AppMuted,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                TvButton(text = "ساخت مجموعهٔ جدید", onClick = onCreate, focusRequester = focusRequester)
            }
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 190.dp),
        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        itemsIndexed(collections, key = { _, collection -> collection.id }) { index, collection ->
            FocusCard(
                onClick = { onSelect(collection) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(132.dp)
                    .then(
                        if (index == 0 && focusRequester != null) Modifier.focusRequester(focusRequester)
                        else Modifier
                    )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppAccentBlue.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        NavGlyph(kind = NavGlyphKind.Collections, color = AppAccentBlue, size = 22.dp)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = collection.name,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = AppText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text("${collection.itemCount} فایل", color = AppMuted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaTimeline(
    timelineItems: List<MediaTimelineItem>,
    hasMore: Boolean,
    listKey: Long?,
    onLoadMore: suspend () -> Unit,
    onOpen: (MediaEntry) -> Unit,
    firstItemFocusRequester: FocusRequester? = null,
    selectionMode: Boolean = false,
    selectedUris: Set<String> = emptySet(),
    onToggleSelect: (MediaEntry) -> Unit = {}
) {
    val listState = rememberLazyListState()
    val firstRowKey = timelineItems.firstOrNull { it is MediaTimelineItem.Row }?.key
    LaunchedEffect(listKey) { listState.scrollToItem(0) }
    LaunchedEffect(listState, hasMore, listKey) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }.filter { (lastVisible, totalItems) ->
            totalItems > 0 && lastVisible >= totalItems - 6
        }.collect { onLoadMore() }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(timelineItems, key = { it.key }) { item ->
            when (item) {
                is MediaTimelineItem.MonthHeader -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(50))
                            .background(AppAccent)
                    )
                    Text(
                        text = item.label,
                        color = AppText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(1.dp)
                            .background(AppBorder.copy(alpha = 0.8f))
                    )
                }
                is MediaTimelineItem.Row -> LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                ) {
                    itemsIndexed(item.entries, key = { index, entry -> "gallery-$index-${entry.uri}" }) { index, entry ->
                        MediaCard(
                            entry = entry,
                            onClick = { if (selectionMode) onToggleSelect(entry) else onOpen(entry) },
                            focusRequester = if (item.key == firstRowKey && index == 0) firstItemFocusRequester else null,
                            selected = selectionMode && entry.uri in selectedUris,
                            selectionMode = selectionMode
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCard(
    entry: MediaEntry,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
    selected: Boolean = false,
    selectionMode: Boolean = false
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(targetValue = if (focused) 1.055f else 1f, label = "mediaCardScale")
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = Modifier
            .width(188.dp)
            .height(120.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(shape)
            .background(AppSurfaceRaised, shape)
            .border(
                width = if (focused || selected) 3.dp else 1.dp,
                color = when {
                    selected -> AppAccentBlue
                    focused -> AppAccent
                    else -> AppBorder.copy(alpha = 0.85f)
                },
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        MediaThumbnail(entry = entry, modifier = Modifier.fillMaxSize())
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(42.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color(0xCC02060D))
                    )
                )
        )
        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (selected) AppAccentBlue else Color(0x6602060D))
                    .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (entry.isVideo) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xCC0B1220))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (entry.durationMs > 0) formatDuration(entry.durationMs) else "ویدیو",
                        color = AppText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (entry.faceCount > 0) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xCC0B1220))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${entry.faceCount} چهره",
                        color = AppAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(targetValue = if (focused) 1.03f else 1f, label = "focusCardScale")
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(AppSurface, AppSurfaceAlt)), shape)
            .border(
                width = if (focused) 2.5.dp else 1.dp,
                color = if (focused) AppAccent else AppBorder,
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        content()
    }
}

@Composable
private fun MediaThumbnail(entry: MediaEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val model = remember(entry.uri, entry.isVideo) {
        thumbnailModel(context, entry.uri, entry.isVideo)
    }
    Box(
        modifier = modifier.background(Raised),
        contentAlignment = Alignment.Center
    ) {
        Text(if (entry.isVideo) "ویدیو" else "عکس", color = Muted, fontSize = 16.sp)
        AsyncImage(
            model = model,
            contentDescription = entry.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun CreateCollectionDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("مجموعهٔ تازه") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("نام مجموعه") },
                singleLine = true
            )
        },
        confirmButton = { TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text("ساختن") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("لغو") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

@Composable
private fun AddManyToCollectionDialog(
    collections: List<ArchiveCollection>,
    count: Int,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("افزودن $count رسانهٔ انتخابی به مجموعه") },
        text = {
            if (collections.isEmpty()) {
                Text("هنوز مجموعه‌ای ساخته نشده است.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(collections, key = { it.id }) { collection ->
                        OutlinedButton(onClick = { onSelect(collection.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(collection.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

@Composable
private fun AddToCollectionDialog(
    collections: List<ArchiveCollection>,
    onDismiss: () -> Unit,
    onSelect: (Long) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("افزودن به مجموعه") },
        text = {
            if (collections.isEmpty()) {
                Text("هنوز مجموعه‌ای ساخته نشده است.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(collections, key = { it.id }) { collection ->
                        OutlinedButton(onClick = { onSelect(collection.id) }, modifier = Modifier.fillMaxWidth()) {
                            Text(collection.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

private data class LocationUiState(
    val loading: Boolean,
    val location: MediaLocation?
)

@Composable
private fun MediaDetailDialog(
    entry: MediaEntry,
    collections: List<ArchiveCollection>,
    initialPositionMs: Long,
    sensitive: Boolean,
    favorite: Boolean,
    manualLabels: List<String>,
    loadLocation: suspend (String) -> MediaLocation?,
    similarLookupBusy: Boolean,
    similarLookupMessage: String,
    onDismiss: () -> Unit,
    onAddToCollection: () -> Unit,
    onToggleSensitive: (Boolean) -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onAddManualTag: (String) -> Unit,
    onRemoveManualTag: (String) -> Unit,
    onFindSimilar: () -> Unit
) {
    var showDetails by remember(entry.uri) { mutableStateOf(false) }
    val locationState by produceState<LocationUiState>(
        initialValue = LocationUiState(loading = true, location = null),
        entry.uri
    ) {
        val result = runCatching { loadLocation(entry.uri) }.getOrNull()
        value = LocationUiState(loading = false, location = result)
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
    ) {
        FullscreenWindowEffect()
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            if (entry.isVideo) {
                VideoPlayer(
                    uri = entry.uri,
                    initialPositionMs = initialPositionMs,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                FullscreenPhoto(entry = entry, modifier = Modifier.fillMaxSize())
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent)
                        )
                    )
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = entry.name,
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${if (entry.isVideo) "ویدیو" else "عکس"} · ${formatDate(entry.dateTaken)}",
                        color = Color.White.copy(alpha = 0.76f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OverlayActionButton(
                    text = if (showDetails) "بستن جزئیات" else "جزئیات",
                    onClick = { showDetails = !showDetails }
                )
                OverlayActionButton(text = "بستن", onClick = onDismiss)
            }

            if (showDetails) {
                MediaDetailsPanel(
                    entry = entry,
                    collections = collections,
                    sensitive = sensitive,
                    favorite = favorite,
                    manualLabels = manualLabels,
                    location = locationState.location,
                    locationLoading = locationState.loading,
                    similarLookupBusy = similarLookupBusy,
                    similarLookupMessage = similarLookupMessage,
                    onAddToCollection = onAddToCollection,
                    onToggleSensitive = onToggleSensitive,
                    onToggleFavorite = onToggleFavorite,
                    onAddManualTag = onAddManualTag,
                    onRemoveManualTag = onRemoveManualTag,
                    onFindSimilar = onFindSimilar,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(top = 82.dp, end = 8.dp, bottom = 10.dp)
                        .fillMaxHeight()
                        .width(370.dp)
                )
            }
        }
    }
}

@Composable
private fun OverlayActionButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Black.copy(alpha = 0.46f),
            contentColor = Color.White,
            disabledContentColor = Color.White.copy(alpha = 0.35f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.42f))
    ) {
        Text(text, fontSize = 15.sp)
    }
}

@Composable
private fun FullscreenPhoto(entry: MediaEntry, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current.density
    val decodeSize = remember(configuration.screenWidthDp, configuration.screenHeightDp, density) {
        val screenWidth = (configuration.screenWidthDp * density).roundToInt().coerceAtLeast(640)
        val screenHeight = (configuration.screenHeightDp * density).roundToInt().coerceAtLeast(360)
        val maxSide = maxOf(screenWidth, screenHeight)
        val factor = minOf(1.5f, 3072f / maxSide.toFloat())
        Size(
            (screenWidth * factor).roundToInt().coerceAtLeast(640),
            (screenHeight * factor).roundToInt().coerceAtLeast(360)
        )
    }
    val zoom = remember(entry.uri) { mutableStateOf(1f) }
    val offset = remember(entry.uri) { mutableStateOf(Offset.Zero) }
    val containerSize = remember(entry.uri) { mutableStateOf(IntSize.Zero) }

    fun clampOffset(candidate: Offset, zoomValue: Float): Offset {
        if (zoomValue <= 1f) return Offset.Zero
        val width = containerSize.value.width.toFloat()
        val height = containerSize.value.height.toFloat()
        if (width <= 0f || height <= 0f) return candidate
        val imageAspect = if (entry.width > 0 && entry.height > 0) {
            entry.width.toFloat() / entry.height.toFloat()
        } else {
            width / height
        }
        val baseWidth: Float
        val baseHeight: Float
        if (imageAspect > width / height) {
            baseWidth = width
            baseHeight = width / imageAspect
        } else {
            baseHeight = height
            baseWidth = height * imageAspect
        }
        val maxX = ((baseWidth * zoomValue - width) / 2f).coerceAtLeast(0f)
        val maxY = ((baseHeight * zoomValue - height) / 2f).coerceAtLeast(0f)
        return Offset(
            candidate.x.coerceIn(-maxX, maxX),
            candidate.y.coerceIn(-maxY, maxY)
        )
    }

    Box(
        modifier = modifier
            .background(Color.Black)
            .clipToBounds()
            .onSizeChanged { containerSize.value = it }
            .pointerInput(entry.uri) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    val newZoom = (zoom.value * gestureZoom).coerceIn(1f, 5f)
                    zoom.value = newZoom
                    offset.value = clampOffset(offset.value + pan, newZoom)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = remember(entry.uri, decodeSize) {
                ImageRequest.Builder(context)
                    .data(Uri.parse(entry.uri))
                    .size(decodeSize.width, decodeSize.height)
                    .crossfade(false)
                    .build()
            },
            contentDescription = entry.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(
                    scaleX = zoom.value,
                    scaleY = zoom.value,
                    translationX = offset.value.x,
                    translationY = offset.value.y
                )
        )
        Surface(
            color = Color.Black.copy(alpha = 0.62f),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 22.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OverlayActionButton(
                    text = "−",
                    enabled = zoom.value > 1.01f,
                    onClick = {
                        val newZoom = (zoom.value - 0.5f).coerceIn(1f, 5f)
                        zoom.value = newZoom
                        offset.value = clampOffset(offset.value, newZoom)
                    }
                )
                Text(
                    text = "${(zoom.value * 100f).roundToInt()}٪",
                    color = Color.White,
                    fontSize = 15.sp
                )
                OverlayActionButton(
                    text = "+",
                    enabled = zoom.value < 4.99f,
                    onClick = {
                        val newZoom = (zoom.value + 0.5f).coerceIn(1f, 5f)
                        zoom.value = newZoom
                        offset.value = clampOffset(offset.value, newZoom)
                    }
                )
                OverlayActionButton(
                    text = "اندازهٔ اصلی",
                    enabled = zoom.value > 1.01f || offset.value != Offset.Zero,
                    onClick = {
                        zoom.value = 1f
                        offset.value = Offset.Zero
                    }
                )
            }
        }
    }
}

@Composable
private fun MediaDetailsPanel(
    entry: MediaEntry,
    collections: List<ArchiveCollection>,
    sensitive: Boolean,
    favorite: Boolean,
    manualLabels: List<String>,
    location: MediaLocation?,
    locationLoading: Boolean,
    similarLookupBusy: Boolean,
    similarLookupMessage: String,
    onAddToCollection: () -> Unit,
    onToggleSensitive: (Boolean) -> Unit,
    onToggleFavorite: (Boolean) -> Unit,
    onAddManualTag: (String) -> Unit,
    onRemoveManualTag: (String) -> Unit,
    onFindSimilar: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = Panel,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("جزئیات", color = Gold, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
            DetailLine("تاریخ", formatDate(entry.dateTaken))
            DetailLine("نوع", if (entry.isVideo) "ویدیو" else "عکس")
            DetailLine("اندازه", formatBytes(entry.sizeBytes))
            if (entry.width > 0 && entry.height > 0) DetailLine("ابعاد", "${entry.width} × ${entry.height}")
            if (entry.durationMs > 0) DetailLine("مدت", formatDuration(entry.durationMs))
            Text("موقعیت مکانی", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            when {
                locationLoading -> Text("در حال یافتن موقعیت…", color = Muted, fontSize = 13.sp)
                location == null -> Text("مکانی در فرادادهٔ این فایل ثبت نشده است", color = Muted, fontSize = 13.sp)
                else -> {
                    if (location.name.isNotBlank()) DetailLine("مکان", location.name)
                    if (location.address.isNotBlank() && location.address != location.name) {
                        DetailLine("نشانی", location.address)
                    }
                    val latitude = location.latitude
                    val longitude = location.longitude
                    if (latitude != null && longitude != null) {
                        DetailLine("مختصات دقیق", formatPersianLatLng(latitude, longitude))
                    }
                    if (location.fromPlaceSuggestion) {
                        Text("این مکان به‌صورت پیشنهادی به عکس نسبت داده شده است", color = Muted, fontSize = 12.sp)
                    } else if (!location.precise) {
                        Text("نشانی دقیق‌تر پس از اتصال به اینترنت نمایش داده می‌شود", color = Muted, fontSize = 12.sp)
                    }
                }
            }
            if (!entry.analyzed) {
                Text("تحلیل در صف پس‌زمینه است", color = Muted, fontSize = 15.sp)
            } else if (entry.analysisError.isNotBlank()) {
                Text("تحلیل این فایل انجام نشد", color = Gold, fontSize = 15.sp)
            } else {
                DetailLine("چهره‌ها", entry.faceCount.coerceAtLeast(0).toString())
                if (entry.labels.isNotEmpty()) {
                    Text("برچسب‌ها، دسته‌ها و مناسبت‌ها", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(entry.labels.joinToString("، "), color = Paper, fontSize = 15.sp)
                }
            }
            ManualTagsSection(
                labels = manualLabels,
                onAdd = onAddManualTag,
                onRemove = onRemoveManualTag
            )
            Button(onClick = onAddToCollection, enabled = collections.isNotEmpty()) {
                Text(if (collections.isEmpty()) "اول مجموعه بساز" else "افزودن به مجموعه")
            }
            OutlinedButton(onClick = { onToggleSensitive(!sensitive) }) {
                Text(if (sensitive) "حذف علامت حساس" else "علامت‌گذاری حساس")
            }
            if (sensitive) {
                Text(
                    "حساس: در نمایش‌آور بی‌استفاده نشان داده نمی‌شود",
                    color = Gold,
                    fontSize = 13.sp
                )
            }
            OutlinedButton(onClick = { onToggleFavorite(!favorite) }) {
                Text(if (favorite) "حذف از علاقه‌مندی‌ها" else "افزودن به علاقه‌مندی‌ها")
            }
            if (favorite) {
                Text(
                    "علاقه‌مندی: در بخش علاقه‌مندی‌ها و اسلایدی آن نشان داده می‌شود",
                    color = Mint,
                    fontSize = 13.sp
                )
            }
            OutlinedButton(onClick = onFindSimilar, enabled = !similarLookupBusy) {
                Text(if (similarLookupBusy) "در حال بررسی…" else "موارد مشابه این رسانه")
            }
            if (similarLookupMessage.isNotBlank()) {
                Text(similarLookupMessage, color = Gold, fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ManualTagsSection(
    labels: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var newLabel by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("برچسب‌های دستی", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (labels.isEmpty()) {
            Text("برچسب دستی‌ای ثبت نشده؛ یکی اضافه کن.", color = Muted, fontSize = 13.sp)
        } else {
            labels.forEach { label ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        label,
                        color = Paper,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onRemove(label) }) {
                        Text("حذف", fontSize = 13.sp)
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = newLabel,
                onValueChange = { newLabel = it },
                label = { Text("برچسب تازه") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    onAdd(newLabel)
                    newLabel = ""
                },
                enabled = newLabel.isNotBlank()
            ) {
                Text("افزودن")
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, fontSize = 14.sp)
        Text(value, color = Paper, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun VideoPlayer(uri: String, initialPositionMs: Long, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val player = remember(uri, initialPositionMs) {
        ExoPlayer.Builder(context)
            .setRenderersFactory(
                DefaultRenderersFactory(context).setEnableDecoderFallback(true)
            )
            .build().apply {
                setMediaItem(MediaItem.fromUri(Uri.parse(uri)))
                prepare()
                seekTo(initialPositionMs.coerceAtLeast(0L))
                playWhenReady = true
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    AndroidView(
        modifier = modifier.background(Color.Black),
        factory = { viewContext ->
            PlayerView(viewContext).apply {
                useController = true
                controllerShowTimeoutMs = 4500
                controllerAutoShow = true
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
                isFocusable = true
                isFocusableInTouchMode = true
            }
        },
        update = { it.player = player }
    )
}

private fun formatDate(time: Long): String = if (time <= 0L) "نامشخص" else
    SimpleDateFormat("yyyy/MM/dd · HH:mm", Locale.forLanguageTag("fa-IR")).format(Date(time))

private fun formatDuration(durationMs: Long): String {
    val totalSeconds = durationMs / 1000
    return "%d:%02d".format(Locale.ROOT, totalSeconds / 60, totalSeconds % 60)
}

private fun formatBytes(size: Long): String = when {
    size >= 1_000_000_000L -> "%.1f گیگابایت".format(Locale.ROOT, size / 1_000_000_000.0)
    size >= 1_000_000L -> "%.1f مگابایت".format(Locale.ROOT, size / 1_000_000.0)
    size >= 1_000L -> "%.0f کیلوبایت".format(Locale.ROOT, size / 1_000.0)
    else -> "$size بایت"
}

private fun formatSimilarity(confidence: Float): String =
    "${(confidence.coerceIn(0f, 1f) * 100f).roundToInt()}٪"



@Composable
private fun PeopleView(
    people: List<PersonCluster>,
    hasMore: Boolean,
    pendingAnalysis: Int,
    onLoadMore: suspend () -> Unit,
    onSelect: (PersonCluster) -> Unit
) {
    val gridState = rememberLazyGridState()
    LaunchedEffect(gridState, people.size, hasMore) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }.filter { (lastVisible, totalItems) -> totalItems > 0 && lastVisible >= totalItems - 5 }
            .collect { onLoadMore() }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = Panel, shape = RoundedCornerShape(12.dp)) {
            Text(
                "چهره‌ها بر پایهٔ ویژگی‌های صورت به‌طور خودکار گروه‌بندی می‌شوند و تصاویر با فاصلهٔ سنی با آستانهٔ محتاطانه تطبیق داده می‌شوند. نام‌گذاری، ادغام یا تفکیک شما در تحلیل دوباره محفوظ می‌ماند.",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                color = Muted,
                fontSize = 16.sp
            )
        }
        if (people.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (pendingAnalysis > 0) {
                        CircularProgressIndicator(color = AppAccent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                        Text(
                            "در حال تحلیل چهره‌ها و برچسب‌ها… ${toPersianDigits(pendingAnalysis.toString())} فایل در صف",
                            color = Paper,
                            fontSize = 20.sp
                        )
                        Text(
                            "چهره‌های شناسایی‌شده به‌تدریج اینجا گروه‌بندی می‌شوند.",
                            color = Muted,
                            fontSize = 15.sp
                        )
                    } else {
                        Text("هنوز چهره‌ای برای بازبینی پیدا نشده است", color = Muted, fontSize = 22.sp)
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(people, key = { it.id }) { person ->
                    FocusCard(onClick = { onSelect(person) }, modifier = Modifier.fillMaxWidth().height(204.dp)) {
                        Column {
                            if (person.preview != null) {
                                FaceThumbnail(person.preview, Modifier.fillMaxWidth().height(128.dp))
                            } else {
                                Box(Modifier.fillMaxWidth().height(128.dp).background(Raised))
                            }
                            Text(
                                text = person.name.ifBlank { "گروه بی‌نام #${person.id}" },
                                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp),
                                color = Paper,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${person.faceCount} چهره · ${person.reviewCount} نیازمند بازبینی",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                color = if (person.reviewCount > 0) Gold else Muted,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonDetailView(
    person: PersonCluster,
    people: List<PersonCluster>,
    revision: Int,
    loadFaces: suspend (Long, Int) -> PersonFacesPage,
    onBack: () -> Unit,
    onRename: (Long, String) -> Unit,
    onMerge: (Long, Long) -> Unit,
    onSplit: (List<Long>) -> Unit,
    onMove: (List<Long>, Long) -> Unit,
    onReview: (List<Long>) -> Unit
) {
    var faces by remember(person.id) { mutableStateOf<List<PersonFace>>(emptyList()) }
    var hasMore by remember(person.id) { mutableStateOf(false) }
    var selectedFaceIds by remember(person.id) { mutableStateOf<Set<Long>>(emptySet()) }
    var showRename by remember(person.id) { mutableStateOf(false) }
    var targetAction by remember(person.id) { mutableStateOf<String?>(null) }
    var loadingMore by remember(person.id) { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(person.id, revision) {
        val page = loadFaces(person.id, 0)
        faces = page.faces
        hasMore = page.hasMore
        selectedFaceIds = emptySet()
        gridState.scrollToItem(0)
    }
    LaunchedEffect(gridState, person.id, faces.size, hasMore) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }.filter { (lastVisible, totalItems) -> totalItems > 0 && lastVisible >= totalItems - 5 }
            .collect {
                if (!loadingMore) {
                    loadingMore = true
                    try {
                        val page = loadFaces(person.id, faces.size)
                        faces = faces + page.faces
                        hasMore = page.hasMore
                    } finally {
                        loadingMore = false
                    }
                }
            }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    person.name.ifBlank { "گروه بی‌نام #${person.id}" },
                    color = Paper,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = buildString {
                        append(person.faceCount).append(" چهره · ").append(person.reviewCount).append(" نیازمند بازبینی")
                        if (person.averageConfidence > 0.01f) {
                            append(" · شباهت میانگین ").append(formatSimilarity(person.averageConfidence))
                        }
                    },
                    color = Muted,
                    fontSize = 16.sp
                )
            }
            Text("${selectedFaceIds.size} انتخاب‌شده", color = Mint, fontSize = 17.sp)
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(onClick = { showRename = true }) { Text("نام‌گذاری") }
            OutlinedButton(onClick = { targetAction = "merge" }, enabled = people.any { it.id != person.id }) {
                Text("ادغام کل گروه")
            }
            OutlinedButton(onClick = { onSplit(selectedFaceIds.toList()) }, enabled = selectedFaceIds.isNotEmpty()) {
                Text("جداکردن انتخاب‌ها")
            }
            OutlinedButton(onClick = { targetAction = "move" }, enabled = selectedFaceIds.isNotEmpty() && people.any { it.id != person.id }) {
                Text("انتقال انتخاب‌ها")
            }
            OutlinedButton(onClick = { onReview(selectedFaceIds.toList()) }, enabled = selectedFaceIds.isNotEmpty()) {
                Text("تأیید انتخاب‌ها")
            }
            TextButton(onClick = { selectedFaceIds = faces.map { it.id }.toSet() }, enabled = faces.isNotEmpty()) {
                Text("انتخاب همه")
            }
            TextButton(onClick = { selectedFaceIds = emptySet() }, enabled = selectedFaceIds.isNotEmpty()) {
                Text("پاک‌کردن انتخاب")
            }
        }
        if (faces.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("چهره‌ای در این گروه نیست", color = Muted, fontSize = 20.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(faces, key = { it.id }) { face ->
                    FaceSelectionCard(
                        face = face,
                        selected = face.id in selectedFaceIds,
                        needsReview = !face.reviewed || person.name.isBlank(),
                        onClick = {
                            selectedFaceIds = if (face.id in selectedFaceIds) selectedFaceIds - face.id else selectedFaceIds + face.id
                        }
                    )
                }
            }
        }
    }

    if (showRename) {
        RenamePersonDialog(
            initialName = person.name,
            onDismiss = { showRename = false },
            onRename = { name ->
                onRename(person.id, name)
                showRename = false
            }
        )
    }

    targetAction?.let { action ->
        val targets = people.filter { it.id != person.id }
        AlertDialog(
            onDismissRequest = { targetAction = null },
            title = { Text(if (action == "merge") "ادغام در کدام گروه؟" else "انتقال به کدام گروه؟") },
            text = {
                if (targets.isEmpty()) {
                    Text("گروه دیگری برای انتخاب وجود ندارد.")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(targets, key = { it.id }) { target ->
                            OutlinedButton(
                                onClick = {
                                    if (action == "merge") {
                                        onMerge(person.id, target.id)
                                        onBack()
                                    } else {
                                        onMove(selectedFaceIds.toList(), target.id)
                                        selectedFaceIds = emptySet()
                                    }
                                    targetAction = null
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(target.name.ifBlank { "گروه بی‌نام #${target.id}" }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { targetAction = null }) { Text("لغو") } },
            containerColor = Panel,
            titleContentColor = Paper,
            textContentColor = Paper
        )
    }
}

@Composable
private fun FaceSelectionCard(
    face: PersonFace,
    selected: Boolean,
    needsReview: Boolean,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(184.dp).onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (selected || focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFF29434D)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
    ) {
        Column {
            FaceThumbnail(face, Modifier.fillMaxWidth().height(112.dp))
            Text(
                text = face.mediaName,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp),
                color = Paper,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = when {
                    selected -> "انتخاب‌شده"
                    face.confidence > 0.01f && needsReview ->
                        "بازبینی · شباهت ${formatSimilarity(face.confidence)}"
                    face.confidence > 0.01f ->
                        "بازبینی‌شده · شباهت ${formatSimilarity(face.confidence)}"
                    needsReview -> "نیازمند بازبینی"
                    else -> "بازبینی‌شده"
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                color = if (needsReview) Gold else Mint,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun FaceThumbnail(face: PersonFace, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, face.mediaUri, face.left, face.top, face.right, face.bottom) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val source = context.contentResolver.loadThumbnail(Uri.parse(face.mediaUri), Size(640, 480), null)
                val left = (face.left * source.width).toInt().coerceIn(0, source.width - 1)
                val top = (face.top * source.height).toInt().coerceIn(0, source.height - 1)
                val right = (face.right * source.width).toInt().coerceIn(left + 1, source.width)
                val bottom = (face.bottom * source.height).toInt().coerceIn(top + 1, source.height)
                val extraX = ((right - left) * 0.18f).toInt()
                val extraY = ((bottom - top) * 0.18f).toInt()
                val cropLeft = (left - extraX).coerceAtLeast(0)
                val cropTop = (top - extraY).coerceAtLeast(0)
                val cropRight = (right + extraX).coerceAtMost(source.width)
                val cropBottom = (bottom + extraY).coerceAtMost(source.height)
                Bitmap.createBitmap(source, cropLeft, cropTop, cropRight - cropLeft, cropBottom - cropTop)
            }.getOrNull()
        }
    }
    Box(modifier = modifier.background(Raised), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = face.mediaName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("چهره", color = Muted, fontSize = 16.sp)
        }
    }
}

@Composable
private fun RenamePersonDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("نام‌گذاری فرد") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("نام فرد") },
                singleLine = true
            )
        },
        confirmButton = { TextButton(onClick = { onRename(name) }, enabled = name.isNotBlank()) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("لغو") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}



@Composable
private fun SearchView(
    options: SearchOptions,
    criteria: SearchCriteria,
    results: List<SearchMediaResult>,
    hasMore: Boolean,
    loading: Boolean,
    onSearch: (SearchCriteria) -> Unit,
    onLoadMore: suspend () -> Unit,
    onOpen: (MediaEntry) -> Unit,
    onCorrectLabels: (String, Map<String, String?>) -> Unit,
    onStartSlideshow: () -> Unit,
    selectionMode: Boolean = false,
    selectedUris: Set<String> = emptySet(),
    onToggleSelect: (MediaEntry) -> Unit = {},
    savedSearches: List<SavedSearch> = emptyList(),
    onSaveSavedSearch: (String) -> Unit = {},
    onDeleteSavedSearch: (Long) -> Unit = {},
    onStartClip: () -> Unit = {}
) {
    var showPeoplePicker by remember { mutableStateOf(false) }
    var showLabelPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }
    var showSaveFilter by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<MediaEntry?>(null) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) { onSearch(criteria) }
    LaunchedEffect(criteria) { gridState.scrollToItem(0) }
    LaunchedEffect(gridState, results.size, hasMore, loading) {
        if (!hasMore || loading) return@LaunchedEffect
        snapshotFlow {
            val layout = gridState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }.filter { (lastVisible, totalItems) -> totalItems > 0 && lastVisible >= totalItems - 6 }
            .collect { onLoadMore() }
    }

    val selectedPerson = options.people.firstOrNull { it.id == criteria.personId }
    val selectedLabel = options.labels.firstOrNull { it.label == criteria.label }
    val selectedDate = options.dates.firstOrNull { it.key == criteria.dateKey }
        ?: options.dates.firstOrNull { it.key == "all" }
    val mediaTypeLabel = when (criteria.mediaType) {
        "image" -> "عکس"
        "video" -> "ویدیو"
        else -> "همهٔ رسانه‌ها"
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = criteria.query,
            onValueChange = { onSearch(criteria.copy(query = it)) },
            label = { Text("نام فایل، فرد یا برچسب") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        if (savedSearches.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("ذخیره‌شده:", color = Muted, fontSize = 13.sp)
                savedSearches.forEach { saved ->
                    OutlinedButton(onClick = { onSearch(saved.criteria) }) {
                        Text(saved.name, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = { onDeleteSavedSearch(savedSearches.first().id) }) {
                    Text("حذف قدیمی‌ترین", fontSize = 12.sp)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = { showPeoplePicker = true }) {
                Text(if (criteria.personId == null) "فرد: همه" else "فرد: ${selectedPerson?.name ?: criteria.personId}")
            }
            OutlinedButton(onClick = { showLabelPicker = true }) {
                Text(if (criteria.label == null) "برچسب: همه" else "برچسب: ${selectedLabel?.label ?: criteria.label}")
            }
            OutlinedButton(onClick = { showDatePicker = true }) {
                Text("تاریخ: ${selectedDate?.label ?: "همهٔ تاریخ‌ها"}")
            }
            OutlinedButton(onClick = { showTypePicker = true }) { Text("نوع: $mediaTypeLabel") }
            OutlinedButton(onClick = onStartSlideshow, enabled = results.isNotEmpty() && !loading) {
                Text("نمایش اسلایدی")
            }
            OutlinedButton(
                onClick = onStartClip,
                enabled = results.isNotEmpty() && !loading
            ) { Text("ساخت کلیپ از این نتیجه") }
            OutlinedButton(
                onClick = { showSaveFilter = true },
                enabled = criteria != SearchCriteria()
            ) { Text("ذخیرهٔ این فیلتر") }
            TextButton(
                onClick = { onSearch(SearchCriteria()) },
                enabled = criteria != SearchCriteria()
            ) { Text("پاک‌کردن فیلترها") }
        }
        Text(
            text = when {
                loading -> "در حال جست‌وجو…"
                results.isEmpty() -> "نتیجه‌ای پیدا نشد"
                else -> "${results.size} نتیجه${if (hasMore) " یا بیشتر" else ""}"
            },
            color = Muted,
            fontSize = 15.sp
        )
        if (results.isEmpty() && !loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("عبارت یا فیلتر دیگری را امتحان کن.", color = Muted, fontSize = 21.sp)
            }
        } else if (results.isNotEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(results, key = { index, result -> "search-$index-${result.entry.uri}" }) { _, result ->
                    SearchResultCard(
                        result = result,
                        onOpen = { if (selectionMode) onToggleSelect(result.entry) else onOpen(result.entry) },
                        onEditLabels = { editingEntry = result.entry },
                        selected = selectionMode && result.entry.uri in selectedUris,
                        selectionMode = selectionMode
                    )
                }
            }
        }
    }

    if (showPeoplePicker) {
        SearchOptionDialog(
            title = "فیلتر بر اساس فرد",
            options = listOf("all" to "همهٔ افراد") + options.people.map {
                it.id.toString() to "${it.name} · ${it.mediaCount} فایل"
            },
            selected = criteria.personId?.toString() ?: "all",
            onDismiss = { showPeoplePicker = false },
            onSelect = { selected ->
                onSearch(criteria.copy(personId = selected.toLongOrNull()))
                showPeoplePicker = false
            }
        )
    }
    if (showLabelPicker) {
        SearchOptionDialog(
            title = "فیلتر بر اساس شیء یا صحنه",
            options = listOf("filter:all" to "همهٔ برچسب‌ها") + options.labels.map {
                "label:${it.label}" to "${it.label} · ${it.mediaCount} فایل"
            },
            selected = criteria.label?.let { "label:$it" } ?: "filter:all",
            onDismiss = { showLabelPicker = false },
            onSelect = { selected ->
                onSearch(criteria.copy(label = selected.removePrefix("label:").takeUnless { selected == "filter:all" }))
                showLabelPicker = false
            }
        )
    }
    if (showDatePicker) {
        SearchOptionDialog(
            title = "فیلتر بر اساس تاریخ",
            options = options.dates.map { it.key to it.label },
            selected = selectedDate?.key ?: "all",
            onDismiss = { showDatePicker = false },
            onSelect = { selected ->
                val date = options.dates.firstOrNull { it.key == selected }
                onSearch(
                    criteria.copy(
                        dateKey = date?.key ?: "all",
                        dateFrom = date?.fromInclusive,
                        dateUntil = date?.untilExclusive
                    )
                )
                showDatePicker = false
            }
        )
    }
    if (showTypePicker) {
        SearchOptionDialog(
            title = "فیلتر بر اساس نوع رسانه",
            options = listOf("all" to "همهٔ رسانه‌ها", "image" to "عکس‌ها", "video" to "ویدیوها"),
            selected = criteria.mediaType,
            onDismiss = { showTypePicker = false },
            onSelect = { selected ->
                onSearch(criteria.copy(mediaType = selected))
                showTypePicker = false
            }
        )
    }
    editingEntry?.let { entry ->
        EditLabelsDialog(
            entry = entry,
            onDismiss = { editingEntry = null },
            onSave = { corrections ->
                onCorrectLabels(entry.uri, corrections)
                editingEntry = null
            }
        )
    }
    if (showSaveFilter) {
        var filterName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSaveFilter = false },
            title = { Text("ذخیرهٔ فیلتر جست‌وجو") },
            text = {
                OutlinedTextField(
                    value = filterName,
                    onValueChange = { filterName = it },
                    label = { Text("نام فیلتر") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveSavedSearch(filterName)
                        showSaveFilter = false
                    },
                    enabled = filterName.isNotBlank()
                ) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { showSaveFilter = false }) { Text("لغو") } }
        )
    }
}

@Composable
private fun SearchResultCard(
    result: SearchMediaResult,
    onOpen: () -> Unit,
    onEditLabels: () -> Unit,
    selected: Boolean = false,
    selectionMode: Boolean = false
) {
    FocusCard(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(296.dp)) {
        Column {
            Box {
                MediaThumbnail(result.entry, modifier = Modifier.fillMaxWidth().height(116.dp))
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(if (selected) AppAccentBlue else Color(0x6602060D))
                            .border(2.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Text("✓", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Text(
                result.entry.name,
                modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 7.dp),
                color = Paper,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val causes = buildList {
                if (result.matchedByFileName) add("نام فایل")
                if (result.matchedPeople.isNotEmpty()) add("فرد: ${result.matchedPeople.joinToString("، ")}")
                if (result.matchedTags.isNotEmpty()) add("برچسب مطابق: ${result.matchedTags.joinToString("، ")}")
            }
            Text(
                text = "تطبیق: ${causes.joinToString(" · ").ifBlank { "فیلترهای انتخاب‌شده" }}",
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                color = Gold,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (result.entry.labels.isEmpty()) "برچسبی ثبت نشده" else "برچسب‌ها: ${result.entry.labels.joinToString("، ")}",
                modifier = Modifier.padding(horizontal = 10.dp),
                color = Muted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            TextButton(onClick = onEditLabels, modifier = Modifier.padding(start = 4.dp)) {
                Text("اصلاح برچسب‌ها")
            }
        }
    }
}

@Composable
private fun SearchOptionDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit
) {
    var query by remember(title) { mutableStateOf("") }
    val visibleOptions = if (query.isBlank()) options else options.filter {
        it.second.contains(query, ignoreCase = true)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            if (options.isEmpty()) {
                Text("موردی برای انتخاب وجود ندارد.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (options.size > 8) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            label = { Text("جست‌وجوی گزینه‌ها") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(visibleOptions, key = { it.first }) { option ->
                            OutlinedButton(
                                onClick = { onSelect(option.first) },
                                modifier = Modifier.fillMaxWidth(),
                                border = if (option.first == selected) BorderStroke(2.dp, Mint) else null
                            ) {
                                Text(option.second, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}

@Composable
private fun EditLabelsDialog(
    entry: MediaEntry,
    onDismiss: () -> Unit,
    onSave: (Map<String, String?>) -> Unit
) {
    var corrections by remember(entry.uri, entry.labels) {
        mutableStateOf<Map<String, String?>>(entry.labels.associateWith { it })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اصلاح برچسب‌ها") },
        text = {
            if (entry.labels.isEmpty()) {
                Text("برای این فایل برچسبی ثبت نشده است.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 460.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(entry.labels, key = { it }) { label ->
                        var value by remember(entry.uri, label) { mutableStateOf(label) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = value,
                                onValueChange = {
                                    value = it
                                    corrections = corrections + (label to it)
                                },
                                label = { Text("برچسب") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    corrections = corrections + (label to if (corrections[label] == null) label else null)
                                }
                            ) {
                                Text(if (corrections[label] == null) "بازگردانی" else "حذف")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(corrections) },
                enabled = entry.labels.isNotEmpty()
            ) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("لغو") } },
        containerColor = Panel,
        titleContentColor = Paper,
        textContentColor = Paper
    )
}



@Composable
private fun VideoScenesView(
    progress: VideoSceneProgress,
    loadVideos: suspend (Int) -> VideoSceneVideosPage,
    loadScenes: suspend (String, Int) -> VideoScenePage,
    onSetPaused: (Boolean) -> Unit,
    modalOpen: Boolean,
    onOpenScene: (MediaEntry, Long) -> Unit
) {
    val scope = rememberCoroutineScope()
    var videos by remember { mutableStateOf<List<VideoSceneVideo>>(emptyList()) }
    var videosHasMore by remember { mutableStateOf(false) }
    var videosLoading by remember { mutableStateOf(false) }
    var selectedVideo by remember { mutableStateOf<VideoSceneVideo?>(null) }
    var scenes by remember { mutableStateOf<List<VideoScene>>(emptyList()) }
    var scenesHasMore by remember { mutableStateOf(false) }
    var scenesLoading by remember { mutableStateOf(false) }
    var scenesLoadingMore by remember { mutableStateOf(false) }

    LaunchedEffect(progress.totalVideos, progress.sceneCount, progress.completedVideos) {
        val existingVideos = videos
        videosLoading = true
        try {
            val page = loadVideos(0)
            val firstPageUris = page.videos.mapTo(mutableSetOf()) { it.media.uri }
            videos = (page.videos + existingVideos.filterNot { it.media.uri in firstPageUris })
                .distinctBy { it.media.uri }
            videosHasMore = page.hasMore || existingVideos.size > page.videos.size
            selectedVideo?.let { selected ->
                videos.firstOrNull { it.media.uri == selected.media.uri }?.let { selectedVideo = it }
            }
        } finally {
            videosLoading = false
        }
    }
    LaunchedEffect(selectedVideo?.media?.uri, progress.sceneCount, progress.completedVideos) {
        val videoUri = selectedVideo?.media?.uri
        if (videoUri == null) {
            scenes = emptyList()
            scenesHasMore = false
        } else {
            val existingScenes = scenes.filter { it.videoUri == videoUri }
            scenesLoading = true
            try {
                val page = loadScenes(videoUri, 0)
                val firstPageIds = page.scenes.mapTo(mutableSetOf()) { it.id }
                scenes = (page.scenes + existingScenes.filterNot { it.id in firstPageIds })
                    .distinctBy { it.id }
                    .sortedBy { it.timestampMs }
                scenesHasMore = page.hasMore || existingScenes.size > page.scenes.size
            } finally {
                scenesLoading = false
            }
        }
    }
    BackHandler(enabled = selectedVideo != null && !modalOpen) {
        selectedVideo = null
    }

    fun loadMoreVideos() {
        if (videosLoading || !videosHasMore) return
        scope.launch {
            videosLoading = true
            try {
                val page = loadVideos(videos.size)
                videos = (videos + page.videos).distinctBy { it.media.uri }
                videosHasMore = page.hasMore
            } finally {
                videosLoading = false
            }
        }
    }

    fun loadMoreScenes(videoUri: String) {
        if (scenesLoadingMore || !scenesHasMore) return
        scope.launch {
            scenesLoadingMore = true
            try {
                val page = loadScenes(videoUri, scenes.size)
                scenes = scenes + page.scenes
                scenesHasMore = page.hasMore
            } finally {
                scenesLoadingMore = false
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("مرور صحنه‌های ویدیو", color = Paper, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${progress.completedVideos} از ${progress.totalVideos} ویدیو · ${progress.sceneCount} لحظهٔ کلیدی" +
                        if (progress.paused) " · پردازش متوقف است" else "",
                    color = Muted,
                    fontSize = 15.sp
                )
            }
            OutlinedButton(
                onClick = { onSetPaused(!progress.paused) },
                enabled = progress.totalVideos > 0
            ) {
                Text(if (progress.paused) "ادامهٔ پردازش" else "توقف پردازش")
            }
        }

        when {
            progress.totalVideos == 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("هنوز ویدیویی در آرشیو نیست", color = Muted, fontSize = 22.sp)
            }
            selectedVideo == null -> {
                if (videosLoading && videos.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("در حال بارگذاری ویدیوها…", color = Muted, fontSize = 20.sp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(videos, key = { index, video -> "scene-video-$index-${video.media.uri}" }) { _, video ->
                            VideoSceneVideoCard(video = video, onClick = { selectedVideo = video })
                        }
                        if (videosHasMore) {
                            item(key = "more-video-scenes-videos") {
                                OutlinedButton(
                                    onClick = ::loadMoreVideos,
                                    enabled = !videosLoading,
                                    modifier = Modifier.fillMaxWidth().height(72.dp)
                                ) {
                                    Text(if (videosLoading) "در حال بارگذاری…" else "ویدیوهای بیشتر")
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                val video = selectedVideo!!
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = { selectedVideo = null }) { Text("بازگشت به ویدیوها") }
                    Text(video.media.name, color = Paper, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            video.error.isNotBlank() -> "تحلیل صحنه‌ها انجام نشد"
                            video.complete && video.sceneCount == 0 -> "صحنهٔ قابل‌نمایشی پیدا نشد"
                            video.complete -> "${video.sceneCount} صحنه"
                            progress.paused -> "متوقف · تا ${formatTimelineTime(video.nextSampleMs)}"
                            video.sceneCount > 0 -> "در حال پردازش · تا ${formatTimelineTime(video.nextSampleMs)}"
                            else -> "در صف پردازش"
                        },
                        color = if (video.error.isNotBlank()) Gold else Muted,
                        fontSize = 14.sp
                    )
                }
                if (scenesLoading && scenes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("در حال بارگذاری لحظه‌ها…", color = Muted, fontSize = 20.sp)
                    }
                } else if (scenes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (video.error.isNotBlank()) "${video.error}"
                            else if (video.complete) "برای این ویدیو فریمی ثبت نشد."
                            else "با ادامهٔ پردازش، لحظه‌های ویدیو اینجا ظاهر می‌شوند.",
                            color = Muted,
                            fontSize = 20.sp
                        )
                    }
                } else {
                    val groups = scenes.groupBy { it.timestampMs / SCENE_TIME_BUCKET_MS }.toSortedMap()
                    LazyColumn(
                        contentPadding = PaddingValues(bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        groups.forEach { (bucket, groupScenes) ->
                            val fromMs = bucket * SCENE_TIME_BUCKET_MS
                            val untilMs = minOf(fromMs + SCENE_TIME_BUCKET_MS, video.media.durationMs.takeIf { it > 0L } ?: fromMs + SCENE_TIME_BUCKET_MS)
                            item(key = "scene-time-$fromMs") {
                                VideoSceneTimeGroup(
                                    title = "${formatTimelineTime(fromMs)} تا ${formatTimelineTime(untilMs)}",
                                    video = video.media,
                                    scenes = groupScenes,
                                    onOpenScene = onOpenScene
                                )
                            }
                        }
                        if (scenesHasMore) {
                            item(key = "more-video-scenes") {
                                OutlinedButton(
                                    onClick = { loadMoreScenes(video.media.uri) },
                                    enabled = !scenesLoadingMore,
                                    modifier = Modifier.fillMaxWidth().height(64.dp)
                                ) {
                                    Text(if (scenesLoadingMore) "در حال بارگذاری…" else "لحظه‌های بعدی")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSceneVideoCard(video: VideoSceneVideo, onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().height(222.dp)) {
        Column {
            MediaThumbnail(video.media, modifier = Modifier.fillMaxWidth().height(132.dp))
            Text(
                video.media.name,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                color = Paper,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val status = when {
                video.error.isNotBlank() -> "تحلیل ناموفق"
                video.complete && video.sceneCount == 0 -> "صحنه‌ای ثبت نشد"
                video.complete -> "${video.sceneCount} لحظهٔ کلیدی"
                video.sceneCount > 0 -> "${video.sceneCount} لحظه · تا ${formatTimelineTime(video.nextSampleMs)}"
                else -> "در صف تحلیل صحنه"
            }
            Text(
                status,
                modifier = Modifier.padding(horizontal = 10.dp),
                color = if (video.error.isNotBlank()) Gold else Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun VideoSceneTimeGroup(
    title: String,
    video: MediaEntry,
    scenes: List<VideoScene>,
    onOpenScene: (MediaEntry, Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = Gold, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(scenes, key = { it.id }) { scene ->
                FocusCard(
                    onClick = { onOpenScene(video, scene.timestampMs) },
                    modifier = Modifier.width(196.dp).height(142.dp)
                ) {
                    Column {
                        SceneThumbnail(scene, Modifier.fillMaxWidth().height(108.dp))
                        Text(
                            formatTimelineTime(scene.timestampMs),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            color = Paper,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SceneThumbnail(scene: VideoScene, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, scene.thumbnailPath) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                BitmapFactory.decodeFile(File(context.filesDir, scene.thumbnailPath).absolutePath)
            }.getOrNull()
        }
    }
    Box(modifier = modifier.background(Raised), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "لحظهٔ ${formatTimelineTime(scene.timestampMs)}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text("فریم ویدیو", color = Muted, fontSize = 14.sp)
        }
    }
}

private const val SCENE_TIME_BUCKET_MS = 5L * 60L * 1_000L

private fun formatTimelineTime(timeMs: Long): String {
    val totalSeconds = timeMs.coerceAtLeast(0L) / 1_000L
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds)
    } else {
        "%d:%02d".format(Locale.ROOT, minutes, seconds)
    }
}



@Composable
private fun SimilarMediaView(
    progress: SimilarityProgress,
    loadGroups: suspend (Int) -> SimilarMediaGroupsPage,
    duplicateCleanup: DuplicateCleanupState,
    eligibilityRevision: Int,
    checkEligibility: suspend (List<MediaEntry>) -> Map<String, DuplicateCleanupEligibility>,
    onPickBackupDestination: ((Uri) -> Unit) -> Unit,
    onPrepareCleanup: (List<MediaEntry>, Uri) -> Unit,
    onConfirmCleanup: () -> Unit,
    onDismissCleanup: () -> Unit,
    onOpen: (MediaEntry, Long) -> Unit,
    initialGroup: SimilarGroupKey?,
    onInitialHandled: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var groups by remember { mutableStateOf<List<SimilarMediaGroup>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var selectedUris by remember { mutableStateOf<Set<String>>(emptySet()) }
    var deletionEligibility by remember { mutableStateOf<Map<String, DuplicateCleanupEligibility>>(emptyMap()) }
    var lastEligibilityRevision by remember { mutableStateOf<Int?>(null) }
    var initialApplied by remember { mutableStateOf(false) }
    val groupEntries = groups.flatMap { it.items }
        .map { it.media }
        .distinctBy { it.uri }
    val groupUris = groupEntries.map { it.uri }
    val selectedEntries = groupEntries.filter { it.uri in selectedUris }
    val selectedBytes = selectedEntries.sumOf { it.sizeBytes.coerceAtLeast(0L) }
    val canPrepareCleanup = selectedEntries.isNotEmpty() &&
        selectedEntries.all { deletionEligibility[it.uri]?.canDelete == true } &&
        duplicateCleanup.phase == "idle"

    fun canMarkRedundant(uri: String): Boolean = groups.none { group ->
        val groupUris = group.items.mapTo(mutableSetOf()) { it.media.uri }
        uri in groupUris && groupUris.all { it == uri || it in selectedUris }
    }

    fun preserveGroupSelection(candidateGroups: List<SimilarMediaGroup>, selection: Set<String>): Set<String> {
        val availableUris = candidateGroups.flatMap { group -> group.items.map { it.media.uri } }.toSet()
        val safeSelection = selection.intersect(availableUris).toMutableSet()
        candidateGroups.forEach { group ->
            val groupUris = group.items.map { it.media.uri }.distinct()
            if (groupUris.isNotEmpty() && groupUris.all { it in safeSelection }) {
                safeSelection.remove(groupUris.first())
            }
        }
        return safeSelection
    }

    LaunchedEffect(groupUris, eligibilityRevision) {
        val currentUris = groupUris.toSet()
        val revisionChanged = lastEligibilityRevision != eligibilityRevision
        val retained = if (revisionChanged) {
            emptyMap()
        } else {
            deletionEligibility.filterKeys { it in currentUris }
        }
        val entriesToCheck = if (revisionChanged) {
            groupEntries
        } else {
            groupEntries.filter { it.uri !in retained }
        }
        deletionEligibility = retained + entriesToCheck.associate { entry ->
            entry.uri to DuplicateCleanupEligibility(canDelete = null, reason = "در حال بررسی…")
        }
        if (entriesToCheck.isNotEmpty()) {
            val checked = try {
                checkEligibility(entriesToCheck)
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                entriesToCheck.associate { entry ->
                    entry.uri to DuplicateCleanupEligibility(
                        canDelete = false,
                        reason = error.message ?: "بررسی امکان حذف انجام نشد"
                    )
                }
            }
            deletionEligibility = deletionEligibility + checked
        }
        val updatedEligibility = deletionEligibility
        selectedUris = selectedUris.filterTo(mutableSetOf()) { uri ->
            uri in currentUris && updatedEligibility[uri]?.canDelete == true
        }
        lastEligibilityRevision = eligibilityRevision
    }

    LaunchedEffect(progress.totalMedia, progress.indexedMedia, progress.totalScenes, progress.indexedScenes, duplicateCleanup.result) {
        val existingGroups = if (duplicateCleanup.result == null) groups else emptyList()
        loading = true
        try {
            val page = loadGroups(0)
            if (duplicateCleanup.result != null) {
                groups = page.groups
                selectedUris = emptySet()
            } else {
                val firstPageIds = page.groups.mapTo(mutableSetOf()) { it.id }
                val refreshedGroups = (page.groups + existingGroups.filterNot { it.id in firstPageIds })
                    .distinctBy { it.id }
                groups = refreshedGroups
                selectedUris = preserveGroupSelection(refreshedGroups, selectedUris)
            }
            hasMore = page.hasMore || (duplicateCleanup.result == null && existingGroups.size > page.groups.size)
        } finally {
            loading = false
        }
        val target = initialGroup
        if (target != null && !initialApplied) {
            initialApplied = true
            loading = true
            try {
                var offset = groups.size
                var guard = 0
                while (hasMore && guard < 6) {
                    val next = loadGroups(offset)
                    offset += next.groups.size
                    val loaded = (groups + next.groups).distinctBy { "${it.kind}-${it.id}" }
                    groups = loaded
                    selectedUris = preserveGroupSelection(loaded, selectedUris)
                    hasMore = next.hasMore
                    guard++
                    if (loaded.any { it.kind == target.kind && it.id == target.id }) break
                }
                val found = groups.firstOrNull { it.kind == target.kind && it.id == target.id }
                if (found != null) {
                    groups = listOf(found) + groups.filterNot { it.kind == found.kind && it.id == found.id }
                    listState.scrollToItem(0)
                }
                onInitialHandled()
            } finally {
                loading = false
            }
        }
    }

    fun loadMore() {
        if (loading || !hasMore) return
        scope.launch {
            loading = true
            try {
                val page = loadGroups(groups.size)
                val loadedGroups = (groups + page.groups).distinctBy { it.id }
                groups = loadedGroups
                selectedUris = preserveGroupSelection(loadedGroups, selectedUris)
                hasMore = page.hasMore
            } finally {
                loading = false
            }
        }
    }

    val pending = (progress.totalMedia - progress.indexedMedia).coerceAtLeast(0) +
        (progress.totalScenes - progress.indexedScenes).coerceAtLeast(0)
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "بررسی موارد مشابه · ${progress.indexedMedia} از ${progress.totalMedia} رسانه · ${progress.indexedScenes} از ${progress.totalScenes} فریم ویدیو",
            color = Muted,
            fontSize = 15.sp
        )
        Text(
            "انتخاب، فایل اصلی را علامت می‌زند؛ انتخاب یک فریم، کل ویدیوی اصلی را مشخص می‌کند. از هر گروه دست‌کم یک فایل باید باقی بماند.",
            color = Muted,
            fontSize = 14.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${selectedEntries.size} فایل · ${formatBytes(selectedBytes)}", color = Mint, fontSize = 15.sp)
            TextButton(
                onClick = { selectedUris = emptySet() },
                enabled = selectedUris.isNotEmpty() && duplicateCleanup.phase == "idle"
            ) { Text("پاک‌کردن انتخاب") }
            Button(
                onClick = {
                    onPickBackupDestination { destination ->
                        onPrepareCleanup(selectedEntries, destination)
                    }
                },
                enabled = canPrepareCleanup
            ) { Text("پشتیبان‌گیری روی USB و ادامه برای حذف") }
        }
        when {
            groups.isEmpty() && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("در حال بارگذاری گروه‌ها…", color = Muted, fontSize = 20.sp)
            }
            groups.isEmpty() && pending > 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("در حال بررسی تدریجی رسانه‌ها…", color = Muted, fontSize = 20.sp)
            }
            groups.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("مورد تکراری یا مشابهی برای بازبینی پیدا نشد.", color = Muted, fontSize = 22.sp)
            }
            else -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(groups, key = { "similar-group-${it.kind}-${it.id}" }) { group ->
                    SimilarMediaGroupCard(
                        group = group,
                        selectedUris = selectedUris,
                        deletionEligibility = deletionEligibility,
                        selectionEnabled = duplicateCleanup.phase == "idle",
                        canMarkRedundant = { uri -> canMarkRedundant(uri) },
                        onOpen = onOpen,
                        onToggleRedundant = { uri ->
                            if (uri in selectedUris) {
                                selectedUris = selectedUris - uri
                            } else if (canMarkRedundant(uri)) {
                                selectedUris = selectedUris + uri
                            }
                        }
                    )
                }
                if (hasMore) {
                    item(key = "more-similar-media-groups") {
                        OutlinedButton(
                            onClick = ::loadMore,
                            enabled = !loading,
                            modifier = Modifier.fillMaxWidth().height(64.dp)
                        ) {
                            Text(if (loading) "در حال بارگذاری…" else "گروه‌های بیشتر")
                        }
                    }
                }
            }
        }
    }
    DuplicateCleanupDialog(
        state = duplicateCleanup,
        onConfirm = onConfirmCleanup,
        onDismiss = onDismissCleanup
    )
}

@Composable
private fun SimilarMediaGroupCard(
    group: SimilarMediaGroup,
    selectedUris: Set<String>,
    deletionEligibility: Map<String, DuplicateCleanupEligibility>,
    selectionEnabled: Boolean,
    canMarkRedundant: (String) -> Boolean,
    onOpen: (MediaEntry, Long) -> Unit,
    onToggleRedundant: (String) -> Unit
) {
    val title = when (group.kind) {
        "exact_photo" -> "کپی دقیق عکس‌ها"
        "similar_photo" -> "عکس‌های مشابه"
        else -> "لحظه‌های مشابه از ویدیوها"
    }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("$title · ${group.items.size} مورد", color = Gold, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(group.items, key = { it.sceneId?.let { id -> "scene-$id" } ?: "media-${it.media.uri}" }) { item ->
                val selected = item.media.uri in selectedUris
                SimilarMediaItemCard(
                    item = item,
                    selected = selected,
                    deletionEligibility = deletionEligibility[item.media.uri],
                    selectionEnabled = selectionEnabled && (
                        selected || (deletionEligibility[item.media.uri]?.canDelete == true && canMarkRedundant(item.media.uri))
                    ),
                    onClick = { onOpen(item.media, item.timestampMs) },
                    onToggleRedundant = { onToggleRedundant(item.media.uri) }
                )
            }
        }
    }
}

@Composable
private fun SimilarMediaItemCard(
    item: SimilarMediaItem,
    selected: Boolean,
    deletionEligibility: DuplicateCleanupEligibility?,
    selectionEnabled: Boolean,
    onClick: () -> Unit,
    onToggleRedundant: () -> Unit
) {
    FocusCard(onClick = onClick, modifier = Modifier.width(280.dp).height(380.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (item.sceneId != null && item.thumbnailPath != null) {
                SceneThumbnail(
                    VideoScene(item.sceneId, item.media.uri, item.timestampMs, item.thumbnailPath),
                    Modifier.fillMaxWidth().height(116.dp)
                )
            } else {
                MediaThumbnail(item.media, modifier = Modifier.fillMaxWidth().height(116.dp))
            }
            Text(
                item.media.name,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                color = Paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val kind = if (item.sceneId == null) {
                item.media.mimeType.ifBlank { "عکس" }
            } else {
                "ویدیو · ${formatTimelineTime(item.timestampMs)}"
            }
            Text(kind, modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("تاریخ: ${formatDate(item.media.dateTaken)}", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1)
            Text("اندازه: ${formatBytes(item.media.sizeBytes)}", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1)
            if (item.media.width > 0 && item.media.height > 0) {
                Text("ابعاد: ${item.media.width} × ${item.media.height}", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            if (item.media.isVideo && item.media.durationMs > 0L) {
                Text("مدت: ${formatDuration(item.media.durationMs)}", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1)
            }
            val location = if (item.latitude != null && item.longitude != null) {
                "مکان: ${"%.5f".format(Locale.ROOT, item.latitude)}, ${"%.5f".format(Locale.ROOT, item.longitude)}"
            } else {
                "مکان: در فراداده ثبت نشده"
            }
            Text(location, modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            deletionEligibility?.let { eligibility ->
                when (eligibility.canDelete) {
                    true -> Text("قابل حذف امن", modifier = Modifier.padding(horizontal = 10.dp), color = Mint, fontSize = 12.sp)
                    false -> Text(
                        "غیرقابل حذف: ${eligibility.reason.ifBlank { "دسترسی یا قابلیت حذف تأیید نشد" }}",
                        modifier = Modifier.padding(horizontal = 10.dp),
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    null -> Text("در حال بررسی امکان حذف امن…", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp)
                }
            } ?: Text("در حال بررسی امکان حذف امن…", modifier = Modifier.padding(horizontal = 10.dp), color = Muted, fontSize = 12.sp)
            OutlinedButton(
                onClick = onToggleRedundant,
                enabled = selectionEnabled,
                modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 8.dp),
                border = if (selected) BorderStroke(2.dp, Mint) else null
            ) {
                Text(
                    when {
                        selected && item.media.isVideo -> "کل ویدیو انتخاب شد"
                        selected -> "برای حذف انتخاب‌شده"
                        item.media.isVideo -> "انتخاب ویدیوی کامل"
                        else -> "علامت‌گذاری به‌عنوان زائد"
                    },
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
