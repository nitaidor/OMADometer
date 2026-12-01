package com.omadometer.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.NutritionTotals
import java.time.LocalDate
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class DayTimelineUiState(
    val dateIso: String = LocalDate.now().toString(),
    val date: LocalDate = LocalDate.now(),
    val meals: List<MealWithItems> = emptyList(),
    val consumedTotals: NutritionTotals = NutritionTotals.ZERO,
    val dayScheduleAndTargets: DayScheduleAndTargets? = null,
    val hasFrozenSnapshot: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val isMealsLoaded: Boolean = false
)

class DayTimelineViewModel(
    private val dateIso: String,
    mealRepository: MealRepository,
    settingsRepository: SettingsRepository
) : ViewModel() {

    private val parsedDate: LocalDate =
        runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now())

    val uiState: StateFlow<DayTimelineUiState> = combine(
        mealRepository.observeMealsForDate(dateIso),
        mealRepository.observeDaySnapshot(dateIso),
        settingsRepository.settingsFlow
    ) { meals, snapshot, settings ->
        val isFutureDate = parsedDate.isAfter(LocalDate.now())
        val resolvedSchedule = if (!isFutureDate && snapshot != null) {
            snapshot
        } else {
            DayScheduleAndTargets(
                dateIso = dateIso,
                mode = settings.omadSchedule.mode,
                startMinutesOfDay = settings.omadSchedule.startMinutesOfDay,
                endMinutesOfDay = settings.omadSchedule.endMinutesOfDay,
                targets = settings.targets
            )
        }
        DayTimelineUiState(
            dateIso = dateIso,
            date = parsedDate,
            meals = meals,
            consumedTotals = MealRepository.computeTotals(meals),
            dayScheduleAndTargets = resolvedSchedule,
            hasFrozenSnapshot = !isFutureDate && snapshot != null,
            settings = settings,
            isMealsLoaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DayTimelineUiState(dateIso = dateIso, date = parsedDate, isMealsLoaded = false)
    )

    class Factory(
        private val dateIso: String,
        private val mealRepository: MealRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DayTimelineViewModel(dateIso, mealRepository, settingsRepository) as T
        }
    }
}