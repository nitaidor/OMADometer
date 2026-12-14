package com.omadometer.app.util

import android.content.Context
import android.text.format.DateFormat
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object DateTimeFormatters {

    private val ddMmYyyyFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)
    private val mmDdYyyyFormatter = DateTimeFormatter.ofPattern("MM/dd/yyyy", Locale.US)
    private val time24Formatter = DateTimeFormatter.ofPattern("HH:mm", Locale.US)
    private val time12Formatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val hour24Formatter = DateTimeFormatter.ofPattern("HH:00", Locale.US)
    private val hour12Formatter = DateTimeFormatter.ofPattern("h a", Locale.US)

    fun is24Hour(
        preference: TimeFormatPreference,
        isSystem24Hour: Boolean
    ): Boolean = when (preference) {
        TimeFormatPreference.HOUR_24 -> true
        TimeFormatPreference.HOUR_12 -> false
        TimeFormatPreference.MATCH_SYSTEM -> isSystem24Hour
    }

    fun is24Hour(context: Context, preference: TimeFormatPreference): Boolean {
        return is24Hour(preference, DateFormat.is24HourFormat(context))
    }

    fun formatTime(
        time: LocalTime,
        preference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        return if (is24Hour(preference, isSystem24Hour)) {
            time.format(time24Formatter)
        } else {
            time.format(DateTimeFormatter.ofPattern("h:mm a", locale))
        }
    }

    fun formatTime(
        minutesOfDay: Int,
        preference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val clamped = ((minutesOfDay % 1440) + 1440) % 1440
        val time = LocalTime.of(clamped / 60, clamped % 60)
        return formatTime(time, preference, isSystem24Hour, locale)
    }

    fun formatHourLabel(
        hour: Int,
        preference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val time = LocalTime.of(hour.coerceIn(0, 23), 0)
        return if (is24Hour(preference, isSystem24Hour)) {
            time.format(hour24Formatter)
        } else {
            time.format(DateTimeFormatter.ofPattern("h a", locale))
        }
    }

    fun formatDate(
        date: LocalDate,
        preference: DateFormatPreference,
        locale: Locale = Locale.getDefault()
    ): String = when (preference) {
        DateFormatPreference.DD_MM_YYYY -> date.format(ddMmYyyyFormatter)
        DateFormatPreference.MM_DD_YYYY -> date.format(mmDdYyyyFormatter)
        DateFormatPreference.MATCH_SYSTEM ->
            date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale))
    }

    fun formatDate(
        dateIso: String,
        preference: DateFormatPreference,
        locale: Locale = Locale.getDefault()
    ): String {
        val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return dateIso
        return formatDate(parsed, preference, locale)
    }

    fun formatDateTime(
        dateIso: String,
        minutesOfDay: Int,
        datePreference: DateFormatPreference,
        timePreference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val dateStr = formatDate(dateIso, datePreference, locale)
        val timeStr = formatTime(minutesOfDay, timePreference, isSystem24Hour, locale)
        return "$dateStr \u00B7 $timeStr"
    }
}
