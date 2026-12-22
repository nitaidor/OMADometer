package com.omadometer.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

data class CalendarDaySummary(
    val date: LocalDate,
    val mealCount: Int,
    val totalCalories: Double,
    val activityCount: Int,
    val totalCaloriesBurned: Double,
    val targetCalories: Int?,
    val restingCalories: Int? = null,
    val dailyDeficitTarget: Int? = null
)

data class CalendarUiState(
    val displayedMonth: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val daySummaries: Map<LocalDate, CalendarDaySummary> = emptyMap(),
    val settings: AppSettings = AppSettings()
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val mealRepository: MealRepository,
    private val activityRepository: ActivityRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {

    private val displayedMonthFlow = MutableStateFlow(YearMonth.now())

    val uiState: StateFlow<CalendarUiState> = combine(
        displayedMonthFlow,
        settingsRepository.settingsFlow,
        displayedMonthFlow.flatMapLatest { month ->
            mealRepository.observeMealsInRange(
                startDateIso = month.atDay(1).toString(),
                endDateIso = month.atEndOfMonth().toString()
            )
        },
        displayedMonthFlow.flatMapLatest { month ->
            activityRepository.observeActivitiesInRange(
                startDateIso = month.atDay(1).toString(),
                endDateIso = month.atEndOfMonth().toString()
            )
        },
        displayedMonthFlow.flatMapLatest { month ->
            mealRepository.observeSnapshotsInRange(
                startDateIso = month.atDay(1).toString(),
                endDateIso = month.atEndOfMonth().toString()
            )
        }
    ) { month, settings, mealsInMonth, activitiesInMonth, snapshotsInMonth ->
        val today = LocalDate.now()
        val mealsByDate = mealsInMonth.groupBy { it.meal.dateIso }
        val activitiesByDate = activitiesInMonth.groupBy { it.dateIso }
        val summaries = mutableMapOf<LocalDate, CalendarDaySummary>()

        for (day in 1..month.lengthOfMonth()) {
            val date = month.atDay(day)
            val dateIso = date.toString()
            val dayMeals = mealsByDate[dateIso].orEmpty()
            val dayActivities = activitiesByDate[dateIso].orEmpty()
            val dayCalories = MealRepository.computeTotals(dayMeals).calories
            val dayBurned = ActivityRepository.computeTotalBurned(dayActivities)
            val snapTargets = snapshotsInMonth[dateIso]?.targets
            val targetCal = if (date.isBefore(today)) {
                snapTargets?.calories
            } else {
                snapTargets?.calories ?: settings.targets.calories
            }
            val restingCal = if (date.isBefore(today)) {
                snapTargets?.restingCalories
            } else {
                snapTargets?.restingCalories ?: settings.targets.restingCalories
            }
            val deficitTarget = if (date.isBefore(today)) {
                snapTargets?.dailyDeficitTarget
            } else {
                snapTargets?.dailyDeficitTarget ?: settings.targets.dailyDeficitTarget
            }
            summaries[date] = CalendarDaySummary(
                date = date,
                mealCount = dayMeals.size,
                totalCalories = dayCalories,
                activityCount = dayActivities.size,
                totalCaloriesBurned = dayBurned,
                targetCalories = targetCal,
                restingCalories = restingCal,
                dailyDeficitTarget = deficitTarget
            )
        }

        CalendarUiState(
            displayedMonth = month,
            today = today,
            daySummaries = summaries,
            settings = settings
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    fun previousMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.plusMonths(1)
    }

    fun jumpToCurrentMonth() {
        displayedMonthFlow.value = YearMonth.now()
    }

    class Factory(
        private val mealRepository: MealRepository,
        private val activityRepository: ActivityRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CalendarViewModel(mealRepository, activityRepository, settingsRepository) as T
        }
    }
}