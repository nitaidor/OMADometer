package com.omadometer.app.data.backup

import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.domain.model.BackupConfig
import com.omadometer.app.domain.model.BackupFrequency
import com.omadometer.app.notifications.BackupScheduler
import com.omadometer.app.util.ImageStorageHelper
import java.io.File
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupManagerAndSchedulerTest {

    @Test
    fun selectAutoBackupsToDelete_keepsNewestSevenAndNeverTouchesManualOrOtherFiles() {
        val files = listOf(
            "manual-2026-12-01_10-00-00.omadometer",
            "auto-2026-12-10_03-00-00.omadometer",
            "auto-2026-12-11_03-00-00.omadometer",
            "auto-2026-12-12_03-00-00.omadometer",
            "auto-2026-12-13_03-00-00.omadometer",
            "auto-2026-12-14_03-00-00.omadometer",
            "auto-2026-12-15_03-00-00.omadometer",
            "auto-2026-12-16_03-00-00.omadometer",
            "auto-2026-12-17_03-00-00.omadometer",
            "auto-2026-12-18_03-00-00.omadometer",
            "auto-2026-12-09_03-00-00.zip",
            "notes.txt"
        )

        val toDelete = BackupManager.selectAutoBackupsToDelete(files, keepCount = 7)
        assertEquals(
            listOf(
                "auto-2026-12-10_03-00-00.omadometer",
                "auto-2026-12-11_03-00-00.omadometer"
            ),
            toDelete
        )
    }

    @Test
    fun isValidBackupFileName_acceptsOnlyOmadometerExtension() {
        assertTrue(BackupManager.isValidBackupFileName("auto-2026-12-26_03-00-00.omadometer"))
        assertTrue(BackupManager.isValidBackupFileName("manual-2026-12-26_12-30-00.OMADOMETER"))
        assertTrue(BackupManager.manualBackupFileName().startsWith("manual-"))
        assertTrue(BackupManager.manualBackupFileName().endsWith(".omadometer"))
        assertFalse(BackupManager.isValidBackupFileName("backup.zip"))
        assertFalse(BackupManager.isValidBackupFileName("backup.omadometer.zip"))
        assertFalse(BackupManager.isValidBackupFileName("notes.txt"))
        assertFalse(BackupManager.isValidBackupFileName(""))
        assertFalse(BackupManager.isValidBackupFileName(null))
    }

    @Test
    fun shouldUseDirectoryDirectly_andFormatFolderDisplayName_matchSubfolderRule() {
        assertTrue(BackupManager.shouldUseDirectoryDirectly("OMADometer Backup"))
        assertTrue(BackupManager.shouldUseDirectoryDirectly("  omadometer backup  "))
        assertFalse(BackupManager.shouldUseDirectoryDirectly("Documents"))
        assertFalse(BackupManager.shouldUseDirectoryDirectly("OMADometer"))
        assertFalse(BackupManager.shouldUseDirectoryDirectly(null))

        assertEquals("OMADometer Backup", BackupManager.formatFolderDisplayName("OMADometer Backup"))
        assertEquals("OMADometer Backup", BackupManager.formatFolderDisplayName("omadometer backup"))
        assertEquals("Documents / OMADometer Backup", BackupManager.formatFolderDisplayName("Documents"))
        assertEquals("OMADometer Backup", BackupManager.formatFolderDisplayName(null))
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

    @Test
    fun backupConstants_matchDatabaseVersionAndThumbsDirectory() {
        assertEquals(OmadDatabase.DATABASE_VERSION, BackupManager.CURRENT_DB_VERSION)
        assertEquals("meal_thumbs", ImageStorageHelper.THUMBS_DIR_NAME)
        assertEquals(ImageStorageHelper.THUMBS_DIR_NAME, BackupManager.THUMBS_DIR_NAME)
    }

    @Test
    fun extractThumbnailZipFileName_supportsThumbsDirOnlyAndBlocksTraversal() {
        assertEquals("abc.jpg", BackupManager.extractThumbnailZipFileName("meal_thumbs/abc.jpg"))
        assertNull(BackupManager.extractThumbnailZipFileName("meal_photos/legacy.jpg"))
        assertNull(BackupManager.extractThumbnailZipFileName("meal_thumbs/sub/abc.jpg"))
        assertNull(BackupManager.extractThumbnailZipFileName("meal_thumbs/../abc.jpg"))
        assertNull(BackupManager.extractThumbnailZipFileName("meal_thumbs/"))
        assertNull(BackupManager.extractThumbnailZipFileName("other/abc.jpg"))
    }

    @Test
    fun remapThumbnailPath_remapsCrossDeviceAndHandlesBlankOrNull() {
        val liveDir = File("/data/user/0/com.omadometer.app/files/meal_thumbs")
        assertEquals(
            File(liveDir, "abc.jpg").absolutePath,
            BackupManager.remapThumbnailPath("/data/user/10/com.omadometer.app/files/meal_thumbs/abc.jpg", liveDir)
        )
        assertNull(BackupManager.remapThumbnailPath(null, liveDir))
        assertNull(BackupManager.remapThumbnailPath("   ", liveDir))
    }
}
