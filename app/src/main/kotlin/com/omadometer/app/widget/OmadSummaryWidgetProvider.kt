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
import android.util.TypedValue
import android.view.View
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

class OmadSummaryWidgetProvider : AppWidgetProvider() {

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
                    OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadSummaryWidgetProvider::class.java)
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
                ComponentName(appContext, OmadSummaryWidgetProvider::class.java)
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
            val targets = settings.targets
            val visibility = settings.dashboardVisibility

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val isDark = OmadWidgetRefresher.isDeviceDark(context)
            val cardBg = if (isDark) R.drawable.widget_bg_card_dark else R.drawable.widget_bg_card_light
            val innerBg = if (isDark) R.drawable.widget_bg_inner_dark else R.drawable.widget_bg_inner_light

            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")
            val accentText = Color.parseColor(if (isDark) "#81D5CB" else "#0E6B63")
            val trackColor = Color.parseColor(if (isDark) "#2F3A38" else "#C7D6D2")

            val proteinColor = Color.parseColor("#1976D2")
            val carbsColor = Color.parseColor("#E68A00")
            val fatColor = Color.parseColor("#D8436B")
            val burnColor = Color.parseColor("#FF7043")

            val dm = context.resources.displayMetrics
            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
            val caloriesLabelText = localizedCtx.getString(R.string.metric_calories_eaten)
            val proteinLabelText = localizedCtx.getString(R.string.metric_protein)
            val carbsLabelText = localizedCtx.getString(R.string.metric_carbs)
            val fatLabelText = localizedCtx.getString(R.string.metric_fat)
            val calValueText = localizedCtx.getString(
                R.string.metric_calories_value,
                PortionRatioEngine.formatCalories(consumed.calories)
            )
            val energy = EnergyBalanceCalculator.compute(targets, consumed.calories, burned)
            val validCalTarget = energy?.calorieBudget?.roundToInt()
            val calRemaining = if (validCalTarget != null) validCalTarget - consumed.calories.roundToInt() else 0
            val calRemainingLabel = when {
                energy == null -> localizedCtx.getString(R.string.metric_no_target_set)
                calRemaining >= 0 -> localizedCtx.getString(R.string.metric_calories_left, calRemaining)
                else -> localizedCtx.getString(R.string.metric_calories_over, -calRemaining)
            }
            val calRemainingColor = when {
                energy == null -> secondaryText
                calRemaining >= 0 -> accentText
                energy.deficitStatus == DeficitStatus.GAINING_RED -> WidgetEnergyBarRenderer.statusColor(DeficitStatus.GAINING_RED)
                else -> WidgetEnergyBarRenderer.statusColor(DeficitStatus.PARTIAL_DEFICIT_ORANGE)
            }
            val calTargetLabel = if (validCalTarget != null) {
                localizedCtx.getString(R.string.metric_target_kcal, validCalTarget)
            } else {
                localizedCtx.getString(R.string.metric_tap_to_configure)
            }

            val baselineLabelText = localizedCtx.getString(R.string.metric_baseline)
            val restingVal = targets.restingCalories?.takeIf { it > 0 }
            val baselineValueText = if (restingVal != null) {
                localizedCtx.getString(R.string.metric_calories_value, restingVal.toString())
            } else {
                localizedCtx.getString(R.string.label_not_set)
            }
            val baselineSubtitleText = localizedCtx.getString(
                if (restingVal != null) R.string.metric_estimated else R.string.metric_tap_to_set_short
            )

            val activityLabelText = localizedCtx.getString(R.string.metric_activity)
            val activityValueText = localizedCtx.getString(
                R.string.metric_calories_value,
                PortionRatioEngine.formatCalories(burned)
            )
            val activitySubtitleText = localizedCtx.getString(R.string.metric_burned_subtitle)

            val deficitLabelText = localizedCtx.getString(R.string.metric_deficit)
            val deficitValueText = if (energy != null) {
                EnergyBalanceCalculator.formatActualDeficit(localizedCtx, energy.actualDeficit)
            } else {
                "--"
            }
            val deficitAccentColor = if (energy != null) {
                WidgetEnergyBarRenderer.statusColor(energy.deficitStatus)
            } else {
                secondaryText
            }
            val deficitSubtitleText = when (val d = targets.dailyDeficitTarget) {
                null -> localizedCtx.getString(R.string.metric_no_target_short)
                0 -> localizedCtx.getString(R.string.metric_target_maintain)
                else -> localizedCtx.getString(R.string.metric_target_lose_kcal, d)
            }

            val anyEnergy = visibility.showBaseline || visibility.showActivity || visibility.showDailyDeficit
            val anyMacros = visibility.showProtein || visibility.showCarbs || visibility.showFat
            val dynamicMacros = EnergyBalanceCalculator.computeDynamicMacroTargets(targets, burned)

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val views = WidgetLayoutSizing.buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    defaultWidthDp = 300,
                    defaultHeightDp = 172
                ) { bounds ->
                    val heightScale = (bounds.heightDp / 180f).coerceIn(0.65f, 1.2f)
                    val innerPx = (bounds.widthDp - 24f).coerceAtLeast(160f) * dm.density
                    val gapPx = 8f * dm.density

                    var calLabelDp = (11f * heightScale).coerceIn(7.5f, 13f)
                    var calRemainingDp = WidgetLayoutSizing.fitAsymmetricRowLeftDp(
                        leftText = calRemainingLabel,
                        rightText = caloriesLabelText,
                        leftMaxDp = (12f * heightScale).coerceIn(8f, 14f),
                        rightDp = calLabelDp,
                        leftMinDp = 7.5f,
                        leftBold = true,
                        rightBold = false,
                        dm = dm,
                        availWidthPx = innerPx,
                        gapPx = gapPx
                    )
                    var calValueDp = WidgetLayoutSizing.fitAsymmetricRowLeftDp(
                        leftText = calValueText,
                        rightText = calTargetLabel,
                        leftMaxDp = (18f * heightScale).coerceIn(11f, 22f),
                        rightDp = (10f * heightScale).coerceIn(7f, 12f),
                        leftMinDp = 9.5f,
                        leftBold = true,
                        rightBold = false,
                        dm = dm,
                        availWidthPx = innerPx,
                        gapPx = gapPx
                    )
                    var calTargetDp = (10f * heightScale).coerceIn(7f, 12f)

                    var macroLabelDp = (10f * heightScale).coerceIn(7f, 12f)
                    var macroValueDp = (12.5f * heightScale).coerceIn(8.5f, 15.5f)
                    var macroTargetDp = (10f * heightScale).coerceIn(7f, 12f)

                    var energyLabelDp = (9.5f * heightScale).coerceIn(7f, 11.5f)
                    val energyCellInnerPx = ((innerPx / 3f) - 18f * dm.density).coerceAtLeast(60f)
                    var deficitValueDp = WidgetLayoutSizing.fitSingleLineDp(
                        text = deficitValueText,
                        maxDp = (11.5f * heightScale).coerceIn(7.5f, 14f),
                        minDp = 6.5f,
                        isBold = true,
                        dm = dm,
                        availWidthPx = energyCellInnerPx
                    )
                    var energyValueDp = (11f * heightScale).coerceIn(7.5f, 14f)
                    var energySubtitleDp = (9f * heightScale).coerceIn(6.5f, 11f)
                    var deficitSubtitleDp = WidgetLayoutSizing.fitSingleLineDp(
                        text = deficitSubtitleText,
                        maxDp = energySubtitleDp,
                        minDp = 6f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = energyCellInnerPx
                    )

                    val innerH = (bounds.heightDp - 16f).coerceAtLeast(80f)
                    val calRow1H = maxOf(
                        WidgetLayoutSizing.measureLineHeightDp(calLabelDp, false, dm),
                        WidgetLayoutSizing.measureLineHeightDp(calRemainingDp, true, dm)
                    )
                    val calRow2H = maxOf(
                        WidgetLayoutSizing.measureLineHeightDp(calValueDp, true, dm),
                        WidgetLayoutSizing.measureLineHeightDp(calTargetDp, false, dm)
                    )
                    var actualCalH = calRow1H + calRow2H + 11f
                    if (visibility.showCalories && (anyEnergy || anyMacros) && actualCalH > innerH * 0.36f) {
                        val maxTextSum = (innerH * 0.36f - 11f).coerceAtLeast(16f)
                        val calVScale = (maxTextSum / (calRow1H + calRow2H)).coerceIn(0.55f, 1f)
                        calLabelDp = (calLabelDp * calVScale).coerceAtLeast(6.5f)
                        calRemainingDp = (calRemainingDp * calVScale).coerceAtLeast(6.5f)
                        calValueDp = (calValueDp * calVScale).coerceAtLeast(8.5f)
                        calTargetDp = (calTargetDp * calVScale).coerceAtLeast(6.5f)
                        actualCalH = maxOf(
                            WidgetLayoutSizing.measureLineHeightDp(calLabelDp, false, dm),
                            WidgetLayoutSizing.measureLineHeightDp(calRemainingDp, true, dm)
                        ) + maxOf(
                            WidgetLayoutSizing.measureLineHeightDp(calValueDp, true, dm),
                            WidgetLayoutSizing.measureLineHeightDp(calTargetDp, false, dm)
                        ) + 11f
                    }

                    val remH = (innerH -
                        (if (visibility.showCalories) actualCalH else 0f) -
                        (if (anyEnergy) 5f else 0f) -
                        (if (anyMacros) 6f else 0f)).coerceAtLeast(40f)
                    val wSum = (if (anyEnergy) 0.95f else 0f) + (if (anyMacros) 1.15f else 0f)

                    if (anyEnergy && wSum > 0f) {
                        val energyAvailTextH = (remH * (0.95f / wSum) - 6f).coerceAtLeast(22f)
                        val energyVScale = WidgetLayoutSizing.computeVerticalScaleToFit(
                            lineHeightsDp = listOf(
                                WidgetLayoutSizing.measureLineHeightDp(energyLabelDp, true, dm),
                                WidgetLayoutSizing.measureLineHeightDp(maxOf(energyValueDp, deficitValueDp), true, dm),
                                WidgetLayoutSizing.measureLineHeightDp(maxOf(energySubtitleDp, deficitSubtitleDp), false, dm)
                            ),
                            availHeightDp = energyAvailTextH,
                            minScale = 0.50f
                        )
                        if (energyVScale < 1f) {
                            energyLabelDp = (energyLabelDp * energyVScale).coerceAtLeast(6f)
                            energyValueDp = (energyValueDp * energyVScale).coerceAtLeast(6.5f)
                            deficitValueDp = (deficitValueDp * energyVScale).coerceAtLeast(6f)
                            energySubtitleDp = (energySubtitleDp * energyVScale).coerceAtLeast(5.5f)
                            deficitSubtitleDp = (deficitSubtitleDp * energyVScale).coerceAtLeast(5.5f)
                        }
                    }

                    if (anyMacros && wSum > 0f) {
                        val macroAvailTextH = (remH * (1.15f / wSum) - 16f).coerceAtLeast(22f)
                        val macroVScale = WidgetLayoutSizing.computeVerticalScaleToFit(
                            lineHeightsDp = listOf(
                                WidgetLayoutSizing.measureLineHeightDp(macroLabelDp, true, dm),
                                WidgetLayoutSizing.measureLineHeightDp(macroValueDp, true, dm),
                                WidgetLayoutSizing.measureLineHeightDp(macroTargetDp, false, dm)
                            ),
                            availHeightDp = macroAvailTextH,
                            minScale = 0.50f
                        )
                        if (macroVScale < 1f) {
                            macroLabelDp = (macroLabelDp * macroVScale).coerceAtLeast(6f)
                            macroValueDp = (macroValueDp * macroVScale).coerceAtLeast(7f)
                            macroTargetDp = (macroTargetDp * macroVScale).coerceAtLeast(6f)
                        }
                    }

                    val layoutRes = if (isRtl) R.layout.widget_omad_summary_rtl else R.layout.widget_omad_summary
                    val rv = RemoteViews(context.packageName, layoutRes)
                    rv.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                    rv.setInt(R.id.widget_nutrition_card, "setBackgroundResource", cardBg)
                    rv.setInt(R.id.widget_baseline_col, "setBackgroundResource", innerBg)
                    rv.setInt(R.id.widget_activity_col, "setBackgroundResource", innerBg)
                    rv.setInt(R.id.widget_deficit_col, "setBackgroundResource", innerBg)
                    rv.setInt(R.id.widget_protein_col, "setBackgroundResource", innerBg)
                    rv.setInt(R.id.widget_carbs_col, "setBackgroundResource", innerBg)
                    rv.setInt(R.id.widget_fat_col, "setBackgroundResource", innerBg)

                    rv.setTextViewTextSize(R.id.widget_calories_label, TypedValue.COMPLEX_UNIT_DIP, calLabelDp)
                    rv.setTextViewTextSize(R.id.widget_calories_value, TypedValue.COMPLEX_UNIT_DIP, calValueDp)
                    rv.setTextViewTextSize(R.id.widget_calories_remaining, TypedValue.COMPLEX_UNIT_DIP, calRemainingDp)
                    rv.setTextViewTextSize(R.id.widget_calories_target, TypedValue.COMPLEX_UNIT_DIP, calTargetDp)
                    rv.setTextViewTextSize(R.id.widget_baseline_label, TypedValue.COMPLEX_UNIT_DIP, energyLabelDp)
                    rv.setTextViewTextSize(R.id.widget_baseline_value, TypedValue.COMPLEX_UNIT_DIP, energyValueDp)
                    rv.setTextViewTextSize(R.id.widget_baseline_subtitle, TypedValue.COMPLEX_UNIT_DIP, energySubtitleDp)
                    rv.setTextViewTextSize(R.id.widget_activity_label, TypedValue.COMPLEX_UNIT_DIP, energyLabelDp)
                    rv.setTextViewTextSize(R.id.widget_activity_value, TypedValue.COMPLEX_UNIT_DIP, energyValueDp)
                    rv.setTextViewTextSize(R.id.widget_activity_subtitle, TypedValue.COMPLEX_UNIT_DIP, energySubtitleDp)
                    rv.setTextViewTextSize(R.id.widget_deficit_label, TypedValue.COMPLEX_UNIT_DIP, energyLabelDp)
                    rv.setTextViewTextSize(R.id.widget_deficit_value, TypedValue.COMPLEX_UNIT_DIP, deficitValueDp)
                    rv.setTextViewTextSize(R.id.widget_deficit_subtitle, TypedValue.COMPLEX_UNIT_DIP, deficitSubtitleDp)
                    rv.setTextViewTextSize(R.id.widget_protein_label, TypedValue.COMPLEX_UNIT_DIP, macroLabelDp)
                    rv.setTextViewTextSize(R.id.widget_protein_value, TypedValue.COMPLEX_UNIT_DIP, macroValueDp)
                    rv.setTextViewTextSize(R.id.widget_protein_target, TypedValue.COMPLEX_UNIT_DIP, macroTargetDp)
                    rv.setTextViewTextSize(R.id.widget_carbs_label, TypedValue.COMPLEX_UNIT_DIP, macroLabelDp)
                    rv.setTextViewTextSize(R.id.widget_carbs_value, TypedValue.COMPLEX_UNIT_DIP, macroValueDp)
                    rv.setTextViewTextSize(R.id.widget_carbs_target, TypedValue.COMPLEX_UNIT_DIP, macroTargetDp)
                    rv.setTextViewTextSize(R.id.widget_fat_label, TypedValue.COMPLEX_UNIT_DIP, macroLabelDp)
                    rv.setTextViewTextSize(R.id.widget_fat_value, TypedValue.COMPLEX_UNIT_DIP, macroValueDp)
                    rv.setTextViewTextSize(R.id.widget_fat_target, TypedValue.COMPLEX_UNIT_DIP, macroTargetDp)

                    rv.setTextColor(R.id.widget_calories_label, secondaryText)
                    rv.setTextColor(R.id.widget_calories_value, primaryText)
                    rv.setTextColor(R.id.widget_calories_target, secondaryText)
                    rv.setTextColor(R.id.widget_baseline_label, accentText)
                    rv.setTextColor(R.id.widget_baseline_value, if (restingVal != null) primaryText else secondaryText)
                    rv.setTextColor(R.id.widget_baseline_subtitle, secondaryText)
                    rv.setTextColor(R.id.widget_activity_label, burnColor)
                    rv.setTextColor(R.id.widget_activity_value, primaryText)
                    rv.setTextColor(R.id.widget_activity_subtitle, secondaryText)
                    rv.setTextColor(R.id.widget_deficit_label, deficitAccentColor)
                    rv.setTextColor(R.id.widget_deficit_value, deficitAccentColor)
                    rv.setTextColor(R.id.widget_deficit_subtitle, secondaryText)
                    rv.setTextColor(R.id.widget_protein_value, primaryText)
                    rv.setTextColor(R.id.widget_protein_target, secondaryText)
                    rv.setTextColor(R.id.widget_carbs_value, primaryText)
                    rv.setTextColor(R.id.widget_carbs_target, secondaryText)
                    rv.setTextColor(R.id.widget_fat_value, primaryText)
                    rv.setTextColor(R.id.widget_fat_target, secondaryText)

                    rv.setTextViewText(R.id.widget_calories_label, caloriesLabelText)
                    rv.setTextViewText(R.id.widget_protein_label, proteinLabelText)
                    rv.setTextViewText(R.id.widget_carbs_label, carbsLabelText)
                    rv.setTextViewText(R.id.widget_fat_label, fatLabelText)

                    // Calories Eaten
                    rv.setViewVisibility(
                        R.id.widget_calories_section,
                        if (visibility.showCalories) View.VISIBLE else View.GONE
                    )
                    if (visibility.showCalories) {
                        rv.setTextViewText(R.id.widget_calories_value, calValueText)
                        rv.setTextViewText(R.id.widget_calories_remaining, calRemainingLabel)
                        rv.setTextColor(R.id.widget_calories_remaining, calRemainingColor)
                        rv.setTextViewText(R.id.widget_calories_target, calTargetLabel)
                        val barBmp = WidgetEnergyBarRenderer.render(
                            segments = energy?.barSegments,
                            widthPx = innerPx.roundToInt(),
                            heightPx = (7f * dm.density).roundToInt(),
                            isDark = isDark,
                            isRtl = isRtl
                        )
                        rv.setImageViewBitmap(R.id.widget_calories_progress, barBmp)
                    }

                    // Energy Balance Row
                    rv.setViewVisibility(R.id.widget_energy_row, if (anyEnergy) View.VISIBLE else View.GONE)
                    rv.setViewVisibility(R.id.widget_baseline_col, if (visibility.showBaseline) View.VISIBLE else View.GONE)
                    rv.setViewVisibility(R.id.widget_activity_col, if (visibility.showActivity) View.VISIBLE else View.GONE)
                    rv.setViewVisibility(R.id.widget_deficit_col, if (visibility.showDailyDeficit) View.VISIBLE else View.GONE)
                    rv.setTextViewText(R.id.widget_baseline_label, baselineLabelText)
                    rv.setTextViewText(R.id.widget_baseline_value, baselineValueText)
                    rv.setTextViewText(R.id.widget_baseline_subtitle, baselineSubtitleText)
                    rv.setTextViewText(R.id.widget_activity_label, activityLabelText)
                    rv.setTextViewText(R.id.widget_activity_value, activityValueText)
                    rv.setTextViewText(R.id.widget_activity_subtitle, activitySubtitleText)
                    rv.setTextViewText(R.id.widget_deficit_label, deficitLabelText)
                    rv.setTextViewText(R.id.widget_deficit_value, deficitValueText)
                    rv.setTextViewText(R.id.widget_deficit_subtitle, deficitSubtitleText)

                    // Macros
                    rv.setViewVisibility(
                        R.id.widget_macros_row,
                        if (anyMacros) View.VISIBLE else View.GONE
                    )
                    rv.setViewVisibility(
                        R.id.widget_protein_col,
                        if (visibility.showProtein) View.VISIBLE else View.GONE
                    )
                    rv.setViewVisibility(
                        R.id.widget_carbs_col,
                        if (visibility.showCarbs) View.VISIBLE else View.GONE
                    )
                    rv.setViewVisibility(
                        R.id.widget_fat_col,
                        if (visibility.showFat) View.VISIBLE else View.GONE
                    )

                    updateMacroColumn(
                        localizedCtx = localizedCtx,
                        views = rv,
                        valueId = R.id.widget_protein_value,
                        targetId = R.id.widget_protein_target,
                        progressId = R.id.widget_protein_progress,
                        consumedGrams = consumed.proteinGrams,
                        targetGrams = dynamicMacros.proteinGrams,
                        accentColor = proteinColor,
                        trackColor = trackColor
                    )
                    updateMacroColumn(
                        localizedCtx = localizedCtx,
                        views = rv,
                        valueId = R.id.widget_carbs_value,
                        targetId = R.id.widget_carbs_target,
                        progressId = R.id.widget_carbs_progress,
                        consumedGrams = consumed.carbsGrams,
                        targetGrams = dynamicMacros.carbsGrams,
                        accentColor = carbsColor,
                        trackColor = trackColor
                    )
                    updateMacroColumn(
                        localizedCtx = localizedCtx,
                        views = rv,
                        valueId = R.id.widget_fat_value,
                        targetId = R.id.widget_fat_target,
                        progressId = R.id.widget_fat_progress,
                        consumedGrams = consumed.fatGrams,
                        targetGrams = dynamicMacros.fatGrams,
                        accentColor = fatColor,
                        trackColor = trackColor
                    )

                    rv
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun updateMacroColumn(
            localizedCtx: Context,
            views: RemoteViews,
            valueId: Int,
            targetId: Int,
            progressId: Int,
            consumedGrams: Double,
            targetGrams: Int?,
            accentColor: Int,
            trackColor: Int
        ) {
            views.setTextViewText(
                valueId,
                localizedCtx.getString(R.string.metric_grams_value, PortionRatioEngine.formatMacro(consumedGrams))
            )
            val validTarget = targetGrams?.takeIf { it > 0 }
            views.setTextViewText(
                targetId,
                validTarget?.let { localizedCtx.getString(R.string.metric_of_grams_target, it) }
                    ?: localizedCtx.getString(R.string.metric_no_target_short)
            )
            val progress = if (validTarget != null) {
                ((consumedGrams / validTarget.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
            views.setProgressBar(progressId, 100, progress, false)
            tintProgressBar(views, progressId, accentColor, trackColor)
        }

        private fun tintProgressBar(
            views: RemoteViews,
            viewId: Int,
            progressColor: Int,
            trackColor: Int
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setColorStateList(
                    viewId,
                    "setProgressTintList",
                    ColorStateList.valueOf(progressColor)
                )
                views.setColorStateList(
                    viewId,
                    "setProgressBackgroundTintList",
                    ColorStateList.valueOf(trackColor)
                )
            }
        }
    }
}
