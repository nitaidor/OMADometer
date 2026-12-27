package com.omadometer.app.notifications

import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.TimeFormatPreference
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OmadReminderSchedulerTest {

    @Test
    fun eatingWindow_schedulesIndependentStartAndCloseAlarms() {
        val now = ZonedDateTime.of(2026, 11, 30, 16, 0, 0, 0, ZoneId.of("UTC"))
        val config = OmadScheduleConfig(
            mode = OmadMode.EATING_WINDOW,
            startMinutesOfDay = 17 * 60,
            endMinutesOfDay = 19 * 60,
            notifyBeforeWindowStartEnabled = true,
            windowStartLeadMinutes = listOf(15, 5),
            notifyBeforeWindowCloseEnabled = true,
            windowCloseLeadMinutes = listOf(10)
        )

        val triggers = OmadReminderScheduler.computeNextTriggers(
            config = config,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )

        assertEquals(3, triggers.size)
        val start15 = triggers.first { it.kind == ReminderKind.WINDOW_START && it.leadMinutes == 15 }
        assertEquals(16, start15.triggerAt.hour)
        assertEquals(45, start15.triggerAt.minute)
        assertTrue(start15.body.contains("17:00"))

        val close10 = triggers.first { it.kind == ReminderKind.WINDOW_CLOSE && it.leadMinutes == 10 }
        assertEquals(18, close10.triggerAt.hour)
        assertEquals(50, close10.triggerAt.minute)
    }

    @Test
    fun passedTriggerToday_rollsToTomorrow() {
        val now = ZonedDateTime.of(2026, 11, 30, 17, 50, 0, 0, ZoneId.of("UTC"))
        val config = OmadScheduleConfig(
            mode = OmadMode.SINGLE_MEAL_TIME,
            startMinutesOfDay = 18 * 60,
            notifyBeforeMealEnabled = true,
            mealLeadMinutes = listOf(15)
        )

        val triggers = OmadReminderScheduler.computeNextTriggers(
            config = config,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )

        assertEquals(1, triggers.size)
        assertEquals(1, triggers.first().triggerAt.dayOfMonth)
        assertEquals(17, triggers.first().triggerAt.hour)
        assertEquals(45, triggers.first().triggerAt.minute)
    }

    @Test
    fun weighInReminder_schedulesIndependentlyEvenWhenOmadOff() {
        val now = ZonedDateTime.of(2026, 11, 30, 7, 30, 0, 0, ZoneId.of("UTC"))
        val config = OmadScheduleConfig(
            mode = OmadMode.OFF,
            notifyWeighInEnabled = true,
            weighInReminderMinutesOfDay = 8 * 60 + 15
        )

        val triggers = OmadReminderScheduler.computeNextTriggers(
            config = config,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )

        assertEquals(1, triggers.size)
        assertEquals(ReminderKind.WEIGH_IN, triggers.first().kind)
        assertEquals(8, triggers.first().triggerAt.hour)
        assertEquals(15, triggers.first().triggerAt.minute)
        assertTrue(triggers.first().body.contains("08:15"))
    }

    @Test
    fun dailySummaryReminder_schedulesWhenEnabledAndOmittedWhenDisabled() {
        val now = ZonedDateTime.of(2026, 11, 30, 19, 0, 0, 0, ZoneId.of("UTC"))
        val enabledConfig = OmadScheduleConfig(
            mode = OmadMode.OFF,
            notifyDailySummaryEnabled = true,
            dailySummaryReminderMinutesOfDay = 21 * 60 + 30
        )
        val enabledTriggers = OmadReminderScheduler.computeNextTriggers(
            config = enabledConfig,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )
        assertEquals(1, enabledTriggers.size)
        assertEquals(ReminderKind.DAILY_SUMMARY, enabledTriggers.first().kind)
        assertEquals(21, enabledTriggers.first().triggerAt.hour)
        assertEquals(30, enabledTriggers.first().triggerAt.minute)
        assertTrue(enabledTriggers.first().body.contains("21:30"))

        val disabledTriggers = OmadReminderScheduler.computeNextTriggers(
            config = enabledConfig.copy(notifyDailySummaryEnabled = false),
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )
        assertTrue(disabledTriggers.isEmpty())
    }

    @Test
    fun alarmReceiver_resolveReminderKindSupportsExtraAndLegacyRequestCode() {
        assertEquals(
            ReminderKind.WEIGH_IN,
            OmadAlarmReceiver.resolveReminderKind("WEIGH_IN", 999)
        )
        assertEquals(
            ReminderKind.DAILY_SUMMARY,
            OmadAlarmReceiver.resolveReminderKind(null, ReminderKind.DAILY_SUMMARY.baseRequestCode)
        )
        assertEquals(
            ReminderKind.WEIGH_IN,
            OmadAlarmReceiver.resolveReminderKind(null, ReminderKind.WEIGH_IN.baseRequestCode)
        )
        assertEquals(
            ReminderKind.OMAD_MEAL,
            OmadAlarmReceiver.resolveReminderKind("OMAD_MEAL", ReminderKind.OMAD_MEAL.baseRequestCode + 15)
        )
        assertEquals(null, OmadAlarmReceiver.resolveReminderKind(null, ReminderKind.OMAD_MEAL.baseRequestCode + 15))
    }

    @Test
    fun alarmReceiver_suppressesOnlyLoggedWeighInAndDailySummary() {
        assertTrue(OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.WEIGH_IN, hasTodayWeighIn = true, hasTodaySummary = false))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.WEIGH_IN, hasTodayWeighIn = false, hasTodaySummary = true))
        assertTrue(OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.DAILY_SUMMARY, hasTodayWeighIn = false, hasTodaySummary = true))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.DAILY_SUMMARY, hasTodayWeighIn = true, hasTodaySummary = false))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.OMAD_MEAL, hasTodayWeighIn = true, hasTodaySummary = true))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.WINDOW_START, hasTodayWeighIn = true, hasTodaySummary = true))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(ReminderKind.WINDOW_CLOSE, hasTodayWeighIn = true, hasTodaySummary = true))
        assertTrue(!OmadAlarmReceiver.shouldSuppressReminder(null, hasTodayWeighIn = true, hasTodaySummary = true))
    }

    @Test
    fun multiWindow_usesUniqueRequestCodesAndSkipsInvalidLeads() {
        val now = ZonedDateTime.of(2026, 12, 27, 6, 0, 0, 0, ZoneId.of("UTC"))
        val config = OmadScheduleConfig(
            mode = OmadMode.EATING_WINDOW,
            eatingWindows = listOf(
                EatingWindow(
                    startMinutesOfDay = 10 * 60,
                    endMinutesOfDay = 10 * 60 + 30, // 30-min window: 45m close must skip
                    notifyBeforeStartEnabled = true,
                    startLeadMinutes = listOf(15, 45),
                    notifyBeforeCloseEnabled = true,
                    closeLeadMinutes = listOf(15, 45)
                ),
                EatingWindow(
                    startMinutesOfDay = 11 * 60,
                    endMinutesOfDay = 13 * 60, // 120-min window: 45m start falls inside window 0 -> skip
                    notifyBeforeStartEnabled = true,
                    startLeadMinutes = listOf(15, 45),
                    notifyBeforeCloseEnabled = true,
                    closeLeadMinutes = listOf(15, 45)
                )
            )
        )

        val triggers = OmadReminderScheduler.computeNextTriggers(
            config = config,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )

        // Window 0 start: 15m and 45m (2)
        // Window 0 close: 15m only (45m >= 30m duration -> skipped!) (1)
        // Window 1 start: 15m only (11:00 - 45m = 10:15 inside window 0 -> skipped!) (1)
        // Window 1 close: 15m and 45m (2)
        assertEquals(6, triggers.size)
        assertEquals(6, triggers.map { it.requestCode }.distinct().size)
        assertTrue(triggers.none { it.kind == ReminderKind.WINDOW_CLOSE && it.leadMinutes == 45 && it.body.contains("10:30") })
        assertTrue(triggers.none { it.kind == ReminderKind.WINDOW_START && it.leadMinutes == 45 && it.body.contains("11:00") })
    }

    @Test
    fun perWindowReminders_scheduleIndependentlyPerWindow() {
        val now = ZonedDateTime.of(2026, 12, 27, 6, 0, 0, 0, ZoneId.of("UTC"))
        val config = OmadScheduleConfig(
            mode = OmadMode.EATING_WINDOW,
            eatingWindows = listOf(
                EatingWindow(
                    startMinutesOfDay = 9 * 60,
                    endMinutesOfDay = 11 * 60,
                    notifyBeforeStartEnabled = true,
                    startLeadMinutes = listOf(15),
                    notifyBeforeCloseEnabled = false
                ),
                EatingWindow(
                    startMinutesOfDay = 17 * 60,
                    endMinutesOfDay = 19 * 60,
                    notifyBeforeStartEnabled = false,
                    notifyBeforeCloseEnabled = true,
                    closeLeadMinutes = listOf(30)
                )
            )
        )

        val triggers = OmadReminderScheduler.computeNextTriggers(
            config = config,
            now = now,
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true
        )

        assertEquals(2, triggers.size)
        val open = triggers.first { it.kind == ReminderKind.WINDOW_START }
        assertEquals(8, open.triggerAt.hour)
        assertEquals(45, open.triggerAt.minute)
        assertTrue(open.body.contains("09:00"))

        val close = triggers.first { it.kind == ReminderKind.WINDOW_CLOSE }
        assertEquals(18, close.triggerAt.hour)
        assertEquals(30, close.triggerAt.minute)
        assertTrue(close.body.contains("19:00"))
    }

    @Test
    fun sanitizeReminders_prunesStartLeadWhenNewWindowEndsTooClose() {
        val window1 = EatingWindow(
            startMinutesOfDay = 12 * 60,
            endMinutesOfDay = 14 * 60,
            notifyBeforeStartEnabled = true,
            startLeadMinutes = listOf(30),
            notifyBeforeCloseEnabled = false
        )
        // Added 30 minutes before window1 (ends at 11:30, gap is exactly 30m)
        val window2 = EatingWindow(
            startMinutesOfDay = 10 * 60,
            endMinutesOfDay = 11 * 60 + 30
        )

        val sanitized = EatingWindow.sanitizeReminders(listOf(window1, window2))
        val updatedW1 = sanitized.first { it.startMinutesOfDay == 12 * 60 }
        assertTrue(updatedW1.startLeadMinutes.isEmpty())
        assertTrue(!updatedW1.notifyBeforeStartEnabled)
    }

    @Test
    fun sanitizeReminders_keepsValidLeadsAndDropsInvalidOnes() {
        val window1 = EatingWindow(
            startMinutesOfDay = 12 * 60,
            endMinutesOfDay = 12 * 60 + 30, // 30m duration -> close lead 30 & 60 invalid, 15 valid
            notifyBeforeStartEnabled = true,
            startLeadMinutes = listOf(15, 30, 60),
            notifyBeforeCloseEnabled = true,
            closeLeadMinutes = listOf(15, 30, 60)
        )
        val window2 = EatingWindow(
            startMinutesOfDay = 10 * 60,
            endMinutesOfDay = 11 * 60 + 30 // gap before window1 is 30m -> start lead 30 & 60 invalid, 15 valid
        )

        val sanitized = EatingWindow.sanitizeReminders(listOf(window1, window2))
        val updatedW1 = sanitized.first { it.startMinutesOfDay == 12 * 60 }
        assertEquals(listOf(15), updatedW1.startLeadMinutes)
        assertTrue(updatedW1.notifyBeforeStartEnabled)
        assertEquals(listOf(15), updatedW1.closeLeadMinutes)
        assertTrue(updatedW1.notifyBeforeCloseEnabled)
    }

    @Test
    fun disabledLeadsHelpers_matchGapAndDurationConstraints() {
        val options = listOf(5, 10, 15, 30, 45, 60)
        val window1 = EatingWindow(12 * 60, 12 * 60 + 30)
        val window2 = EatingWindow(10 * 60, 11 * 60 + 30) // 30m gap before window1

        assertEquals(
            setOf(30, 45, 60),
            EatingWindow.disabledStartLeads(window1, listOf(window2), options)
        )
        assertEquals(
            setOf(30, 45, 60),
            EatingWindow.disabledCloseLeads(window1, options)
        )
    }
}