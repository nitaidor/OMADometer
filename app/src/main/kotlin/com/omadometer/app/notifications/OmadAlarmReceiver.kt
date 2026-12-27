package com.omadometer.app.notifications

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.util.AppLocaleHelper
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class OmadAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val localizedCtx = AppLocaleHelper.localizedContext(context, AppLocaleHelper.readSavedLanguage(context))
        val notificationId = intent.getIntExtra(OmadReminderScheduler.EXTRA_NOTIFICATION_ID, 1001)
        val reminderKind = resolveReminderKind(
            kindName = intent.getStringExtra(OmadReminderScheduler.EXTRA_REMINDER_KIND),
            notificationId = notificationId
        )
        val title = intent.getStringExtra(OmadReminderScheduler.EXTRA_TITLE)
            ?: localizedCtx.getString(R.string.app_name)
        val body = intent.getStringExtra(OmadReminderScheduler.EXTRA_BODY)
            ?: localizedCtx.getString(R.string.notif_default_body)

        val scheduler = OmadReminderScheduler(context)
        scheduler.ensureNotificationChannel()

        val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        // Check whether today's weigh-in or Daily Summary is already logged, post if needed,
        // and always re-arm tomorrow's triggers in background.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? OmadApplication
                var hasTodayWeighIn = false
                var hasTodaySummary = false
                if (app != null && !app.isRestoring) {
                    val todayIso = LocalDate.now().toString()
                    when (reminderKind) {
                        ReminderKind.WEIGH_IN -> {
                            hasTodayWeighIn = runCatching {
                                app.container.database.weighInDao().countWeighInsForDate(todayIso) > 0
                            }.getOrDefault(false)
                        }
                        ReminderKind.DAILY_SUMMARY -> {
                            hasTodaySummary = runCatching {
                                app.container.database.dailySummaryDao().getSummary(todayIso) != null
                            }.getOrDefault(false)
                        }
                        else -> Unit
                    }
                }

                val suppress = shouldSuppressReminder(
                    kind = reminderKind,
                    hasTodayWeighIn = hasTodayWeighIn,
                    hasTodaySummary = hasTodaySummary
                )

                if (!suppress && hasPermission) {
                    val launchIntent = Intent(context, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }
                    val contentPending = PendingIntent.getActivity(
                        context,
                        notificationId,
                        launchIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val notification = NotificationCompat.Builder(context, OmadReminderScheduler.CHANNEL_ID)
                        .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                        .setContentTitle(title)
                        .setContentText(body)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setAutoCancel(true)
                        .setContentIntent(contentPending)
                        .build()

                    NotificationManagerCompat.from(context).notify(notificationId, notification)
                }

                if (app != null && !app.isRestoring) {
                    val settings = app.container.settingsRepository.getCurrentSettings()
                    scheduler.rescheduleAll(settings.omadSchedule, settings.timeFormat)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        fun resolveReminderKind(kindName: String?, notificationId: Int): ReminderKind? {
            if (!kindName.isNullOrBlank()) {
                runCatching { ReminderKind.valueOf(kindName) }.getOrNull()?.let { return it }
            }
            return when (notificationId) {
                ReminderKind.WEIGH_IN.baseRequestCode -> ReminderKind.WEIGH_IN
                ReminderKind.DAILY_SUMMARY.baseRequestCode -> ReminderKind.DAILY_SUMMARY
                else -> null
            }
        }

        fun shouldSuppressReminder(
            kind: ReminderKind?,
            hasTodayWeighIn: Boolean,
            hasTodaySummary: Boolean
        ): Boolean = when (kind) {
            ReminderKind.WEIGH_IN -> hasTodayWeighIn
            ReminderKind.DAILY_SUMMARY -> hasTodaySummary
            else -> false
        }
    }
}
