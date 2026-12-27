package com.omadometer.app.domain.logic

import android.content.Context
import com.omadometer.app.R
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadPhase
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.OmadTimerStatus
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

data class TimerStrings(
    val offHeadline: String = "Fasting Schedule Off",
    val offCountdown: String = "No active window",
    val offSubtitle: String = "Enable OMAD or Eating Window in Settings",
    val mealNowHeadline: String = "OMAD Meal Time",
    val mealNowCountdown: String = "OMAD active now",
    val scheduledAtPattern: String = "Scheduled at %s",
    val mealApproachingHeadline: String = "Meal Approaching",
    val inDurationPattern: String = "In %s",
    val fastingHeadline: String = "Fasting",
    val mealInPattern: String = "Meal in %s",
    val dailyOmadAtPattern: String = "Daily OMAD at %s",
    val eatingWindowPattern: String = "Eating window: %1\$s \u2013 %2\$s",
    val windowOpenHeadline: String = "Eating Window Open",
    val closesInPattern: String = "Closes in %s",
    val windowOpensInPattern: String = "Window opens in %s",
    val unitHourShort: String = "h",
    val unitMinuteShort: String = "m",
    val unitSecondShort: String = "s"
) {
    companion object {
        fun fromContext(context: Context) = TimerStrings(
            offHeadline = context.getString(R.string.timer_off_headline),
            offCountdown = context.getString(R.string.timer_off_countdown),
            offSubtitle = context.getString(R.string.timer_off_subtitle),
            mealNowHeadline = context.getString(R.string.timer_meal_now_headline),
            mealNowCountdown = context.getString(R.string.timer_meal_now_countdown),
            scheduledAtPattern = context.getString(R.string.timer_scheduled_at),
            mealApproachingHeadline = context.getString(R.string.timer_meal_approaching_headline),
            inDurationPattern = context.getString(R.string.timer_in_duration),
            fastingHeadline = context.getString(R.string.timer_fasting_headline),
            mealInPattern = context.getString(R.string.timer_meal_in),
            dailyOmadAtPattern = context.getString(R.string.timer_daily_omad_at),
            eatingWindowPattern = context.getString(R.string.timer_eating_window_range),
            windowOpenHeadline = context.getString(R.string.timer_window_open_headline),
            closesInPattern = context.getString(R.string.timer_closes_in),
            windowOpensInPattern = context.getString(R.string.timer_window_opens_in),
            unitHourShort = context.getString(R.string.unit_hour_short),
            unitMinuteShort = context.getString(R.string.unit_minute_short),
            unitSecondShort = context.getString(R.string.unit_second_short)
        )
    }
}

object OmadTimerCalculator {

    fun computeStatus(
        context: Context,
        config: OmadScheduleConfig,
        now: LocalDateTime,
        timeFormat: TimeFormatPreference,
        isSystem24Hour: Boolean,
        includeSeconds: Boolean = true
    ): OmadTimerStatus = computeStatus(
        config = config,
        now = now,
        timeFormat = timeFormat,
        isSystem24Hour = isSystem24Hour,
        locale = AppLocaleHelper.localeOf(context),
        includeSeconds = includeSeconds,
        strings = TimerStrings.fromContext(context)
    )

