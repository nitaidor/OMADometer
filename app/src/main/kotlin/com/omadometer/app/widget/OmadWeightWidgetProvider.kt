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

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val views = WidgetLayoutSizing.buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    defaultWidthDp = 130,
                    defaultHeightDp = 76
                ) { bounds ->
                    val isWide = bounds.widthDp >= 210
                    val showDesiredInBottomBar = isWide && chipPrimaryText != null && chipDesiredInlineText != null
                    val showTopGoal = !isWide && topGoalText != null
                    val heightScale = (bounds.heightDp / 82f).coerceIn(0.65f, 1.2f)

                    val availRowPx = (bounds.widthDp - (if (isWide) 22f else 18f)).coerceAtLeast(80f) * dm.density
                    val chipPadHDp = 8f
                    val chipAvailPx = (availRowPx - chipPadHDp * 2f * dm.density).coerceAtLeast(60f)

                    var labelSizeDp = if (showTopGoal) {
                        WidgetLayoutSizing.fitRowFontSizeDp(
                            leftText = currentWeightLabel,
                            rightText = topGoalText,
                            maxDp = (10.5f * heightScale).coerceIn(7f, 12.5f),
                            minDp = 7f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = availRowPx,
                            gapPx = 6f * dm.density,
                            leftBold = false,
                            rightBold = false
                        )
                    } else {
                        WidgetLayoutSizing.fitSingleLineDp(
                            text = currentWeightLabel,
                            maxDp = (10.5f * heightScale).coerceIn(7f, 12.5f),
                            minDp = 7f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = availRowPx
                        )
                    }
                    var valueSizeDp = WidgetLayoutSizing.fitSingleLineDp(
                        text = combinedCurrentText,
                        maxDp = (15f * heightScale).coerceIn(8.5f, 18.5f),
                        minDp = 8f,
                        isBold = true,
                        dm = dm,
                        availWidthPx = availRowPx
                    )
                    var timestampSizeDp = if (timestampText != null) {
                        WidgetLayoutSizing.fitSingleLineDp(
                            text = timestampText,
                            maxDp = ((if (isWide) 10f else 9.5f) * heightScale).coerceIn(7f, 12f),
                            minDp = 6.5f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = availRowPx
                        )
                    } else {
                        9.5f
                    }
                    var chipSizeDp = when {
                        showDesiredInBottomBar -> {
                            WidgetLayoutSizing.fitRowFontSizeDp(
                                leftText = chipPrimaryText,
                                rightText = chipDesiredInlineText,
                                maxDp = (11.5f * heightScale).coerceIn(7.5f, 13.5f),
                                minDp = 7f,
                                isBold = true,
                                dm = dm,
                                availWidthPx = chipAvailPx,
                                gapPx = 6f * dm.density,
                                leftBold = true,
                                rightBold = false
                            )
                        }
                        chipPrimaryText != null -> {
                            WidgetLayoutSizing.fitSingleLineDp(
                                text = chipPrimaryText,
                                maxDp = (11f * heightScale).coerceIn(7.5f, 13.5f),
                                minDp = 7f,
                                isBold = true,
                                dm = dm,
                                availWidthPx = chipAvailPx
                            )
                        }
                        else -> 10.5f
                    }

                    val padVDp = if (bounds.heightDp < 74) 4f else 5.5f
                    val chipPadVDp = if (bounds.heightDp < 74) 2.5f else 3.5f
                    val fixedVerticalDp = padVDp * 2f +
                        (if (chipPrimaryText != null) chipPadVDp * 2f + 2f else 0f) +
                        (if (timestampText != null) 2f else 1f) +
                        2f
                    val availTextHeightDp = (bounds.heightDp - fixedVerticalDp).coerceAtLeast(28f)
                    val lineHeights = buildList {
                        add(WidgetLayoutSizing.measureLineHeightDp(labelSizeDp, false, dm))
                        add(WidgetLayoutSizing.measureLineHeightDp(valueSizeDp, true, dm))
                        if (timestampText != null) {
                            add(WidgetLayoutSizing.measureLineHeightDp(timestampSizeDp, false, dm))
                        }
                        if (chipPrimaryText != null) {
                            add(WidgetLayoutSizing.measureLineHeightDp(chipSizeDp, true, dm))
                        }
                    }
                    val vScale = WidgetLayoutSizing.computeVerticalScaleToFit(
                        lineHeightsDp = lineHeights,
                        availHeightDp = availTextHeightDp,
                        minScale = 0.50f
                    )
                    if (vScale < 1f) {
                        labelSizeDp = (labelSizeDp * vScale).coerceAtLeast(6.5f)
                        valueSizeDp = (valueSizeDp * vScale).coerceAtLeast(8f)
                        timestampSizeDp = (timestampSizeDp * vScale).coerceAtLeast(6.5f)
                        chipSizeDp = (chipSizeDp * vScale).coerceAtLeast(7f)
                    }

                    val chipInlineSizeDp = (chipSizeDp * 0.92f).coerceAtLeast(6.5f)
                    val padHPx = ((if (isWide) 10f else 8f) * dm.density).toInt()
                    val padVPx = (padVDp * dm.density).toInt()
                    val chipPadHPx = (chipPadHDp * dm.density).toInt()
                    val chipPadVPx = (chipPadVDp * dm.density).toInt()

                    val layoutRes = if (isRtl) R.layout.widget_weight_goal_rtl else R.layout.widget_weight_goal
                    val rv = RemoteViews(context.packageName, layoutRes)
                    rv.setOnClickPendingIntent(R.id.widget_weight_root, pendingIntent)

                    rv.setInt(R.id.widget_weight_bg, "setBackgroundResource", cardBg)
                    rv.setInt(R.id.widget_weight_remaining_chip, "setBackgroundResource", chipBg)
                    rv.setViewPadding(R.id.widget_weight_content, padHPx, padVPx, padHPx, padVPx)
                    rv.setViewPadding(R.id.widget_weight_remaining_chip, chipPadHPx, chipPadVPx, chipPadHPx, chipPadVPx)

                    rv.setTextViewTextSize(R.id.widget_weight_current_label, TypedValue.COMPLEX_UNIT_DIP, labelSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_goal_label, TypedValue.COMPLEX_UNIT_DIP, labelSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_current_value, TypedValue.COMPLEX_UNIT_DIP, valueSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_timestamp, TypedValue.COMPLEX_UNIT_DIP, timestampSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_remaining_text_centered, TypedValue.COMPLEX_UNIT_DIP, chipSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_remaining_text_start, TypedValue.COMPLEX_UNIT_DIP, chipSizeDp)
                    rv.setTextViewTextSize(R.id.widget_weight_desired_inline, TypedValue.COMPLEX_UNIT_DIP, chipInlineSizeDp)

                    rv.setTextColor(R.id.widget_weight_current_label, secondaryText)
                    rv.setTextColor(R.id.widget_weight_goal_label, secondaryText)
                    rv.setTextColor(R.id.widget_weight_current_value, primaryText)
                    rv.setTextColor(R.id.widget_weight_timestamp, secondaryText)
                    rv.setTextColor(R.id.widget_weight_remaining_text_centered, chipText)
                    rv.setTextColor(R.id.widget_weight_remaining_text_start, chipText)
                    rv.setTextColor(R.id.widget_weight_desired_inline, chipInlineColor)

                    rv.setTextViewText(R.id.widget_weight_current_label, currentWeightLabel)
                    if (showTopGoal) {
                        rv.setViewVisibility(R.id.widget_weight_goal_label, View.VISIBLE)
                        rv.setTextViewText(R.id.widget_weight_goal_label, topGoalText)
                    } else {
                        rv.setViewVisibility(R.id.widget_weight_goal_label, View.GONE)
                    }
                    rv.setTextViewText(R.id.widget_weight_current_value, combinedCurrentText)

                    if (timestampText != null) {
                        rv.setViewVisibility(R.id.widget_weight_timestamp, View.VISIBLE)
                        rv.setTextViewText(R.id.widget_weight_timestamp, timestampText)
                    } else {
                        rv.setViewVisibility(R.id.widget_weight_timestamp, View.GONE)
                    }

                    if (chipPrimaryText != null) {
                        rv.setViewVisibility(R.id.widget_weight_remaining_chip, View.VISIBLE)
                        if (showDesiredInBottomBar) {
                            rv.setViewVisibility(R.id.widget_weight_remaining_text_centered, View.GONE)
                            rv.setViewVisibility(R.id.widget_weight_remaining_text_start, View.VISIBLE)
                            rv.setTextViewText(R.id.widget_weight_remaining_text_start, chipPrimaryText)
                            rv.setViewVisibility(R.id.widget_weight_desired_inline, View.VISIBLE)
                            rv.setTextViewText(R.id.widget_weight_desired_inline, chipDesiredInlineText)
                        } else {
                            rv.setViewVisibility(R.id.widget_weight_remaining_text_centered, View.VISIBLE)
                            rv.setTextViewText(R.id.widget_weight_remaining_text_centered, chipPrimaryText)
                            rv.setViewVisibility(R.id.widget_weight_remaining_text_start, View.GONE)
                            rv.setViewVisibility(R.id.widget_weight_desired_inline, View.GONE)
                        }
                    } else {
                        rv.setViewVisibility(R.id.widget_weight_remaining_chip, View.GONE)
                    }

                    rv
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
