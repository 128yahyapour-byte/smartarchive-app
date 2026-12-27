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
                    if (grants.values.any { it }) viewModel.startMediaStoreIndexing()
                }
                val folderLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { treeUri: Uri? ->
                    if (treeUri != null) {
                        try {
                            context.contentResolver.takePersistableUriPermission(
                                treeUri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                            viewModel.addFolder(treeUri)
                        } catch (_: SecurityException) {
                            // The selected provider may not offer a persistable grant.
                        }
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
                    onSetVideoSceneProcessingPaused = viewModel::setVideoSceneProcessingPaused
                )
            }
        }
    }

    private fun mediaPermissions(): Array<String> = when {
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO
        )
        else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    private fun hasMediaReadPermission(): Boolean = when {
        Build.VERSION.SDK_INT >= 34 -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        Build.VERSION.SDK_INT >= 33 -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        else -> ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }
}
