package com.omadometer.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.model.NutritionTotals
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn

data class TodayUiState(
    val todayDate: LocalDate = LocalDate.now(),
    val settings: AppSettings = AppSettings(),
    val meals: List<MealWithItems> = emptyList(),
    val consumedTotals: NutritionTotals = NutritionTotals.ZERO,
    val hasActiveApiKey: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val settingsRepository: SettingsRepository,
    private val mealRepository: MealRepository
) : ViewModel() {

    private val currentDateFlow: StateFlow<LocalDate> = flow {
        var lastDate = LocalDate.now()
        emit(lastDate)
        while (true) {
            delay(15_000L)
            val nowDate = LocalDate.now()
            if (nowDate != lastDate) {
                lastDate = nowDate
                val settings = settingsRepository.getCurrentSettings()
                mealRepository.ensureTodayInitialized(
                    today = nowDate,
                    schedule = settings.omadSchedule,
                    targets = settings.targets
                )
                emit(nowDate)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    val uiState: StateFlow<TodayUiState> = combine(
        currentDateFlow,
        settingsRepository.settingsFlow,
        currentDateFlow.flatMapLatest { date ->
            mealRepository.observeMealsForDate(date.toString())
        }
    ) { date, settings, meals ->
        TodayUiState(
            todayDate = date,
            settings = settings,
            meals = meals,
            consumedTotals = MealRepository.computeTotals(meals),
            hasActiveApiKey = settings.apiKeys.isNotEmpty()
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val mealRepository: MealRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TodayViewModel(settingsRepository, mealRepository) as T
        }
    }
}
