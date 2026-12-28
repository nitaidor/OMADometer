package com.omadometer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OmadWeightWidgetProvider : AppWidgetProvider() {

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
                    OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadWeightWidgetProvider::class.java)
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
                ComponentName(appContext, OmadWeightWidgetProvider::class.java)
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

            val settings = container.settingsRepository.getCurrentSettings()
            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
            val latestWeight = container.weighInRepository.getLatestWeighInOverall()
            val isImperial = UnitConverter.isImperial(settings.measurementUnit)
            val desiredKg = settings.userProfile.desiredWeightKg
            val heightCm = settings.userProfile.heightCm

            val currentWeightLabel = localizedCtx.getString(R.string.widget_current_weight)

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                4,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val isDark = OmadWidgetRefresher.isDeviceDark(context)
            val cardBg = if (isDark) R.drawable.widget_bg_card_dark else R.drawable.widget_bg_card_light
            val chipBg = if (isDark) R.drawable.widget_bg_chip_dark else R.drawable.widget_bg_chip_light

            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")
            val chipText = Color.parseColor(if (isDark) "#A7F3EA" else "#00201D")
            val chipInlineColor = Color.argb(
                215,
                Color.red(chipText),
                Color.green(chipText),
                Color.blue(chipText)
            )

            val weightOnlyText = latestWeight?.let {
                UnitConverter.formatWeight(localizedCtx, it.weightKg, isImperial)
            } ?: localizedCtx.getString(R.string.widget_no_weighin_yet)
            val bmiText = latestWeight?.let {
                UnitConverter.formatBmi(localizedCtx, it.weightKg, heightCm)
            }
            val combinedCurrentText = if (latestWeight != null && bmiText != null) {
                "$weightOnlyText \u00B7 $bmiText"
            } else {
                weightOnlyText
            }

            val isGoalReached = latestWeight != null && desiredKg != null &&
                UnitConverter.isGoalReached(latestWeight.weightKg, desiredKg)
            val chipPrimaryText = when {
                latestWeight != null && desiredKg != null -> UnitConverter.formatRemainingWeight(
                    context = localizedCtx,
                    currentKg = latestWeight.weightKg,
                    desiredKg = desiredKg,
                    isImperial = isImperial
                )
                desiredKg != null -> localizedCtx.getString(
                    R.string.home_goal_format,
                    UnitConverter.formatWeight(localizedCtx, desiredKg, isImperial)
                )
                else -> null
            }
            val topGoalText = if (latestWeight != null && desiredKg != null) {
                localizedCtx.getString(
                    R.string.home_goal_format,
                    UnitConverter.formatWeight(localizedCtx, desiredKg, isImperial)
                )
            } else {
                null
            }
            val chipDesiredInlineText = if (latestWeight != null && desiredKg != null && !isGoalReached) {
                localizedCtx.getString(
                    R.string.weight_desired_inline,
                    UnitConverter.formatWeight(localizedCtx, desiredKg, isImperial)
                )
            } else {
                null
            }

            val isSystem24Hour = DateFormat.is24HourFormat(context)
            val timestampText = latestWeight?.let {
                DateTimeFormatters.formatDateTime(
                    dateIso = it.dateIso,
                    minutesOfDay = it.minutesOfDay,
                    datePreference = settings.dateFormat,
                    timePreference = settings.timeFormat,
                    isSystem24Hour = isSystem24Hour,
                    context = localizedCtx
                )
            }

            val dm = context.resources.displayMetrics
            val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val bounds = WidgetLayoutSizing.resolveBoundsDp(
                    context = context,
                    options = options,
                    defaultWidthDp = 130,
                    defaultHeightDp = 76
                )
                val isWide = bounds.widthDp >= 210
                val showDesiredInBottomBar = isWide && chipPrimaryText != null && chipDesiredInlineText != null
                val showTopGoal = !isWide && topGoalText != null
                val heightScale = ((bounds.heightDp / 76f) / fontScale).coerceIn(0.8f, 1.35f)

                val availRowPx = (bounds.widthDp - (if (isWide) 22f else 18f)).coerceAtLeast(80f) * dm.density
                val chipAvailPx = (availRowPx - 16f * dm.density).coerceAtLeast(60f)

                var labelSizeSp = if (showTopGoal) {
                    WidgetLayoutSizing.fitRowFontSizeSp(
                        leftText = currentWeightLabel,
                        rightText = topGoalText,
                        maxSp = (11.5f * heightScale).coerceAtMost(14f),
                        minSp = 7.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = availRowPx,
                        gapPx = 6f * dm.density,
                        leftBold = false,
                        rightBold = false
                    )
                } else {
                    WidgetLayoutSizing.fitSingleLineSp(
                        text = currentWeightLabel,
                        maxSp = (11.5f * heightScale).coerceAtMost(14f),
                        minSp = 7.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = availRowPx
                    )
                }
                var valueSizeSp = WidgetLayoutSizing.fitSingleLineSp(
                    text = combinedCurrentText,
                    maxSp = (16.5f * heightScale).coerceAtMost(21f),
                    minSp = 8.5f,
                    isBold = true,
                    dm = dm,
                    availWidthPx = availRowPx
                )
                var timestampSizeSp = if (timestampText != null) {
                    WidgetLayoutSizing.fitSingleLineSp(
                        text = timestampText,
                        maxSp = ((if (isWide) 11f else 10f) * heightScale).coerceAtMost(13.5f),
                        minSp = 7.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = availRowPx
                    )
                } else {
                    10f
                }
                var chipSizeSp = when {
                    showDesiredInBottomBar -> {
                        WidgetLayoutSizing.fitRowFontSizeSp(
                            leftText = chipPrimaryText,
                            rightText = chipDesiredInlineText,
                            maxSp = (12.5f * heightScale).coerceAtMost(15f),
                            minSp = 7.5f,
                            isBold = true,
                            dm = dm,
                            availWidthPx = chipAvailPx,
                            gapPx = 6f * dm.density,
                            leftBold = true,
                            rightBold = false
                        )
                    }
                    chipPrimaryText != null -> {
                        WidgetLayoutSizing.fitSingleLineSp(
                            text = chipPrimaryText,
                            maxSp = (12f * heightScale).coerceAtMost(15f),
                            minSp = 8.5f,
                            isBold = true,
                            dm = dm,
                            availWidthPx = chipAvailPx
                        )
                    }
                    else -> 11f
                }

                // Prevent vertical clipping on 480dpi / 540dpi single-row (3x1, 4x1) widgets
                val availTextHeightDp = (bounds.heightDp - 24f).coerceAtLeast(36f)
                val sumSp = labelSizeSp +
                    valueSizeSp +
                    (if (timestampText != null) timestampSizeSp else 0f) +
                    (if (chipPrimaryText != null) chipSizeSp else 0f)
                val estHeightDp = sumSp * 1.28f * fontScale
                if (estHeightDp > availTextHeightDp) {
                    val vScale = (availTextHeightDp / estHeightDp).coerceIn(0.65f, 1f)
                    labelSizeSp = (labelSizeSp * vScale).coerceAtLeast(7f)
                    valueSizeSp = (valueSizeSp * vScale).coerceAtLeast(8.5f)
                    timestampSizeSp = (timestampSizeSp * vScale).coerceAtLeast(7f)
                    chipSizeSp = (chipSizeSp * vScale).coerceAtLeast(if (showDesiredInBottomBar) 7.5f else 8.5f)
                }

                val chipInlineSizeSp = (chipSizeSp * 0.92f).coerceAtLeast(7f)
                val padHPx = ((if (isWide) 10f else 8f) * dm.density).toInt()
                val padVPx = (6f * dm.density).toInt()

                val layoutRes = if (isRtl) R.layout.widget_weight_goal_rtl else R.layout.widget_weight_goal
                val views = RemoteViews(context.packageName, layoutRes)
                views.setOnClickPendingIntent(R.id.widget_weight_root, pendingIntent)

                views.setInt(R.id.widget_weight_bg, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_weight_remaining_chip, "setBackgroundResource", chipBg)
                views.setViewPadding(R.id.widget_weight_content, padHPx, padVPx, padHPx, padVPx)

                views.setTextViewTextSize(R.id.widget_weight_current_label, TypedValue.COMPLEX_UNIT_SP, labelSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_goal_label, TypedValue.COMPLEX_UNIT_SP, labelSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_current_value, TypedValue.COMPLEX_UNIT_SP, valueSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_timestamp, TypedValue.COMPLEX_UNIT_SP, timestampSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_remaining_text_centered, TypedValue.COMPLEX_UNIT_SP, chipSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_remaining_text_start, TypedValue.COMPLEX_UNIT_SP, chipSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_desired_inline, TypedValue.COMPLEX_UNIT_SP, chipInlineSizeSp)

                views.setTextColor(R.id.widget_weight_current_label, secondaryText)
                views.setTextColor(R.id.widget_weight_goal_label, secondaryText)
                views.setTextColor(R.id.widget_weight_current_value, primaryText)
                views.setTextColor(R.id.widget_weight_timestamp, secondaryText)
                views.setTextColor(R.id.widget_weight_remaining_text_centered, chipText)
                views.setTextColor(R.id.widget_weight_remaining_text_start, chipText)
                views.setTextColor(R.id.widget_weight_desired_inline, chipInlineColor)

                views.setTextViewText(R.id.widget_weight_current_label, currentWeightLabel)
                if (showTopGoal) {
                    views.setViewVisibility(R.id.widget_weight_goal_label, View.VISIBLE)
                    views.setTextViewText(R.id.widget_weight_goal_label, topGoalText)
                } else {
                    views.setViewVisibility(R.id.widget_weight_goal_label, View.GONE)
                }
                views.setTextViewText(R.id.widget_weight_current_value, combinedCurrentText)

                if (timestampText != null) {
                    views.setViewVisibility(R.id.widget_weight_timestamp, View.VISIBLE)
                    views.setTextViewText(R.id.widget_weight_timestamp, timestampText)
                } else {
                    views.setViewVisibility(R.id.widget_weight_timestamp, View.GONE)
                }

                if (chipPrimaryText != null) {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.VISIBLE)
                    if (showDesiredInBottomBar) {
                        views.setViewVisibility(R.id.widget_weight_remaining_text_centered, View.GONE)
                        views.setViewVisibility(R.id.widget_weight_remaining_text_start, View.VISIBLE)
                        views.setTextViewText(R.id.widget_weight_remaining_text_start, chipPrimaryText)
                        views.setViewVisibility(R.id.widget_weight_desired_inline, View.VISIBLE)
                        views.setTextViewText(R.id.widget_weight_desired_inline, chipDesiredInlineText)
                    } else {
                        views.setViewVisibility(R.id.widget_weight_remaining_text_centered, View.VISIBLE)
                        views.setTextViewText(R.id.widget_weight_remaining_text_centered, chipPrimaryText)
                        views.setViewVisibility(R.id.widget_weight_remaining_text_start, View.GONE)
                        views.setViewVisibility(R.id.widget_weight_desired_inline, View.GONE)
                    }
                } else {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.GONE)
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
