package com.omadometer.app.ui.weight

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.AutoTargetsResult
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.data.repository.WeighInRepository
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.TimePeriodRange
import com.omadometer.app.domain.model.UserProfileConfig
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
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

data class DailyWeightPoint(
    val date: LocalDate,
    val dayOfMonth: Int,
    val weighIn: WeighInEntity
)

internal data class WeightPeriodStats(
    val periodLossKg: Double?,
    val avgDailyLossKg: Double?,
    val sinceStartLossKg: Double?
)

internal fun computePeriodWeightLossStats(
    periodWeighInsAsc: List<WeighInEntity>,
    earliestWeighInOverall: WeighInEntity?
): WeightPeriodStats {
    val firstInPeriod = periodWeighInsAsc.firstOrNull()
    val lastInPeriod = periodWeighInsAsc.lastOrNull()

    val periodLossKg = if (periodWeighInsAsc.size >= 2 && firstInPeriod != null && lastInPeriod != null) {
        firstInPeriod.weightKg - lastInPeriod.weightKg
    } else {
        null
    }

    val avgDailyLossKg = if (periodLossKg != null && firstInPeriod != null && lastInPeriod != null) {
        val firstDate = runCatching { LocalDate.parse(firstInPeriod.dateIso) }.getOrNull()
        val lastDate = runCatching { LocalDate.parse(lastInPeriod.dateIso) }.getOrNull()
        val daysBetween = if (firstDate != null && lastDate != null) {
            ChronoUnit.DAYS.between(firstDate, lastDate)
        } else {
            0L
        }
        if (daysBetween > 0L) periodLossKg / daysBetween.toDouble() else null
    } else {
        null
    }

    val sinceStartLossKg = if (
        earliestWeighInOverall != null &&
        lastInPeriod != null &&
        earliestWeighInOverall.id != lastInPeriod.id
    ) {
        earliestWeighInOverall.weightKg - lastInPeriod.weightKg
    } else {
        null
    }

    return WeightPeriodStats(
        periodLossKg = periodLossKg,
        avgDailyLossKg = avgDailyLossKg,
        sinceStartLossKg = sinceStartLossKg
    )
}

data class WeightLossUiState(
    val periodMode: TimePeriodMode = TimePeriodMode.WEEK,
    val anchorDate: LocalDate = LocalDate.now(),
    val periodStart: LocalDate = TimePeriodRange.periodBounds(TimePeriodMode.WEEK, LocalDate.now()).first,
    val periodEnd: LocalDate = TimePeriodRange.periodBounds(TimePeriodMode.WEEK, LocalDate.now()).second,
    val today: LocalDate = LocalDate.now(),
    val latestWeighInOverall: WeighInEntity? = null,
    val previousPeriodEdgePoint: DailyWeightPoint? = null,
    val dailyChartPoints: List<DailyWeightPoint> = emptyList(),
    val nextPeriodEdgePoint: DailyWeightPoint? = null,
    val periodWeighInsDesc: List<WeighInEntity> = emptyList(),
    val periodWeighInCount: Int = 0,
    val avgDailyLossKg: Double? = null,
    val periodLossKg: Double? = null,
    val sinceStartLossKg: Double? = null,
    val savedZoomForCurrentMode: Float = 1f,
    val settings: AppSettings = AppSettings(),
    val isAutoTargetsUpdating: Boolean = false,
    val statusMessage: String? = null
)

private data class WeightLossPeriodData(
    val mode: TimePeriodMode,
    val anchorDate: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val weighIns: List<WeighInEntity>,
    val previousWeighIn: WeighInEntity?,
    val nextWeighIn: WeighInEntity?
)

private data class WeightLossMetaData(
    val settings: AppSettings,
    val latestOverall: WeighInEntity?,
    val earliestOverall: WeighInEntity?,
    val isCalculating: Boolean,
    val message: String?
)

