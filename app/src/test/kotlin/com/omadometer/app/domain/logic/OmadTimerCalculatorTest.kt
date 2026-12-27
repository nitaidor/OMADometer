package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadPhase
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.TimeFormatPreference
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OmadTimerCalculatorTest {

    @Test
    fun eatingWindowOverlap_detectsOverlappingTouchingAndLegacyOvernight() {
        val morning = EatingWindow(8 * 60, 10 * 60)
        val touching = EatingWindow(10 * 60, 12 * 60)
        val overlapping = EatingWindow(9 * 60, 11 * 60)
        val afternoon = EatingWindow(14 * 60, 16 * 60)
        val legacyOvernight = EatingWindow(22 * 60, 2 * 60)
        val earlyMorning = EatingWindow(1 * 60, 3 * 60)

        assertTrue(EatingWindow.windowsOverlap(morning, touching))
        assertTrue(EatingWindow.windowsOverlap(morning, overlapping))
        assertFalse(EatingWindow.windowsOverlap(morning, afternoon))
        assertTrue(EatingWindow.windowsOverlap(legacyOvernight, earlyMorning))
    }

    @Test
    fun suggestNextWindow_respectsMaxFiveAndAvoidsOverlap() {
        val existing = listOf(EatingWindow(10 * 60, 12 * 60))
        val suggested = EatingWindow.suggestNextWindow(existing)
        assertNotNull(suggested)
        assertFalse(EatingWindow.windowsOverlap(existing.first(), suggested!!))
        assertTrue(suggested.endMinutesOfDay > suggested.startMinutesOfDay)

        val five = listOf(
            EatingWindow(6 * 60, 7 * 60),
            EatingWindow(9 * 60, 10 * 60),
            EatingWindow(12 * 60, 13 * 60),
            EatingWindow(15 * 60, 16 * 60),
            EatingWindow(18 * 60, 19 * 60)
        )
        assertNull(EatingWindow.suggestNextWindow(five))
    }

    @Test
    fun computeStatus_multiWindowSwitchesBetweenOpenAndSoonestUpcoming() {
        val config = OmadScheduleConfig(
            mode = OmadMode.EATING_WINDOW,
            eatingWindows = listOf(
                EatingWindow(18 * 60, 20 * 60),
                EatingWindow(8 * 60, 10 * 60)
            )
        )

        val duringFirst = OmadTimerCalculator.computeStatus(
            config = config,
            now = LocalDateTime.of(2026, 12, 27, 9, 0),
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true,
            locale = Locale.US
        )
        assertEquals(OmadPhase.EATING_WINDOW_OPEN, duringFirst.phase)
        assertTrue(duringFirst.scheduleSubtitle.contains("08:00"))
        assertTrue(duringFirst.scheduleSubtitle.contains("10:00"))

        val betweenWindows = OmadTimerCalculator.computeStatus(
            config = config,
            now = LocalDateTime.of(2026, 12, 27, 13, 0),
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true,
            locale = Locale.US
        )
        assertEquals(OmadPhase.FASTING, betweenWindows.phase)
        assertTrue(betweenWindows.scheduleSubtitle.contains("18:00"))
        assertTrue(betweenWindows.scheduleSubtitle.contains("20:00"))

        val afterLast = OmadTimerCalculator.computeStatus(
            config = config,
            now = LocalDateTime.of(2026, 12, 27, 21, 0),
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true,
            locale = Locale.US
        )
        assertEquals(OmadPhase.FASTING, afterLast.phase)
        assertTrue(afterLast.scheduleSubtitle.contains("08:00"))
    }

    @Test
    fun computeStatus_legacyOvernightWindowRemainsSupported() {
        val config = OmadScheduleConfig(
            mode = OmadMode.EATING_WINDOW,
            startMinutesOfDay = 22 * 60,
            endMinutesOfDay = 2 * 60
        )
        val status = OmadTimerCalculator.computeStatus(
            config = config,
            now = LocalDateTime.of(2026, 12, 27, 23, 30),
            timeFormat = TimeFormatPreference.HOUR_24,
            isSystem24Hour = true,
            locale = Locale.US
        )
        assertEquals(OmadPhase.EATING_WINDOW_OPEN, status.phase)
        assertTrue(status.countdownText.contains("2h"))
    }
}
