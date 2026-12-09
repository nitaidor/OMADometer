package com.omadometer.app.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.DateTimeFormatters
import java.time.ZonedDateTime
import java.util.Locale

enum class ReminderKind(val baseRequestCode: Int) {
    OMAD_MEAL(10_000),
    WINDOW_START(20_000),
    WINDOW_CLOSE(30_000),
    WEIGH_IN(40_000)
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
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "OMAD & Weigh-In Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Alerts before your OMAD meal, eating window opens/closes, and daily weigh-ins"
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

        val isSystem24Hour = DateTimeFormatters.is24Hour(context, timeFormat)
        val triggers = computeNextTriggers(
            config = config,
            now = now,
            timeFormat = timeFormat,
            isSystem24Hour = isSystem24Hour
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
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_BODY = "extra_body"
        private const val PREFS_NAME = "omadometer_alarm_registry"
        private const val KEY_SCHEDULED_CODES = "scheduled_codes"

        fun computeNextTriggers(
            config: OmadScheduleConfig,
            now: ZonedDateTime,
            timeFormat: TimeFormatPreference,
            isSystem24Hour: Boolean,
            locale: Locale = Locale.getDefault()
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
                                "It's your OMAD meal time ($targetLabel)."
                            } else {
                                "Your OMAD meal ($targetLabel) is in $lead min."
                            }
                            result += PlannedReminder(
                                requestCode = ReminderKind.OMAD_MEAL.baseRequestCode + lead,
                                kind = ReminderKind.OMAD_MEAL,
                                leadMinutes = lead,
                                triggerAt = triggerAt,
                                title = "OMAD Meal Reminder",
                                body = body
                            )
                        }
                    }
                }

                OmadMode.EATING_WINDOW -> {
                    val startMin = config.startMinutesOfDay
                    val endMin = config.endMinutesOfDay ?: ((startMin + 120) % 1440)
                    if (config.notifyBeforeWindowStartEnabled) {
                        val startLabel = DateTimeFormatters.formatTime(startMin, timeFormat, isSystem24Hour, locale)
                        for (lead in config.windowStartLeadMinutes.distinct().sorted()) {
                            if (lead < 0) continue
                            val triggerAt = nextOccurrence(startMin, lead, now)
                            val body = if (lead == 0) {
                                "Your eating window ($startLabel) is now open."
                            } else {
                                "Your eating window opens in $lead min (at $startLabel)."
                            }
                            result += PlannedReminder(
                                requestCode = ReminderKind.WINDOW_START.baseRequestCode + lead,
                                kind = ReminderKind.WINDOW_START,
                                leadMinutes = lead,
                                triggerAt = triggerAt,
                                title = "Eating Window Opening",
                                body = body
                            )
                        }
                    }
                    if (config.notifyBeforeWindowCloseEnabled) {
                        val endLabel = DateTimeFormatters.formatTime(endMin, timeFormat, isSystem24Hour, locale)
                        for (lead in config.windowCloseLeadMinutes.distinct().sorted()) {
                            if (lead < 0) continue
                            val triggerAt = nextOccurrence(endMin, lead, now)
                            val body = if (lead == 0) {
                                "Your eating window ($endLabel) has closed."
                            } else {
                                "Your eating window closes in $lead min (at $endLabel)."
                            }
                            result += PlannedReminder(
                                requestCode = ReminderKind.WINDOW_CLOSE.baseRequestCode + lead,
                                kind = ReminderKind.WINDOW_CLOSE,
                                leadMinutes = lead,
                                triggerAt = triggerAt,
                                title = "Eating Window Closing",
                                body = body
                            )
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
                    title = "Daily Weigh-In Reminder",
                    body = "Time to log your daily weight ($weighInLabel)."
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