package com.omadometer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Bundle
import android.text.format.DateFormat
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.UnitConverter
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
                updateWidgets(context, appWidgetManager, appWidgetIds)
                OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadWeightWidgetProvider::class.java)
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
                ComponentName(appContext, OmadWeightWidgetProvider::class.java)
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

            val settings = container.settingsRepository.getCurrentSettings()
            val latestWeight = container.weighInRepository.getLatestWeighInOverall()
            val isImperial = UnitConverter.isImperial(settings.measurementUnit)
            val desiredKg = settings.userProfile.desiredWeightKg
            val heightCm = settings.userProfile.heightCm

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
            val accentText = Color.parseColor(if (isDark) "#81D5CB" else "#0E6B63")
            val chipText = Color.parseColor(if (isDark) "#A7F3EA" else "#00201D")

            val weightOnlyText = latestWeight?.let {
                UnitConverter.formatWeight(it.weightKg, isImperial)
            } ?: "No weigh-in yet"
            val bmiText = latestWeight?.let {
                UnitConverter.formatBmi(it.weightKg, heightCm)
            }
            val combinedCurrentText = if (latestWeight != null && bmiText != null) {
                "$weightOnlyText \u00B7 $bmiText"
            } else {
                weightOnlyText
            }

            val desiredText = desiredKg?.let {
                UnitConverter.formatWeight(it, isImperial)
            } ?: "Tap to set"

            val remainingText = if (latestWeight != null && desiredKg != null) {
                UnitConverter.formatRemainingWeight(
                    currentKg = latestWeight.weightKg,
                    desiredKg = desiredKg,
                    isImperial = isImperial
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
                    isSystem24Hour = isSystem24Hour
                )
            }

            val dm = context.resources.displayMetrics

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val effectiveWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                    .takeIf { it > 0 } ?: 130
                val isWide = effectiveWidthDp >= 210

                val availRowPx = (effectiveWidthDp - 24f).coerceAtLeast(80f) * dm.density
                val gapPx = 8f * dm.density

                val labelSizeSp = fitRowFontSizeSp(
                    leftText = "Current Weight",
                    rightText = "Desired Weight",
                    maxSp = if (isWide) 11f else 9.5f,
                    minSp = 7f,
                    isBold = false,
                    dm = dm,
                    availWidthPx = availRowPx,
                    gapPx = gapPx
                )
                val valueSizeSp = fitRowFontSizeSp(
                    leftText = combinedCurrentText,
                    rightText = desiredText,
                    maxSp = if (isWide) 16f else 13f,
                    minSp = 8f,
                    isBold = true,
                    dm = dm,
                    availWidthPx = availRowPx,
                    gapPx = gapPx
                )
                val timestampSizeSp = if (timestampText != null) {
                    fitSingleLineSp(
                        text = timestampText,
                        maxSp = if (isWide) 10.5f else 9.5f,
                        minSp = 7.5f,
                        isBold = false,
                        dm = dm,
                        availWidthPx = availRowPx
                    )
                } else {
                    9.5f
                }
                val chipSizeSp = if (remainingText != null) {
                    fitSingleLineSp(
                        text = remainingText,
                        maxSp = if (isWide) 12f else 10.5f,
                        minSp = 8f,
                        isBold = true,
                        dm = dm,
                        availWidthPx = (availRowPx - 16f * dm.density).coerceAtLeast(60f)
                    )
                } else {
                    10.5f
                }

                val chipDisplayText = remainingText

                val views = RemoteViews(context.packageName, R.layout.widget_weight_goal)
                views.setOnClickPendingIntent(R.id.widget_weight_root, pendingIntent)

                views.setInt(R.id.widget_weight_root, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_weight_remaining_chip, "setBackgroundResource", chipBg)

                views.setTextViewTextSize(R.id.widget_weight_current_label, TypedValue.COMPLEX_UNIT_SP, labelSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_current_value, TypedValue.COMPLEX_UNIT_SP, valueSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_desired_label, TypedValue.COMPLEX_UNIT_SP, labelSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_desired_value, TypedValue.COMPLEX_UNIT_SP, valueSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_timestamp, TypedValue.COMPLEX_UNIT_SP, timestampSizeSp)
                views.setTextViewTextSize(R.id.widget_weight_remaining_chip, TypedValue.COMPLEX_UNIT_SP, chipSizeSp)

                views.setTextColor(R.id.widget_weight_current_label, secondaryText)
                views.setTextColor(R.id.widget_weight_current_value, primaryText)
                views.setTextColor(R.id.widget_weight_desired_label, secondaryText)
                views.setTextColor(
                    R.id.widget_weight_desired_value,
                    if (desiredKg != null) primaryText else accentText
                )
                views.setTextColor(R.id.widget_weight_timestamp, secondaryText)
                views.setTextColor(R.id.widget_weight_remaining_chip, chipText)

                views.setTextViewText(R.id.widget_weight_current_value, combinedCurrentText)
                views.setTextViewText(R.id.widget_weight_desired_value, desiredText)

                if (timestampText != null) {
                    views.setViewVisibility(R.id.widget_weight_timestamp, View.VISIBLE)
                    views.setTextViewText(R.id.widget_weight_timestamp, timestampText)
                } else {
                    views.setViewVisibility(R.id.widget_weight_timestamp, View.GONE)
                }

                if (chipDisplayText != null) {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.VISIBLE)
                    views.setTextViewText(R.id.widget_weight_remaining_chip, chipDisplayText)
                } else {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.GONE)
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }

        private fun fitRowFontSizeSp(
            leftText: String,
            rightText: String,
            maxSp: Float,
            minSp: Float,
            isBold: Boolean,
            dm: DisplayMetrics,
            availWidthPx: Float,
            gapPx: Float
        ): Float {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            var sp = maxSp
            while (sp > minSp) {
                paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
                if (paint.measureText(leftText) + paint.measureText(rightText) + gapPx <= availWidthPx) {
                    return sp
                }
                sp -= 0.5f
            }
            return minSp
        }

        private fun fitSingleLineSp(
            text: String,
            maxSp: Float,
            minSp: Float,
            isBold: Boolean,
            dm: DisplayMetrics,
            availWidthPx: Float
        ): Float {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
            var sp = maxSp
            while (sp > minSp) {
                paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm)
                if (paint.measureText(text) <= availWidthPx) {
                    return sp
                }
                sp -= 0.5f
            }
            return minSp
        }
    }
}
