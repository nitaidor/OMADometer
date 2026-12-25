package com.omadometer.app.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.omadometer.app.OmadApplication
import com.omadometer.app.data.backup.BackupResult

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? OmadApplication ?: return Result.failure()
        return when (app.container.backupManager.runAutoBackup()) {
            is BackupResult.Success -> Result.success()
            is BackupResult.Error -> Result.failure()
        }
    }
}
