package com.omadometer.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.UiModeManager
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.os.SystemClock
import com.omadometer.app.OmadApplication
import com.omadometer.app.domain.model.OmadMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object OmadWidgetRefresher {

    private const val TICK_INTERVAL_MS = 60_000L
    private const val TICK_REQUEST_CODE = 4201

    fun refreshAll(context: Context, excludeProvider: Class<*>? = null) {
        val appContext = context.applicationContext
        if ((appContext as? OmadApplication)?.isRestoring == true) return
        if (excludeProvider != OmadSummaryWidgetProvider::class.java) {
            OmadSummaryWidgetProvider.refreshAll(appContext)
        }
        if (excludeProvider != OmadCaloriesWidgetProvider::class.java) {
            OmadCaloriesWidgetProvider.refreshAll(appContext)
        }
        if (excludeProvider != OmadTimerWidgetProvider::class.java) {
            OmadTimerWidgetProvider.refreshAll(appContext)
        }
        if (excludeProvider != OmadCompactRowWidgetProvider::class.java) {
            OmadCompactRowWidgetProvider.refreshAll(appContext)
        }
        if (excludeProvider != OmadWeightWidgetProvider::class.java) {
            OmadWeightWidgetProvider.refreshAll(appContext)
        }
        syncTimerAlarm(appContext)
    }

    fun isDeviceDark(context: Context): Boolean {
        val uiModeManager = context.getSystemService(UiModeManager::class.java)
        return when (uiModeManager?.nightMode) {
            UiModeManager.MODE_NIGHT_YES -> true
            UiModeManager.MODE_NIGHT_NO -> false
            else -> (Resources.getSystem().configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    fun syncTimerAlarm(context: Context) {
        val appContext = context.applicationContext
        val manager = AppWidgetManager.getInstance(appContext)
        val hasTimerWidget =
            manager.getAppWidgetIds(ComponentName(appContext, OmadTimerWidgetProvider::class.java)).isNotEmpty() ||
                manager.getAppWidgetIds(ComponentName(appContext, OmadCompactRowWidgetProvider::class.java)).isNotEmpty()

        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = tickPendingIntent(appContext)

        if (!hasTimerWidget) {
            alarmManager.cancel(pendingIntent)
            return
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            runCatching {
                val app = appContext as? OmadApplication ?: return@launch
                if (app.isRestoring) return@launch
                val settings = app.container.settingsRepository.getCurrentSettings()
                if (settings.omadSchedule.mode == OmadMode.OFF) {
                    alarmManager.cancel(pendingIntent)
                } else {
                    // Non-wakeup ELAPSED_REALTIME alarm: never wakes a sleeping/locked device.
                    alarmManager.set(
                        AlarmManager.ELAPSED_REALTIME,
                        SystemClock.elapsedRealtime() + TICK_INTERVAL_MS,
                        pendingIntent
                    )
                }
            }
        }
    }

    private fun tickPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, OmadWidgetTickReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            TICK_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

class OmadWidgetTickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        OmadWidgetRefresher.refreshAll(context.applicationContext)
    }
}
