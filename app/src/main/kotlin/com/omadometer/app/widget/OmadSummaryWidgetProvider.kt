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
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.ui.components.formatSignedNetCalories
import java.time.LocalDate
import java.time.LocalDateTime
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
            val today = LocalDate.now()
            val todayIso = today.toString()

            val settings = container.settingsRepository.getCurrentSettings()
            val meals = container.mealRepository.observeMealsForDate(todayIso).first()
            val activities = container.activityRepository.observeActivitiesForDate(todayIso).first()
            val latestWeight = container.weighInRepository.getLatestWeighInOverall()

            val consumed = MealRepository.computeTotals(meals)
            val burned = ActivityRepository.computeTotalBurned(activities)
            val targets = settings.targets
            val visibility = settings.dashboardVisibility
            val isImperial = UnitConverter.isImperial(settings.measurementUnit)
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
                0,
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

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_omad_summary)
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

                views.setInt(R.id.widget_timer_card, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_nutrition_card, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_weight_card, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_protein_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_carbs_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_fat_col, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_burned_section, "setBackgroundResource", innerBg)
                views.setInt(R.id.widget_net_badge, "setBackgroundResource", chipBg)

                views.setTextColor(R.id.widget_timer_headline, secondaryText)
                views.setTextColor(R.id.widget_timer_countdown, primaryText)
                views.setTextColor(R.id.widget_timer_subtitle, secondaryText)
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
                views.setTextColor(R.id.widget_weight_value, primaryText)

                // 1. Timer Panel
                views.setTextViewText(R.id.widget_timer_headline, timerStatus.headline)
                views.setTextViewText(R.id.widget_timer_countdown, timerStatus.countdownText)
                views.setTextViewText(R.id.widget_timer_subtitle, timerStatus.scheduleSubtitle)

                // 2. Nutrition Summary Panel
                views.setViewVisibility(
                    R.id.widget_calories_section,
                    if (visibility.showCalories) View.VISIBLE else View.GONE
                )
                if (visibility.showCalories) {
                    views.setTextViewText(
                        R.id.widget_calories_value,
                        "${PortionRatioEngine.formatCalories(consumed.calories)} kcal"
                    )
                    val targetCal = targets.calories
                    if (targetCal != null && targetCal > 0) {
                        val remaining = targetCal - consumed.calories.roundToInt()
                        val remainingLabel = if (remaining >= 0) "$remaining kcal left" else "${-remaining} kcal over"
                        views.setTextViewText(R.id.widget_calories_remaining, remainingLabel)
                        views.setTextColor(
                            R.id.widget_calories_remaining,
                            if (remaining >= 0) accentText else errorText
                        )
                        views.setTextViewText(R.id.widget_calories_target, "Target: $targetCal kcal")
                        val progress = ((consumed.calories / targetCal.toDouble()) * 100.0)
                            .roundToInt()
                            .coerceIn(0, 100)
                        views.setProgressBar(R.id.widget_calories_progress, 100, progress, false)
                        tintProgressBar(
                            views,
                            R.id.widget_calories_progress,
                            if (consumed.calories > targetCal) errorText else accentText,
                            trackColor
                        )
                    } else {
                        views.setTextViewText(R.id.widget_calories_remaining, "No target set")
                        views.setTextColor(R.id.widget_calories_remaining, secondaryText)
                        views.setTextViewText(R.id.widget_calories_target, "Tap to configure")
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
                    views.setTextViewText(
                        R.id.widget_burned_value,
                        "Burned: ${PortionRatioEngine.formatCalories(burned)} kcal"
                    )
                    views.setTextViewText(
                        R.id.widget_net_badge,
                        "Net: ${formatSignedNetCalories(consumed.calories, burned)}"
                    )
                    val burnTarget = targets.caloriesBurned
                    val burnProgress = if (burnTarget != null && burnTarget > 0) {
                        ((burned / burnTarget.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
                    } else {
                        0
                    }
                    views.setProgressBar(R.id.widget_burned_progress, 100, burnProgress, false)
                    tintProgressBar(views, R.id.widget_burned_progress, burnColor, trackColor)

                    val burnSubtitle = if (burnTarget != null && burnTarget > 0) {
                        val rem = burnTarget - burned.roundToInt()
                        if (rem > 0) "$rem kcal left to burn \u00B7 Target: $burnTarget kcal"
                        else "Burn target reached! \u00B7 Target: $burnTarget kcal"
                    } else {
                        "No burn target"
                    }
                    views.setTextViewText(R.id.widget_burned_subtitle, burnSubtitle)
                }

                // 3. Weight & BMI Panel (Single Row)
                views.setViewVisibility(
                    R.id.widget_weight_card,
                    if (visibility.showWeightGoal) View.VISIBLE else View.GONE
                )
                if (visibility.showWeightGoal) {
                    val weightLine = latestWeight?.let {
                        val w = UnitConverter.formatWeight(it.weightKg, isImperial)
                        val bmi = UnitConverter.formatBmi(it.weightKg, settings.userProfile.heightCm)
                        if (bmi != null) "Weight: $w \u00B7 $bmi" else "Weight: $w"
                    } ?: "No weigh-in logged yet"
                    views.setTextViewText(R.id.widget_weight_value, weightLine)

                    val desiredKg = settings.userProfile.desiredWeightKg
                    val hasGoalRemaining = latestWeight != null && desiredKg != null
                    val weightSub = when {
                        hasGoalRemaining ->
                            UnitConverter.formatRemainingWeight(latestWeight.weightKg, desiredKg, isImperial)
                        desiredKg != null ->
                            "Goal: ${UnitConverter.formatWeight(desiredKg, isImperial)}"
                        else ->
                            "Set desired weight"
                    }
                    views.setTextViewText(R.id.widget_weight_subtitle, weightSub)
                    views.setTextColor(
                        R.id.widget_weight_subtitle,
                        if (hasGoalRemaining) accentText else secondaryText
                    )
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun updateMacroColumn(
            views: RemoteViews,
            valueId: Int,
            targetId: Int,
            progressId: Int,
            consumedGrams: Double,
            targetGrams: Int?,
            accentColor: Int,
            trackColor: Int
        ) {
            views.setTextViewText(valueId, "${PortionRatioEngine.formatMacro(consumedGrams)}g")
            val validTarget = targetGrams?.takeIf { it > 0 }
            views.setTextViewText(
                targetId,
                validTarget?.let { "of ${it}g" } ?: "No target"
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
