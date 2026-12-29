package com.smartarchive.tv

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.smartarchive.tv.ui.ArchiveScreen
import com.smartarchive.tv.ui.ArchiveViewModel
import com.smartarchive.tv.ui.SmartArchiveTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val viewModel: ArchiveViewModel by viewModels {
        ArchiveViewModel.Factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            SmartArchiveTheme {
                val context = LocalContext.current
                val state by viewModel.state.collectAsState()
                val mediaPermissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    if (grants.any { (permission, granted) ->
                            granted && permission != Manifest.permission.ACCESS_MEDIA_LOCATION
                        }
                    ) viewModel.startMediaStoreIndexing()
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

                LaunchedEffect(Unit) {
                    viewModel.resumeConfiguredSources()
                    while (true) {
                        delay(15_000)
                        viewModel.refresh()
                    }
                }

                ArchiveScreen(
                    state = state,
                    canReadMedia = hasMediaReadPermission(),
                    canReadMediaLocation = hasMediaLocationPermission(),
                    onRequestMediaPermission = {
                        mediaPermissionLauncher.launch(mediaPermissions())
                    },
                    onChooseFolder = { folderLauncher.launch(null) },
                    onStartIndexing = { viewModel.startMediaStoreIndexing() },
                    onCreateCollection = viewModel::createCollection,
                    onAddToCollection = viewModel::addToCollection,
                    onLoadMoreMedia = viewModel::loadMoreMedia,
                    loadCollection = viewModel::mediaInCollection,
                    onLoadMorePeople = viewModel::loadMorePeople,
                    loadPersonFaces = viewModel::personFaces,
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
                        duplicateCleanupDestLauncher.launch(null)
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
                    onPickBackupDestination = { backupDestLauncher.launch(null) },
                    onStartBackup = viewModel::startBackup,
                    onCancelBackup = viewModel::cancelBackup,
                    onClearBackupSelection = viewModel::clearBackupSelection,
                    onToggleBackupSelection = viewModel::toggleBackupSelection,
                    loadBackupSelectionPage = viewModel::backupSelectionPage,
                    onPickRestoreSource = { restoreSourceLauncher.launch(null) },
                    onPickRestoreSession = viewModel::selectRestoreSession,
                    onDismissRestoreSessions = viewModel::dismissRestoreSessions,
                    onPickRestoreDestination = { onPicked ->
                        restoreDestPending.value = onPicked
                        restoreDestLauncher.launch(null)
                    },
                    onRestore = viewModel::restoreFiles,
                    onVerifyBackup = viewModel::verifyBackup,
                    onRefreshBackup = viewModel::refreshBackupState,
                    placeProgress = state.placeProgress,
                    loadPlaces = viewModel::placesPage,
                    loadPlaceMedia = viewModel::placeMedia,
                    loadPlaceSuggestions = viewModel::placeSuggestions,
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
                    onOpenCleanupHistory = { }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.invalidateDuplicateCleanupEligibility()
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
}
