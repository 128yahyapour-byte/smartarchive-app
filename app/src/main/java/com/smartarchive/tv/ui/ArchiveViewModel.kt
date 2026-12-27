package com.smartarchive.tv.ui

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartarchive.tv.data.ArchiveCollection
import com.smartarchive.tv.data.ArchiveCounts
import com.smartarchive.tv.data.ArchiveDatabase
import com.smartarchive.tv.data.MediaEntry
import com.smartarchive.tv.data.MediaPage
import com.smartarchive.tv.processing.ArchiveScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ArchiveUiState(
    val media: List<MediaEntry> = emptyList(),
    val mediaHasMore: Boolean = false,
    val collections: List<ArchiveCollection> = emptyList(),
    val counts: ArchiveCounts = ArchiveCounts(0, 0, 0),
    val message: String = ""
)

class ArchiveViewModel(application: Application) : AndroidViewModel(application) {
    private val database = ArchiveDatabase(application)
    private val _state = MutableStateFlow(ArchiveUiState())
    val state: StateFlow<ArchiveUiState> = _state

    fun refresh(resetMedia: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            val loadedCount = if (resetMedia) 0 else _state.value.media.size
            val page = database.mediaPage(limit = loadedCount.coerceAtLeast(MEDIA_PAGE_SIZE))
            val collections = database.collections()
            val counts = database.counts()
            _state.value = _state.value.copy(
                media = page.entries,
                mediaHasMore = page.hasMore,
                collections = collections,
                counts = counts
            )
        }
    }

    suspend fun loadMoreMedia() = withContext(Dispatchers.IO) {
        val current = _state.value
        if (current.mediaHasMore) {
            val page = database.mediaPage(offset = current.media.size, limit = MEDIA_PAGE_SIZE)
            _state.value = current.copy(
                media = current.media + page.entries,
                mediaHasMore = page.hasMore
            )
        }
    }

    fun resumeConfiguredSources() {
        viewModelScope.launch(Dispatchers.IO) {
            if (database.hasSources()) ArchiveScheduler.schedule(getApplication())
            refresh(resetMedia = true)
        }
    }

    fun startMediaStoreIndexing() {
        viewModelScope.launch(Dispatchers.IO) {
            database.addMediaStoreSource()
            database.resetScanCheckpoints()
            ArchiveScheduler.schedule(getApplication())
            refresh()
        }
    }

    fun addFolder(treeUri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val treeId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
            val label = treeId.substringAfterLast(':').ifBlank { "پوشهٔ انتخاب‌شده" }
            database.addFolderSource(treeUri.toString(), label, rootUri.toString())
            ArchiveScheduler.schedule(getApplication())
            refresh()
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

    suspend fun mediaInCollection(collectionId: Long, offset: Int): MediaPage = withContext(Dispatchers.IO) {
        database.mediaInCollectionPage(collectionId, offset)
    }

    companion object {
        const val MEDIA_PAGE_SIZE = 200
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
