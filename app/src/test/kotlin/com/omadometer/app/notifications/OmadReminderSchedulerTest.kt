package com.omadometer.app.notifications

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
}