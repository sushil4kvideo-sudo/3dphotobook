package com.example.cloud

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MemoryBookDao
import com.example.data.model.BookWithPages
import com.example.render.PageBitmapRenderer
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface CloudAlbumsUiState {
    data object Loading : CloudAlbumsUiState
    data class Success(val albums: List<CloudAlbum>) : CloudAlbumsUiState
    data class Error(val message: String) : CloudAlbumsUiState
}

class CloudSyncViewModel(
    private val syncRepository: CloudSyncRepository,
    private val localDao: MemoryBookDao,
    private val currentUserId: String
) : ViewModel() {

    val cloudAlbumsState: StateFlow<CloudAlbumsUiState> =
        syncRepository.observeCloudAlbums(currentUserId)
            .map<List<CloudAlbum>, CloudAlbumsUiState> { CloudAlbumsUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing cloud albums", rootError)
                emit(CloudAlbumsUiState.Error(rootError.message ?: "Failed to load cloud albums"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
                initialValue = CloudAlbumsUiState.Loading
            )

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    fun clearSyncMessage() {
        _syncMessage.value = null
    }

    fun backupAllBooks(books: List<BookWithPages>, pageRenderer: PageBitmapRenderer) {
        if (books.isEmpty()) {
            _syncMessage.value = "No albums to back up yet."
            return
        }
        viewModelScope.launch {
            _isSyncing.value = true
            syncRepository.backupBooksToCloud(currentUserId, books, pageRenderer)
                .onSuccess { count ->
                    _syncMessage.value = "Backed up $count album(s) to Cloud."
                }
                .onFailure { err ->
                    _syncMessage.value = err.message ?: "Cloud backup failed."
                }
            _isSyncing.value = false
        }
    }

    fun restoreFromCloud(filesDir: File) {
        val currentState = cloudAlbumsState.value
        val albums = (currentState as? CloudAlbumsUiState.Success)?.albums.orEmpty()
        if (albums.isEmpty()) {
            _syncMessage.value = "No backed-up cloud albums found for this account."
            return
        }
        viewModelScope.launch {
            _isSyncing.value = true
            syncRepository.restoreMissingAlbumsToLocal(
                userId = currentUserId,
                cloudAlbums = albums,
                localDao = localDao,
                filesDir = filesDir
            ).onSuccess { count ->
                _syncMessage.value = if (count > 0) {
                    "Restored $count album(s) from Cloud."
                } else {
                    "All cloud albums are already synced on this device."
                }
            }.onFailure { err ->
                _syncMessage.value = err.message ?: "Cloud restore failed."
            }
            _isSyncing.value = false
        }
    }

    fun deleteCloudAlbum(albumId: String) {
        viewModelScope.launch {
            _isSyncing.value = true
            syncRepository.deleteCloudAlbum(currentUserId, albumId)
                .onSuccess {
                    _syncMessage.value = "Removed album from Cloud backup."
                }
                .onFailure { err ->
                    _syncMessage.value = err.message ?: "Could not delete cloud album."
                }
            _isSyncing.value = false
        }
    }

    private companion object {
        const val TAG = "CloudSyncVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
