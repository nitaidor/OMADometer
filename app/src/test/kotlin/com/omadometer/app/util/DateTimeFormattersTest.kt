package com.omadometer.app.util

import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class DateTimeFormattersTest {

    @Test
    fun timeFormatPreferences_formatCorrectly() {
        val time = LocalTime.of(17, 30)
        assertEquals("17:30", DateTimeFormatters.formatTime(time, TimeFormatPreference.HOUR_24, isSystem24Hour = false))
        assertEquals("5:30 PM", DateTimeFormatters.formatTime(time, TimeFormatPreference.HOUR_12, isSystem24Hour = true, Locale.US))
        assertEquals("17:30", DateTimeFormatters.formatTime(time, TimeFormatPreference.MATCH_SYSTEM, isSystem24Hour = true))
        assertEquals("5:30 PM", DateTimeFormatters.formatTime(time, TimeFormatPreference.MATCH_SYSTEM, isSystem24Hour = false, Locale.US))
    }

    @Test
    fun dateFormatPreferences_formatCorrectly() {
        val date = LocalDate.of(2026, 11, 5)
        assertEquals("05/11/2026", DateTimeFormatters.formatDate(date, DateFormatPreference.DD_MM_YYYY))
        assertEquals("11/05/2026", DateTimeFormatters.formatDate(date, DateFormatPreference.MM_DD_YYYY))
    }
}