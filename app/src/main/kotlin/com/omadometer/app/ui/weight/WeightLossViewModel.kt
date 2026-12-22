package com.omadometer.app.ui.weight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.model.DayScheduleAndTargets
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DailyWeightPoint(
    val date: LocalDate,
    val dayOfMonth: Int,
    val weighIn: WeighInEntity
)

data class WeightLossUiState(
    val displayedMonth: YearMonth = YearMonth.now(),
    val today: LocalDate = LocalDate.now(),
    val latestWeighInOverall: WeighInEntity? = null,
    val previousMonthEdgePoint: DailyWeightPoint? = null,
    val dailyChartPoints: List<DailyWeightPoint> = emptyList(),
    val nextMonthEdgePoint: DailyWeightPoint? = null,
    val monthWeighInsDesc: List<WeighInEntity> = emptyList(),
    val loggedDaysCount: Int = 0,
    val avgCaloriesEaten: Double = 0.0,
    val avgActivityCalories: Double = 0.0,
    val avgDailyDeficit: Double? = null,
    val settings: AppSettings = AppSettings(),
    val isAutoTargetsUpdating: Boolean = false,
    val statusMessage: String? = null
)

private data class WeightLossMonthData(
    val month: YearMonth,
    val weighIns: List<WeighInEntity>,
    val previousWeighIn: WeighInEntity?,
    val nextWeighIn: WeighInEntity?,
    val meals: List<MealWithItems>,
    val activities: List<ActivityEntity>,
    val snapshots: Map<String, DayScheduleAndTargets>
)

