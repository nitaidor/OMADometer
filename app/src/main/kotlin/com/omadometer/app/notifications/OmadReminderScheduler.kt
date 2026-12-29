package com.omadometer.app.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import com.omadometer.app.R
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.time.ZonedDateTime
import java.util.Locale

data class ReminderStrings(
    val omadTitle: String = "OMAD Meal Reminder",
    val omadNowPattern: String = "It's your OMAD meal time (%s).",
    val omadSoonPattern: String = "Your OMAD meal (%1\$s) is in %2\$d min.",
    val windowOpenTitle: String = "Eating Window Opening",
    val windowOpenNowPattern: String = "Your eating window (%s) is now open.",
    val windowOpenSoonPattern: String = "Your eating window opens in %1\$d min (at %2\$s).",
    val windowCloseTitle: String = "Eating Window Closing",
    val windowCloseNowPattern: String = "Your eating window (%s) has closed.",
    val windowCloseSoonPattern: String = "Your eating window closes in %1\$d min (at %2\$s).",
    val weighInTitle: String = "Daily Weigh-In Reminder",
    val weighInBodyPattern: String = "Time to log your daily weight (%s).",
    val dailySummaryTitle: String = "Daily Summary Ready",
    val dailySummaryBodyPattern: String = "Open OMADometer to review your day (%s)."
) {
    companion object {
        fun fromContext(context: Context) = ReminderStrings(
            omadTitle = context.getString(R.string.notif_omad_title),
            omadNowPattern = context.getString(R.string.notif_omad_now),
            omadSoonPattern = context.getString(R.string.notif_omad_soon),
            windowOpenTitle = context.getString(R.string.notif_window_open_title),
            windowOpenNowPattern = context.getString(R.string.notif_window_open_now),
            windowOpenSoonPattern = context.getString(R.string.notif_window_open_soon),
            windowCloseTitle = context.getString(R.string.notif_window_close_title),
            windowCloseNowPattern = context.getString(R.string.notif_window_close_now),
            windowCloseSoonPattern = context.getString(R.string.notif_window_close_soon),
            weighInTitle = context.getString(R.string.notif_weighin_title),
            weighInBodyPattern = context.getString(R.string.notif_weighin_body),
            dailySummaryTitle = context.getString(R.string.notif_daily_summary_title),
            dailySummaryBodyPattern = context.getString(R.string.notif_daily_summary_body)
        )
    }
}

enum class ReminderKind(val baseRequestCode: Int) {
    OMAD_MEAL(10_000),
    WINDOW_START(20_000),
    WINDOW_CLOSE(30_000),
    WEIGH_IN(40_000),
    DAILY_SUMMARY(50_000)
}

data class PlannedReminder(
    val requestCode: Int,
    val kind: ReminderKind,
    val leadMinutes: Int,
    val triggerAt: ZonedDateTime,
    val title: String,
    val body: String
)

class OmadReminderScheduler(private val context: Context) {

    fun ensureNotificationChannel() {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val localizedCtx = AppLocaleHelper.localizedContext(context, AppLocaleHelper.readSavedLanguage(context))
        val channel = NotificationChannel(
            CHANNEL_ID,
            localizedCtx.getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = localizedCtx.getString(R.string.notif_channel_desc)
        }
        manager.createNotificationChannel(channel)
    }