    fun computeStatus(
        config: OmadScheduleConfig,
        now: LocalDateTime,
        timeFormat: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
        includeSeconds: Boolean = true,
        strings: TimerStrings = TimerStrings()
    ): OmadTimerStatus {
        val currentMinutes = now.hour * 60 + now.minute
        return when (config.mode) {
            OmadMode.OFF -> OmadTimerStatus(
                phase = OmadPhase.OFF,
                headline = strings.offHeadline,
                countdownText = strings.offCountdown,
                scheduleSubtitle = strings.offSubtitle
            )

            OmadMode.SINGLE_MEAL_TIME -> {
                val mealTime = minutesToLocalTime(config.startMinutesOfDay)
                val formattedMealTime = DateTimeFormatters.formatTime(mealTime, timeFormat, isSystem24Hour, locale)
                val todayMeal = now.toLocalDate().atTime(mealTime)
                val diffToday = Duration.between(now, todayMeal)
                val diffMinutes = diffToday.toMinutes()

                when {
                    diffMinutes in -15..0 -> OmadTimerStatus(
                        phase = OmadPhase.MEAL_TIME_NOW,
                        headline = strings.mealNowHeadline,
                        countdownText = strings.mealNowCountdown,
                        scheduleSubtitle = String.format(locale, strings.scheduledAtPattern, formattedMealTime)
                    )
                    diffMinutes in 1..60 -> OmadTimerStatus(
                        phase = OmadPhase.MEAL_TIME_APPROACHING,
                        headline = strings.mealApproachingHeadline,
                        countdownText = String.format(
                            locale,
                            strings.inDurationPattern,
                            formatDuration(diffToday, includeSeconds, strings)
                        ),
                        scheduleSubtitle = String.format(locale, strings.scheduledAtPattern, formattedMealTime)
                    )
                    else -> {
                        val nextMeal = if (now.isBefore(todayMeal)) todayMeal else todayMeal.plusDays(1)
                        val remaining = Duration.between(now, nextMeal)
                        OmadTimerStatus(
                            phase = OmadPhase.FASTING,
                            headline = strings.fastingHeadline,
                            countdownText = String.format(
                                locale,
                                strings.mealInPattern,
                                formatDuration(remaining, includeSeconds, strings)
                            ),
                            scheduleSubtitle = String.format(locale, strings.dailyOmadAtPattern, formattedMealTime)
                        )
                    }
                }
            }

            OmadMode.EATING_WINDOW -> {
                val windows = config.resolvedEatingWindows()
                val activeWindow = windows.firstOrNull { it.containsMinute(currentMinutes) }

                if (activeWindow != null) {
                    val startTime = minutesToLocalTime(activeWindow.startMinutesOfDay)
                    val endTime = minutesToLocalTime(activeWindow.endMinutesOfDay)
                    val startLabel = DateTimeFormatters.formatTime(startTime, timeFormat, isSystem24Hour, locale)
                    val endLabel = DateTimeFormatters.formatTime(endTime, timeFormat, isSystem24Hour, locale)
                    val subtitle = String.format(locale, strings.eatingWindowPattern, startLabel, endLabel)

                    val closeTarget = if (!activeWindow.isOvernight || currentMinutes < activeWindow.endMinutesOfDay) {
                        now.toLocalDate().atTime(endTime)
                    } else {
                        now.toLocalDate().plusDays(1).atTime(endTime)
                    }
                    val remaining = Duration.between(now, closeTarget).coerceAtLeast(Duration.ZERO)
                    OmadTimerStatus(
                        phase = OmadPhase.EATING_WINDOW_OPEN,
                        headline = strings.windowOpenHeadline,
                        countdownText = String.format(
                            locale,
                            strings.closesInPattern,
                            formatDuration(remaining, includeSeconds, strings)
                        ),
                        scheduleSubtitle = subtitle
                    )
                } else {
                    val nextCandidate = windows.map { w ->
                        val wStartTime = minutesToLocalTime(w.startMinutesOfDay)
                        val todayStart = now.toLocalDate().atTime(wStartTime)
                        val nextOpen = if (now.isBefore(todayStart)) todayStart else todayStart.plusDays(1)
                        w to nextOpen
                    }.minBy { it.second }

                    val nextWindow = nextCandidate.first
                    val nextOpen = nextCandidate.second
                    val startTime = minutesToLocalTime(nextWindow.startMinutesOfDay)
                    val endTime = minutesToLocalTime(nextWindow.endMinutesOfDay)
                    val startLabel = DateTimeFormatters.formatTime(startTime, timeFormat, isSystem24Hour, locale)
                    val endLabel = DateTimeFormatters.formatTime(endTime, timeFormat, isSystem24Hour, locale)
                    val subtitle = String.format(locale, strings.eatingWindowPattern, startLabel, endLabel)
                    val remaining = Duration.between(now, nextOpen).coerceAtLeast(Duration.ZERO)
                    OmadTimerStatus(
                        phase = OmadPhase.FASTING,
                        headline = strings.fastingHeadline,
                        countdownText = String.format(
                            locale,
                            strings.windowOpensInPattern,
                            formatDuration(remaining, includeSeconds, strings)
                        ),
                        scheduleSubtitle = subtitle
                    )
                }
            }
        }
    }

    fun minutesToLocalTime(minutesOfDay: Int): LocalTime {
        val clamped = ((minutesOfDay % 1440) + 1440) % 1440
        return LocalTime.of(clamped / 60, clamped % 60)
    }

    fun formatDuration(
        duration: Duration,
        includeSeconds: Boolean = true,
        strings: TimerStrings = TimerStrings()
    ): String {
        val totalSeconds = duration.seconds.coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> "${hours}${strings.unitHourShort}\u00A0${minutes}${strings.unitMinuteShort}"
            !includeSeconds -> "${((totalSeconds + 59) / 60)}${strings.unitMinuteShort}"
            minutes > 0 -> "${minutes}${strings.unitMinuteShort}\u00A0${seconds}${strings.unitSecondShort}"
            else -> "${seconds}${strings.unitSecondShort}"
        }
    }
}