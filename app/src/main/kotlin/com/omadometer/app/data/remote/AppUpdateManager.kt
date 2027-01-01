package com.omadometer.app.data.remote

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

object AppLinks {
    const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.omadometer.app"
    const val REPO_HTML_URL = "https://github.com/nitaidor/OMADometer"
    const val PRIVACY_POLICY_URL = "https://nitaidor.github.io/OMADometer/privacy.html"
    const val TERMS_OF_USE_URL = "https://nitaidor.github.io/OMADometer/terms.html"
}

data class ReleaseNotesItem(
    val tag: String,
    val title: String,
    val publishedDateLabel: String?,
    val notesMarkdown: String
)

data class AvailableUpdateInfo(
    val currentVersionTag: String,
    val latestTag: String,
    val releaseTitle: String,
    val publishedDateLabel: String?,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val releaseHtmlUrl: String,
    val newerReleases: List<ReleaseNotesItem> = emptyList()
)

sealed interface UpdateDialogState {
    data object Hidden : UpdateDialogState
    data object Checking : UpdateDialogState
    data class UpToDate(
        val currentVersionTag: String,
        val pastReleases: List<ReleaseNotesItem> = emptyList()
    ) : UpdateDialogState
    data class UpdateAvailable(val info: AvailableUpdateInfo) : UpdateDialogState
    data class Downloading(val info: AvailableUpdateInfo, val progressPercent: Int?) : UpdateDialogState
    data class PermissionRequired(val info: AvailableUpdateInfo, val apkFilePath: String) : UpdateDialogState
    data class Error(val message: String, val retryInfo: AvailableUpdateInfo? = null) : UpdateDialogState
}

interface AppUpdateManager {
    val isSupported: Boolean
    val dialogState: StateFlow<UpdateDialogState>
    fun checkOnForegroundIfNeeded()
    fun checkForUpdatesManual()
    fun startDownloadAndInstall(info: AvailableUpdateInfo)
    fun openInstallUnknownAppsSettings(uiContext: Context)
    fun onResumeFromPermissionSettings()
    fun dismissDialog()
}
