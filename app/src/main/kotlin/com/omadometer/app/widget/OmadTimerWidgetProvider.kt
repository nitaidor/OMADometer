package com.omadometer.app.widget

import android.app.PendingIntent
import android.app.UiModeManager
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.widget.RemoteViews
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.util.AppLocaleHelper
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OmadTimerWidgetProvider : AppWidgetProvider() {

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
                    OmadWidgetRefresher.refreshAll(context, excludeProvider = OmadTimerWidgetProvider::class.java)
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
                ComponentName(appContext, OmadTimerWidgetProvider::class.java)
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
            val settings = app.container.settingsRepository.getCurrentSettings()
            val isRtl = AppLocaleHelper.resolveEffectiveLanguage(context, settings.languagePreference).isRtl
            val localizedCtx = AppLocaleHelper.localizedContext(context, settings.languagePreference)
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
                2,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val isDark = OmadWidgetRefresher.isDeviceDark(context)

            val cardBg = if (isDark) R.drawable.widget_bg_card_dark else R.drawable.widget_bg_card_light
            val primaryText = Color.parseColor(if (isDark) "#DFE4E2" else "#171D1C")
            val secondaryText = Color.parseColor(if (isDark) "#BEC9C6" else "#3F4947")

            val dm = context.resources.displayMetrics

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val views = WidgetLayoutSizing.buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    defaultWidthDp = 140,
                    defaultHeightDp = 76
                ) { bounds ->
                    val heightScale = (bounds.heightDp / 80f).coerceIn(0.65f, 1.25f)
                    val availWidthPx = (bounds.widthDp - 20f).coerceAtLeast(80f) * dm.density
                    val availH = (bounds.heightDp - 16f).coerceAtLeast(32f)

                    val headlineSizeDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.headline,
                            maxDp = (11f * heightScale).coerceAtMost(14f),
                            minDp = 6.5f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = availWidthPx
                        ),
                        minDp = 6.5f,
                        isBold = false,
                        maxLineHeightDp = availH * (1.0f / 3.35f),
                        dm = dm
                    )
                    val countdownSizeDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.countdownText,
                            maxDp = (14.5f * heightScale).coerceAtMost(20f),
                            minDp = 7.5f,
                            isBold = true,
                            dm = dm,
                            availWidthPx = availWidthPx
                        ),
                        minDp = 7.5f,
                        isBold = true,
                        maxLineHeightDp = availH * (1.35f / 3.35f),
                        dm = dm
                    )
                    val subtitleSizeDp = WidgetLayoutSizing.capSizeToFitHeightDp(
                        sizeDp = WidgetLayoutSizing.fitSingleLineDp(
                            text = timerStatus.scheduleSubtitle,
                            maxDp = (10f * heightScale).coerceAtMost(13f),
                            minDp = 6.5f,
                            isBold = false,
                            dm = dm,
                            availWidthPx = availWidthPx
                        ),
                        minDp = 6.5f,
                        isBold = false,
                        maxLineHeightDp = availH * (1.0f / 3.35f),
                        dm = dm
                    )

                    val layoutRes = if (isRtl) R.layout.widget_timer_only_rtl else R.layout.widget_timer_only
                    val rv = RemoteViews(context.packageName, layoutRes)
                    rv.setOnClickPendingIntent(R.id.widget_timer_only_root, pendingIntent)

                    rv.setInt(R.id.widget_timer_only_bg, "setBackgroundResource", cardBg)
                    rv.setTextViewTextSize(R.id.widget_timer_only_headline, TypedValue.COMPLEX_UNIT_DIP, headlineSizeDp)
                    rv.setTextViewTextSize(R.id.widget_timer_only_countdown, TypedValue.COMPLEX_UNIT_DIP, countdownSizeDp)
                    rv.setTextViewTextSize(R.id.widget_timer_only_subtitle, TypedValue.COMPLEX_UNIT_DIP, subtitleSizeDp)

                    rv.setTextColor(R.id.widget_timer_only_headline, secondaryText)
                    rv.setTextColor(R.id.widget_timer_only_countdown, primaryText)
                    rv.setTextColor(R.id.widget_timer_only_subtitle, secondaryText)

                    rv.setTextViewText(R.id.widget_timer_only_headline, timerStatus.headline)
                    rv.setTextViewText(R.id.widget_timer_only_countdown, timerStatus.countdownText)
                    rv.setTextViewText(R.id.widget_timer_only_subtitle, timerStatus.scheduleSubtitle)

                    rv
                }

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
