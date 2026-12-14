package com.omadometer.app.ui.weight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.ActivityRepository
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.WeighInRepository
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
    val avgCaloriesBurned: Double = 0.0,
    val avgNetCalories: Double = 0.0,
    val settings: AppSettings = AppSettings(),
    val isAutoTargetsUpdating: Boolean = false,
    val statusMessage: String? = null
)

private data class WeightLossMonthData(
    val month: YearMonth,
    val weighIns: List<WeighInEntity>,
    val previousWeighIn: WeighInEntity?,
    val nextWeighIn: WeighInEntity?,
    val loggedDaysCount: Int,
    val totalEaten: Double,
    val totalBurned: Double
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
        combine(
            weighInRepository.observeWeighInsInRange(startIso, endIso),
            weighInRepository.observeLatestWeighInBefore(startIso),
            weighInRepository.observeEarliestDayWeighInAfter(endIso),
            mealRepository.observeMealsInRange(startIso, endIso),
            activityRepository.observeActivitiesInRange(startIso, endIso)
        ) { weighIns, previousWeighIn, nextWeighIn, meals, activities ->
            val mealDates = meals.map { it.meal.dateIso }.toSet()
            val activityDates = activities.map { it.dateIso }.toSet()
            val loggedDates = mealDates + activityDates
            val totalEaten = MealRepository.computeTotals(meals).calories
            val totalBurned = ActivityRepository.computeTotalBurned(activities)

            WeightLossMonthData(
                month = month,
                weighIns = weighIns,
                previousWeighIn = previousWeighIn,
                nextWeighIn = nextWeighIn,
                loggedDaysCount = loggedDates.size,
                totalEaten = totalEaten,
                totalBurned = totalBurned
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

        val days = monthData.loggedDaysCount
        val avgEaten = if (days > 0) monthData.totalEaten / days else 0.0
        val avgBurned = if (days > 0) monthData.totalBurned / days else 0.0
        val avgNet = if (days > 0) (monthData.totalEaten - monthData.totalBurned) / days else 0.0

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
            today = LocalDate.now(),
            latestWeighInOverall = meta.latestOverall,
            previousMonthEdgePoint = prevEdgePoint,
            dailyChartPoints = latestPerDay,
            nextMonthEdgePoint = nextEdgePoint,
            monthWeighInsDesc = descList,
            loggedDaysCount = days,
            avgCaloriesEaten = avgEaten,
            avgCaloriesBurned = avgBurned,
            avgNetCalories = avgNet,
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