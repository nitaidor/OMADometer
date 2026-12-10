package com.omadometer.app.domain.logic

import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadPhase
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.domain.model.OmadTimerStatus
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.DateTimeFormatters
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

object OmadTimerCalculator {

    fun computeStatus(
        config: OmadScheduleConfig,
        now: LocalDateTime,
        timeFormat: TimeFormatPreference,
        isSystem24Hour: Boolean,
        locale: Locale = Locale.getDefault(),
        includeSeconds: Boolean = true
    ): OmadTimerStatus {
        val currentMinutes = now.hour * 60 + now.minute
        return when (config.mode) {
            OmadMode.OFF -> OmadTimerStatus(
                phase = OmadPhase.OFF,
                headline = "Fasting Schedule Off",
                countdownText = "No active window",
                scheduleSubtitle = "Enable OMAD or Eating Window in Settings"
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
                        headline = "OMAD Meal Time",
                        countdownText = "OMAD active now",
                        scheduleSubtitle = "Scheduled at $formattedMealTime"
                    )
                    diffMinutes in 1..60 -> OmadTimerStatus(
                        phase = OmadPhase.MEAL_TIME_APPROACHING,
                        headline = "Meal Approaching",
                        countdownText = "In ${formatDuration(diffToday, includeSeconds)}",
                        scheduleSubtitle = "Scheduled at $formattedMealTime"
                    )
                    else -> {
                        val nextMeal = if (now.isBefore(todayMeal)) todayMeal else todayMeal.plusDays(1)
                        val remaining = Duration.between(now, nextMeal)
                        OmadTimerStatus(
                            phase = OmadPhase.FASTING,
                            headline = "Fasting",
                            countdownText = "Meal in ${formatDuration(remaining, includeSeconds)}",
                            scheduleSubtitle = "Daily OMAD at $formattedMealTime"
                        )
                    }
                }
            }

            OmadMode.EATING_WINDOW -> {
                val startMin = config.startMinutesOfDay.coerceIn(0, 1439)
                val endMin = (config.endMinutesOfDay ?: ((startMin + 120) % 1440)).coerceIn(0, 1439)
                val startTime = minutesToLocalTime(startMin)
                val endTime = minutesToLocalTime(endMin)
                val startLabel = DateTimeFormatters.formatTime(startTime, timeFormat, isSystem24Hour, locale)
                val endLabel = DateTimeFormatters.formatTime(endTime, timeFormat, isSystem24Hour, locale)
                val subtitle = "Eating window: $startLabel \u2013 $endLabel"

                val overnight = endMin < startMin
                val isOpen = if (!overnight) {
                    currentMinutes in startMin until endMin
                } else {
                    currentMinutes >= startMin || currentMinutes < endMin
                }

                if (isOpen) {
                    val closeTarget = if (!overnight || currentMinutes < endMin) {
                        now.toLocalDate().atTime(endTime)
                    } else {
                        now.toLocalDate().plusDays(1).atTime(endTime)
                    }
                    val remaining = Duration.between(now, closeTarget).coerceAtLeast(Duration.ZERO)
                    OmadTimerStatus(
                        phase = OmadPhase.EATING_WINDOW_OPEN,
                        headline = "Eating Window Open",
                        countdownText = "Closes in ${formatDuration(remaining, includeSeconds)}",
                        scheduleSubtitle = subtitle
                    )
                } else {
                    val todayStart = now.toLocalDate().atTime(startTime)
                    val nextOpen = if (now.isBefore(todayStart)) todayStart else todayStart.plusDays(1)
                    val remaining = Duration.between(now, nextOpen).coerceAtLeast(Duration.ZERO)
                    OmadTimerStatus(
                        phase = OmadPhase.FASTING,
                        headline = "Fasting",
                        countdownText = "Window opens in ${formatDuration(remaining, includeSeconds)}",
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

    fun formatDuration(duration: Duration, includeSeconds: Boolean = true): String {
        val totalSeconds = duration.seconds.coerceAtLeast(0)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> "${hours}h\u00A0${minutes}m"
            !includeSeconds -> "${((totalSeconds + 59) / 60)}m"
            minutes > 0 -> "${minutes}m\u00A0${seconds}s"
            else -> "${seconds}s"
        }
    }
}