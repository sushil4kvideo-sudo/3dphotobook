package com.example.cloud

import android.content.Context
import android.content.Intent
import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.MemoryBookDao
import com.example.data.repository.MemoryBookRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class GooglePhotosUiState(
    val linkStatus: GooglePhotosLinkStatus = GooglePhotosLinkStatus(),
    val isAuthorizing: Boolean = false,
    val isWaitingForPicker: Boolean = false,
    val isImporting: Boolean = false,
    val downloadedCount: Int = 0,
    val totalToDownload: Int = 0,
    val activeSessionId: String? = null,
    val activePickerUri: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class GooglePhotosViewModel(
    private val appContext: Context,
    private val localDao: MemoryBookDao,
    private val accountKey: String,
    private val accountEmail: String?,
    private val photosRepository: GooglePhotosRepository = GooglePhotosRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GooglePhotosUiState(
            linkStatus = GooglePhotosLinkPrefs.read(appContext, accountKey)
        )
    )
    val uiState: StateFlow<GooglePhotosUiState> = _uiState.asStateFlow()

    private var activeAccessToken: String? = null
    private var pollingJob: Job? = null

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun startLinkOrImport(
        hostContext: Context,
        onNeedResolution: (IntentSender) -> Unit,
        onLaunchPicker: (String) -> Unit
    ) {
        val current = _uiState.value
        if (current.isAuthorizing || current.isImporting) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isAuthorizing = true,
                    errorMessage = null,
                    statusMessage = null
                )
            }
            when (val outcome = requestGooglePhotosAuthorization(hostContext, accountEmail)) {
                is GooglePhotosAuthOutcome.Authorized -> {
                    activeAccessToken = outcome.accessToken
                    val updatedLink = GooglePhotosLinkPrefs.markLinked(
                        appContext,
                        accountKey,
                        accountEmail
                    )
                    _uiState.update { it.copy(linkStatus = updatedLink) }
                    createAndLaunchSession(outcome.accessToken, onLaunchPicker)
                }

                is GooglePhotosAuthOutcome.NeedsResolution -> {
                    _uiState.update { it.copy(isAuthorizing = false) }
                    onNeedResolution(outcome.intentSender)
                }

                is GooglePhotosAuthOutcome.Cancelled -> {
                    _uiState.update {
                        it.copy(
                            isAuthorizing = false,
                            errorMessage = "Google Photos permission was cancelled or declined."
                        )
                    }
                }

                is GooglePhotosAuthOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isAuthorizing = false,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun handleAuthorizationIntentResult(
        hostContext: Context,
        resultCode: Int,
        intentData: Intent?,
        onLaunchPicker: (String) -> Unit
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthorizing = true, errorMessage = null) }
            when (val outcome = extractGooglePhotosAuthFromIntent(hostContext, resultCode, intentData)) {
                is GooglePhotosAuthOutcome.Authorized -> {
                    activeAccessToken = outcome.accessToken
                    val updatedLink = GooglePhotosLinkPrefs.markLinked(
                        appContext,
                        accountKey,
                        accountEmail
                    )
                    _uiState.update { it.copy(linkStatus = updatedLink) }
                    createAndLaunchSession(outcome.accessToken, onLaunchPicker)
                }

                is GooglePhotosAuthOutcome.Cancelled -> {
                    _uiState.update {
                        it.copy(
                            isAuthorizing = false,
                            errorMessage = "Google Photos permission was cancelled. Tap Link Google Photos and approve access to continue."
                        )
                    }
                }

                is GooglePhotosAuthOutcome.NeedsResolution -> {
                    _uiState.update {
                        it.copy(
                            isAuthorizing = false,
                            errorMessage = "Additional consent is required for Google Photos."
                        )
                    }
                }

                is GooglePhotosAuthOutcome.Error -> {
                    _uiState.update {
                        it.copy(
                            isAuthorizing = false,
                            errorMessage = outcome.message
                        )
                    }
                }
            }
        }
    }

    fun pollSessionOnceNow() {
        val state = _uiState.value
        val sessionId = state.activeSessionId ?: return
        val token = activeAccessToken ?: return
        if (!state.isWaitingForPicker || state.isImporting) return

        viewModelScope.launch {
            photosRepository.getPickerSession(token, sessionId)
                .onSuccess { session ->
                    if (session.mediaItemsSet) {
                        pollingJob?.cancel()
                        importSessionMedia(token, session.id)
                    }
                }
                .onFailure { err ->
                    if (err is GooglePhotosUnauthorizedException) {
                        pollingJob?.cancel()
                        _uiState.update {
                            it.copy(
                                isWaitingForPicker = false,
                                activeSessionId = null,
                                activePickerUri = null,
                                errorMessage = err.message
                            )
                        }
                    }
                }
        }
    }

    fun cancelActivePicker() {
        val sessionId = _uiState.value.activeSessionId
        val token = activeAccessToken
        pollingJob?.cancel()
        pollingJob = null
        _uiState.update {
            it.copy(
                isAuthorizing = false,
                isWaitingForPicker = false,
                activeSessionId = null,
                activePickerUri = null,
                statusMessage = "Google Photos selection cancelled."
            )
        }
        if (sessionId != null && token != null) {
            viewModelScope.launch {
                photosRepository.deletePickerSession(token, sessionId)
            }
        }
    }

    fun unlinkGooglePhotos() {
        pollingJob?.cancel()
        pollingJob = null
        activeAccessToken = null
        val cleared = GooglePhotosLinkPrefs.clear(appContext, accountKey)
        _uiState.update {
            GooglePhotosUiState(
                linkStatus = cleared,
                statusMessage = "Google Photos unlinked."
            )
        }
    }

    private suspend fun createAndLaunchSession(
        accessToken: String,
        onLaunchPicker: (String) -> Unit
    ) {
        photosRepository.createPickerSession(accessToken)
            .onSuccess { session ->
                val launchUri = GooglePhotosRepository.buildLaunchPickerUri(session.pickerUri)
                _uiState.update {
                    it.copy(
                        isAuthorizing = false,
                        isWaitingForPicker = true,
                        activeSessionId = session.id,
                        activePickerUri = launchUri
                    )
                }
                onLaunchPicker(launchUri)
                startPollingSession(accessToken, session)
            }
            .onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuthorizing = false,
                        errorMessage = err.message ?: "Could not start Google Photos picker."
                    )
                }
            }
    }

    private fun startPollingSession(accessToken: String, initialSession: PickerSession) {
        pollingJob?.cancel()
        pollingJob = viewModelScope.launch {
            val pollMs = (initialSession.pollIntervalSeconds.coerceIn(2L, 10L)) * 1000L
            repeat(120) {
                if (!isActive) return@launch
                delay(pollMs)
                val result = photosRepository.getPickerSession(accessToken, initialSession.id)
                val session = result.getOrNull()
                if (session != null && session.mediaItemsSet) {
                    importSessionMedia(accessToken, session.id)
                    return@launch
                }
                val err = result.exceptionOrNull()
                if (err is GooglePhotosUnauthorizedException) {
                    _uiState.update {
                        it.copy(
                            isWaitingForPicker = false,
                            activeSessionId = null,
                            activePickerUri = null,
                            errorMessage = err.message
                        )
                    }
                    return@launch
                }
            }
            _uiState.update {
                it.copy(
                    isWaitingForPicker = false,
                    activeSessionId = null,
                    activePickerUri = null,
                    errorMessage = "Google Photos picker timed out. Tap Link Google Photos to try again."
                )
            }
        }
    }

    private suspend fun importSessionMedia(accessToken: String, sessionId: String) {
        if (_uiState.value.isImporting) return
        _uiState.update {
            it.copy(
                isWaitingForPicker = false,
                isImporting = true,
                downloadedCount = 0,
                totalToDownload = 0,
                errorMessage = null
            )
        }
        try {
            val repo = MemoryBookRepository(localDao)
            val result = photosRepository.importPickedPhotosAndCreateBooks(
                accessToken = accessToken,
                sessionId = sessionId,
                filesDir = appContext.filesDir,
                bookRepository = repo,
                onProgress = { done, total ->
                    _uiState.update {
                        it.copy(downloadedCount = done, totalToDownload = total)
                    }
                }
            ).getOrThrow()

            val updatedLink = GooglePhotosLinkPrefs.markLinked(
                context = appContext,
                accountKey = accountKey,
                email = accountEmail,
                addedPhotosCount = result.downloadedCount
            )
            val msg = when {
                result.downloadedCount > 0 ->
                    "Created ${result.affectedBookCount} 3D book(s) from ${result.downloadedCount} Google Photo(s)!"
                result.skippedCount > 0 ->
                    "Selected Google Photos are already in your MemoryBook library."
                else ->
                    "No photos were selected in Google Photos."
            }
            _uiState.update {
                it.copy(
                    linkStatus = updatedLink,
                    isImporting = false,
                    activeSessionId = null,
                    activePickerUri = null,
                    statusMessage = msg
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    isImporting = false,
                    activeSessionId = null,
                    activePickerUri = null,
                    errorMessage = e.message ?: "Failed to import Google Photos."
                )
            }
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        super.onCleared()
    }
}
