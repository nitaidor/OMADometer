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
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.ui.components.formatSignedNetCalories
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
                updateWidgets(context, appWidgetManager, appWidgetIds)
                OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadSummaryWidgetProvider::class.java)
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

    companion object {
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(
                ComponentName(appContext, OmadSummaryWidgetProvider::class.java)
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
            val chipBg = if (isDark) R.drawable.widget_bg_chip_dark else R.drawable.widget_bg_chip_light

            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")
            val accentText = Color.parseColor(if (isDark) "#81D5CB" else "#0E6B63")
            val chipText = Color.parseColor(if (isDark) "#A7F3EA" else "#00201D")
            val errorText = Color.parseColor(if (isDark) "#FFB4AB" else "#BA1A1A")
            val trackColor = Color.parseColor(if (isDark) "#2F3A38" else "#C7D6D2")

            val proteinColor = Color.parseColor("#1976D2")
            val carbsColor = Color.parseColor("#E68A00")
            val fatColor = Color.parseColor("#D8436B")
            val burnColor = Color.parseColor("#FF7043")

            val dm = context.resources.displayMetrics
            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
            val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
            val caloriesLabelText = localizedCtx.getString(R.string.metric_calories_eaten)
            val proteinLabelText = localizedCtx.getString(R.string.metric_protein)
            val carbsLabelText = localizedCtx.getString(R.string.metric_carbs)
            val fatLabelText = localizedCtx.getString(R.string.metric_fat)
            val calValueText = localizedCtx.getString(
                R.string.metric_calories_value,
                PortionRatioEngine.formatCalories(consumed.calories)
            )
            val validCalTarget = targets.calories?.takeIf { it > 0 }
            val calRemaining = if (validCalTarget != null) validCalTarget - consumed.calories.roundToInt() else 0
            val calRemainingLabel = when {
                validCalTarget == null -> localizedCtx.getString(R.string.metric_no_target_set)
                calRemaining >= 0 -> localizedCtx.getString(R.string.metric_calories_left, calRemaining)
                else -> localizedCtx.getString(R.string.metric_calories_over, -calRemaining)
            }
            val calTargetLabel = if (validCalTarget != null) {
                localizedCtx.getString(R.string.metric_target_kcal, validCalTarget)
            } else {
                localizedCtx.getString(R.string.metric_tap_to_configure)
            }

            val burnedValueText = localizedCtx.getString(
                R.string.metric_burned_value,
                PortionRatioEngine.formatCalories(burned)
            )
            val netBadgeText = localizedCtx.getString(
                R.string.metric_net_badge,
                formatSignedNetCalories(localizedCtx, consumed.calories, burned)
            )
            val burnTarget = targets.caloriesBurned
            val burnSubtitle = if (burnTarget != null && burnTarget > 0) {
                val rem = burnTarget - burned.roundToInt()
                if (rem > 0) {
                    localizedCtx.getString(R.string.metric_kcal_left_to_burn, rem, burnTarget)
                } else {
                    localizedCtx.getString(R.string.metric_burn_target_reached, burnTarget)
                }
            } else {
                localizedCtx.getString(R.string.metric_no_burn_target)
            }

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val bounds = WidgetLayoutSizing.resolveBoundsDp(
                    context = context,
                    options = options,
                    defaultWidthDp = 300,
                    defaultHeightDp = 172
                )
                val heightScale = ((bounds.heightDp / 176f) / fontScale).coerceIn(0.76f, 1.24f)
                val innerPx = (bounds.widthDp - 24f).coerceAtLeast(160f) * dm.density
                val gapPx = 8f * dm.density

                val calLabelSp = (11f * heightScale).coerceIn(8.5f, 13f)
                val calRemainingSp = WidgetLayoutSizing.fitAsymmetricRowLeftSp(
                    leftText = caloriesLabelText,
                    rightText = calRemainingLabel,
                    leftMaxSp = (12f * heightScale).coerceIn(9f, 14f),
                    rightSp = calLabelSp,
                    leftMinSp = 8.5f,
                    leftBold = true,
                    rightBold = false,
                    dm = dm,
                    availWidthPx = innerPx,
                    gapPx = gapPx
                )
                val calValueSp = WidgetLayoutSizing.fitAsymmetricRowLeftSp(
                    leftText = calValueText,
                    rightText = calTargetLabel,
                    leftMaxSp = (18f * heightScale).coerceIn(13.5f, 22f),
                    rightSp = (10f * heightScale).coerceIn(8f, 12f),
                    leftMinSp = 11.5f,
                    leftBold = true,
                    rightBold = false,
                    dm = dm,
                    availWidthPx = innerPx,
                    gapPx = gapPx
                )
                val calTargetSp = (10f * heightScale).coerceIn(8f, 12f)

                val macroLabelSp = (10f * heightScale).coerceIn(8f, 12f)
                val macroValueSp = (12.5f * heightScale).coerceIn(9.5f, 15.5f)
                val macroTargetSp = (10f * heightScale).coerceIn(8f, 12f)

                val burnedInnerPx = (innerPx - 20f * dm.density).coerceAtLeast(120f)
                val netBadgeSp = (10.5f * heightScale).coerceIn(9f, 13f)
                val burnedValueSp = WidgetLayoutSizing.fitAsymmetricRowLeftSp(
                    leftText = burnedValueText,
                    rightText = netBadgeText,
                    leftMaxSp = (12f * heightScale).coerceIn(10f, 15f),
                    rightSp = netBadgeSp,
                    leftMinSp = 9f,
                    leftBold = true,
                    rightBold = true,
                    dm = dm,
                    availWidthPx = burnedInnerPx,
                    gapPx = 6f * dm.density,
                    rightExtraPx = 12f * dm.density
                )
                val burnedSubtitleSp = WidgetLayoutSizing.fitSingleLineSp(
                    text = burnSubtitle,
                    maxSp = (10f * heightScale).coerceIn(8.5f, 12f),
                    minSp = 7.5f,
                    isBold = false,
                    dm = dm,
                    availWidthPx = burnedInnerPx
                )

                val layoutRes = if (isRtl) R.layout.widget_omad_summary_rtl else R.layout.widget_omad_summary
                val views = RemoteViews(context.packageName, layoutRes)
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                views.setInt(R.id.widget_nutrition_card, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_protein_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_carbs_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_fat_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_burned_section, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_net_badge, "setBackgroundResource", chipBg)

                views.setTextViewTextSize(R.id.widget_calories_label, TypedValue.COMPLEX_UNIT_SP, calLabelSp)
                views.setTextViewTextSize(R.id.widget_calories_value, TypedValue.COMPLEX_UNIT_SP, calValueSp)
                views.setTextViewTextSize(R.id.widget_calories_remaining, TypedValue.COMPLEX_UNIT_SP, calRemainingSp)
                views.setTextViewTextSize(R.id.widget_calories_target, TypedValue.COMPLEX_UNIT_SP, calTargetSp)
                views.setTextViewTextSize(R.id.widget_protein_label, TypedValue.COMPLEX_UNIT_SP, macroLabelSp)
                views.setTextViewTextSize(R.id.widget_protein_value, TypedValue.COMPLEX_UNIT_SP, macroValueSp)
                views.setTextViewTextSize(R.id.widget_protein_target, TypedValue.COMPLEX_UNIT_SP, macroTargetSp)
                views.setTextViewTextSize(R.id.widget_carbs_label, TypedValue.COMPLEX_UNIT_SP, macroLabelSp)
                views.setTextViewTextSize(R.id.widget_carbs_value, TypedValue.COMPLEX_UNIT_SP, macroValueSp)
                views.setTextViewTextSize(R.id.widget_carbs_target, TypedValue.COMPLEX_UNIT_SP, macroTargetSp)
                views.setTextViewTextSize(R.id.widget_fat_label, TypedValue.COMPLEX_UNIT_SP, macroLabelSp)
                views.setTextViewTextSize(R.id.widget_fat_value, TypedValue.COMPLEX_UNIT_SP, macroValueSp)
                views.setTextViewTextSize(R.id.widget_fat_target, TypedValue.COMPLEX_UNIT_SP, macroTargetSp)
                views.setTextViewTextSize(R.id.widget_burned_value, TypedValue.COMPLEX_UNIT_SP, burnedValueSp)
                views.setTextViewTextSize(R.id.widget_net_badge, TypedValue.COMPLEX_UNIT_SP, netBadgeSp)
                views.setTextViewTextSize(R.id.widget_burned_subtitle, TypedValue.COMPLEX_UNIT_SP, burnedSubtitleSp)

                views.setTextColor(R.id.widget_calories_label, secondaryText)
                views.setTextColor(R.id.widget_calories_value, primaryText)
                views.setTextColor(R.id.widget_calories_target, secondaryText)
                views.setTextColor(R.id.widget_protein_value, primaryText)
                views.setTextColor(R.id.widget_protein_target, secondaryText)
                views.setTextColor(R.id.widget_carbs_value, primaryText)
                views.setTextColor(R.id.widget_carbs_target, secondaryText)
                views.setTextColor(R.id.widget_fat_value, primaryText)
                views.setTextColor(R.id.widget_fat_target, secondaryText)
                views.setTextColor(R.id.widget_burned_value, primaryText)
                views.setTextColor(R.id.widget_net_badge, chipText)
                views.setTextColor(R.id.widget_burned_subtitle, secondaryText)

                views.setTextViewText(R.id.widget_calories_label, caloriesLabelText)
                views.setTextViewText(R.id.widget_protein_label, proteinLabelText)
                views.setTextViewText(R.id.widget_carbs_label, carbsLabelText)
                views.setTextViewText(R.id.widget_fat_label, fatLabelText)

                // Calories Eaten
                views.setViewVisibility(
                    R.id.widget_calories_section,
                    if (visibility.showCalories) View.VISIBLE else View.GONE
                )
                if (visibility.showCalories) {
                    views.setTextViewText(R.id.widget_calories_value, calValueText)
                    if (validCalTarget != null) {
                        views.setTextViewText(R.id.widget_calories_remaining, calRemainingLabel)
                        views.setTextColor(
                            R.id.widget_calories_remaining,
                            if (calRemaining >= 0) accentText else errorText
                        )
                        views.setTextViewText(R.id.widget_calories_target, calTargetLabel)
                        val progress = ((consumed.calories / validCalTarget.toDouble()) * 100.0)
                            .roundToInt()
                            .coerceIn(0, 100)
                        views.setProgressBar(R.id.widget_calories_progress, 100, progress, false)
                        tintProgressBar(
                            views,
                            R.id.widget_calories_progress,
                            if (consumed.calories > validCalTarget) errorText else accentText,
                            trackColor
                        )
                    } else {
                        views.setTextViewText(R.id.widget_calories_remaining, calRemainingLabel)
                        views.setTextColor(R.id.widget_calories_remaining, secondaryText)
                        views.setTextViewText(R.id.widget_calories_target, calTargetLabel)
                        views.setProgressBar(R.id.widget_calories_progress, 100, 0, false)
                        tintProgressBar(views, R.id.widget_calories_progress, accentText, trackColor)
                    }
                }

                // Macros
                val anyMacros = visibility.showProtein || visibility.showCarbs || visibility.showFat
                views.setViewVisibility(
                    R.id.widget_macros_row,
                    if (anyMacros) View.VISIBLE else View.GONE
                )
                views.setViewVisibility(
                    R.id.widget_protein_col,
                    if (visibility.showProtein) View.VISIBLE else View.GONE
                )
                views.setViewVisibility(
                    R.id.widget_carbs_col,
                    if (visibility.showCarbs) View.VISIBLE else View.GONE
                )
                views.setViewVisibility(
                    R.id.widget_fat_col,
                    if (visibility.showFat) View.VISIBLE else View.GONE
                )

                updateMacroColumn(
                    localizedCtx = localizedCtx,
                    views = views,
                    valueId = R.id.widget_protein_value,
                    targetId = R.id.widget_protein_target,
                    progressId = R.id.widget_protein_progress,
                    consumedGrams = consumed.proteinGrams,
                    targetGrams = targets.proteinGrams,
                    accentColor = proteinColor,
                    trackColor = trackColor
                )
                updateMacroColumn(
                    localizedCtx = localizedCtx,
                    views = views,
                    valueId = R.id.widget_carbs_value,
                    targetId = R.id.widget_carbs_target,
                    progressId = R.id.widget_carbs_progress,
                    consumedGrams = consumed.carbsGrams,
                    targetGrams = targets.carbsGrams,
                    accentColor = carbsColor,
                    trackColor = trackColor
                )
                updateMacroColumn(
                    localizedCtx = localizedCtx,
                    views = views,
                    valueId = R.id.widget_fat_value,
                    targetId = R.id.widget_fat_target,
                    progressId = R.id.widget_fat_progress,
                    consumedGrams = consumed.fatGrams,
                    targetGrams = targets.fatGrams,
                    accentColor = fatColor,
                    trackColor = trackColor
                )

                // Burned & Net
                views.setViewVisibility(
                    R.id.widget_burned_section,
                    if (visibility.showCaloriesBurned) View.VISIBLE else View.GONE
                )
                if (visibility.showCaloriesBurned) {
                    views.setTextViewText(R.id.widget_burned_value, burnedValueText)
                    views.setTextViewText(R.id.widget_net_badge, netBadgeText)
                    val burnProgress = if (burnTarget != null && burnTarget > 0) {
                        ((burned / burnTarget.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
                    } else {
                        0
                    }
                    views.setProgressBar(R.id.widget_burned_progress, 100, burnProgress, false)
                    tintProgressBar(views, R.id.widget_burned_progress, burnColor, trackColor)
                    views.setTextViewText(R.id.widget_burned_subtitle, burnSubtitle)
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
