package com.omadometer.app.widget

import android.app.PendingIntent
import android.app.UiModeManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.util.AppLocaleHelper
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class OmadCaloriesWidgetProvider : AppWidgetProvider() {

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
                    OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadCaloriesWidgetProvider::class.java)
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

    companion object {
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            if ((appContext as? OmadApplication)?.isRestoring == true) return
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, OmadCaloriesWidgetProvider::class.java)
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
            val meals = container.mealRepository.observeMealsForDate(todayIso).first()
            val activities = container.activityRepository.observeActivitiesForDate(todayIso).first()

            val consumed = MealRepository.computeTotals(meals)
            val burned = ActivityRepository.computeTotalBurned(activities)
            val targetCal = settings.targets.calories

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                1,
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

            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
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
                    defaultWidthDp = 280,
                    defaultHeightDp = 76
                ) { bounds ->
                    val heightScale = (bounds.heightDp / 80f).coerceIn(0.65f, 1.25f)
                    val isNarrow = bounds.widthDp < 165
                    val availWidthPx = (bounds.widthDp - 24f).coerceAtLeast(60f) * dm.density
                    val gapPx = (if (isNarrow) 4f else 6f) * dm.density
                    val badgePadHDp = if (isNarrow) 4f else 6f

                    var (calValueDp, netBadgeDp) = WidgetLayoutSizing.fitPairedRowDp(
                        leftText = calText,
                        rightText = deficitText,
                        leftMaxDp = (15.5f * heightScale).coerceIn(11f, 21f),
                        leftPreferredMinDp = if (isNarrow) 11f else 12f,
                        leftMinDp = 8f,
                        rightMaxDp = (10f * heightScale).coerceIn(8.5f, 13f),
                        rightMinDp = 6.5f,
                        leftBold = true,
                        rightBold = true,
                        dm = dm,
                        availWidthPx = availWidthPx,
                        gapPx = gapPx,
                        rightExtraPx = (badgePadHDp * 2f) * dm.density
                    )
                    var bottomSizeDp = WidgetLayoutSizing.fitRowFontSizeDp(
                        leftText = remainingLabel,
                        rightText = targetLabel,
                        maxDp = (10.5f * heightScale).coerceIn(8f, 13.5f),
                        minDp = 5.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = availWidthPx,
                        gapPx = (if (isNarrow) 6f else 8f) * dm.density,
                        leftBold = true,
                        rightBold = false
                    )

                    val availTextH = (bounds.heightDp - 31f).coerceAtLeast(24f)
                    val topH = maxOf(
                        WidgetLayoutSizing.measureLineHeightDp(calValueDp, true, dm),
                        WidgetLayoutSizing.measureLineHeightDp(netBadgeDp, true, dm) + 4f
                    )
                    val bottomH = WidgetLayoutSizing.measureLineHeightDp(bottomSizeDp, true, dm)
                    val vScale = WidgetLayoutSizing.computeVerticalScaleToFit(
                        lineHeightsDp = listOf(topH, bottomH),
                        availHeightDp = availTextH,
                        minScale = 0.55f
                    )
                    if (vScale < 1f) {
                        calValueDp = (calValueDp * vScale).coerceAtLeast(8f)
                        netBadgeDp = (netBadgeDp * vScale).coerceAtLeast(6.5f)
                        bottomSizeDp = (bottomSizeDp * vScale).coerceAtLeast(5.5f)
                    }

                    val layoutRes = if (isRtl) R.layout.widget_calories_only_rtl else R.layout.widget_calories_only
                    val rv = RemoteViews(context.packageName, layoutRes)
                    rv.setOnClickPendingIntent(R.id.widget_cal_root, pendingIntent)

                    rv.setInt(R.id.widget_cal_bg, "setBackgroundResource", cardBg)
                    rv.setInt(R.id.widget_cal_net_badge, "setBackgroundResource", chipBg)
                    val badgePadHPx = (badgePadHDp * dm.density).toInt()
                    val badgePadVPx = (2f * dm.density).toInt()
                    rv.setViewPadding(R.id.widget_cal_net_badge, badgePadHPx, badgePadVPx, badgePadHPx, badgePadVPx)

                    rv.setTextViewTextSize(R.id.widget_cal_value, TypedValue.COMPLEX_UNIT_DIP, calValueDp)
                    rv.setTextViewTextSize(R.id.widget_cal_net_badge, TypedValue.COMPLEX_UNIT_DIP, netBadgeDp)
                    rv.setTextViewTextSize(R.id.widget_cal_remaining, TypedValue.COMPLEX_UNIT_DIP, bottomSizeDp)
                    rv.setTextViewTextSize(R.id.widget_cal_target, TypedValue.COMPLEX_UNIT_DIP, bottomSizeDp)

                    rv.setTextColor(R.id.widget_cal_value, primaryText)
                    rv.setTextColor(R.id.widget_cal_net_badge, deficitBadgeColor)
                    rv.setTextColor(R.id.widget_cal_target, secondaryText)

                    rv.setTextViewText(R.id.widget_cal_value, calText)
                    rv.setTextViewText(R.id.widget_cal_net_badge, deficitText)
                    rv.setTextViewText(R.id.widget_cal_remaining, remainingLabel)
                    rv.setTextColor(R.id.widget_cal_remaining, remainingColor)
                    rv.setTextViewText(R.id.widget_cal_target, targetLabel)

                    val barBmp = WidgetEnergyBarRenderer.render(
                        segments = energy?.barSegments,
                        widthPx = availWidthPx.roundToInt(),
                        heightPx = (7f * dm.density).roundToInt(),
                        isDark = isDark,
                        isRtl = isRtl
                    )
                    rv.setImageViewBitmap(R.id.widget_cal_progress, barBmp)

                    rv
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
