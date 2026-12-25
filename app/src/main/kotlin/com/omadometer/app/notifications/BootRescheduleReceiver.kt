package com.omadometer.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.omadometer.app.OmadApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? OmadApplication
                if (app != null) {
                    val settings = app.container.settingsRepository.getCurrentSettings()
                    OmadReminderScheduler(context).rescheduleAll(
                        config = settings.omadSchedule,
                        timeFormat = settings.timeFormat
                    )
                    BackupScheduler(context).applyScheduleAndCheckMissed(
                        settingsRepository = app.container.settingsRepository,
                        runCatchUpIfMissed = true
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