private data class WeightLossMetaData(
    val settings: AppSettings,
    val latestOverall: WeighInEntity?,
    val isCalculating: Boolean,
    val message: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
class WeightLossViewModel(
    private val mealRepository: MealRepository,
    private val activityRepository: ActivityRepository,
    private val weighInRepository: WeighInRepository,
    private val settingsRepository: SettingsRepository,
    private val automaticTargetsManager: AutomaticTargetsManager
) : ViewModel() {

    private val displayedMonthFlow = MutableStateFlow(YearMonth.now())
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private val monthDataFlow = displayedMonthFlow.flatMapLatest { month ->
        val startIso = month.atDay(1).toString()
        val endIso = month.atEndOfMonth().toString()
        val weighInBundleFlow = combine(
            weighInRepository.observeWeighInsInRange(startIso, endIso),
            weighInRepository.observeLatestWeighInBefore(startIso),
            weighInRepository.observeEarliestDayWeighInAfter(endIso)
        ) { weighIns, prev, next -> Triple(weighIns, prev, next) }

        combine(
            weighInBundleFlow,
            mealRepository.observeMealsInRange(startIso, endIso),
            activityRepository.observeActivitiesInRange(startIso, endIso),
            mealRepository.observeSnapshotsInRange(startIso, endIso)
        ) { (weighIns, previousWeighIn, nextWeighIn), meals, activities, snapshots ->
            WeightLossMonthData(
                month = month,
                weighIns = weighIns,
                previousWeighIn = previousWeighIn,
                nextWeighIn = nextWeighIn,
                meals = meals,
                activities = activities,
                snapshots = snapshots
            )
        }
    }

    private val metaDataFlow = combine(
        settingsRepository.settingsFlow,
        weighInRepository.observeLatestWeighInOverall(),
        automaticTargetsManager.isCalculating,
        statusMessageFlow
    ) { settings, latestOverall, isCalculating, message ->
        WeightLossMetaData(
            settings = settings,
            latestOverall = latestOverall,
            isCalculating = isCalculating,
            message = message
        )
    }

    val uiState: StateFlow<WeightLossUiState> = combine(
        monthDataFlow,
        metaDataFlow
    ) { monthData, meta ->
        val latestPerDay = monthData.weighIns
            .groupBy { it.dateIso }
            .mapNotNull { (dateIso, list) ->
                val parsed = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return@mapNotNull null
                val latest = list.maxWithOrNull(
                    compareBy<WeighInEntity> { it.minutesOfDay }.thenBy { it.timestampEpochMs }
                ) ?: return@mapNotNull null
                DailyWeightPoint(
                    date = parsed,
                    dayOfMonth = parsed.dayOfMonth,
                    weighIn = latest
                )
            }
            .sortedBy { it.dayOfMonth }

        val descList = monthData.weighIns.sortedWith(
            compareByDescending<WeighInEntity> { it.dateIso }
                .thenByDescending { it.minutesOfDay }
                .thenByDescending { it.timestampEpochMs }
        )

        val today = LocalDate.now()
        val mealsByDate = monthData.meals.groupBy { it.meal.dateIso }
        val activitiesByDate = monthData.activities.groupBy { it.dateIso }
        val loggedDates = mealsByDate.keys + activitiesByDate.keys
        val days = loggedDates.size
        val totalEaten = MealRepository.computeTotals(monthData.meals).calories
        val totalBurned = ActivityRepository.computeTotalBurned(monthData.activities)
        val avgEaten = if (days > 0) totalEaten / days else 0.0
        val avgActivity = if (days > 0) totalBurned / days else 0.0

        val deficitValues = loggedDates.mapNotNull { dateIso ->
            val parsedDate = runCatching { LocalDate.parse(dateIso) }.getOrNull() ?: return@mapNotNull null
            val resting = monthData.snapshots[dateIso]?.targets?.restingCalories?.takeIf { it > 0 }
                ?: if (!parsedDate.isBefore(today)) meta.settings.targets.restingCalories?.takeIf { it > 0 } else null
            resting?.let { baseline ->
                val dayEaten = MealRepository.computeTotals(mealsByDate[dateIso].orEmpty()).calories
                val dayBurned = ActivityRepository.computeTotalBurned(activitiesByDate[dateIso].orEmpty())
                baseline + dayBurned - dayEaten
            }
        }
        val avgDailyDeficit = deficitValues.takeIf { it.isNotEmpty() }?.average()

        val prevEdgePoint = monthData.previousWeighIn?.let { entity ->
            runCatching { LocalDate.parse(entity.dateIso) }.getOrNull()?.let { parsed ->
                DailyWeightPoint(date = parsed, dayOfMonth = parsed.dayOfMonth, weighIn = entity)
            }
        }
        val nextEdgePoint = monthData.nextWeighIn?.let { entity ->
            runCatching { LocalDate.parse(entity.dateIso) }.getOrNull()?.let { parsed ->
                DailyWeightPoint(date = parsed, dayOfMonth = parsed.dayOfMonth, weighIn = entity)
            }
        }

        WeightLossUiState(
            displayedMonth = monthData.month,
            today = today,
            latestWeighInOverall = meta.latestOverall,
            previousMonthEdgePoint = prevEdgePoint,
            dailyChartPoints = latestPerDay,
            nextMonthEdgePoint = nextEdgePoint,
            monthWeighInsDesc = descList,
            loggedDaysCount = days,
            avgCaloriesEaten = avgEaten,
            avgActivityCalories = avgActivity,
            avgDailyDeficit = avgDailyDeficit,
            settings = meta.settings,
            isAutoTargetsUpdating = meta.isCalculating,
            statusMessage = meta.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeightLossUiState())

    fun previousMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.minusMonths(1)
    }

    fun nextMonth() {
        displayedMonthFlow.value = displayedMonthFlow.value.plusMonths(1)
    }

    fun jumpToCurrentMonth() {
        displayedMonthFlow.value = YearMonth.now()
    }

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
            automaticTargetsManager.recalculateIfEnabled()
            statusMessageFlow.value = settingsRepository.currentLocalizedContext().getString(R.string.weighin_removed)
        }
    }

    class Factory(
        private val mealRepository: MealRepository,
        private val activityRepository: ActivityRepository,
        private val weighInRepository: WeighInRepository,
        private val settingsRepository: SettingsRepository,
        private val automaticTargetsManager: AutomaticTargetsManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WeightLossViewModel(
                mealRepository = mealRepository,
                activityRepository = activityRepository,
                weighInRepository = weighInRepository,
                settingsRepository = settingsRepository,
                automaticTargetsManager = automaticTargetsManager
            ) as T
        }
    }
}