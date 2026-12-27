package com.omadometer.app.data.remote

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class NoOpAppUpdateManager : AppUpdateManager {
    override val isSupported: Boolean = false
    override val dialogState: StateFlow<UpdateDialogState> =
        MutableStateFlow<UpdateDialogState>(UpdateDialogState.Hidden).asStateFlow()

    override fun checkOnForegroundIfNeeded() = Unit
    override fun checkForUpdatesManual() = Unit
    override fun startDownloadAndInstall(info: AvailableUpdateInfo) = Unit
    override fun openInstallUnknownAppsSettings(uiContext: Context) = Unit
    override fun onResumeFromPermissionSettings() = Unit
    override fun dismissDialog() = Unit
}
