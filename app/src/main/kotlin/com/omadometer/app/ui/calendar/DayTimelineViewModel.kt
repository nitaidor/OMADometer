package com.omadometer.app.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.DailySummaryEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.DailySummaryRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DayTimelineUiState(
    val dateIso: String = LocalDate.now().toString(),
    val date: LocalDate = LocalDate.now(),
    val meals: List<MealWithItems> = emptyList(),
    val activities: List<ActivityEntity> = emptyList(),
    val consumedTotals: NutritionTotals = NutritionTotals.ZERO,
    val caloriesBurned: Double = 0.0,
    val latestWeighInForDay: WeighInEntity? = null,
    val dailySummary: DailySummaryEntity? = null,
    val dayScheduleAndTargets: DayScheduleAndTargets? = null,
    val hasFrozenSnapshot: Boolean = false,
    val settings: AppSettings = AppSettings(),
    val isDataLoaded: Boolean = false,
    val statusMessage: String? = null
)

private data class DayTimelineRecords(
    val meals: List<MealWithItems>,
    val activities: List<ActivityEntity>,
    val latestWeighIn: WeighInEntity?,
    val dailySummary: DailySummaryEntity?
)

class DayTimelineViewModel(
    private val dateIso: String,
    mealRepository: MealRepository,
    activityRepository: ActivityRepository,
    private val weighInRepository: WeighInRepository,
    private val settingsRepository: SettingsRepository,
    private val automaticTargetsManager: AutomaticTargetsManager,
    dailySummaryRepository: DailySummaryRepository? = null
) : ViewModel() {

    private val parsedDate: LocalDate =
        runCatching { LocalDate.parse(dateIso) }.getOrDefault(LocalDate.now())

    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private val summaryFlow = dailySummaryRepository?.observeSummary(dateIso) ?: flow { emit(null) }

    private val recordsFlow = combine(
        mealRepository.observeMealsForDate(dateIso),
        activityRepository.observeActivitiesForDate(dateIso),
        weighInRepository.observeLatestWeighInForDate(dateIso),
        summaryFlow
    ) { meals, activities, latestWeighIn, dailySummary ->
        DayTimelineRecords(meals, activities, latestWeighIn, dailySummary)
    }

    val uiState: StateFlow<DayTimelineUiState> = combine(
        recordsFlow,
        mealRepository.observeDaySnapshot(dateIso),
        settingsRepository.settingsFlow,
        statusMessageFlow
    ) { records, snapshot, settings, message ->
        val today = LocalDate.now()
        val isFutureDate = parsedDate.isAfter(today)
        val isPastDate = parsedDate.isBefore(today)
        val resolvedSchedule = when {
            !isFutureDate && snapshot != null -> snapshot
            isPastDate -> DayScheduleAndTargets(
                dateIso = dateIso,
                mode = OmadMode.OFF,
                startMinutesOfDay = 17 * 60,
                endMinutesOfDay = null,
                targets = NutritionTargets()
            )
            else -> DayScheduleAndTargets(
                dateIso = dateIso,
                mode = settings.omadSchedule.mode,
                startMinutesOfDay = settings.omadSchedule.startMinutesOfDay,
                endMinutesOfDay = settings.omadSchedule.endMinutesOfDay,
                targets = settings.targets,
                eatingWindows = if (settings.omadSchedule.mode == OmadMode.EATING_WINDOW) {
                    settings.omadSchedule.resolvedEatingWindows()
                } else {
                    emptyList()
                }
            )
        }
        DayTimelineUiState(
            dateIso = dateIso,
            date = parsedDate,
            meals = records.meals,
            activities = records.activities,
            consumedTotals = MealRepository.computeTotals(records.meals),
            caloriesBurned = ActivityRepository.computeTotalBurned(records.activities),
            latestWeighInForDay = records.latestWeighIn,
            dailySummary = records.dailySummary,
            dayScheduleAndTargets = resolvedSchedule,
            hasFrozenSnapshot = !isFutureDate && snapshot != null,
            settings = settings,
            isDataLoaded = true,
            statusMessage = message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DayTimelineUiState(dateIso = dateIso, date = parsedDate, isDataLoaded = false)
    )

    fun dismissStatusMessage() {
        statusMessageFlow.value = null
    }

    fun saveWeighIn(
        existingId: String?,
        weightKg: Double,
        date: LocalDate,
        minutesOfDay: Int,
        updatedProfile: UserProfileConfig
    ) {
        viewModelScope.launch {
            val existing = existingId?.let { weighInRepository.getWeighIn(it) }
            val entity = WeighInEntity(
                id = existingId ?: UUID.randomUUID().toString(),
                dateIso = date.toString(),
                timestampEpochMs = existing?.timestampEpochMs ?: System.currentTimeMillis(),
                minutesOfDay = ((minutesOfDay % 1440) + 1440) % 1440,
                weightKg = weightKg
            )
            weighInRepository.saveWeighIn(entity)
            settingsRepository.updateUserProfile(updatedProfile)

            val ctx = settingsRepository.currentLocalizedContext()
            when (val res = automaticTargetsManager.recalculateIfEnabled()) {
                AutoTargetsResult.Disabled -> statusMessageFlow.value = ctx.getString(R.string.weighin_saved)
                is AutoTargetsResult.MissingProfile -> statusMessageFlow.value = ctx.getString(
                    R.string.weighin_saved_missing_profile,
                    res.missingFields.joinToString(", ")
                )
                is AutoTargetsResult.Updated -> statusMessageFlow.value =
                    ctx.getString(R.string.weighin_saved_targets_updated)
                is AutoTargetsResult.Failed -> statusMessageFlow.value =
                    ctx.getString(R.string.weighin_saved_with_note, res.message)
            }
        }
    }

    fun deleteWeighIn(weighInId: String) {
        viewModelScope.launch {
            weighInRepository.deleteWeighIn(weighInId)
            val ctx = settingsRepository.currentLocalizedContext()
            val removed = ctx.getString(R.string.weighin_removed)
            statusMessageFlow.value = when (val res = automaticTargetsManager.recalculateIfEnabled()) {
                is AutoTargetsResult.Failed -> "$removed ${res.message}"
                else -> removed
            }
        }
    }

    class Factory(
        private val dateIso: String,
        private val mealRepository: MealRepository,
        private val activityRepository: ActivityRepository,
        private val weighInRepository: WeighInRepository,
        private val settingsRepository: SettingsRepository,
        private val automaticTargetsManager: AutomaticTargetsManager,
        private val dailySummaryRepository: DailySummaryRepository? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DayTimelineViewModel(
                dateIso = dateIso,
                mealRepository = mealRepository,
                activityRepository = activityRepository,
                weighInRepository = weighInRepository,
                settingsRepository = settingsRepository,
                automaticTargetsManager = automaticTargetsManager,
                dailySummaryRepository = dailySummaryRepository
            ) as T
        }
    }
}