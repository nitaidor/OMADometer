package com.omadometer.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.TimePeriodRange
import com.omadometer.app.util.AppLocaleHelper
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

data class CalendarMonthSummary(
    val yearMonth: YearMonth,
    val loggedDaysCount: Int,
    val avgCaloriesEaten: Double,
    val avgActivityCalories: Double,
    val avgDailyDeficit: Double?,
    val avgProteinGrams: Double = 0.0,
    val avgCarbsGrams: Double = 0.0,
    val avgFatGrams: Double = 0.0
)

data class CalendarUiState(
    val periodMode: TimePeriodMode = TimePeriodMode.MONTH,
    val anchorDate: LocalDate = LocalDate.now(),
    val periodStart: LocalDate = TimePeriodRange.periodBounds(TimePeriodMode.MONTH, LocalDate.now()).first,
    val periodEnd: LocalDate = TimePeriodRange.periodBounds(TimePeriodMode.MONTH, LocalDate.now()).second,
    val firstDayOfWeek: DayOfWeek = DayOfWeek.SUNDAY,
    val today: LocalDate = LocalDate.now(),
    val daySummaries: Map<LocalDate, CalendarDaySummary> = emptyMap(),
    val monthSummaries: List<CalendarMonthSummary> = emptyList(),
    val openedYearMonth: YearMonth? = null,
    val openedMonthDaySummaries: Map<LocalDate, CalendarDaySummary> = emptyMap(),
    val openedMonthSummary: CalendarMonthSummary? = null,
    val loggedDaysCount: Int = 0,
    val avgCaloriesEaten: Double = 0.0,
    val avgActivityCalories: Double = 0.0,
    val avgDailyDeficit: Double? = null,
    val avgProteinGrams: Double = 0.0,
    val avgCarbsGrams: Double = 0.0,
    val avgFatGrams: Double = 0.0,
    val settings: AppSettings = AppSettings()
)

