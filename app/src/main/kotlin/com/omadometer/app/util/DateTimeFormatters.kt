package com.omadometer.app.util

import android.content.Context
import android.text.format.DateFormat
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.domain.model.TimePeriodMode
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneId
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.time.format.TextStyle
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

    fun formatTime(
        minutesOfDay: Int,
        preference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        context: Context
    ): String = formatTime(
        minutesOfDay = minutesOfDay,
        preference = preference,
        isSystem24Hour = isSystem24Hour,
        locale = AppLocaleHelper.localeOf(context)
    )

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

    fun effectiveDateFormatPattern(
        preference: DateFormatPreference,
        locale: Locale = Locale.getDefault()
    ): String = when (preference) {
        DateFormatPreference.DD_MM_YYYY -> "DD/MM/YYYY"
        DateFormatPreference.MM_DD_YYYY -> "MM/DD/YYYY"
        DateFormatPreference.MATCH_SYSTEM -> {
            val pattern = runCatching {
                DateTimeFormatterBuilder.getLocalizedDateTimePattern(
                    FormatStyle.SHORT,
                    null,
                    IsoChronology.INSTANCE,
                    locale
                )
            }.getOrDefault("dd/MM/yyyy")
            val yIdx = pattern.indexOf('y')
            val mIdx = pattern.indexOf('M')
            val dIdx = pattern.indexOf('d')
            when {
                yIdx != -1 && mIdx != -1 && dIdx != -1 && yIdx < mIdx && mIdx < dIdx -> "YYYY/MM/DD"
                mIdx != -1 && dIdx != -1 && mIdx < dIdx -> "MM/DD/YYYY"
                else -> "DD/MM/YYYY"
            }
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

    fun formatDate(
        date: LocalDate,
        preference: DateFormatPreference,
        context: Context
    ): String = formatDate(date, preference, AppLocaleHelper.systemLocale())

    fun formatDate(
        dateIso: String,
        preference: DateFormatPreference,
        context: Context
    ): String = formatDate(dateIso, preference, AppLocaleHelper.systemLocale())

    fun formatDateTime(
        dateIso: String,
        minutesOfDay: Int,
        datePreference: DateFormatPreference,
        timePreference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        context: Context
    ): String {
        val dateStr = formatDate(dateIso, datePreference, AppLocaleHelper.systemLocale())
        val timeStr = formatTime(minutesOfDay, timePreference, isSystem24Hour, AppLocaleHelper.localeOf(context))
        return "$dateStr \u00B7 $timeStr"
    }

    fun formatEpochDateTime(
        epochMs: Long,
        datePreference: DateFormatPreference,
        timePreference: TimeFormatPreference,
        isSystem24Hour: Boolean,
        context: Context
    ): String {
        val zoned = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        return formatDateTime(
            dateIso = zoned.toLocalDate().toString(),
            minutesOfDay = zoned.hour * 60 + zoned.minute,
            datePreference = datePreference,
            timePreference = timePreference,
            isSystem24Hour = isSystem24Hour,
            context = context
        )
    }

    fun formatMonthYear(yearMonth: YearMonth, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        return yearMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
    }

    fun formatWeekRange(
        weekStart: LocalDate,
        weekEnd: LocalDate,
        datePreference: DateFormatPreference,
        context: Context
    ): String {
        val startStr = formatDate(weekStart, datePreference, context)
        val endStr = formatDate(weekEnd, datePreference, context)
        return "$startStr - $endStr"
    }

    fun formatShortMonth(month: Month, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        return month.getDisplayName(TextStyle.SHORT, locale)
    }

    fun formatFullMonth(month: Month, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        return month.getDisplayName(TextStyle.FULL, locale)
    }

    fun formatShortMonthDay(date: LocalDate, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        return date.format(DateTimeFormatter.ofPattern("MMM d", locale))
    }

    fun formatShortWeekday(dayOfWeek: DayOfWeek, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        return dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    }

    fun formatCompactWeekday(dayOfWeek: DayOfWeek, context: Context): String {
        val locale = AppLocaleHelper.localeOf(context)
        val lang = locale.language.lowercase(Locale.ROOT)
        if (lang == "iw" || lang == "he") {
            return when (dayOfWeek) {
                DayOfWeek.SUNDAY -> "\u05D0\u05F3"
                DayOfWeek.MONDAY -> "\u05D1\u05F3"
                DayOfWeek.TUESDAY -> "\u05D2\u05F3"
                DayOfWeek.WEDNESDAY -> "\u05D3\u05F3"
                DayOfWeek.THURSDAY -> "\u05D4\u05F3"
                DayOfWeek.FRIDAY -> "\u05D5\u05F3"
                DayOfWeek.SATURDAY -> "\u05E9\u05F3"
            }
        }
        return dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    }

    fun formatPeriodLabel(
        mode: TimePeriodMode,
        periodStart: LocalDate,
        periodEnd: LocalDate,
        datePreference: DateFormatPreference,
        context: Context
    ): String = when (mode) {
        TimePeriodMode.WEEK -> formatWeekRange(periodStart, periodEnd, datePreference, context)
        TimePeriodMode.MONTH -> formatMonthYear(YearMonth.from(periodStart), context)
        TimePeriodMode.YEAR -> periodStart.year.toString()
    }

    fun orderedWeekdayShortLabels(firstDayOfWeek: DayOfWeek, context: Context): List<String> {
        return (0L..6L).map { offset ->
            formatCompactWeekday(firstDayOfWeek.plus(offset), context)
        }
    }

    fun sundayFirstWeekdayShortLabels(context: Context): List<String> =
        orderedWeekdayShortLabels(DayOfWeek.SUNDAY, context)
}
