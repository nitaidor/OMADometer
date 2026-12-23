package com.omadometer.app.ui.weight

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.TimePeriodRange
import com.omadometer.app.ui.components.AutoFitSingleLineText
import com.omadometer.app.ui.components.PeriodModeSelector
import com.omadometer.app.ui.components.PeriodStatChip
import com.omadometer.app.ui.components.ReturnToCurrentPeriodButton
import com.omadometer.app.ui.components.WeighInDialog
import com.omadometer.app.ui.theme.EnergyBarGreen
import com.omadometer.app.ui.theme.EnergyBarRed
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class WeightAxisScale(
    val minVal: Double,
    val maxVal: Double,
    val ticksDescending: List<Double>
)

internal fun computeWeightAxisScale(
    rawMin: Double,
    rawMax: Double,
    isImperial: Boolean
): WeightAxisScale {
    val baseStep = if (isImperial) 10.0 else 5.0
    val candidateSteps = listOf(baseStep, baseStep * 2.0, baseStep * 4.0, baseStep * 8.0, baseStep * 16.0)
    var chosenStep = candidateSteps.last()
    var minVal = 0.0
    var maxVal = chosenStep * 2.0
    var intervals = 2

    for (step in candidateSteps) {
        val lo = ((floor(rawMin / step) * step) - step).coerceAtLeast(0.0)
        val hi = (ceil(rawMax / step) * step) + step
        val count = ((hi - lo) / step).roundToInt().coerceAtLeast(1)
        chosenStep = step
        minVal = lo
        maxVal = hi
        intervals = count
        if (count <= 7) break
    }

    val ticksDescending = (0..intervals).map { i -> maxVal - i * chosenStep }
    return WeightAxisScale(
        minVal = minVal,
        maxVal = maxVal,
        ticksDescending = ticksDescending
    )
}

/**
 * Determines which values drive the Y-axis range for the currently viewed period.
 * Edge weigh-ins from neighboring periods are only considered when the current period
 * itself has zero weigh-ins (so a cross-period connecting line still has a scale).
 */
internal fun computeVisibleAxisValues(
    pointDisplayWeights: List<Double>,
    edgeDisplayWeights: List<Double>,
    desiredDisplayWeight: Double?
): List<Double> {
    val baseValues = if (pointDisplayWeights.isNotEmpty()) {
        pointDisplayWeights
    } else {
        edgeDisplayWeights
    }
    return if (desiredDisplayWeight != null) baseValues + desiredDisplayWeight else baseValues
}

internal fun dayFractionToX(
    dayFraction: Float,
    w: Float,
    zoom: Float,
    pan: Float,
    rtl: Boolean
): Float {
    val linearPos = dayFraction * (w * zoom) - pan
    return if (rtl) w - linearPos else linearPos
}

internal fun computeMonthXAxisTicks(daysInMonth: Int, zoomScale: Float): List<Int> {
    val total = daysInMonth.coerceAtLeast(1)
    return when {
        zoomScale >= 2.4f -> (1..total).toList()
        zoomScale >= 1.5f -> (1..total step 2).toList()
        else -> buildList {
            add(1)
            var d = 5
            while (d <= total) {
                add(d)
                d += 5
            }
            if (total - last() >= 3) {
                add(total)
            }
        }
    }
}

