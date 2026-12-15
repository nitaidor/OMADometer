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
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.ui.components.formatSignedNetCalories
import com.omadometer.app.util.AppLocaleHelper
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

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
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
            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
            val meals = container.mealRepository.observeMealsForDate(todayIso).first()
            val activities = container.activityRepository.observeActivitiesForDate(todayIso).first()

            val consumed = MealRepository.computeTotals(meals)
            val burned = ActivityRepository.computeTotalBurned(activities)
            val targetCal = settings.targets.calories
            val isSystem24Hour = DateFormat.is24HourFormat(context)

            val timerStatus = OmadTimerCalculator.computeStatus(
                context = localizedCtx,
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

            val calText = localizedCtx.getString(
                R.string.metric_calories_value,
                PortionRatioEngine.formatCalories(consumed.calories)
            )
            val netText = localizedCtx.getString(
                R.string.metric_net_badge,
                formatSignedNetCalories(localizedCtx, consumed.calories, burned)
            )
            val validTarget = targetCal?.takeIf { it > 0 }
            val remaining = if (validTarget != null) validTarget - consumed.calories.roundToInt() else 0
            val remainingLabel = when {
                validTarget == null -> localizedCtx.getString(R.string.metric_no_target_set)
                remaining >= 0 -> localizedCtx.getString(R.string.metric_calories_left, remaining)
                else -> localizedCtx.getString(R.string.metric_calories_over, -remaining)
            }
            val targetLabel = if (validTarget != null) {
                localizedCtx.getString(R.string.metric_target_kcal, validTarget)
            } else {
                localizedCtx.getString(R.string.metric_tap_to_configure)
            }
            val dm = context.resources.displayMetrics
            val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val bounds = WidgetLayoutSizing.resolveBoundsDp(
                    context = context,
                    options = options,
                    defaultWidthDp = 300,
                    defaultHeightDp = 76
                )
                val heightScale = ((bounds.heightDp / 76f) / fontScale).coerceIn(0.85f, 1.38f)
                val innerPx = (bounds.widthDp - 36f).coerceAtLeast(120f) * dm.density
                val leftWidthPx = innerPx * (1.15f / 2.0f)
                val rightWidthPx = innerPx * (0.85f / 2.0f)
                val gapPx = 6f * dm.density

                val (calValueSp, netBadgeSp) = WidgetLayoutSizing.fitPairedRowSp(
                    leftText = calText,
                    rightText = netText,
                    leftMaxSp = (15f * heightScale).coerceIn(10.5f, 19.5f),
                    leftPreferredMinSp = 10f,
                    leftMinSp = 8f,
                    rightMaxSp = (10f * heightScale).coerceIn(8f, 12.5f),
                    rightMinSp = 6.5f,
                    leftBold = true,
                    rightBold = true,
                    dm = dm,
                    availWidthPx = leftWidthPx,
                    gapPx = gapPx,
                    rightExtraPx = 12f * dm.density
                )
                val bottomSizeSp = WidgetLayoutSizing.fitRowFontSizeSp(
                    leftText = remainingLabel,
                    rightText = targetLabel,
                    maxSp = (10f * heightScale).coerceAtMost(12.5f),
                    minSp = 7f,
                    isBold = false,
                    dm = dm,
                    availWidthPx = leftWidthPx,
                    gapPx = gapPx
                )
                val headlineSp = WidgetLayoutSizing.fitSingleLineSp(
                    text = timerStatus.headline,
                    maxSp = (10.5f * heightScale).coerceAtMost(13f),
                    minSp = 7f,
                    isBold = false,
                    dm = dm,
                    availWidthPx = rightWidthPx
                )
                val countdownSp = WidgetLayoutSizing.fitSingleLineSp(
                    text = timerStatus.countdownText,
                    maxSp = (14f * heightScale).coerceAtMost(18.5f),
                    minSp = 7.5f,
                    isBold = true,
                    dm = dm,
                    availWidthPx = rightWidthPx
                )
                val subtitleSp = WidgetLayoutSizing.fitSingleLineSp(
                    text = timerStatus.scheduleSubtitle,
                    maxSp = (10f * heightScale).coerceAtMost(12.5f),
                    minSp = 6.5f,
                    isBold = false,
                    dm = dm,
                    availWidthPx = rightWidthPx
                )

                val layoutRes = if (isRtl) R.layout.widget_compact_row_rtl else R.layout.widget_compact_row
                val views = RemoteViews(context.packageName, layoutRes)
                views.setOnClickPendingIntent(R.id.widget_compact_root, pendingIntent)

                views.setInt(R.id.widget_compact_bg, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_compact_net_badge, "setBackgroundResource", chipBg)

                views.setTextViewTextSize(R.id.widget_compact_cal_value, TypedValue.COMPLEX_UNIT_SP, calValueSp)
                views.setTextViewTextSize(R.id.widget_compact_net_badge, TypedValue.COMPLEX_UNIT_SP, netBadgeSp)
                views.setTextViewTextSize(R.id.widget_compact_cal_remaining, TypedValue.COMPLEX_UNIT_SP, bottomSizeSp)
                views.setTextViewTextSize(R.id.widget_compact_cal_target, TypedValue.COMPLEX_UNIT_SP, bottomSizeSp)
                views.setTextViewTextSize(R.id.widget_compact_timer_headline, TypedValue.COMPLEX_UNIT_SP, headlineSp)
                views.setTextViewTextSize(R.id.widget_compact_timer_countdown, TypedValue.COMPLEX_UNIT_SP, countdownSp)
                views.setTextViewTextSize(R.id.widget_compact_timer_subtitle, TypedValue.COMPLEX_UNIT_SP, subtitleSp)

                views.setTextColor(R.id.widget_compact_cal_value, primaryText)
                views.setTextColor(R.id.widget_compact_net_badge, chipText)
                views.setTextColor(R.id.widget_compact_cal_target, secondaryText)
                views.setTextColor(R.id.widget_compact_timer_headline, secondaryText)
                views.setTextColor(R.id.widget_compact_timer_countdown, primaryText)
                views.setTextColor(R.id.widget_compact_timer_subtitle, secondaryText)

                // Left: Calories & Net
                views.setTextViewText(R.id.widget_compact_cal_value, calText)
                views.setTextViewText(R.id.widget_compact_net_badge, netText)

                if (validTarget != null) {
                    views.setTextViewText(R.id.widget_compact_cal_remaining, remainingLabel)
                    views.setTextColor(
                        R.id.widget_compact_cal_remaining,
                        if (remaining >= 0) accentText else errorText
                    )
                    views.setTextViewText(R.id.widget_compact_cal_target, targetLabel)
                    val progress = ((consumed.calories / validTarget.toDouble()) * 100.0)
                        .roundToInt()
                        .coerceIn(0, 100)
                    views.setProgressBar(R.id.widget_compact_cal_progress, 100, progress, false)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressTintList",
                            ColorStateList.valueOf(if (consumed.calories > validTarget) errorText else accentText)
                        )
                        views.setColorStateList(
                            R.id.widget_compact_cal_progress,
                            "setProgressBackgroundTintList",
                            ColorStateList.valueOf(trackColor)
                        )
                    }
                } else {
                    views.setTextViewText(R.id.widget_compact_cal_remaining, remainingLabel)
                    views.setTextColor(R.id.widget_compact_cal_remaining, secondaryText)
                    views.setTextViewText(R.id.widget_compact_cal_target, targetLabel)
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
