package com.omadometer.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.UnitConverter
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

            val currentText = latestWeight?.let {
                val weightText = UnitConverter.formatWeight(it.weightKg, isImperial)
                val bmiText = UnitConverter.formatBmi(it.weightKg, heightCm)
                if (bmiText != null) "$weightText \u00B7 $bmiText" else weightText
            } ?: "No weigh-in yet"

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

            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_weight_goal)
                views.setOnClickPendingIntent(R.id.widget_weight_root, pendingIntent)

                views.setInt(R.id.widget_weight_root, "setBackgroundResource", cardBg)
                views.setInt(R.id.widget_weight_remaining_chip, "setBackgroundResource", chipBg)

                views.setTextColor(R.id.widget_weight_current_label, secondaryText)
                views.setTextColor(R.id.widget_weight_current_value, primaryText)
                views.setTextColor(R.id.widget_weight_desired_label, secondaryText)
                views.setTextColor(
                    R.id.widget_weight_desired_value,
                    if (desiredKg != null) primaryText else accentText
                )
                views.setTextColor(R.id.widget_weight_remaining_chip, chipText)

                views.setTextViewText(R.id.widget_weight_current_value, currentText)
                views.setTextViewText(R.id.widget_weight_desired_value, desiredText)

                if (remainingText != null) {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.VISIBLE)
                    views.setTextViewText(R.id.widget_weight_remaining_chip, remainingText)
                } else {
                    views.setViewVisibility(R.id.widget_weight_remaining_chip, View.GONE)
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
