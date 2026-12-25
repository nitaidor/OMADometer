package com.omadometer.app.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.domain.model.BackupConfig
import com.omadometer.app.domain.model.BackupFrequency
import java.time.LocalTime
import java.time.ZonedDateTime

class BackupScheduler(private val context: Context) {

    private val appContext = context.applicationContext

    suspend fun applyScheduleAndCheckMissed(
        settingsRepository: SettingsRepository,
        runCatchUpIfMissed: Boolean = true,
        now: ZonedDateTime = ZonedDateTime.now()
    ) {
        val config = settingsRepository.getCurrentSettings().backupConfig
        if (config.frequency == BackupFrequency.OFF || config.folderUri.isNullOrBlank()) {
            cancelAlarm()
            settingsRepository.updateNextBackupTriggerEpochMs(null)
            return
        }

        val nowMs = now.toInstant().toEpochMilli()
        val missedTargetMs = config.nextBackupTriggerEpochMs
        if (runCatchUpIfMissed && missedTargetMs != null && nowMs >= missedTargetMs) {
            enqueueBackupWorkerNow()
        }

        val nextTrigger = computeNextTrigger(config, now)
        if (nextTrigger != null) {
            val nextMs = nextTrigger.toInstant().toEpochMilli()
            settingsRepository.updateNextBackupTriggerEpochMs(nextMs)
            armAlarm(nextMs)
        } else {
            cancelAlarm()
            settingsRepository.updateNextBackupTriggerEpochMs(null)
        }
    }

    suspend fun rescheduleFromConfig(
        config: BackupConfig,
        settingsRepository: SettingsRepository,
        now: ZonedDateTime = ZonedDateTime.now()
    ) {
        if (config.frequency == BackupFrequency.OFF || config.folderUri.isNullOrBlank()) {
            cancelAlarm()
            settingsRepository.updateNextBackupTriggerEpochMs(null)
            return
        }
        val nextTrigger = computeNextTrigger(config, now) ?: return
        val nextMs = nextTrigger.toInstant().toEpochMilli()
        settingsRepository.updateNextBackupTriggerEpochMs(nextMs)
        armAlarm(nextMs)
    }

    fun enqueueBackupWorkerNow() {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    private fun armAlarm(triggerAtMillis: Long) {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        val canScheduleExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
        val pending = buildPendingIntent()
        if (canScheduleExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pending
            )
        } else {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMillis,
                pending
            )
        }
    }

    fun cancelAlarm() {
        val alarmManager = appContext.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(buildPendingIntent())
    }

    private fun buildPendingIntent(): PendingIntent {
        val intent = Intent(appContext, BackupAlarmReceiver::class.java)
        return PendingIntent.getBroadcast(
            appContext,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val ALARM_REQUEST_CODE = 60_001
        const val UNIQUE_WORK_NAME = "omad_scheduled_backup_work"

        fun computeNextTrigger(
            config: BackupConfig,
            now: ZonedDateTime = ZonedDateTime.now()
        ): ZonedDateTime? {
            val safeMin = config.minutesOfDay.coerceIn(0, 1439)
            val time = LocalTime.of(safeMin / 60, safeMin % 60)
            return when (config.frequency) {
                BackupFrequency.OFF -> null
                BackupFrequency.DAILY -> {
                    var candidate = now.toLocalDate().atTime(time).atZone(now.zone)
                    if (!candidate.isAfter(now)) {
                        candidate = candidate.plusDays(1)
                    }
                    candidate
                }
                BackupFrequency.WEEKLY -> {
                    val today = now.toLocalDate()
                    val daysAhead = ((config.dayOfWeek.value - today.dayOfWeek.value) + 7) % 7
                    var candidate = today.plusDays(daysAhead.toLong()).atTime(time).atZone(now.zone)
                    if (!candidate.isAfter(now)) {
                        candidate = candidate.plusWeeks(1)
                    }
                    candidate
                }
            }
        }
    }
}