@OptIn(ExperimentalCoroutinesApi::class)
class WeightLossViewModel(
    private val weighInRepository: WeighInRepository,
    private val settingsRepository: SettingsRepository,
    private val automaticTargetsManager: AutomaticTargetsManager
) : ViewModel() {

    private val periodModeFlow = settingsRepository.settingsFlow
        .map { it.weightPeriodMode }
        .distinctUntilChanged()
    private val anchorDateFlow = MutableStateFlow(LocalDate.now())
    private val statusMessageFlow = MutableStateFlow<String?>(null)

    private val periodDataFlow = combine(periodModeFlow, anchorDateFlow) { mode, anchor ->
        mode to anchor
    }.flatMapLatest { (mode, anchor) ->
        val (start, end) = TimePeriodRange.periodBounds(mode, anchor)
        val startIso = start.toString()
        val endIso = end.toString()
        combine(
            weighInRepository.observeWeighInsInRange(startIso, endIso),
            weighInRepository.observeLatestWeighInBefore(startIso),
            weighInRepository.observeEarliestDayWeighInAfter(endIso)
        ) { weighIns, prev, next ->
            WeightLossPeriodData(
                mode = mode,
                anchorDate = anchor,
                periodStart = start,
                periodEnd = end,
                weighIns = weighIns,
                previousWeighIn = prev,
                nextWeighIn = next
            )
        }
    }

    private val metaDataFlow = combine(
        settingsRepository.settingsFlow,
        weighInRepository.observeLatestWeighInOverall(),
        weighInRepository.observeEarliestWeighInOverall(),
        automaticTargetsManager.isCalculating,
        statusMessageFlow
    ) { settings, latestOverall, earliestOverall, isCalculating, message ->
        WeightLossMetaData(
            settings = settings,
            latestOverall = latestOverall,
            earliestOverall = earliestOverall,
            isCalculating = isCalculating,
            message = message
        )
    }

    val uiState: StateFlow<WeightLossUiState> = combine(
        periodDataFlow,
        metaDataFlow
    ) { periodData, meta ->
        val ascList = periodData.weighIns.sortedWith(
            compareBy<WeighInEntity> { it.dateIso }
                .thenBy { it.minutesOfDay }
                .thenBy { it.timestampEpochMs }
        )

        val latestPerDay = ascList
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
            .sortedBy { it.date }

        val descList = ascList.asReversed()
        val stats = computePeriodWeightLossStats(
            periodWeighInsAsc = ascList,
            earliestWeighInOverall = meta.earliestOverall
        )

        val prevEdgePoint = periodData.previousWeighIn?.let { entity ->
            runCatching { LocalDate.parse(entity.dateIso) }.getOrNull()?.let { parsed ->
                DailyWeightPoint(date = parsed, dayOfMonth = parsed.dayOfMonth, weighIn = entity)
            }
        }
        val nextEdgePoint = periodData.nextWeighIn?.let { entity ->
            runCatching { LocalDate.parse(entity.dateIso) }.getOrNull()?.let { parsed ->
                DailyWeightPoint(date = parsed, dayOfMonth = parsed.dayOfMonth, weighIn = entity)
            }
        }

        WeightLossUiState(
            periodMode = periodData.mode,
            anchorDate = periodData.anchorDate,
            periodStart = periodData.periodStart,
            periodEnd = periodData.periodEnd,
            today = LocalDate.now(),
            latestWeighInOverall = meta.latestOverall,
            previousPeriodEdgePoint = prevEdgePoint,
            dailyChartPoints = latestPerDay,
            nextPeriodEdgePoint = nextEdgePoint,
            periodWeighInsDesc = descList,
            periodWeighInCount = ascList.size,
            avgDailyLossKg = stats.avgDailyLossKg,
            periodLossKg = stats.periodLossKg,
            sinceStartLossKg = stats.sinceStartLossKg,
            savedZoomForCurrentMode = meta.settings.weightZoomFor(periodData.mode),
            settings = meta.settings,
            isAutoTargetsUpdating = meta.isCalculating,
            statusMessage = meta.message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeightLossUiState())

    fun setPeriodMode(mode: TimePeriodMode) {
        viewModelScope.launch {
            settingsRepository.updateWeightPeriodMode(mode)
        }
    }

    fun previousPeriod() {
        anchorDateFlow.value = TimePeriodRange.shiftPeriod(uiState.value.periodMode, anchorDateFlow.value, -1)
    }

    fun nextPeriod() {
        anchorDateFlow.value = TimePeriodRange.shiftPeriod(uiState.value.periodMode, anchorDateFlow.value, 1)
    }

    fun jumpToCurrentPeriod() {
        anchorDateFlow.value = LocalDate.now()
    }

    fun setWeightZoom(zoom: Float) {
        val mode = uiState.value.periodMode
        viewModelScope.launch {
            settingsRepository.updateWeightZoom(mode, zoom)
        }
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
        private val weighInRepository: WeighInRepository,
        private val settingsRepository: SettingsRepository,
        private val automaticTargetsManager: AutomaticTargetsManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WeightLossViewModel(
                weighInRepository = weighInRepository,
                settingsRepository = settingsRepository,
                automaticTargetsManager = automaticTargetsManager
            ) as T
        }
    }
}
