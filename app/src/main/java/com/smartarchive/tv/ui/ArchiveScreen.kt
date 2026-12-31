package com.smartarchive.tv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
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
import com.smartarchive.tv.data.DuplicateCleanupEligibility
import com.smartarchive.tv.data.DuplicateCleanupState
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaPage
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

private val Ink = Color(0xFFF2F2F7)
private val Panel = Color(0xFFFFFFFF)
private val Raised = Color(0xFFE5E5EA)
private val Mint = Color(0xFF007AFF)
private val Gold = Color(0xFFFF9500)
private val Paper = Color(0xFF1C1C1E)
private val Muted = Color(0xFF8E8E93)

@Composable
fun SmartArchiveTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Mint,
            onPrimary = Ink,
            secondary = Gold,
            onSecondary = Ink,
            background = Ink,
            onBackground = Paper,
            surface = Panel,
            onSurface = Paper,
            surfaceVariant = Raised,
            onSurfaceVariant = Muted
        )
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            content()
        }
    }
}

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
    onAcceptPlaceSuggestion: (String) -> Unit,
    onDismissPlaceSuggestion: (String) -> Unit,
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
    onOpenCleanupHistory: () -> Unit
) {
    var showCollections by remember { mutableStateOf(false) }
    var showPeople by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showVideoScenes by remember { mutableStateOf(false) }
    var showSimilarMedia by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showPlaces by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showArrange by remember { mutableStateOf(false) }
    var showCleanupHistory by remember { mutableStateOf(false) }
    var showDashboard by remember { mutableStateOf(false) }
    var showFavorites by remember { mutableStateOf(false) }
    var showMemories by remember { mutableStateOf(false) }
    var showCameras by remember { mutableStateOf(false) }
    var showFileManager by remember { mutableStateOf(false) }
    var pendingSimilarKey by remember { mutableStateOf<SimilarGroupKey?>(null) }
    val screenScope = rememberCoroutineScope()
    var slideshowSource by remember { mutableStateOf<SlideshowSource?>(null) }
    var currentPerson by remember { mutableStateOf<PersonCluster?>(null) }
    var currentCollection by remember { mutableStateOf<ArchiveCollection?>(null) }
    var collectionMedia by remember { mutableStateOf<List<MediaEntry>>(emptyList()) }
    var collectionTimeline by remember { mutableStateOf<List<MediaTimelineItem>>(emptyList()) }
    val collectionTimelineBuilder = remember { MediaTimelineBuilder() }
    var collectionHasMore by remember { mutableStateOf(false) }
    var selectedMedia by remember { mutableStateOf<MediaEntry?>(null) }
    var selectedMediaPositionMs by remember { mutableStateOf(0L) }
    var showCreateCollection by remember { mutableStateOf(false) }
    var collectionTarget by remember { mutableStateOf<MediaEntry?>(null) }
    val firstActionFocus = remember { FocusRequester() }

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

    fun navigateToSection(section: String) {
        showCollections = false
        showPeople = false
        showSearch = false
        showVideoScenes = false
        showSimilarMedia = false
        showBackup = false
        showPlaces = false
        showSettings = false
        showArrange = false
        showCleanupHistory = false
        showDashboard = false
        showFavorites = false
        showMemories = false
        showCameras = false
        showFileManager = false
        currentPerson = null
        currentCollection = null
        when (section) {
            "settings" -> showSettings = true
            "files" -> showFileManager = true
            "scenes" -> showVideoScenes = true
            "similar" -> showSimilarMedia = true
            "arrange" -> showArrange = true
            "backup" -> showBackup = true
            "history" -> showCleanupHistory = true
            else -> { }
        }
    }

    var dismissedVersion by remember { mutableStateOf("") }
    if (state.updatePhase == "available" && !showSettings && slideshowSource == null &&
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
        delay(250)
        runCatching { firstActionFocus.requestFocus() }
    }
    LaunchedEffect(currentCollection?.id) {
        val collectionId = currentCollection?.id
        if (collectionId == null) {
            collectionMedia = emptyList()
            collectionTimeline = emptyList()
            collectionHasMore = false
        } else {
            val page = loadCollection(collectionId, 0)
            val timeline = withContext(Dispatchers.Default) {
                collectionTimelineBuilder.reset()
                collectionTimelineBuilder.appendAll(page.entries)
                collectionTimelineBuilder.snapshot()
            }
            collectionMedia = page.entries
            collectionTimeline = timeline
            collectionHasMore = page.hasMore
        }
    }
    LaunchedEffect(showPeople) {
        if (showPeople) onOpenPeople()
    }
    LaunchedEffect(showSearch) {
        if (showSearch) onOpenSearch()
    }
    LaunchedEffect(state.peopleRevision, currentPerson?.id) {
        if (currentPerson != null && state.people.none { it.id == currentPerson?.id }) currentPerson = null
    }
    BackHandler(enabled = (currentCollection != null || currentPerson != null) && selectedMedia == null) {
        currentCollection = null
        currentPerson = null
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Ink) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 42.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("آرشیو عکس و ویدیو", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Paper)
                    val topPendingSource = state.sourceProgress
                        .filter { it.pendingCount > 0 }
                        .maxByOrNull { it.pendingCount }
                    Text(
                        text = when {
                            state.scanningSourceLabel.isNotBlank() ->
                                "در حال فهرست‌سازی منبع «${state.scanningSourceLabel}» · ${state.counts.pendingScan} پوشه مانده"
                            state.counts.pendingAnalysis > 0 ->
                                "در حال آماده‌سازی آرشیو · ${state.counts.pendingAnalysis} فایل مانده" +
                                    (topPendingSource?.let { " · بیشتر از «${it.label}»" } ?: "")
                            else -> "محلی و خصوصی · فایل‌های اصلی بدون تغییر می‌مانند"
                        },
                        color = Muted,
                        fontSize = 16.sp
                    )
                }
                Text("${state.counts.media} فایل", color = Mint, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                if (!showCollections && !showPeople && !showSearch && !showVideoScenes && !showSimilarMedia && !showBackup && !showPlaces && !showDashboard && !showFavorites && currentCollection == null) {
                    OutlinedButton(
                        onClick = { slideshowSource = SlideshowSource.gallery() },
                        enabled = state.counts.media > 0
                    ) { Text("نمایش اسلایدی") }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = onChooseFolder,
                    modifier = Modifier.focusRequester(firstActionFocus),
                    colors = ButtonDefaults.buttonColors(containerColor = Mint, contentColor = Ink)
                ) {
                    Text("افزودن پوشه یا USB")
                }
                OutlinedButton(onClick = onRequestMediaPermission) {
                    Text(
                        when {
                            !canReadMedia -> "اجازهٔ عکس و ویدیو"
                            !canReadMediaLocation -> "اجازهٔ مکان عکس‌ها"
                            else -> "دسترسی به رسانه‌ها"
                        }
                    )
                }
                OutlinedButton(onClick = onStartIndexing) {
                    Text("شروع / ادامهٔ آرشیو")
                }
                Spacer(modifier = Modifier.weight(1f))
                Text("صف تحلیل: ${state.counts.pendingAnalysis}", color = Muted, fontSize = 15.sp)
            }

            if (state.sourceProgress.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    state.sourceProgress.forEach { row ->
                        val scanning = row.label == state.scanningSourceLabel
                        Column(
                            modifier = Modifier
                                .background(
                                    if (scanning) Mint.copy(alpha = 0.14f) else Raised,
                                    RoundedCornerShape(10.dp)
                                )
                                .border(
                                    1.dp,
                                    if (scanning) Mint else Color(0xFFD1D1D6),
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = row.label + if (scanning) " · در حال فهرست‌سازی" else "",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Paper
                            )
                            Text(
                                text = "${row.mediaCount} رسانه · ${row.pendingCount} در صف تحلیل",
                                fontSize = 12.sp,
                                color = Muted
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionButton("گالری", selected = !showCollections && !showPeople && !showSearch && !showVideoScenes && !showSimilarMedia && !showBackup && !showPlaces && !showSettings && !showArrange && !showCleanupHistory && !showDashboard && !showFavorites && !showMemories && !showCameras && !showFileManager, onClick = {
                    showCollections = false
                    showPeople = false
                    showSearch = false
                    showVideoScenes = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("مجموعه‌ها", selected = showCollections, onClick = {
                    showCollections = true
                    showPeople = false
                    showSearch = false
                    showVideoScenes = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("افراد", selected = showPeople, onClick = {
                    showPeople = true
                    showCollections = false
                    showSearch = false
                    showVideoScenes = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentCollection = null
                    currentPerson = null
                })
                SectionButton("جست‌وجو", selected = showSearch, onClick = {
                    showSearch = true
                    showPeople = false
                    showCollections = false
                    showVideoScenes = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("صحنه‌های ویدیو", selected = showVideoScenes, onClick = {
                    showVideoScenes = true
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("تکراری و مشابه", selected = showSimilarMedia, onClick = {
                    showSimilarMedia = true
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("پشتیبان", selected = showBackup, onClick = {
                    showBackup = true
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("مکان‌ها", selected = showPlaces, onClick = {
                    showPlaces = true
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("تنظیمات", selected = showSettings, onClick = {
                    showSettings = true
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("چینش", selected = showArrange, onClick = {
                    showArrange = true
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("تاریخچهٔ پاک‌سازی", selected = showCleanupHistory, onClick = {
                    showCleanupHistory = true
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showArrange = false
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("داشبورد", selected = showDashboard, onClick = {
                    showDashboard = true
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    showCleanupHistory = false
                    showArrange = false
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("علاقه‌مندی‌ها", selected = showFavorites, onClick = {
                    showFavorites = true
                    showMemories = false
                    showCameras = false
                    showDashboard = false
                    showCleanupHistory = false
                    showArrange = false
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("خاطرات", selected = showMemories, onClick = {
                    showMemories = true
                    showCameras = false
                    showFavorites = false
                    showDashboard = false
                    showCleanupHistory = false
                    showArrange = false
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("دوربین‌ها", selected = showCameras, onClick = {
                    showCameras = true
                    showMemories = false
                    showFavorites = false
                    showDashboard = false
                    showCleanupHistory = false
                    showArrange = false
                    showSettings = false
                    showPlaces = false
                    showBackup = false
                    showSimilarMedia = false
                    showVideoScenes = false
                    showSearch = false
                    showPeople = false
                    showCollections = false
                    showFileManager = false
                    currentPerson = null
                    currentCollection = null
                })
                SectionButton("فایل منیجر", selected = showFileManager, onClick = {
                    showFileManager = true
                    showCollections = false
                    showPeople = false
                    showSearch = false
                    showVideoScenes = false
                    showSimilarMedia = false
                    showBackup = false
                    showPlaces = false
                    showSettings = false
                    showArrange = false
                    showCleanupHistory = false
                    showDashboard = false
                    showFavorites = false
                    showMemories = false
                    showCameras = false
                    currentPerson = null
                    currentCollection = null
                })
                if (showCollections && currentCollection == null) {
                    Button(onClick = { showCreateCollection = true }) { Text("مجموعهٔ جدید") }
                }
                if (currentCollection != null) {
                    OutlinedButton(onClick = { currentCollection = null }) { Text("بازگشت به مجموعه‌ها") }
                    Text(currentCollection?.name.orEmpty(), color = Paper, fontSize = 20.sp, modifier = Modifier.align(Alignment.CenterVertically))
                    OutlinedButton(
                        onClick = { currentCollection?.let { slideshowSource = SlideshowSource.collection(it.id) } },
                        enabled = (currentCollection?.itemCount ?: 0) > 0
                    ) { Text("نمایش اسلایدی") }
                }
                if (showPeople && currentPerson != null) {
                    OutlinedButton(onClick = { currentPerson = null }) { Text("بازگشت به افراد") }
                }
            }

            when {
                showPeople && currentPerson != null -> {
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
                }
                showPeople -> PeopleView(
                    people = state.people,
                    hasMore = state.peopleHasMore,
                    onLoadMore = onLoadMorePeople,
                    onSelect = { currentPerson = it }
                )
                showSearch -> SearchView(
                    options = searchOptions,
                    criteria = searchCriteria,
                    results = searchResults,
                    hasMore = searchHasMore,
                    loading = searchLoading,
                    onSearch = onSearch,
                    onLoadMore = onLoadMoreSearch,
                    onOpen = { openMedia(it) },
                    onCorrectLabels = onCorrectLabels,
                    onStartSlideshow = { slideshowSource = SlideshowSource.search(searchCriteria) }
                )
                showVideoScenes -> VideoScenesView(
                    progress = videoSceneProgress,
                    loadVideos = loadVideoSceneVideos,
                    loadScenes = loadVideoScenes,
                    onSetPaused = onSetVideoSceneProcessingPaused,
                    modalOpen = selectedMedia != null,
                    onOpenScene = { entry, positionMs -> openMedia(entry, positionMs) }
                )
                showSimilarMedia -> SimilarMediaView(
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
                showBackup -> BackupView(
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
                showPlaces -> PlacesView(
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
                showSettings -> SettingsView(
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
                showArrange -> ArrangeView(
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
                showCleanupHistory -> CleanupHistoryView(
                    loadRuns = loadCleanupRuns,
                    loadRunFiles = loadCleanupRunFiles,
                    onOpened = onOpenCleanupHistory
                )
                showFileManager -> FileManagerView(treeSources = state.treeSources)
                showDashboard -> DashboardView(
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
                showFavorites -> FavoritesView(
                    loadFavorites = loadFavorites,
                    favoriteCount = state.favoriteUris.size,
                    onOpen = { entry -> openMedia(entry) },
                    onStartSlideshow = { slideshowSource = SlideshowSource.favorites() }
                )
                showMemories -> MemoriesView(
                    pendingCount = state.memoriesPending,
                    loadYears = loadMemoryYears,
                    loadYearMedia = loadMemoryMedia,
                    onOpen = { entry -> openMedia(entry) },
                    onStartSlideshow = { year -> startMemoriesSlideshow(year) },
                    onStarted = onOpenMemories,
                    onRefresh = onRefreshMemories
                )
                showCameras -> CameraView(
                    pendingCount = state.camerasPending,
                    loadGroups = loadCameraGroups,
                    loadCameraMedia = loadCameraMedia,
                    onOpen = { entry -> openMedia(entry) },
                    onStarted = onOpenCameras,
                    onRefresh = onRefreshCameras
                )
                state.media.isEmpty() -> EmptyArchive(canReadMedia = canReadMedia, counts = state.counts)
                showCollections && currentCollection == null -> CollectionsView(
                    collections = state.collections,
                    onSelect = { collection -> currentCollection = collection }
                )
                else -> {
                    val media = if (currentCollection != null) collectionMedia else state.media
                    val timeline = if (currentCollection != null) collectionTimeline else state.mediaTimeline
                    if (media.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("این مجموعه هنوز عکسی ندارد", color = Muted, fontSize = 22.sp)
                        }
                    } else {
                        val collectionId = currentCollection?.id
                        MediaTimeline(
                            timelineItems = timeline,
                            hasMore = if (collectionId == null) state.mediaHasMore else collectionHasMore,
                            listKey = collectionId,
                            onLoadMore = {
                                if (collectionId == null) {
                                    onLoadMoreMedia()
                                } else {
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
                            onOpen = { openMedia(it) }
                        )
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
                                showSimilarMedia = true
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
}

@Composable
private fun SectionButton(label: String, selected: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Raised else Panel,
            contentColor = if (selected) Mint else Paper
        )
    ) {
        Text(label)
    }
}

@Composable
private fun EmptyArchive(canReadMedia: Boolean, counts: ArchiveCounts) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                if (counts.media > 0) {
                    "${counts.media} رسانه یافت شده؛ تحلیل و نمایش در جریان است…"
                } else {
                    "آرشیو هنوز خالی است"
                },
                fontSize = 28.sp,
                fontWeight = FontWeight.SemiBold,
                color = Paper
            )
            Text(
                text = if (canReadMedia || counts.pendingScan > 0) {
                    "پوشه‌ای انتخاب کن یا فهرست‌سازی را شروع کن؛ تحلیل در پس‌زمینه ادامه پیدا می‌کند."
                } else {
                    "برای دیدن رسانه‌های دستگاه، اجازه بده یا پوشهٔ عکس‌های روی USB را انتخاب کن."
                },
                color = Muted,
                fontSize = 18.sp
            )
        }
    }
}

@Composable
private fun CollectionsView(
    collections: List<ArchiveCollection>,
    onSelect: (ArchiveCollection) -> Unit
) {
    if (collections.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("برای ساخت مجموعه، «مجموعهٔ جدید» را انتخاب کن.", color = Muted, fontSize = 22.sp)
        }
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(4),
        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items(collections, key = { it.id }) { collection ->
            FocusCard(onClick = { onSelect(collection) }, modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(collection.name, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Paper, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${collection.itemCount} فایل", color = Muted, fontSize = 17.sp)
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
    onOpen: (MediaEntry) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(listKey) { listState.scrollToItem(0) }
    LaunchedEffect(listState, hasMore, listKey) {
        if (!hasMore) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible to layout.totalItemsCount
        }.filter { (lastVisible, totalItems) ->
            totalItems > 0 && lastVisible >= totalItems - 8
        }.collect { onLoadMore() }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        items(timelineItems, key = { it.key }) { item ->
            when (item) {
                is MediaTimelineItem.MonthHeader -> Text(
                    text = item.label,
                    modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
                    color = Paper,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                is MediaTimelineItem.Row -> Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    item.entries.forEach { entry ->
                        MediaCard(entry = entry, onClick = { onOpen(entry) })
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaCard(entry: MediaEntry, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .width(188.dp)
            .height(122.dp)
            .onFocusChanged { focused = it.isFocused }
            .border(
                width = if (focused) 3.dp else 0.dp,
                color = if (focused) Mint else Color.Transparent
            )
            .clickable { onClick() }
    ) {
        MediaThumbnail(entry = entry, modifier = Modifier.fillMaxSize())
        if (entry.isVideo) {
            Surface(
                color = Ink.copy(alpha = 0.82f),
                shape = RoundedCornerShape(6.dp),
                modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp)
            ) {
                Text(
                    text = if (entry.durationMs > 0) "ویدیو · ${formatDuration(entry.durationMs)}" else "ویدیو",
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = Paper,
                    fontSize = 12.sp
                )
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
    var focused by remember { mutableStateOf(false) }
    Card(
        onClick = onClick,
        modifier = modifier.onFocusChanged { focused = it.isFocused },
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel),
        border = if (focused) BorderStroke(3.dp, Mint) else BorderStroke(1.dp, Color(0xFFD1D1D6)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (focused) 7.dp else 1.dp)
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

@Composable
private fun MediaDetailDialog(
    entry: MediaEntry,
    collections: List<ArchiveCollection>,
    initialPositionMs: Long,
    sensitive: Boolean,
    favorite: Boolean,
    manualLabels: List<String>,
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
private fun DetailLine(label: String, value: String) {    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = Muted, fontSize = 14.sp)
        Text(value, color = Paper, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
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
                Text("هنوز چهره‌ای برای بازبینی پیدا نشده است", color = Muted, fontSize = 22.sp)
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
    onStartSlideshow: () -> Unit
) {
    var showPeoplePicker by remember { mutableStateOf(false) }
    var showLabelPicker by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTypePicker by remember { mutableStateOf(false) }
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
                items(results, key = { it.entry.uri }) { result ->
                    SearchResultCard(
                        result = result,
                        onOpen = { onOpen(result.entry) },
                        onEditLabels = { editingEntry = result.entry }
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
}

@Composable
private fun SearchResultCard(
    result: SearchMediaResult,
    onOpen: () -> Unit,
    onEditLabels: () -> Unit
) {
    FocusCard(onClick = onOpen, modifier = Modifier.fillMaxWidth().height(296.dp)) {
        Column {
            MediaThumbnail(result.entry, modifier = Modifier.fillMaxWidth().height(116.dp))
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
                videos = videos + page.videos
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
                        items(videos, key = { it.media.uri }) { video ->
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
