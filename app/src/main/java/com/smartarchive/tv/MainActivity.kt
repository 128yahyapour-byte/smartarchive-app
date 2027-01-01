package com.smartarchive.tv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.smartarchive.tv.ui.ArchiveScreen
import com.smartarchive.tv.ui.ArchiveViewModel
import com.smartarchive.tv.ui.ClipViewModel
import com.smartarchive.tv.ui.SmartArchiveTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: ArchiveViewModel by viewModels {
        ArchiveViewModel.Factory(application)
    }
    private val clipViewModel: ClipViewModel by viewModels {
        ClipViewModel.Factory(application)
    }
    private var hasResumedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashLogger()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    delay(15_000)
                    viewModel.refreshPeriodic()
                }
            }
        }
        setContent {
            SmartArchiveTheme {
                val context = LocalContext.current
                val state by viewModel.state.collectAsState()
                var permissionDenied by remember { mutableStateOf(false) }
                val openAppSettings = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        )
                    }
                    Unit
                }
                val mediaPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val grantedRead = grants.any { (permission, granted) ->
                        granted && permission != Manifest.permission.ACCESS_MEDIA_LOCATION
                    }
                    if (grantedRead) {
                        permissionDenied = false
                        viewModel.startMediaStoreIndexing()
                    } else {
                        permissionDenied = true
                    }
                }
                fun requestMediaPermissions() {
                    runCatching { mediaPermissionLauncher.launch(mediaPermissions()) }
                        .onFailure { permissionDenied = true }
                }
                val folderLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    if (treeUri != null) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        } catch (_: SecurityException) {
                            runCatching {
                                context.contentResolver.takePersistableUriPermission(
                                    treeUri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                                )
                            }
                        }
                        viewModel.addFolder(treeUri)
                    }
                }

                val restoreDestPending = remember { mutableStateOf<((Uri) -> Unit)?>(null) }
                val backupDestLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    if (treeUri != null) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                            viewModel.setBackupDestination(treeUri)
                        } catch (_: SecurityException) {
                            // The selected provider may not offer a persistable grant.
                        }
                    }
                }
                val restoreSourceLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    if (treeUri != null) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: SecurityException) {
                            // Read permission for this session is enough for restore.
                        }
                        viewModel.loadRestoreSessions(treeUri)
                    }
                }
                val restoreDestLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    val pending = restoreDestPending.value
                    restoreDestPending.value = null
                    if (treeUri != null) pending?.invoke(treeUri)
                }
                val duplicateCleanupDestPending = remember { mutableStateOf<((Uri) -> Unit)?>(null) }
                val duplicateCleanupDestLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    val pending = duplicateCleanupDestPending.value
                    duplicateCleanupDestPending.value = null
                    if (treeUri != null) {
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        }
                        pending?.invoke(treeUri)
                    }
                }

                val clipMusicLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { audioUri: Uri? ->
                    if (audioUri != null) {
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                audioUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                        val name = audioUri.lastPathSegment?.substringAfterLast('/') ?: "آهنگ"
                        clipViewModel.setMusic(audioUri, name)
                    }
                }
                val clipDestPending = remember { mutableStateOf<((Uri) -> Unit)?>(null) }
                val clipDestLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    val pending = clipDestPending.value
                    clipDestPending.value = null
                    if (treeUri != null) {
                        runCatching {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        }
                        pending?.invoke(treeUri)
                    }
                }

                var offerMediaScan by remember { mutableStateOf(false) }
                if (offerMediaScan) {
                    AlertDialog(
                        onDismissRequest = { offerMediaScan = false },
                        title = { Text("انتخاب پوشه در دسترس نیست") },
                        text = { Text("به‌جای انتخاب یک پوشه، همهٔ عکس‌ها و ویدیوهای مجاز حافظه و USB را که اندروید شناسایی کرده اسکن کنیم؟ فایل‌ها تغییر نمی‌کنند.") },
                        confirmButton = {
                            TextButton(onClick = {
                                offerMediaScan = false
                                if (hasMediaReadPermission()) viewModel.startMediaStoreIndexing()
                                else requestMediaPermissions()
                            }) { Text("اسکن رسانه‌ها") }
                        },
                        dismissButton = { TextButton(onClick = { offerMediaScan = false }) { Text("لغو") } }
                    )
                }
                if (permissionDenied) {
                    AlertDialog(
                        onDismissRequest = { permissionDenied = false },
                        title = { Text("اجازهٔ دسترسی به رسانه‌ها داده نشد") },
                        text = {
                            Text(
                                "برای دیدن عکس‌ها و ویدیوها، در تنظیمات دستگاه برای «آرشیو عکس» اجازهٔ دسترسی به عکس‌ها و ویدیوها را روشن کن. اگر دستگاهت انتخابگر پوشه ندارد، بعد از برگشتن دکمهٔ اسکن را بزن."
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                permissionDenied = false
                                openAppSettings()
                            }) { Text("تنظیمات برنامه") }
                        },
                        dismissButton = {
                            TextButton(onClick = { permissionDenied = false }) { Text("بستن") }
                        }
                    )
                }
                fun launchTreePicker(launcher: ActivityResultLauncher<Uri?>) {
                    try {
                        launcher.launch(null)
                    } catch (error: Exception) {
                        if (launcher === folderLauncher) {
                            offerMediaScan = true
                            return
                        }
                        Toast.makeText(
                            context,
                            "انتخابگر فایل روی این دستگاه در دسترس نیست (${error.javaClass.simpleName})",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                // If a previous run of the app crashed, show the recorded report so the
                // cause can be found on a TV box where no logcat is available.
                var crashReportShown by remember { mutableStateOf(false) }
                val crashReport = remember {
                    runCatching {
                        val file = File(context.filesDir, "crash-log.txt")
                        if (file.isFile && file.length() > 0) {
                            file.readText().take(3_500)
                        } else {
                            null
                        }
                    }.getOrNull()
                }
                if (crashReport != null && !crashReportShown) {
                    AlertDialog(
                        onDismissRequest = { crashReportShown = true },
                        title = { Text("خطای غیرمنتظره در اجرای پیشین") },
                        text = {
                            Text(
                                crashReport,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                runCatching {
                                    File(context.filesDir, "crash-log.txt").delete()
                                }
                                crashReportShown = true
                            }) { Text("پاک کردن گزارش") }
                        },
                        dismissButton = {
                            TextButton(onClick = { crashReportShown = true }) { Text("بستن") }
                        }
                    )
                }

                LaunchedEffect(Unit) {
                    viewModel.resumeConfiguredSources()
                }

                ArchiveScreen(
                    state = state,
                    canReadMedia = hasMediaReadPermission(),
                    canReadMediaLocation = hasMediaLocationPermission(),
                    onRequestMediaPermission = { requestMediaPermissions() },
                    onChooseFolder = { launchTreePicker(folderLauncher) },
                    onStartIndexing = {
                        if (hasMediaReadPermission()) viewModel.startMediaStoreIndexing()
                        else requestMediaPermissions()
                    },
                    onStartScanAndProcessing = {
                        if (hasMediaReadPermission()) viewModel.startScanAndProcessing()
                        else requestMediaPermissions()
                    },
                    onRefresh = { viewModel.refresh() },
                    onStartHeavyProcessing = viewModel::startHeavyProcessing,
                    onStopHeavyProcessing = viewModel::stopHeavyProcessing,
                    onRefreshProcessingProgress = viewModel::refreshProcessingProgress,
                    onCreateCollection = viewModel::createCollection,
                    onAddToCollection = viewModel::addToCollection,
                    onLoadMoreMedia = viewModel::loadMoreMedia,
                    loadCollection = viewModel::mediaInCollection,
                    onLoadMorePeople = viewModel::loadMorePeople,
                    loadPersonFaces = viewModel::personFaces,
                    onOpenPeople = { viewModel.openPeople() },
                    onRenamePerson = viewModel::renamePerson,
                    onMergePeople = viewModel::mergePeople,
                    onSplitFaces = viewModel::splitFaces,
                    onMoveFaces = viewModel::moveFaces,
                    onReviewFaces = viewModel::reviewFaces,
                    searchOptions = state.searchOptions,
                    searchCriteria = state.searchCriteria,
                    searchResults = state.searchResults,
                    searchHasMore = state.searchHasMore,
                    searchLoading = state.searchLoading,
                    onSearch = viewModel::search,
                    onOpenSearch = { viewModel.refreshSearchOptions() },
                    onLoadMoreSearch = viewModel::loadMoreSearch,
                    onCorrectLabels = viewModel::correctLabels,
                    videoSceneProgress = state.videoSceneProgress,
                    loadVideoSceneVideos = viewModel::videoSceneVideos,
                    loadVideoScenes = viewModel::videoScenes,
                    onSetVideoSceneProcessingPaused = viewModel::setVideoSceneProcessingPaused,
                    similarityProgress = state.similarityProgress,
                    loadSimilarMediaGroups = viewModel::similarMediaGroups,
                    duplicateCleanup = state.duplicateCleanup,
                    duplicateEligibilityRevision = state.duplicateEligibilityRevision,
                    checkDuplicateCleanupEligibility = viewModel::checkDuplicateCleanupEligibility,
                    onPickDuplicateBackupDestination = { onPicked ->
                        duplicateCleanupDestPending.value = onPicked
                        launchTreePicker(duplicateCleanupDestLauncher)
                    },
                    onPrepareDuplicateCleanup = viewModel::prepareDuplicateCleanup,
                    onConfirmDuplicateCleanup = viewModel::confirmDuplicateCleanup,
                    onDismissDuplicateCleanup = viewModel::dismissDuplicateCleanup,
                    loadSlideshowPage = viewModel::slideshowPage,
                    loadSlideshowState = viewModel::slideshowState,
                    findSlideshowPosition = viewModel::slideshowPosition,
                    saveSlideshowState = viewModel::saveSlideshowState,
                    backupState = state.backup,
                    restoreManifest = state.restoreManifest,
                    restoreSessions = state.restoreSessions,
                    restoreProgress = state.restoreProgress,
                    restoreMessage = state.restoreMessage,
                    backupVerification = state.backupVerification,
                    onPickBackupDestination = { launchTreePicker(backupDestLauncher) },
                    onStartBackup = viewModel::startBackup,
                    onCancelBackup = viewModel::cancelBackup,
                    onClearBackupSelection = viewModel::clearBackupSelection,
                    onToggleBackupSelection = viewModel::toggleBackupSelection,
                    loadBackupSelectionPage = viewModel::backupSelectionPage,
                    onPickRestoreSource = { launchTreePicker(restoreSourceLauncher) },
                    onPickRestoreSession = viewModel::selectRestoreSession,
                    onDismissRestoreSessions = viewModel::dismissRestoreSessions,
                    onPickRestoreDestination = { onPicked ->
                        restoreDestPending.value = onPicked
                        launchTreePicker(restoreDestLauncher)
                    },
                    onRestore = viewModel::restoreFiles,
                    onVerifyBackup = viewModel::verifyBackup,
                    onRefreshBackup = viewModel::refreshBackupState,
                    placeProgress = state.placeProgress,
                    loadPlaces = viewModel::placesPage,
                    loadPlaceMedia = viewModel::placeMedia,
                    loadPlaceSuggestions = viewModel::placeSuggestions,
                    loadMediaLocation = viewModel::mediaLocation,
                    onAcceptPlaceSuggestion = viewModel::acceptPlaceSuggestion,
                    onDismissPlaceSuggestion = viewModel::dismissPlaceSuggestion,
                    onOpenPlaces = viewModel::startPlaceScan,
                    onRefreshPlaces = viewModel::refreshPlaceProgress,
                    onSetScreensaverEnabled = viewModel::setScreensaverEnabled,
                    onSetScreensaverCollection = viewModel::setScreensaverCollection,
                    onSetAutoBackup = viewModel::setAutoBackupEnabled,
                    onSetAutoBackupInterval = viewModel::setAutoBackupInterval,
                    onCheckAppUpdate = viewModel::checkForAppUpdate,
                    onDownloadInstallUpdate = viewModel::downloadAndInstallUpdate,
                    onToggleMediaSensitive = viewModel::toggleMediaSensitive,
                    onToggleMediaFavorite = viewModel::toggleMediaFavorite,
                    loadFavorites = viewModel::favoritesPage,
                    loadManualTags = viewModel::manualTags,
                    onAddManualTag = viewModel::addManualTag,
                    onRemoveManualTag = viewModel::removeManualTag,
                    loadMemoryYears = viewModel::memoryYears,
                    loadMemoryMedia = viewModel::memoryMedia,
                    onOpenMemories = viewModel::startMemoriesScan,
                    onRefreshMemories = viewModel::refreshMemoriesProgress,
                    loadCameraGroups = viewModel::cameraGroups,
                    loadCameraMedia = viewModel::cameraMedia,
                    onOpenCameras = viewModel::startCameraScan,
                    onRefreshCameras = viewModel::refreshCamerasProgress,
                    loadSimilarGroupKey = viewModel::similarGroupKeyFor,
                    arrangeState = viewModel.arrangeState.collectAsState().value,
                    onBuildArrangePlan = viewModel::buildArrangePlan,
                    onDiscardArrangePlan = viewModel::discardArrangePlan,
                    onOpenArrange = viewModel::refreshArrangePlans,
                    loadArrangePreview = viewModel::arrangePreview,
                    onConfirmArrange = viewModel::confirmArrangePlan,
                    onResumeArrange = viewModel::resumeArrangePlan,
                    onRefreshArrange = viewModel::refreshArrangePlans,
                    loadArrangeMoveErrors = viewModel::arrangeMoveErrors,
                    loadCleanupRuns = viewModel::cleanupRuns,
                    loadCleanupRunFiles = viewModel::cleanupRunFiles,
                    onOpenCleanupHistory = { },
                    clipViewModel = clipViewModel,
                    onPickClipMusic = {
                        runCatching {
                            clipMusicLauncher.launch(arrayOf("audio/*"))
                        }
                    },
                    onPickClipDestination = { onPicked ->
                        clipDestPending.value = onPicked
                        runCatching { clipDestLauncher.launch(null) }
                    },
                    onAddManyToCollection = viewModel::addManyToCollection,
                    onSaveSavedSearch = viewModel::saveSearchFilter,
                    onDeleteSavedSearch = viewModel::deleteSearchFilter
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.invalidateDuplicateCleanupEligibility()
        if (hasMediaReadPermission()) viewModel.startInitialMediaScanIfNeeded()
        if (hasResumedOnce) viewModel.refreshPeriodic()
        hasResumedOnce = true
    }

    /**
     * ثبت گزارش هر توقف غیرمنتظره در حافظهٔ داخلی برنامه؛ در دستگاه‌های TV که
     * دسترسی به logcat ندارند، گزارش در اجرای بعدی داخل برنامه نمایش داده می‌شود.
     */
    private fun installCrashLogger() {
        if (crashLoggerInstalled) return
        crashLoggerInstalled = true
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val file = File(filesDir, "crash-log.txt")
                if (file.length() > 8_000) file.delete()
                val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                    .format(Date())
                file.appendText(
                    "\n==== $timestamp | thread=${thread.name}\n" +
                        Log.getStackTraceString(error)
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.ACCESS_MEDIA_LOCATION,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.ACCESS_MEDIA_LOCATION,
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
        )
        else -> arrayOf(Manifest.permission.ACCESS_MEDIA_LOCATION, Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasMediaLocationPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasMediaReadPermission(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        Build.VERSION.SDK_INT >= 33 -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        else -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private companion object {
        private var crashLoggerInstalled = false
    }
}
