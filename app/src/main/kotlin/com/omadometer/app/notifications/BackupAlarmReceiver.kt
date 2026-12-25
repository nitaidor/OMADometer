package com.omadometer.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omadometer.app.OmadApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BackupAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val scheduler = BackupScheduler(context)
        scheduler.enqueueBackupWorkerNow()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? OmadApplication
                if (app != null) {
                    val config = app.container.settingsRepository.getCurrentSettings().backupConfig
                    scheduler.rescheduleFromConfig(config, app.container.settingsRepository)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
