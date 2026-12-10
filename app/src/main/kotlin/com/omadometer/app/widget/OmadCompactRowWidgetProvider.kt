package com.omadometer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.text.format.DateFormat
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.ui.components.formatSignedNetCalories
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class OmadCompactRowWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context, appWidgetManager, appWidgetIds)
                OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadCompactRowWidgetProvider::class.java)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        OmadWidgetRefresher.syncTimerAlarm(context)
    }

    companion object {
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, OmadCompactRowWidgetProvider::class.java)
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
            val container = app.container
            val todayIso = LocalDate.now().toString()

            val settings = container.settingsRepository.getCurrentSettings()
            val meals = container.mealRepository.observeMealsForDate(todayIso).first()
            val activities = container.activityRepository.observeActivitiesForDate(todayIso).first()

            val consumed = MealRepository.computeTotals(meals)
            val burned = ActivityRepository.computeTotalBurned(activities)
            val targetCal = settings.targets.calories
            val isSystem24Hour = DateFormat.is24HourFormat(context)

            val timerStatus = OmadTimerCalculator.computeStatus(
                config = settings.omadSchedule,
                now = LocalDateTime.now(),
                timeFormat = settings.timeFormat,
                isSystem24Hour = isSystem24Hour,
                includeSeconds = false
            )

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                3,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val isDark = OmadWidgetRefresher.isDeviceDark(context)
            val cardBg = if (isDark) R.drawable.widget_bg_card_dark else R.drawable.widget_bg_card_light
            val chipBg = if (isDark) R.drawable.widget_bg_chip_dark else R.drawable.widget_bg_chip_light

            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")
            val accentText = Color.parseColor(if (isDark) "#81D5CB" else "#0E6B63")
            val chipText = Color.parseColor(if (isDark) "#A7F3EA" else "#00201D")
            val errorText = Color.parseColor(if (isDark) "#FFB4AB" else "#BA1A1A")
            val trackColor = Color.parseColor(if (isDark) "#2F3A38" else "#C7D6D2")

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_compact_row)
                views.setOnClickPendingIntent(R.id.widget_compact_root, pendingIntent)

                views.setInt(R.id.widget_compact_root, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_compact_net_badge, "setBackgroundResource", chipBg)

                views.setTextColor(R.id.widget_compact_cal_value, primaryText)
                views.setTextColor(R.id.widget_compact_net_badge, chipText)
                views.setTextColor(R.id.widget_compact_cal_target, secondaryText)
                views.setTextColor(R.id.widget_compact_timer_headline, secondaryText)
                views.setTextColor(R.id.widget_compact_timer_countdown, primaryText)
                views.setTextColor(R.id.widget_compact_timer_subtitle, secondaryText)

                // Left: Calories & Net
                views.setTextViewText(
                    R.id.widget_compact_cal_value,
                    "${PortionRatioEngine.formatCalories(consumed.calories)} kcal"
                )
                views.setTextViewText(
                    R.id.widget_compact_net_badge,
                    "Net: ${formatSignedNetCalories(consumed.calories, burned)}"
                )

                if (targetCal != null && targetCal > 0) {
                    val remaining = targetCal - consumed.calories.roundToInt()
                    val remainingLabel = if (remaining >= 0) "$remaining kcal left" else "${-remaining} kcal over"
                    views.setTextViewText(R.id.widget_compact_cal_remaining, remainingLabel)
                    views.setTextColor(
                        R.id.widget_compact_cal_remaining,
                        if (remaining >= 0) accentText else errorText
                    )
                    views.setTextViewText(R.id.widget_compact_cal_target, "Target: $targetCal kcal")
                    val progress = ((consumed.calories / targetCal.toDouble()) * 100.0)
                        .roundToInt()
                        .coerceIn(0, 100)
                    views.setProgressBar(R.id.widget_compact_cal_progress, 100, progress, false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressTintList",
                            ColorStateList.valueOf(if (consumed.calories > targetCal) errorText else accentText)
                        )
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressBackgroundTintList",
                            ColorStateList.valueOf(trackColor)
                        )
                    }
                } else {
                    views.setTextViewText(R.id.widget_compact_cal_remaining, "No target set")
                    views.setTextColor(R.id.widget_compact_cal_remaining, secondaryText)
                    views.setTextViewText(R.id.widget_compact_cal_target, "Tap to configure")
                    views.setProgressBar(R.id.widget_compact_cal_progress, 100, 0, false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressTintList",
                            ColorStateList.valueOf(accentText)
                        )
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressBackgroundTintList",
                            ColorStateList.valueOf(trackColor)
                        )
                    }
                }

                // Right: Fasting Timer
                views.setTextViewText(R.id.widget_compact_timer_headline, timerStatus.headline)
                views.setTextViewText(R.id.widget_compact_timer_countdown, timerStatus.countdownText)
                views.setTextViewText(R.id.widget_compact_timer_subtitle, timerStatus.scheduleSubtitle)

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
