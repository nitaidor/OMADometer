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
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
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
                if ((context.applicationContext as? OmadApplication)?.isRestoring == true) return@launch
                runCatching {
                    updateWidgets(context, appWidgetManager, appWidgetIds)
                    OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadCompactRowWidgetProvider::class.java)
                }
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
                if ((context.applicationContext as? OmadApplication)?.isRestoring == true) return@launch
                runCatching {
                    updateWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
                }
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
            if ((appContext as? OmadApplication)?.isRestoring == true) return
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, OmadCompactRowWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return

            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                if ((appContext as? OmadApplication)?.isRestoring == true) return@launch
                runCatching { updateWidgets(appContext, manager, ids) }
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

            val energy = EnergyBalanceCalculator.compute(settings.targets, consumed.calories, burned)
            val validTarget = energy?.calorieBudget?.roundToInt()

            val calText = localizedCtx.getString(
                R.string.metric_calories_value,
                PortionRatioEngine.formatCalories(consumed.calories)
            )
            val deficitText = if (energy != null) {
                EnergyBalanceCalculator.formatActualDeficit(localizedCtx, energy.actualDeficit)
            } else {
                "--"
            }
            val deficitBadgeColor = if (energy != null) {
                WidgetEnergyBarRenderer.statusColor(energy.deficitStatus)
            } else {
                chipText
            }
            val remaining = if (validTarget != null) validTarget - consumed.calories.roundToInt() else 0
            val remainingLabel = when {
                energy == null -> localizedCtx.getString(R.string.metric_no_target_set)
                remaining >= 0 -> localizedCtx.getString(R.string.metric_calories_left, remaining)
                else -> localizedCtx.getString(R.string.metric_calories_over, -remaining)
            }
            val remainingColor = when {
                energy == null -> secondaryText
                remaining >= 0 -> accentText
                energy.deficitStatus == DeficitStatus.GAINING_RED -> WidgetEnergyBarRenderer.statusColor(DeficitStatus.GAINING_RED)
                else -> WidgetEnergyBarRenderer.statusColor(DeficitStatus.PARTIAL_DEFICIT_ORANGE)
            }
            val targetLabel = if (validTarget != null) {
                localizedCtx.getString(R.string.metric_target_kcal, validTarget)
            } else {
                localizedCtx.getString(R.string.metric_tap_to_configure)
            }
            val dm = context.resources.displayMetrics

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val views = WidgetLayoutSizing.buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    defaultWidthDp = 300,
                    defaultHeightDp = 76
                ) { bounds ->
                    val heightScale = (bounds.heightDp / 80f).coerceIn(0.65f, 1.25f)
                    val innerPx = (bounds.widthDp - 36f).coerceAtLeast(120f) * dm.density
                    val leftWidthPx = innerPx * (1.15f / 2.0f)
                    val rightWidthPx = innerPx * (0.85f / 2.0f)
                    val gapPx = 6f * dm.density

                    var (calValueDp, netBadgeDp) = WidgetLayoutSizing.fitPairedRowDp(
                        leftText = calText,
                        rightText = deficitText,
                        leftMaxDp = (15f * heightScale).coerceIn(10.5f, 19.5f),
                        leftPreferredMinDp = 10f,
                        leftMinDp = 8f,
                        rightMaxDp = (10f * heightScale).coerceIn(8f, 12.5f),
                        rightMinDp = 6.5f,
                        leftBold = true,
                        rightBold = true,
                        dm = dm,
                        availWidthPx = leftWidthPx,
                        gapPx = gapPx,
                        rightExtraPx = 12f * dm.density
                    )
                    var bottomSizeDp = WidgetLayoutSizing.fitRowFontSizeDp(
                        leftText = remainingLabel,
                        rightText = targetLabel,
                        maxDp = (10f * heightScale).coerceAtMost(12.5f),
                        minDp = 5.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = leftWidthPx,
                        gapPx = 8f * dm.density,
                        leftBold = true,
                        rightBold = false
                    )

                    val leftAvailTextH = (bounds.heightDp - 31f).coerceAtLeast(24f)
                    val leftTopH = maxOf(
                        WidgetLayoutSizing.measureLineHeightDp(calValueDp, true, dm),
                        WidgetLayoutSizing.measureLineHeightDp(netBadgeDp, true, dm) + 4f
                    )
                    val leftBottomH = WidgetLayoutSizing.measureLineHeightDp(bottomSizeDp, true, dm)
                    val leftVScale = WidgetLayoutSizing.computeVerticalScaleToFit(
                        lineHeightsDp = listOf(leftTopH, leftBottomH),
                        availHeightDp = leftAvailTextH,
                        minScale = 0.55f
                    )
                    if (leftVScale < 1f) {
                        calValueDp = (calValueDp * leftVScale).coerceAtLeast(8f)
                        netBadgeDp = (netBadgeDp * leftVScale).coerceAtLeast(6.5f)
                        bottomSizeDp = (bottomSizeDp * leftVScale).coerceAtLeast(5.5f)
                    }

                    val rightAvailH = (bounds.heightDp - 16f).coerceAtLeast(32f)
                    val headlineDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.headline,
                            maxDp = (10.5f * heightScale).coerceAtMost(13f),
                            minDp = 6.5f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = rightWidthPx
                        ),
                        minDp = 6.5f,
                        isBold = false,
                        maxLineHeightDp = rightAvailH * (1.0f / 3.35f),
                        dm = dm
                    )
                    val countdownDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.countdownText,
                            maxDp = (14f * heightScale).coerceAtMost(18.5f),
                            minDp = 7.5f,
                            isBold = true,
                            dm = dm,
                            availWidthPx = rightWidthPx
                        ),
                        minDp = 7.5f,
                        isBold = true,
                        maxLineHeightDp = rightAvailH * (1.35f / 3.35f),
                        dm = dm
                    )
                    val subtitleDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.scheduleSubtitle,
                            maxDp = (10f * heightScale).coerceAtMost(12.5f),
                            minDp = 6.5f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = rightWidthPx
                        ),
                        minDp = 6.5f,
                        isBold = false,
                        maxLineHeightDp = rightAvailH * (1.0f / 3.35f),
                        dm = dm
                    )

                    val layoutRes = if (isRtl) R.layout.widget_compact_row_rtl else R.layout.widget_compact_row
                    val rv = RemoteViews(context.packageName, layoutRes)
                    rv.setOnClickPendingIntent(R.id.widget_compact_root, pendingIntent)

                    rv.setInt(R.id.widget_compact_bg, "setBackgroundResource", cardBg)
                    rv.setInt(R.id.widget_compact_net_badge, "setBackgroundResource", chipBg)

                    rv.setTextViewTextSize(R.id.widget_compact_cal_value, TypedValue.COMPLEX_UNIT_DIP, calValueDp)
                    rv.setTextViewTextSize(R.id.widget_compact_net_badge, TypedValue.COMPLEX_UNIT_DIP, netBadgeDp)
                    rv.setTextViewTextSize(R.id.widget_compact_cal_remaining, TypedValue.COMPLEX_UNIT_DIP, bottomSizeDp)
                    rv.setTextViewTextSize(R.id.widget_compact_cal_target, TypedValue.COMPLEX_UNIT_DIP, bottomSizeDp)
                    rv.setTextViewTextSize(R.id.widget_compact_timer_headline, TypedValue.COMPLEX_UNIT_DIP, headlineDp)
                    rv.setTextViewTextSize(R.id.widget_compact_timer_countdown, TypedValue.COMPLEX_UNIT_DIP, countdownDp)
                    rv.setTextViewTextSize(R.id.widget_compact_timer_subtitle, TypedValue.COMPLEX_UNIT_DIP, subtitleDp)

                    rv.setTextColor(R.id.widget_compact_cal_value, primaryText)
                    rv.setTextColor(R.id.widget_compact_net_badge, deficitBadgeColor)
                    rv.setTextColor(R.id.widget_compact_cal_target, secondaryText)
                    rv.setTextColor(R.id.widget_compact_timer_headline, secondaryText)
                    rv.setTextColor(R.id.widget_compact_timer_countdown, primaryText)
                    rv.setTextColor(R.id.widget_compact_timer_subtitle, secondaryText)

                    // Left: Calories & Deficit
                    rv.setTextViewText(R.id.widget_compact_cal_value, calText)
                    rv.setTextViewText(R.id.widget_compact_net_badge, deficitText)
                    rv.setTextViewText(R.id.widget_compact_cal_remaining, remainingLabel)
                    rv.setTextColor(R.id.widget_compact_cal_remaining, remainingColor)
                    rv.setTextViewText(R.id.widget_compact_cal_target, targetLabel)

                    val barBmp = WidgetEnergyBarRenderer.render(
                        segments = energy?.barSegments,
                        widthPx = leftWidthPx.roundToInt(),
                        heightPx = (7f * dm.density).roundToInt(),
                        isDark = isDark,
                        isRtl = isRtl
                    )
                    rv.setImageViewBitmap(R.id.widget_compact_cal_progress, barBmp)

                    // Right: Fasting Timer
                    rv.setTextViewText(R.id.widget_compact_timer_headline, timerStatus.headline)
                    rv.setTextViewText(R.id.widget_compact_timer_countdown, timerStatus.countdownText)
                    rv.setTextViewText(R.id.widget_compact_timer_subtitle, timerStatus.scheduleSubtitle)

                    rv
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
