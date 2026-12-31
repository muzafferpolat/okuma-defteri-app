package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppUpdateRepository
import com.example.model.AppUpdateManifest
import com.example.model.ReleaseEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class UpdateUiState(
    val currentVersionCode: Int,
    val currentVersionName: String,
    val manifest: AppUpdateManifest? = null,
    val lastCheckedMillis: Long? = null,
    val isChecking: Boolean = false,
    val isOfflineFallback: Boolean = false,
    val hasCheckedOnce: Boolean = false,
    val errorOccurred: Boolean = false,
    val isDownloading: Boolean = false,
    val downloadProgress: Int = -1,
    val downloadedApk: File? = null,
    val downloadedVersionCode: Int? = null
) {
    val hasUpdate: Boolean
        get() = manifest != null && manifest.latestVersionCode > currentVersionCode

    val isApkReadyForLatest: Boolean
        get() = hasUpdate &&
            downloadedApk != null &&
            downloadedApk.exists() &&
            downloadedVersionCode == manifest?.latestVersionCode

    val latestRelease: ReleaseEntry?
        get() = manifest?.let { m ->
            m.releases.firstOrNull { it.versionCode == m.latestVersionCode }
                ?: m.releases.firstOrNull()
        }
}

class UpdateViewModel(
    private val repository: AppUpdateRepository,
    currentVersionCode: Int,
    currentVersionName: String
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersionCode = currentVersionCode,
            currentVersionName = currentVersionName
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        val cached = repository.loadCached()
        if (cached != null) {
            _uiState.update {
                it.copy(
                    manifest = cached.manifest,
                    lastCheckedMillis = cached.lastCheckedMillis.takeIf { ts -> ts > 0L }
                )
            }
        }
    }

    fun checkForUpdates(force: Boolean = true) {
        if (_uiState.value.isChecking || _uiState.value.isDownloading) return

        val lastChecked = _uiState.value.lastCheckedMillis ?: 0L
        val elapsedMillis = System.currentTimeMillis() - lastChecked
        if (!force && lastChecked > 0L && elapsedMillis < ONE_DAY_MILLIS) {
            _uiState.update {
                it.copy(
                    hasCheckedOnce = true,
                    errorOccurred = false
                )
            }
            return
        }

        _uiState.update { it.copy(isChecking = true, errorOccurred = false) }
        viewModelScope.launch {
            val result = repository.fetchAndCacheLatest()
            result.fold(
                onSuccess = { fresh ->
                    _uiState.update { current ->
                        val keepApk = current.downloadedVersionCode == fresh.manifest.latestVersionCode
                        current.copy(
                            manifest = fresh.manifest,
                            lastCheckedMillis = fresh.lastCheckedMillis,
                            isChecking = false,
                            isOfflineFallback = false,
                            hasCheckedOnce = true,
                            errorOccurred = false,
                            downloadedApk = if (keepApk) current.downloadedApk else null,
                            downloadedVersionCode = if (keepApk) current.downloadedVersionCode else null
                        )
                    }
                },
                onFailure = {
                    val cached = repository.loadCached()
                    _uiState.update { current ->
                        val fallbackManifest = cached?.manifest ?: current.manifest
                        current.copy(
                            manifest = fallbackManifest,
                            lastCheckedMillis = cached?.lastCheckedMillis?.takeIf { ts -> ts > 0L }
                                ?: current.lastCheckedMillis,
                            isChecking = false,
                            isOfflineFallback = fallbackManifest != null,
                            hasCheckedOnce = true,
                            errorOccurred = true
                        )
                    }
                }
            )
        }
    }

    fun downloadAndPrepareInstall(
        apkUrl: String,
        targetVersionCode: Int,
        onReadyToInstall: (File) -> Unit,
        onDownloadError: () -> Unit
    ) {
        val existing = _uiState.value
        if (existing.isDownloading) return
        val cachedFile = existing.downloadedApk
        if (cachedFile != null &&
            cachedFile.exists() &&
            existing.downloadedVersionCode == targetVersionCode
        ) {
            onReadyToInstall(cachedFile)
            return
        }

        _uiState.update {
            it.copy(
                isDownloading = true,
                downloadProgress = -1
            )
        }
        viewModelScope.launch {
            val result = repository.downloadApk(apkUrl) { progress ->
                _uiState.update { it.copy(downloadProgress = progress) }
            }
            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = 100,
                            downloadedApk = apkFile,
                            downloadedVersionCode = targetVersionCode
                        )
                    }
                    onReadyToInstall(apkFile)
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isDownloading = false,
                            downloadProgress = -1,
                            downloadedApk = null,
                            downloadedVersionCode = null
                        )
                    }
                    onDownloadError()
                }
            )
        }
    }

    private companion object {
        const val ONE_DAY_MILLIS = 24L * 60L * 60L * 1000L
    }
}
