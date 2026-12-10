package com.omadometer.app.widget

import android.app.PendingIntent
import android.app.UiModeManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.text.format.DateFormat
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.OmadTimerCalculator
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OmadTimerWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, OmadTimerWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return

            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                updateWidgets(appContext, manager, ids)
            }
        }

        private suspend fun updateWidgets(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            val app = context.applicationContext as? OmadApplication ?: return
            val settings = app.container.settingsRepository.getCurrentSettings()
            val isSystem24Hour = DateFormat.is24HourFormat(context)

            val timerStatus = OmadTimerCalculator.computeStatus(
                config = settings.omadSchedule,
                now = LocalDateTime.now(),
                timeFormat = settings.timeFormat,
                isSystem24Hour = isSystem24Hour
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                2,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val uiModeManager = context.getSystemService(UiModeManager::class.java)
            val isDark = when (uiModeManager?.nightMode) {
                UiModeManager.MODE_NIGHT_YES -> true
                UiModeManager.MODE_NIGHT_NO -> false
                else -> (Resources.getSystem().configuration.uiMode and
                    Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            }

            val cardBg = if (isDark) R.drawable.widget_bg_card_dark else R.drawable.widget_bg_card_light
            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_timer_only)
                views.setOnClickPendingIntent(R.id.widget_timer_only_root, pendingIntent)

                views.setInt(R.id.widget_timer_only_root, "setBackgroundResource", cardBg)
                views.setTextColor(R.id.widget_timer_only_headline, secondaryText)
                views.setTextColor(R.id.widget_timer_only_countdown, primaryText)
                views.setTextColor(R.id.widget_timer_only_subtitle, secondaryText)

                views.setTextViewText(R.id.widget_timer_only_headline, timerStatus.headline)
                views.setTextViewText(R.id.widget_timer_only_countdown, timerStatus.countdownText)
                views.setTextViewText(R.id.widget_timer_only_subtitle, timerStatus.scheduleSubtitle)

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
