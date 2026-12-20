package com.omadometer.app.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.DailySummaryEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.DailySummaryRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class TodayUiState(
    val todayDate: LocalDate = LocalDate.now(),
    val settings: AppSettings = AppSettings(),
    val meals: List<MealWithItems> = emptyList(),
    val activities: List<ActivityEntity> = emptyList(),
    val consumedTotals: NutritionTotals = NutritionTotals.ZERO,
    val caloriesBurned: Double = 0.0,
    val todayLatestWeighIn: WeighInEntity? = null,
    val latestWeighInOverall: WeighInEntity? = null,
    val todayDailySummary: DailySummaryEntity? = null,
    val hasActiveApiKey: Boolean = false,
    val isAutoTargetsUpdating: Boolean = false,
    val statusMessage: String? = null
)

private data class TodayDayRecords(
    val date: LocalDate,
    val meals: List<MealWithItems>,
    val activities: List<ActivityEntity>,
    val todayLatestWeighIn: WeighInEntity?,
    val todayDailySummary: DailySummaryEntity?
)

private data class TodayMetaState(
    val settings: AppSettings,
    val latestWeighInOverall: WeighInEntity?,
    val isAutoTargetsUpdating: Boolean,
    val statusMessage: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
class TodayViewModel(
    private val settingsRepository: SettingsRepository,
    private val mealRepository: MealRepository,
    private val activityRepository: ActivityRepository,
    private val weighInRepository: WeighInRepository,
    private val automaticTargetsManager: AutomaticTargetsManager,
    private val dailySummaryRepository: DailySummaryRepository? = null
) : ViewModel() {

    private val statusMessageFlow = MutableStateFlow<String?>(null)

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

    private val dayRecordsFlow = currentDateFlow.flatMapLatest { date ->
        val dateIso = date.toString()
        val summaryFlow = dailySummaryRepository?.observeSummary(dateIso) ?: flow { emit(null) }
        combine(
            mealRepository.observeMealsForDate(dateIso),
            activityRepository.observeActivitiesForDate(dateIso),
            weighInRepository.observeLatestWeighInForDate(dateIso),
            summaryFlow
        ) { meals, activities, todayWeighIn, summary ->
            TodayDayRecords(
                date = date,
                meals = meals,
                activities = activities,
                todayLatestWeighIn = todayWeighIn,
                todayDailySummary = summary
            )
        }
    }

    private val metaFlow = combine(
        settingsRepository.settingsFlow,
        weighInRepository.observeLatestWeighInOverall(),
        automaticTargetsManager.isCalculating,
        statusMessageFlow
    ) { settings, latestOverall, isCalculating, message ->
        TodayMetaState(
            settings = settings,
            latestWeighInOverall = latestOverall,
            isAutoTargetsUpdating = isCalculating,
            statusMessage = message
        )
    }

    val uiState: StateFlow<TodayUiState> = combine(
        dayRecordsFlow,
        metaFlow
    ) { records, meta ->
        TodayUiState(
            todayDate = records.date,
            settings = meta.settings,
            meals = records.meals,
            activities = records.activities,
            consumedTotals = MealRepository.computeTotals(records.meals),
            caloriesBurned = ActivityRepository.computeTotalBurned(records.activities),
            todayLatestWeighIn = records.todayLatestWeighIn,
            latestWeighInOverall = meta.latestWeighInOverall,
            todayDailySummary = records.todayDailySummary,
            hasActiveApiKey = meta.settings.hasActiveAiCredential,
            isAutoTargetsUpdating = meta.isAutoTargetsUpdating,
            statusMessage = meta.statusMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayUiState())

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    fun logWeighIn(
        weightKg: Double,
        date: LocalDate,
        minutesOfDay: Int,
        updatedProfile: UserProfileConfig
    ) {
        viewModelScope.launch {
            val entity = WeighInEntity(
                id = UUID.randomUUID().toString(),
                dateIso = date.toString(),
                timestampEpochMs = System.currentTimeMillis(),
                minutesOfDay = ((minutesOfDay % 1440) + 1440) % 1440,
                weightKg = weightKg
            )
            weighInRepository.saveWeighIn(entity)
            settingsRepository.updateUserProfile(updatedProfile)

            val ctx = settingsRepository.currentLocalizedContext()
            when (val result = automaticTargetsManager.recalculateIfEnabled()) {
                AutoTargetsResult.Disabled -> {
                    statusMessageFlow.value = ctx.getString(R.string.weighin_saved)
                }
                is AutoTargetsResult.MissingProfile -> {
                    statusMessageFlow.value = ctx.getString(
                        R.string.weighin_saved_missing_profile,
                        result.missingFields.joinToString(", ")
                    )
                }
                is AutoTargetsResult.Updated -> {
                    statusMessageFlow.value = ctx.getString(R.string.weighin_saved_targets_updated)
                }
                is AutoTargetsResult.Failed -> {
                    statusMessageFlow.value = ctx.getString(R.string.weighin_saved_with_note, result.message)
                }
            }
        }
    }

    class Factory(
        private val settingsRepository: SettingsRepository,
        private val mealRepository: MealRepository,
        private val activityRepository: ActivityRepository,
        private val weighInRepository: WeighInRepository,
        private val automaticTargetsManager: AutomaticTargetsManager,
        private val dailySummaryRepository: DailySummaryRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TodayViewModel(
                settingsRepository = settingsRepository,
                mealRepository = mealRepository,
                activityRepository = activityRepository,
                weighInRepository = weighInRepository,
                automaticTargetsManager = automaticTargetsManager,
                dailySummaryRepository = dailySummaryRepository
            ) as T
        }
    }
}