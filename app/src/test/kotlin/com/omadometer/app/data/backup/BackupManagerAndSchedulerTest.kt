package com.omadometer.app.data.backup

import com.omadometer.app.domain.model.BackupConfig
import com.omadometer.app.domain.model.BackupFrequency
import com.omadometer.app.notifications.BackupScheduler
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupManagerAndSchedulerTest {

    @Test
    fun selectAutoBackupsToDelete_keepsNewestSevenAndNeverTouchesManualBackups() {
        val files = listOf(
            "omadometer-manual-2026-12-01_10-00-00.zip",
            "omadometer-auto-2026-12-10_03-00-00.zip",
            "omadometer-auto-2026-12-11_03-00-00.zip",
            "omadometer-auto-2026-12-12_03-00-00.zip",
            "omadometer-auto-2026-12-13_03-00-00.zip",
            "omadometer-auto-2026-12-14_03-00-00.zip",
            "omadometer-auto-2026-12-15_03-00-00.zip",
            "omadometer-auto-2026-12-16_03-00-00.zip",
            "omadometer-auto-2026-12-17_03-00-00.zip",
            "omadometer-auto-2026-12-18_03-00-00.zip",
            "notes.txt"
        )

        val toDelete = BackupManager.selectAutoBackupsToDelete(files, keepCount = 7)
        assertEquals(
            listOf(
                "omadometer-auto-2026-12-10_03-00-00.zip",
                "omadometer-auto-2026-12-11_03-00-00.zip"
            ),
            toDelete
        )
    }

    @Test
    fun computeNextTrigger_handlesOffDailyAndWeeklyCorrectly() {
        val zone = ZoneId.of("UTC")
        val now = ZonedDateTime.of(2026, 12, 25, 10, 0, 0, 0, zone) // Friday

        assertNull(
            BackupScheduler.computeNextTrigger(BackupConfig(frequency = BackupFrequency.OFF), now)
        )

        // Daily at 03:00 when now is 10:00 -> tomorrow at 03:00
        val dailyNext = BackupScheduler.computeNextTrigger(
            BackupConfig(frequency = BackupFrequency.DAILY, minutesOfDay = 3 * 60),
            now
        )
        assertEquals(ZonedDateTime.of(2026, 12, 26, 3, 0, 0, 0, zone), dailyNext)

        // Daily at 14:00 when now is 10:00 -> today at 14:00
        val dailyLaterToday = BackupScheduler.computeNextTrigger(
            BackupConfig(frequency = BackupFrequency.DAILY, minutesOfDay = 14 * 60),
            now
        )
        assertEquals(ZonedDateTime.of(2026, 12, 25, 14, 0, 0, 0, zone), dailyLaterToday)

        // Weekly on Sunday at 03:00 from Friday 10:00 -> Sunday Dec 27 at 03:00
        val weeklySunday = BackupScheduler.computeNextTrigger(
            BackupConfig(
                frequency = BackupFrequency.WEEKLY,
                minutesOfDay = 3 * 60,
                dayOfWeek = DayOfWeek.SUNDAY
            ),
            now
        )
        assertEquals(ZonedDateTime.of(2026, 12, 27, 3, 0, 0, 0, zone), weeklySunday)

        // Weekly on Friday at 03:00 when now is Friday 10:00 -> next Friday Jan 1 at 03:00
        val weeklySameDayPassed = BackupScheduler.computeNextTrigger(
            BackupConfig(
                frequency = BackupFrequency.WEEKLY,
                minutesOfDay = 3 * 60,
                dayOfWeek = DayOfWeek.FRIDAY
            ),
            now
        )
        assertEquals(ZonedDateTime.of(2027, 1, 1, 3, 0, 0, 0, zone), weeklySameDayPassed)
    }
}