    fun rescheduleAll(
        config: OmadScheduleConfig,
        timeFormat: TimeFormatPreference,
        now: ZonedDateTime = ZonedDateTime.now()
    ) {
        ensureNotificationChannel()
        cancelAllScheduled()

        val localizedCtx = AppLocaleHelper.localizedContext(context, AppLocaleHelper.readSavedLanguage(context))
        val isSystem24Hour = DateTimeFormatters.is24Hour(context, timeFormat)
        val triggers = computeNextTriggers(
            config = config,
            now = now,
            timeFormat = timeFormat,
            isSystem24Hour = isSystem24Hour,
            locale = AppLocaleHelper.localeOf(localizedCtx),
            strings = ReminderStrings.fromContext(localizedCtx)
        )
        if (triggers.isEmpty()) return

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val canScheduleExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        val scheduledCodes = mutableSetOf<String>()
        for (reminder in triggers) {
            val intent = Intent(context, OmadAlarmReceiver::class.java).apply {
                putExtra(EXTRA_NOTIFICATION_ID, reminder.requestCode)
                putExtra(EXTRA_REMINDER_KIND, reminder.kind.name)
                putExtra(EXTRA_TITLE, reminder.title)
                putExtra(EXTRA_BODY, reminder.body)
            }
            val pending = PendingIntent.getBroadcast(
                context,
                reminder.requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val triggerMillis = reminder.triggerAt.toInstant().toEpochMilli()
            if (canScheduleExact) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pending)
            }
            scheduledCodes += reminder.requestCode.toString()
        }