private data class CalendarPeriodData(
    val mode: TimePeriodMode,
    val anchorDate: LocalDate,
    val firstDayOfWeek: DayOfWeek,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val meals: List<MealWithItems>,
    val activities: List<ActivityEntity>,
    val snapshots: Map<String, DayScheduleAndTargets>
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(
    private val mealRepository: MealRepository,
    private val activityRepository: ActivityRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val periodModeFlow = settingsRepository.settingsFlow
        .map { it.calendarPeriodMode }
        .distinctUntilChanged()
    private val firstDayOfWeekFlow = settingsRepository.settingsFlow
        .map { AppLocaleHelper.resolveFirstDayOfWeek(it.firstDayOfWeek) }
        .distinctUntilChanged()
    private val anchorDateFlow = MutableStateFlow(LocalDate.now())
    private val openedYearMonthFlow = MutableStateFlow<YearMonth?>(null)

    private val periodDataFlow = combine(
        periodModeFlow,
        anchorDateFlow,
        firstDayOfWeekFlow
    ) { mode, anchor, firstDay ->
        Triple(mode, anchor, firstDay)
    }.flatMapLatest { (mode, anchor, firstDay) ->
        val (start, end) = TimePeriodRange.periodBounds(mode, anchor, firstDay)
        val startIso = start.toString()
        val endIso = end.toString()
        combine(
            mealRepository.observeMealsInRange(startIso, endIso),
            activityRepository.observeActivitiesInRange(startIso, endIso),
            mealRepository.observeSnapshotsInRange(startIso, endIso)
        ) { meals, activities, snapshots ->
            CalendarPeriodData(
                mode = mode,
                anchorDate = anchor,
                firstDayOfWeek = firstDay,
                periodStart = start,
                periodEnd = end,
                meals = meals,
                activities = activities,
                snapshots = snapshots
            )
        }
    }

    val uiState: StateFlow<CalendarUiState> = combine(
        periodDataFlow,
        settingsRepository.settingsFlow,
        openedYearMonthFlow
    ) { periodData, settings, openedYearMonth ->
        val today = LocalDate.now()
        val mealsByDate = periodData.meals.groupBy { it.meal.dateIso }
        val activitiesByDate = periodData.activities.groupBy { it.dateIso }

        val periodAverages = computePeriodAverages(
            meals = periodData.meals,
            activities = periodData.activities,
            mealsByDate = mealsByDate,
            activitiesByDate = activitiesByDate,
            snapshots = periodData.snapshots,
            settings = settings,
            today = today
        )

        val daySummaries = if (periodData.mode == TimePeriodMode.WEEK || periodData.mode == TimePeriodMode.MONTH) {
            buildDaySummaries(
                start = periodData.periodStart,
                end = periodData.periodEnd,
                mealsByDate = mealsByDate,
                activitiesByDate = activitiesByDate,
                snapshots = periodData.snapshots,
                settings = settings,
                today = today
            )
        } else {
            emptyMap()
        }

        val monthSummaries = if (periodData.mode == TimePeriodMode.YEAR) {
            val year = periodData.periodStart.year
            (1..12).map { monthNum ->
                val ym = YearMonth.of(year, monthNum)
                val startIso = ym.atDay(1).toString()
                val endIso = ym.atEndOfMonth().toString()
                val monthMeals = periodData.meals.filter { it.meal.dateIso in startIso..endIso }
                val monthActivities = periodData.activities.filter { it.dateIso in startIso..endIso }
                val monthMealsByDate = monthMeals.groupBy { it.meal.dateIso }
                val monthActivitiesByDate = monthActivities.groupBy { it.dateIso }
                val avg = computePeriodAverages(
                    meals = monthMeals,
                    activities = monthActivities,
                    mealsByDate = monthMealsByDate,
                    activitiesByDate = monthActivitiesByDate,
                    snapshots = periodData.snapshots,
                    settings = settings,
                    today = today
                )
                CalendarMonthSummary(
                    yearMonth = ym,
                    loggedDaysCount = avg.loggedDaysCount,
                    avgCaloriesEaten = avg.avgCaloriesEaten,
                    avgActivityCalories = avg.avgActivityCalories,
                    avgDailyDeficit = avg.avgDailyDeficit,
                    avgProteinGrams = avg.avgProteinGrams,
                    avgCarbsGrams = avg.avgCarbsGrams,
                    avgFatGrams = avg.avgFatGrams
                )
            }
        } else {
            emptyList()
        }

        val activeOpenedMonth = openedYearMonth?.takeIf {
            periodData.mode == TimePeriodMode.YEAR && it.year == periodData.periodStart.year
        }
        val openedMonthDaySummaries = if (activeOpenedMonth != null) {
            buildDaySummaries(
                start = activeOpenedMonth.atDay(1),
                end = activeOpenedMonth.atEndOfMonth(),
                mealsByDate = mealsByDate,
                activitiesByDate = activitiesByDate,
                snapshots = periodData.snapshots,
                settings = settings,
                today = today
            )
        } else {
            emptyMap()
        }
        val openedMonthSummary = activeOpenedMonth?.let { targetYm ->
            monthSummaries.firstOrNull { it.yearMonth == targetYm }
        }

        CalendarUiState(
            periodMode = periodData.mode,
            anchorDate = periodData.anchorDate,
            periodStart = periodData.periodStart,
            periodEnd = periodData.periodEnd,
            firstDayOfWeek = periodData.firstDayOfWeek,
            today = today,
            daySummaries = daySummaries,
            monthSummaries = monthSummaries,
            openedYearMonth = activeOpenedMonth,
            openedMonthDaySummaries = openedMonthDaySummaries,
            openedMonthSummary = openedMonthSummary,
            loggedDaysCount = periodAverages.loggedDaysCount,
            avgCaloriesEaten = periodAverages.avgCaloriesEaten,
            avgActivityCalories = periodAverages.avgActivityCalories,
            avgDailyDeficit = periodAverages.avgDailyDeficit,
            avgProteinGrams = periodAverages.avgProteinGrams,
            avgCarbsGrams = periodAverages.avgCarbsGrams,
            avgFatGrams = periodAverages.avgFatGrams,
            settings = settings
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState())

    private data class PeriodAvgResult(
        val loggedDaysCount: Int,
        val avgCaloriesEaten: Double,
        val avgActivityCalories: Double,
        val avgDailyDeficit: Double?,
        val avgProteinGrams: Double,
        val avgCarbsGrams: Double,
        val avgFatGrams: Double
    )

    private fun computePeriodAverages(
        meals: List<MealWithItems>,
        activities: List<ActivityEntity>,
        mealsByDate: Map<String, List<MealWithItems>>,
        activitiesByDate: Map<String, List<ActivityEntity>>,
        snapshots: Map<String, DayScheduleAndTargets>,
        settings: AppSettings,
        today: LocalDate
    ): PeriodAvgResult {
        val loggedDates = mealsByDate.keys + activitiesByDate.keys
        val days = loggedDates.size
        val totals = MealRepository.computeTotals(meals)
        val totalBurned = ActivityRepository.computeTotalBurned(activities)
        val avgEaten = if (days > 0) totals.calories / days else 0.0
        val avgProtein = if (days > 0) totals.proteinGrams / days else 0.0
        val avgCarbs = if (days > 0) totals.carbsGrams / days else 0.0
        val avgFat = if (days > 0) totals.fatGrams / days else 0.0
        val avgActivity = if (days > 0) totalBurned / days else 0.0

        val deficitValues = loggedDates.mapNotNull { dateIso ->
            val parsedDate = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return@mapNotNull null
            val resting = snapshots[dateIso]?.targets?.restingCalories?.takeIf { it > 0 }
                ?: if (!parsedDate.isBefore(today)) settings.targets.restingCalories?.takeIf { it > 0 } else null
            resting?.let { baseline ->
                val dayEaten = MealRepository.computeTotals(mealsByDate[dateIso].orEmpty()).calories
                val dayBurned = ActivityRepository.computeTotalBurned(activitiesByDate[dateIso].orEmpty())
                baseline + dayBurned - dayEaten
            }
        }
        return PeriodAvgResult(
            loggedDaysCount = days,
            avgCaloriesEaten = avgEaten,
            avgActivityCalories = avgActivity,
            avgDailyDeficit = deficitValues.takeIf { it.isNotEmpty() }?.average(),
            avgProteinGrams = avgProtein,
            avgCarbsGrams = avgCarbs,
            avgFatGrams = avgFat
        )
    }

    private fun buildDaySummaries(
        start: LocalDate,
        end: LocalDate,
        mealsByDate: Map<String, List<MealWithItems>>,
        activitiesByDate: Map<String, List<ActivityEntity>>,
        snapshots: Map<String, DayScheduleAndTargets>,
        settings: AppSettings,
        today: LocalDate
    ): Map<LocalDate, CalendarDaySummary> {
        val summaries = mutableMapOf<LocalDate, CalendarDaySummary>()
        var date = start
        while (!date.isAfter(end)) {
            val dateIso = date.toString()
            val dayMeals = mealsByDate[dateIso].orEmpty()
            val dayActivities = activitiesByDate[dateIso].orEmpty()
            val dayCalories = MealRepository.computeTotals(dayMeals).calories
            val dayBurned = ActivityRepository.computeTotalBurned(dayActivities)
            val snapTargets = snapshots[dateIso]?.targets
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
            date = date.plusDays(1)
        }
        return summaries
    }

    fun setPeriodMode(mode: TimePeriodMode) {
        openedYearMonthFlow.value = null
        viewModelScope.launch {
            settingsRepository.updateCalendarPeriodMode(mode)
        }
    }

    fun previousPeriod() {
        openedYearMonthFlow.value = null
        anchorDateFlow.value = TimePeriodRange.shiftPeriod(
            uiState.value.periodMode,
            anchorDateFlow.value,
            -1,
            uiState.value.firstDayOfWeek
        )
    }

    fun nextPeriod() {
        openedYearMonthFlow.value = null
        anchorDateFlow.value = TimePeriodRange.shiftPeriod(
            uiState.value.periodMode,
            anchorDateFlow.value,
            1,
            uiState.value.firstDayOfWeek
        )
    }

    fun jumpToCurrentPeriod() {
        openedYearMonthFlow.value = null
        anchorDateFlow.value = LocalDate.now()
    }

    fun openYearMonthPopup(yearMonth: YearMonth) {
        openedYearMonthFlow.value = yearMonth
    }

    fun closeYearMonthPopup() {
        openedYearMonthFlow.value = null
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