private data class WeightXAxisTick(
    val label: String,
    val dayFraction: Float
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightLossScreen(
    viewModel: WeightLossViewModel,
    onOpenBmiOverview: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val snackbarHostState = remember { SnackbarHostState() }

    var showNewWeighInDialog by remember { mutableStateOf(false) }
    var weighInBeingEdited by remember { mutableStateOf<WeighInEntity?>(null) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    if (showNewWeighInDialog) {
        WeighInDialog(
            existingProfile = state.settings.userProfile,
            isImperial = isImperial,
            timeFormat = state.settings.timeFormat,
            dateFormat = state.settings.dateFormat,
            isSystem24Hour = isSystem24Hour,
            initialDate = state.today,
            onDismiss = { showNewWeighInDialog = false },
            onSave = { weightKg, date, minutes, updatedProfile ->
                showNewWeighInDialog = false
                viewModel.saveWeighIn(null, weightKg, date, minutes, updatedProfile)
            }
        )
    }

    weighInBeingEdited?.let { target ->
        WeighInDialog(
            initialWeighIn = target,
            existingProfile = state.settings.userProfile,
            isImperial = isImperial,
            timeFormat = state.settings.timeFormat,
            dateFormat = state.settings.dateFormat,
            isSystem24Hour = isSystem24Hour,
            onDismiss = { weighInBeingEdited = null },
            onDelete = { id ->
                weighInBeingEdited = null
                viewModel.deleteWeighIn(id)
            },
            onSave = { weightKg, date, minutes, updatedProfile ->
                weighInBeingEdited = null
                viewModel.saveWeighIn(target.id, weightKg, date, minutes, updatedProfile)
            }
        )
    }

    val periodLabel = DateTimeFormatters.formatPeriodLabel(
        mode = state.periodMode,
        periodStart = state.periodStart,
        periodEnd = state.periodEnd,
        datePreference = state.settings.dateFormat,
        context = context
    )
    val isCurrentPeriod = TimePeriodRange.isCurrentPeriod(
        state.periodMode,
        state.anchorDate,
        state.today,
        state.firstDayOfWeek
    )

    val headerActions: @Composable () -> Unit = {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!isCurrentPeriod) {
                ReturnToCurrentPeriodButton(
                    periodMode = state.periodMode,
                    onClick = viewModel::jumpToCurrentPeriod
                )
            }
            FilledTonalButton(
                onClick = { showNewWeighInDialog = true },
                modifier = Modifier.height(44.dp),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Icon(
                    Icons.Default.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_weigh_in), maxLines = 1, softWrap = false)
            }
        }
    }

    val contentBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        Box(modifier = bodyModifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (onBack == null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.weight_loss_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            headerActions()
                        }
                    }
                }

                // Remaining Weight / Goal Card
                item {
                    val latestWeight = state.latestWeighInOverall
                    val desiredKg = state.settings.userProfile.desiredWeightKg
                    val heightCm = state.settings.userProfile.heightCm

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenBmiOverview)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Top row: Current Weight label only
                            Text(
                                text = stringResource(R.string.widget_current_weight),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            // Main row: full width for icon, actual weight + BMI, and timestamp
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MonitorWeight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    val currentWeightDisplay = latestWeight?.let {
                                        val weightText = UnitConverter.formatWeight(context, it.weightKg, isImperial)
                                        val bmiText = UnitConverter.formatBmi(context, it.weightKg, heightCm)
                                        if (bmiText != null) "$weightText \u00B7 $bmiText" else weightText
                                    } ?: stringResource(R.string.widget_no_weighin_yet)
                                    AutoFitSingleLineText(
                                        text = currentWeightDisplay,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        minScale = 0.65f
                                    )
                                    if (latestWeight != null) {
                                        Text(
                                            text = DateTimeFormatters.formatDateTime(
                                                dateIso = latestWeight.dateIso,
                                                minutesOfDay = latestWeight.minutesOfDay,
                                                datePreference = state.settings.dateFormat,
                                                timePreference = state.settings.timeFormat,
                                                isSystem24Hour = isSystem24Hour,
                                                context = context
                                            ),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (desiredKg != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (latestWeight != null) {
                                        val isGoalReached = UnitConverter.isGoalReached(latestWeight.weightKg, desiredKg)
                                        val remainingText = UnitConverter.formatRemainingWeight(
                                            context = context,
                                            currentKg = latestWeight.weightKg,
                                            desiredKg = desiredKg,
                                            isImperial = isImperial
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            AutoFitSingleLineText(
                                                text = remainingText,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                minScale = 0.6f,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (!isGoalReached) {
                                                AutoFitSingleLineText(
                                                    text = stringResource(
                                                        R.string.weight_desired_inline,
                                                        UnitConverter.formatWeight(context, desiredKg, isImperial)
                                                    ),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                                    textAlign = TextAlign.End,
                                                    minScale = 0.65f
                                                )
                                            }
                                        }
                                    } else {
                                        Text(
                                            text = stringResource(
                                                R.string.home_goal_format,
                                                UnitConverter.formatWeight(context, desiredKg, isImperial)
                                            ),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            if (state.isAutoTargetsUpdating) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.weight_updating_ai_targets),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                // Period Mode Selector (Week | Month | Year)
                item {
                    PeriodModeSelector(
                        selectedMode = state.periodMode,
                        onSelectMode = viewModel::setPeriodMode
                    )
                }

                // Period Navigation Bar
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = viewModel::previousPeriod) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                    contentDescription = stringResource(R.string.calendar_prev_month)
                                )
                            }
                            AutoFitSingleLineText(
                                text = periodLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                minScale = 0.72f,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = viewModel::nextPeriod) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = stringResource(R.string.calendar_next_month)
                                )
                            }
                        }
                    }
                }

                // Weight Trend Graph (Week / Month / Year)
                item {
                    WeightGraphCard(
                        periodMode = state.periodMode,
                        periodStart = state.periodStart,
                        periodEnd = state.periodEnd,
                        points = state.dailyChartPoints,
                        prevEdgePoint = state.previousPeriodEdgePoint,
                        nextEdgePoint = state.nextPeriodEdgePoint,
                        desiredWeightKg = state.settings.userProfile.desiredWeightKg,
                        isImperial = isImperial,
                        dateFormat = state.settings.dateFormat,
                        savedZoom = state.savedZoomForCurrentMode,
                        savedPanFraction = state.savedPanFractionForCurrentMode,
                        onViewportCommitted = viewModel::setWeightViewport
                    )
                }

                // Weight Progress Stats Card (Replaces Nutrition Averages moved to Calendar)
                item {
                    WeightProgressStatsCard(
                        periodMode = state.periodMode,
                        weighInCount = state.periodWeighInCount,
                        avgDailyLossKg = state.avgDailyLossKg,
                        periodLossKg = state.periodLossKg,
                        sinceStartLossKg = state.sinceStartLossKg,
                        isImperial = isImperial
                    )
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.weight_weighins_month, periodLabel),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.periodWeighInsDesc.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.weight_tap_to_edit),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (state.periodWeighInsDesc.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.weight_none_in_month, periodLabel),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(16.dp)
                            )
                        }
                    }
                } else {
                    items(state.periodWeighInsDesc, key = { it.id }) { item ->
                        val dateStr = DateTimeFormatters.formatDate(item.dateIso, state.settings.dateFormat, context)
                        val timeStr = DateTimeFormatters.formatTime(
                            item.minutesOfDay,
                            state.settings.timeFormat,
                            isSystem24Hour,
                            context
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { weighInBeingEdited = item }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = dateStr,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = timeStr,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val rowBmi = UnitConverter.formatBmi(context, item.weightKg, state.settings.userProfile.heightCm)
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = UnitConverter.formatWeight(context, item.weightKg, isImperial),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (rowBmi != null) {
                                        Text(
                                            text = rowBmi,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
            )
        }
    }

    if (onBack != null) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            topBar = {
                TopAppBar(
                    title = {
                        AutoFitSingleLineText(
                            text = stringResource(R.string.weight_loss_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            minScale = 0.72f
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    actions = {
                        Box(modifier = Modifier.padding(end = 12.dp)) {
                            headerActions()
                        }
                    }
                )
            }
        ) { innerPadding ->
            contentBody(Modifier.padding(innerPadding))
        }
    } else {
        contentBody(modifier)
    }
}

@Composable
private fun WeightProgressStatsCard(
    periodMode: TimePeriodMode,
    weighInCount: Int,
    avgDailyLossKg: Double?,
    periodLossKg: Double?,
    sinceStartLossKg: Double?,
    isImperial: Boolean
) {
    val context = LocalContext.current
    val titleRes = when (periodMode) {
        TimePeriodMode.WEEK -> R.string.weight_weekly_progress
        TimePeriodMode.MONTH -> R.string.weight_monthly_progress
        TimePeriodMode.YEAR -> R.string.weight_yearly_progress
    }
    val periodLossLabelRes = when (periodMode) {
        TimePeriodMode.WEEK -> R.string.calendar_this_week
        TimePeriodMode.MONTH -> R.string.calendar_this_month
        TimePeriodMode.YEAR -> R.string.calendar_this_year
    }

    @Composable
    fun deltaColor(lossKg: Double?, threshold: Double): androidx.compose.ui.graphics.Color {
        if (lossKg == null) return MaterialTheme.colorScheme.onSurfaceVariant
        val displayDelta = UnitConverter.kgToDisplayWeight(lossKg, isImperial)
        return when {
            displayDelta >= threshold -> EnergyBarGreen
            displayDelta <= -threshold -> EnergyBarRed
            else -> MaterialTheme.colorScheme.onSurface
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(titleRes),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = pluralStringResource(
                        R.plurals.weighins_count,
                        weighInCount,
                        weighInCount
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PeriodStatChip(
                    label = stringResource(R.string.weight_stat_avg_per_day),
                    value = avgDailyLossKg?.let {
                        UnitConverter.formatWeightLossDelta(context, it, isImperial, perDay = true)
                    } ?: "--",
                    valueColor = deltaColor(avgDailyLossKg, threshold = 0.001),
                    modifier = Modifier.weight(1f)
                )
                PeriodStatChip(
                    label = stringResource(periodLossLabelRes),
                    value = periodLossKg?.let {
                        UnitConverter.formatWeightLossDelta(context, it, isImperial, perDay = false)
                    } ?: "--",
                    valueColor = deltaColor(periodLossKg, threshold = 0.005),
                    modifier = Modifier.weight(1f)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_stat_since_start),
                    value = sinceStartLossKg?.let {
                        UnitConverter.formatWeightLossDelta(context, it, isImperial, perDay = false)
                    } ?: "--",
                    valueColor = deltaColor(sinceStartLossKg, threshold = 0.005),
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun WeightGraphCard(
    periodMode: TimePeriodMode,
    periodStart: LocalDate,
    periodEnd: LocalDate,
    points: List<DailyWeightPoint>,
    prevEdgePoint: DailyWeightPoint?,
    nextEdgePoint: DailyWeightPoint?,
    desiredWeightKg: Double?,
    isImperial: Boolean,
    dateFormat: DateFormatPreference,
    savedZoom: Float,
    savedPanFraction: Float,
    onViewportCommitted: (zoom: Float, panFraction: Float) -> Unit
) {
    val context = LocalContext.current
    var selectedPoint by remember(periodMode, periodStart, points) { mutableStateOf(points.lastOrNull()) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val goalColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    var zoomScale by remember(periodMode) { mutableFloatStateOf(savedZoom.coerceIn(1f, 4f)) }
    var panFraction by remember(periodMode) { mutableFloatStateOf(savedPanFraction.coerceIn(0f, 1f)) }
    var isInteracting by remember { mutableStateOf(false) }
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(periodMode, savedZoom, savedPanFraction) {
        val clampedZoom = savedZoom.coerceIn(1f, 4f)
        val clampedPan = if (clampedZoom <= 1.01f) 0f else savedPanFraction.coerceIn(0f, 1f)
        if (!isInteracting) {
            if (abs(zoomScale - clampedZoom) > 0.01f) {
                zoomScale = clampedZoom
            }
            if (abs(panFraction - clampedPan) > 0.002f) {
                panFraction = clampedPan
            }
        }
    }

    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestPanFraction by rememberUpdatedState(panFraction)
    val latestCanvasWidthPx by rememberUpdatedState(canvasWidthPx)
    val latestIsRtl by rememberUpdatedState(isRtl)
    val latestOnViewportCommitted by rememberUpdatedState(onViewportCommitted)

    fun applyZoom(targetScale: Float, anchorFraction: Float = 0.5f) {
        val currentScale = zoomScale
        val newScale = targetScale.coerceIn(1f, 4f)
        val width = canvasWidthPx
        val newPanFraction = if (newScale <= 1.01f) {
            0f
        } else if (width > 0f && currentScale > 0f) {
            val currentMaxPan = ((currentScale - 1f) * width).coerceAtLeast(0f)
            val currentPanPx = panFraction * currentMaxPan
            val anchorX = width * anchorFraction
            val virtualAnchor = (anchorX + currentPanPx) / currentScale
            val newMaxPan = ((newScale - 1f) * width).coerceAtLeast(0.0001f)
            val newPanPx = (virtualAnchor * newScale - anchorX).coerceIn(0f, newMaxPan)
            (newPanPx / newMaxPan).coerceIn(0f, 1f)
        } else {
            panFraction.coerceIn(0f, 1f)
        }
        zoomScale = newScale
        panFraction = newPanFraction
        onViewportCommitted(newScale, newPanFraction)
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.weight_trend_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                selectedPoint?.let { sel ->
                    val dStr = DateTimeFormatters.formatDate(sel.date, dateFormat, context)
                    val wStr = UnitConverter.formatWeight(context, sel.weighIn.weightKg, isImperial)
                    Text(
                        text = "$dStr: $wStr",
                        style = MaterialTheme.typography.labelMedium,
                        color = primaryColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            val hasCrossPeriodLine = prevEdgePoint != null && nextEdgePoint != null
            if (points.isEmpty() && !hasCrossPeriodLine) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.weight_no_entries_plot),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val totalSpanDays = ChronoUnit.DAYS.between(periodStart, periodEnd).toInt().coerceAtLeast(1)
                val connectedPoints = buildList {
                    prevEdgePoint?.let(::add)
                    addAll(points)
                    nextEdgePoint?.let(::add)
                }
                val visibleEdgeValues = buildList {
                    if (prevEdgePoint != null) {
                        val target = points.firstOrNull() ?: nextEdgePoint
                        if (target != null) {
                            val totalDays = ChronoUnit.DAYS.between(prevEdgePoint.date, target.date).toDouble()
                            val startDays = ChronoUnit.DAYS.between(prevEdgePoint.date, periodStart).toDouble()
                            val t = if (totalDays > 0.0) (startDays / totalDays).coerceIn(0.0, 1.0) else 0.0
                            val wPrev = UnitConverter.kgToDisplayWeight(prevEdgePoint.weighIn.weightKg, isImperial)
                            val wTarget = UnitConverter.kgToDisplayWeight(target.weighIn.weightKg, isImperial)
                            add(wPrev + t * (wTarget - wPrev))
                        }
                    }
                    if (nextEdgePoint != null) {
                        val source = points.lastOrNull() ?: prevEdgePoint
                        if (source != null) {
                            val totalDays = ChronoUnit.DAYS.between(source.date, nextEdgePoint.date).toDouble()
                            val endDays = ChronoUnit.DAYS.between(source.date, periodEnd).toDouble()
                            val t = if (totalDays > 0.0) (endDays / totalDays).coerceIn(0.0, 1.0) else 0.0
                            val wSource = UnitConverter.kgToDisplayWeight(source.weighIn.weightKg, isImperial)
                            val wNext = UnitConverter.kgToDisplayWeight(nextEdgePoint.weighIn.weightKg, isImperial)
                            add(wSource + t * (wNext - wSource))
                        }
                    }
                }
                val pointDisplayValues = points.map {
                    UnitConverter.kgToDisplayWeight(it.weighIn.weightKg, isImperial)
                }
                val desiredDisplay = desiredWeightKg?.let {
                    UnitConverter.kgToDisplayWeight(it, isImperial)
                }
                val allValues = computeVisibleAxisValues(
                    pointDisplayWeights = pointDisplayValues,
                    edgeDisplayWeights = visibleEdgeValues,
                    desiredDisplayWeight = desiredDisplay
                )
                val rawMin = allValues.minOrNull() ?: 0.0
                val rawMax = allValues.maxOrNull() ?: 100.0
                val axisScale = computeWeightAxisScale(rawMin, rawMax, isImperial)
                val minVal = axisScale.minVal
                val maxVal = axisScale.maxVal
                val valRange = (maxVal - minVal).coerceAtLeast(0.1)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = { applyZoom(zoomScale - 0.5f) },
                            enabled = zoomScale > 1.01f,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomOut,
                                contentDescription = stringResource(R.string.weight_zoom_out_desc),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        val zoomLabel = "${UnitConverter.formatDecimal(zoomScale.toDouble(), 1)}x"
                        OutlinedButton(
                            onClick = {
                                zoomScale = 1f
                                panFraction = 0f
                                onViewportCommitted(1f, 0f)
                            },
                            enabled = zoomScale > 1.01f,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(
                                text = zoomLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        IconButton(
                            onClick = { applyZoom(zoomScale + 0.5f) },
                            enabled = zoomScale < 3.99f,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ZoomIn,
                                contentDescription = stringResource(R.string.weight_zoom_in_desc),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                val xPlotInsetPx = with(LocalDensity.current) { 14.dp.toPx() }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .width(44.dp)
                            .height(170.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        axisScale.ticksDescending.forEach { tick ->
                            Text(
                                text = UnitConverter.formatDecimal(tick, 0),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(170.dp)
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                            .onSizeChanged { sz ->
                                val plotW = (sz.width.toFloat() - 2f * xPlotInsetPx).coerceAtLeast(1f)
                                canvasWidthPx = plotW
                            }
                            .pointerInput(points, periodStart, periodEnd, xPlotInsetPx) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val downPos = firstDown.position
                                    var didDragOrPinch = false
                                    var didPinch = false
                                    var horizontalPanLocked = false
                                    var totalDx = 0f
                                    var totalDy = 0f

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break

                                        if (pressed.size >= 2) {
                                            didDragOrPinch = true
                                            didPinch = true
                                            isInteracting = true
                                            val zoomChange = event.calculateZoom()
                                            val panChange = event.calculatePan()
                                            val plotW = (size.width.toFloat() - 2f * xPlotInsetPx).coerceAtLeast(1f)
                                            val curZoom = latestZoomScale
                                            val curMaxPan = ((curZoom - 1f) * plotW).coerceAtLeast(0f)
                                            val curPan = latestPanFraction * curMaxPan
                                            if (plotW > 0f) {
                                                val centroidX = (pressed.map { it.position.x }.average().toFloat() - xPlotInsetPx)
                                                    .coerceIn(0f, plotW)
                                                val anchorLinear = if (latestIsRtl) plotW - centroidX else centroidX
                                                val signedPanDelta = if (latestIsRtl) panChange.x else -panChange.x
                                                val newZoom = (curZoom * zoomChange).coerceIn(1f, 4f)
                                                val virtualAnchor = (anchorLinear + curPan) / curZoom
                                                val newMaxPan = ((newZoom - 1f) * plotW).coerceAtLeast(0f)
                                                val newPanFraction = if (newMaxPan > 0f) {
                                                    val newPan = (virtualAnchor * newZoom - anchorLinear + signedPanDelta)
                                                        .coerceIn(0f, newMaxPan)
                                                    (newPan / newMaxPan).coerceIn(0f, 1f)
                                                } else {
                                                    0f
                                                }
                                                zoomScale = newZoom
                                                panFraction = newPanFraction
                                            }
                                            event.changes.forEach { change ->
                                                if (change.positionChanged()) change.consume()
                                            }
                                        } else {
                                            val change = pressed.first()
                                            val prevPos = change.previousPosition
                                            val delta = change.position - prevPos
                                            totalDx += delta.x
                                            totalDy += delta.y

                                            if (!horizontalPanLocked &&
                                                (abs(totalDx) > touchSlop || abs(totalDy) > touchSlop)
                                            ) {
                                                didDragOrPinch = true
                                                if (latestZoomScale > 1.01f && abs(totalDx) > abs(totalDy)) {
                                                    horizontalPanLocked = true
                                                    isInteracting = true
                                                }
                                            }

                                            if (horizontalPanLocked) {
                                                val plotW = (size.width.toFloat() - 2f * xPlotInsetPx).coerceAtLeast(1f)
                                                val maxPan = ((latestZoomScale - 1f) * plotW).coerceAtLeast(0f)
                                                if (maxPan > 0f) {
                                                    val curPan = latestPanFraction * maxPan
                                                    val signedDelta = if (latestIsRtl) delta.x else -delta.x
                                                    val newPan = (curPan + signedDelta).coerceIn(0f, maxPan)
                                                    panFraction = (newPan / maxPan).coerceIn(0f, 1f)
                                                } else {
                                                    panFraction = 0f
                                                }
                                                if (change.positionChanged()) change.consume()
                                            }
                                        }
                                    }

                                    if (didPinch || horizontalPanLocked) {
                                        isInteracting = false
                                        latestOnViewportCommitted(latestZoomScale, latestPanFraction)
                                    }

                                    if (!didDragOrPinch && size.width > 0) {
                                        val plotW = (size.width.toFloat() - 2f * xPlotInsetPx).coerceAtLeast(1f)
                                        val scaledW = plotW * latestZoomScale
                                        val maxPan = (scaledW - plotW).coerceAtLeast(0f)
                                        val effectivePanPx = latestPanFraction * maxPan
                                        val localX = (downPos.x - xPlotInsetPx).coerceIn(0f, plotW)
                                        val tapLinearX = if (latestIsRtl) plotW - localX else localX
                                        val virtualX = tapLinearX + effectivePanPx
                                        val clickedDayOffset = (virtualX / scaledW) * totalSpanDays.toFloat()
                                        val closest = points.minByOrNull { pt ->
                                            val offset = ChronoUnit.DAYS.between(periodStart, pt.date).toFloat()
                                            abs(offset - clickedDayOffset)
                                        }
                                        if (closest != null) {
                                            selectedPoint = closest
                                        }
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val plotW = (w - 2f * xPlotInsetPx).coerceAtLeast(1f)
                        val scaledW = plotW * zoomScale
                        val maxPan = (scaledW - plotW).coerceAtLeast(0f)
                        val effectivePan = (panFraction * maxPan).coerceIn(0f, maxPan)

                        // Horizontal gridlines matching Y-axis ticks
                        val intervals = (axisScale.ticksDescending.size - 1).coerceAtLeast(1)
                        for (i in 0..intervals) {
                            val y = h * (i.toFloat() / intervals.toFloat())
                            drawLine(
                                color = gridColor,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = 1.dp.toPx()
                            )
                        }

                        // Dashed desired weight reference line
                        if (desiredDisplay != null) {
                            val goalY = (h - ((desiredDisplay - minVal) / valRange).toFloat() * h)
                                .coerceIn(0f, h)
                            drawLine(
                                color = goalColor.copy(alpha = 0.85f),
                                start = Offset(0f, goalY),
                                end = Offset(w, goalY),
                                strokeWidth = 1.8.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                            )
                        }

                        val pointOffsets = points.map { pt ->
                            val displayVal = UnitConverter.kgToDisplayWeight(pt.weighIn.weightKg, isImperial)
                            val dayOffset = ChronoUnit.DAYS.between(periodStart, pt.date).toFloat()
                            val dayFrac = dayOffset / totalSpanDays.toFloat()
                            val x = xPlotInsetPx + dayFractionToX(dayFrac, plotW, zoomScale, effectivePan, isRtl)
                            val y = (h - ((displayVal - minVal) / valRange).toFloat() * h).coerceIn(0f, h)
                            pt to Offset(x, y)
                        }

                        if (connectedPoints.size >= 2) {
                            val lineOffsets = connectedPoints.map { pt ->
                                val displayVal = UnitConverter.kgToDisplayWeight(pt.weighIn.weightKg, isImperial)
                                val daysFromStart = ChronoUnit.DAYS.between(periodStart, pt.date).toFloat()
                                val dayFrac = daysFromStart / totalSpanDays.toFloat()
                                val x = xPlotInsetPx + dayFractionToX(dayFrac, plotW, zoomScale, effectivePan, isRtl)
                                // Unclamped Y so neighbor-period edge lines keep their exact slope when clipped
                                val y = h - ((displayVal - minVal) / valRange).toFloat() * h
                                Offset(x, y)
                            }
                            val linePath = Path().apply {
                                moveTo(lineOffsets.first().x, lineOffsets.first().y)
                                for (i in 1 until lineOffsets.size) {
                                    lineTo(lineOffsets[i].x, lineOffsets[i].y)
                                }
                            }
                            clipRect(left = 0f, top = 0f, right = w, bottom = h) {
                                drawPath(
                                    path = linePath,
                                    color = primaryColor,
                                    style = Stroke(
                                        width = 2.8.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                        }

                        val dotPad = 8.dp.toPx()
                        clipRect(left = -dotPad, top = -10.dp.toPx(), right = w + dotPad, bottom = h + 10.dp.toPx()) {
                            pointOffsets.forEach { (pt, center) ->
                                if (center.x in -1f..(w + 1f)) {
                                    val isSelected = selectedPoint?.date == pt.date
                                    val outerRadius = if (isSelected) 6.5.dp.toPx() else 4.5.dp.toPx()
                                    drawCircle(
                                        color = primaryColor,
                                        radius = outerRadius,
                                        center = center
                                    )
                                    drawCircle(
                                        color = surfaceColor,
                                        radius = outerRadius * 0.45f,
                                        center = center
                                    )
                                }
                            }
                        }
                    }
                }

                // Exact canvas-aligned X-axis ticks (automatically flipped in RTL via dayFractionToX)
                val xTicks = remember(periodMode, periodStart, periodEnd, totalSpanDays, zoomScale, context) {
                    when (periodMode) {
                        TimePeriodMode.WEEK -> {
                            (0..totalSpanDays).map { offset ->
                                WeightXAxisTick(
                                    label = DateTimeFormatters.formatCompactWeekday(
                                        periodStart.plusDays(offset.toLong()).dayOfWeek,
                                        context
                                    ),
                                    dayFraction = offset.toFloat() / totalSpanDays.toFloat()
                                )
                            }
                        }
                        TimePeriodMode.MONTH -> {
                            val daysInMonth = periodStart.lengthOfMonth()
                            computeMonthXAxisTicks(daysInMonth, zoomScale).map { day ->
                                WeightXAxisTick(
                                    label = day.toString(),
                                    dayFraction = (day - 1).toFloat() / totalSpanDays.toFloat()
                                )
                            }
                        }
                        TimePeriodMode.YEAR -> {
                            val year = periodStart.year
                            (1..12).map { monthNum ->
                                val midMonthDate = LocalDate.of(year, monthNum, 15)
                                val offset = ChronoUnit.DAYS.between(periodStart, midMonthDate).toFloat()
                                WeightXAxisTick(
                                    label = monthNum.toString(),
                                    dayFraction = (offset / totalSpanDays.toFloat()).coerceIn(0f, 1f)
                                )
                            }
                        }
                    }
                }

                val maxPanForLabels = ((zoomScale - 1f) * latestCanvasWidthPx).coerceAtLeast(0f)
                val effectivePanForLabels = (panFraction * maxPanForLabels).coerceIn(0f, maxPanForLabels)
                Layout(
                    content = {
                        xTicks.forEach { tick ->
                            Text(
                                text = tick.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 50.dp, end = 6.dp)
                ) { measurables, constraints ->
                    val totalW = constraints.maxWidth.toFloat()
                    val plotW = (totalW - 2f * xPlotInsetPx).coerceAtLeast(1f)
                    val childConstraints = Constraints()
                    val placeables = measurables.map { it.measure(childConstraints) }
                    val maxHeight = placeables.maxOfOrNull { it.height } ?: 0
                    layout(constraints.maxWidth, maxHeight) {
                        placeables.forEachIndexed { idx, placeable ->
                            val rawX = xPlotInsetPx + dayFractionToX(
                                dayFraction = xTicks[idx].dayFraction,
                                w = plotW,
                                zoom = zoomScale,
                                pan = effectivePanForLabels,
                                rtl = isRtl
                            )
                            if (rawX in -8f..(totalW + 8f)) {
                                val xPos = (rawX - placeable.width / 2f)
                                    .roundToInt()
                                    .coerceIn(0, (constraints.maxWidth - placeable.width).coerceAtLeast(0))
                                placeable.place(x = xPos, y = 0)
                            }
                        }
                    }
                }

                if (desiredWeightKg != null) {
                    Text(
                        text = stringResource(
                            R.string.weight_dashed_desired,
                            UnitConverter.formatWeight(context, desiredWeightKg, isImperial)
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = goalColor
                    )
                }
            }
        }
    }
}