        prefs().edit().putStringSet(KEY_SCHEDULED_CODES, scheduledCodes).apply()
    }

    fun cancelAllScheduled() {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val savedCodes = prefs().getStringSet(KEY_SCHEDULED_CODES, emptySet()).orEmpty()
        for (codeStr in savedCodes) {
            val code = codeStr.toIntOrNull() ?: continue
            val intent = Intent(context, OmadAlarmReceiver::class.java)
            val pending = PendingIntent.getBroadcast(
                context,
                code,
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pending != null) {
                alarmManager.cancel(pending)
                pending.cancel()
            }
        }
        prefs().edit().remove(KEY_SCHEDULED_CODES).apply()
    }

    private fun prefs() = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val CHANNEL_ID = "omadometer_reminders"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_REMINDER_KIND = "extra_reminder_kind"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        private const val PREFS_NAME = "omadometer_alarm_registry"
        private const val KEY_SCHEDULED_CODES = "scheduled_codes"

        fun areReminderNotificationsEnabled(context: Context): Boolean {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val manager = context.getSystemService(NotificationManager::class.java) ?: return true
            val channel = manager.getNotificationChannel(CHANNEL_ID) ?: return true
            if (channel.importance == NotificationManager.IMPORTANCE_NONE) return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val groupId = channel.group
                if (groupId != null && manager.getNotificationChannelGroup(groupId)?.isBlocked == true) {
                    return false
                }
            }
            return true
        }

        fun computeNextTriggers(
            config: OmadScheduleConfig,
            now: ZonedDateTime,
            timeFormat: TimeFormatPreference,
            isSystem24Hour: Boolean,
            locale: Locale = Locale.getDefault(),
            strings: ReminderStrings = ReminderStrings()
        ): List<PlannedReminder> {
            val result = mutableListOf<PlannedReminder>()
            when (config.mode) {
                OmadMode.OFF -> Unit
                OmadMode.SINGLE_MEAL_TIME -> {
                    if (config.notifyBeforeMealEnabled) {
                        val targetLabel = DateTimeFormatters.formatTime(
                            config.startMinutesOfDay,
                            timeFormat,
                            isSystem24Hour,
                            locale
                        )
                        for (lead in config.mealLeadMinutes.distinct().sorted()) {
                            if (lead < 0) continue
                            val triggerAt = nextOccurrence(config.startMinutesOfDay, lead, now)
                            val body = if (lead == 0) {
                                String.format(locale, strings.omadNowPattern, targetLabel)
                            } else {
                                String.format(locale, strings.omadSoonPattern, targetLabel, lead)
                            }
                            result += PlannedReminder(
                                requestCode = ReminderKind.OMAD_MEAL.baseRequestCode + lead,
                                kind = ReminderKind.OMAD_MEAL,
                                leadMinutes = lead,
                                triggerAt = triggerAt,
                                title = strings.omadTitle,
                                body = body
                            )
                        }
                    }
                }

                OmadMode.EATING_WINDOW -> {
                    val windows = EatingWindow.sanitizeReminders(config.resolvedEatingWindows())
                    windows.forEachIndexed { windowIndex, window ->
                        val startMin = window.startMinutesOfDay.coerceIn(0, 1439)
                        val endMin = window.endMinutesOfDay.coerceIn(0, 1439)
                        if (window.notifyBeforeStartEnabled) {
                            val startLabel = DateTimeFormatters.formatTime(startMin, timeFormat, isSystem24Hour, locale)
                            for (lead in window.startLeadMinutes) {
                                val triggerAt = nextOccurrence(startMin, lead, now)
                                val body = if (lead == 0) {
                                    String.format(locale, strings.windowOpenNowPattern, startLabel)
                                } else {
                                    String.format(locale, strings.windowOpenSoonPattern, lead, startLabel)
                                }
                                result += PlannedReminder(
                                    requestCode = ReminderKind.WINDOW_START.baseRequestCode + windowIndex * 100 + lead,
                                    kind = ReminderKind.WINDOW_START,
                                    leadMinutes = lead,
                                    triggerAt = triggerAt,
                                    title = strings.windowOpenTitle,
                                    body = body
                                )
                            }
                        }
                        if (window.notifyBeforeCloseEnabled) {
                            val endLabel = DateTimeFormatters.formatTime(endMin, timeFormat, isSystem24Hour, locale)
                            for (lead in window.closeLeadMinutes) {
                                val triggerAt = nextOccurrence(endMin, lead, now)
                                val body = if (lead == 0) {
                                    String.format(locale, strings.windowCloseNowPattern, endLabel)
                                } else {
                                    String.format(locale, strings.windowCloseSoonPattern, lead, endLabel)
                                }
                                result += PlannedReminder(
                                    requestCode = ReminderKind.WINDOW_CLOSE.baseRequestCode + windowIndex * 100 + lead,
                                    kind = ReminderKind.WINDOW_CLOSE,
                                    leadMinutes = lead,
                                    triggerAt = triggerAt,
                                    title = strings.windowCloseTitle,
                                    body = body
                                )
                            }
                        }
                    }
                }
            }

            if (config.notifyWeighInEnabled) {
                val weighInMin = config.weighInReminderMinutesOfDay.coerceIn(0, 1439)
                val weighInLabel = DateTimeFormatters.formatTime(
                    weighInMin,
                    timeFormat,
                    isSystem24Hour,
                    locale
                )
                val triggerAt = nextOccurrence(weighInMin, 0, now)
                result += PlannedReminder(
                    requestCode = ReminderKind.WEIGH_IN.baseRequestCode,
                    kind = ReminderKind.WEIGH_IN,
                    leadMinutes = 0,
                    triggerAt = triggerAt,
                    title = strings.weighInTitle,
                    body = String.format(locale, strings.weighInBodyPattern, weighInLabel)
                )
            }

            if (config.notifyDailySummaryEnabled) {
                val summaryMin = config.dailySummaryReminderMinutesOfDay.coerceIn(0, 1439)
                val summaryLabel = DateTimeFormatters.formatTime(
                    summaryMin,
                    timeFormat,
                    isSystem24Hour,
                    locale
                )
                val triggerAt = nextOccurrence(summaryMin, 0, now)
                result += PlannedReminder(
                    requestCode = ReminderKind.DAILY_SUMMARY.baseRequestCode,
                    kind = ReminderKind.DAILY_SUMMARY,
                    leadMinutes = 0,
                    triggerAt = triggerAt,
                    title = strings.dailySummaryTitle,
                    body = String.format(locale, strings.dailySummaryBodyPattern, summaryLabel)
                )
            }

            return result
        }

        private fun nextOccurrence(
            eventMinutesOfDay: Int,
            leadMinutes: Int,
            now: ZonedDateTime
        ): ZonedDateTime {
            val eventTime = OmadTimerCalculator.minutesToLocalTime(eventMinutesOfDay)
            var candidate = now.toLocalDate().atTime(eventTime).atZone(now.zone).minusMinutes(leadMinutes.toLong())
            if (!candidate.isAfter(now)) {
                candidate = candidate.plusDays(1)
            }
            return candidate
        }
    }
}