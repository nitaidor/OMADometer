package com.omadometer.app.ui.weight

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.ui.components.deficitStatusColor
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.WeighInDialog
import com.omadometer.app.util.DateTimeFormatters
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeightLossScreen(
    viewModel: WeightLossViewModel,
    onOpenSettings: () -> Unit,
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

    val monthLabel = DateTimeFormatters.formatMonthYear(state.displayedMonth, context)
    val isCurrentMonth = state.displayedMonth == YearMonth.from(state.today)

    val contentBody: @Composable (Modifier) -> Unit = { bodyModifier ->
        Box(modifier = bodyModifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (onBack == null) Arrangement.SpaceBetween else Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onBack == null) {
                            Text(
                                text = stringResource(R.string.weight_loss_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isCurrentMonth) {
                            OutlinedButton(
                                onClick = viewModel::jumpToCurrentMonth,
                                modifier = Modifier.height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.primary
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.weight_return_current_month),
                                    style = MaterialTheme.typography.labelMedium,
                                    lineHeight = 13.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2
                                )
                            }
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
                        .clickable(onClick = onOpenSettings)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MonitorWeight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Column {
                                    Text(
                                        text = stringResource(R.string.widget_current_weight),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val currentWeightDisplay = latestWeight?.let {
                                        val weightText = UnitConverter.formatWeight(context, it.weightKg, isImperial)
                                        val bmiText = UnitConverter.formatBmi(context, it.weightKg, heightCm)
                                        if (bmiText != null) "$weightText \u00B7 $bmiText" else weightText
                                    } ?: stringResource(R.string.widget_no_weighin_yet)
                                    var currentWeightScale by remember(currentWeightDisplay) {
                                        mutableFloatStateOf(1f)
                                    }
                                    Text(
                                        text = currentWeightDisplay,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = MaterialTheme.typography.titleLarge.fontSize * currentWeightScale,
                                        maxLines = 1,
                                        softWrap = false,
                                        onTextLayout = { result ->
                                            if (result.didOverflowWidth && currentWeightScale > 0.65f) {
                                                currentWeightScale = (currentWeightScale * 0.92f).coerceAtLeast(0.65f)
                                            }
                                        }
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

                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = stringResource(R.string.widget_desired_weight),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = desiredKg?.let {
                                        UnitConverter.formatWeight(context, it, isImperial)
                                    } ?: stringResource(R.string.widget_tap_to_set),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (desiredKg != null) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    }
                                )
                            }
                        }

                        if (latestWeight != null && desiredKg != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = UnitConverter.formatRemainingWeight(
                                        context = context,
                                        currentKg = latestWeight.weightKg,
                                        desiredKg = desiredKg,
                                        isImperial = isImperial
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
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

            // Month Selector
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
                        IconButton(onClick = viewModel::previousMonth) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = stringResource(R.string.calendar_prev_month)
                            )
                        }
                        Text(
                            text = monthLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        IconButton(onClick = viewModel::nextMonth) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = stringResource(R.string.calendar_next_month)
                            )
                        }
                    }
                }
            }

            // Monthly Weight Graph
            item {
                MonthlyWeightGraphCard(
                    month = state.displayedMonth,
                    points = state.dailyChartPoints,
                    prevEdgePoint = state.previousMonthEdgePoint,
                    nextEdgePoint = state.nextMonthEdgePoint,
                    desiredWeightKg = state.settings.userProfile.desiredWeightKg,
                    isImperial = isImperial,
                    dateFormat = state.settings.dateFormat
                )
            }

            // Monthly Averages Card (Moved from CalendarScreen)
            item {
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
                                text = stringResource(R.string.weight_monthly_averages),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = pluralStringResource(
                                    R.plurals.logged_days_count,
                                    state.loggedDaysCount,
                                    state.loggedDaysCount
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MonthStatChip(
                                label = stringResource(R.string.weight_avg_eaten),
                                value = stringResource(
                                    R.string.metric_calories_value,
                                    PortionRatioEngine.formatCalories(state.avgCaloriesEaten)
                                ),
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            MonthStatChip(
                                label = stringResource(R.string.weight_avg_activity),
                                value = stringResource(
                                    R.string.metric_calories_value,
                                    PortionRatioEngine.formatCalories(state.avgActivityCalories)
                                ),
                                valueColor = BurnAccent,
                                modifier = Modifier.weight(1f)
                            )
                            val avgDeficit = state.avgDailyDeficit
                            MonthStatChip(
                                label = stringResource(R.string.weight_avg_deficit),
                                value = if (avgDeficit != null) {
                                    EnergyBalanceCalculator.formatActualDeficit(context, avgDeficit)
                                } else {
                                    "--"
                                },
                                valueColor = if (avgDeficit != null) {
                                    deficitStatusColor(EnergyBalanceCalculator.statusFromAverageDeficit(avgDeficit))
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.weight_weighins_month, monthLabel),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.monthWeighInsDesc.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.weight_tap_to_edit),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.monthWeighInsDesc.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.weight_none_in_month, monthLabel),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(state.monthWeighInsDesc, key = { it.id }) { item ->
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
                    title = { Text(stringResource(R.string.weight_loss_title)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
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
private fun MonthStatChip(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun MonthlyWeightGraphCard(
    month: YearMonth,
    points: List<DailyWeightPoint>,
    prevEdgePoint: DailyWeightPoint?,
    nextEdgePoint: DailyWeightPoint?,
    desiredWeightKg: Double?,
    isImperial: Boolean,
    dateFormat: com.omadometer.app.domain.model.DateFormatPreference
) {
    val context = LocalContext.current
    var selectedPoint by remember(month, points) { mutableStateOf(points.lastOrNull()) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val goalColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var zoomScale by remember(month) { mutableFloatStateOf(1f) }
    var panOffsetPx by remember(month) { mutableFloatStateOf(0f) }
    var canvasWidthPx by remember { mutableFloatStateOf(0f) }
    val latestZoomScale by rememberUpdatedState(zoomScale)
    val latestPanOffsetPx by rememberUpdatedState(panOffsetPx)
    val latestCanvasWidthPx by rememberUpdatedState(canvasWidthPx)
    val latestIsRtl by rememberUpdatedState(isRtl)

    fun applyZoom(targetScale: Float, anchorFraction: Float = 0.5f) {
        val currentScale = zoomScale
        val newScale = targetScale.coerceIn(1f, 4f)
        val width = canvasWidthPx
        if (width > 0f && currentScale > 0f) {
            val anchorX = width * anchorFraction
            val virtualAnchor = (anchorX + panOffsetPx) / currentScale
            val maxPan = ((newScale - 1f) * width).coerceAtLeast(0f)
            panOffsetPx = (virtualAnchor * newScale - anchorX).coerceIn(0f, maxPan)
        } else {
            panOffsetPx = 0f
        }
        zoomScale = newScale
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

            val hasCrossMonthLine = prevEdgePoint != null && nextEdgePoint != null
            if (points.isEmpty() && !hasCrossMonthLine) {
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
                val monthStart = month.atDay(1)
                val monthEnd = month.atEndOfMonth()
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
                            val startDays = ChronoUnit.DAYS.between(prevEdgePoint.date, monthStart).toDouble()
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
                            val endDays = ChronoUnit.DAYS.between(source.date, monthEnd).toDouble()
                            val t = if (totalDays > 0.0) (endDays / totalDays).coerceIn(0.0, 1.0) else 0.0
                            val wSource = UnitConverter.kgToDisplayWeight(source.weighIn.weightKg, isImperial)
                            val wNext = UnitConverter.kgToDisplayWeight(nextEdgePoint.weighIn.weightKg, isImperial)
                            add(wSource + t * (wNext - wSource))
                        }
                    }
                }
                val displayValues = points.map {
                    UnitConverter.kgToDisplayWeight(it.weighIn.weightKg, isImperial)
                } + visibleEdgeValues
                val desiredDisplay = desiredWeightKg?.let {
                    UnitConverter.kgToDisplayWeight(it, isImperial)
                }
                val allValues = if (desiredDisplay != null) displayValues + desiredDisplay else displayValues
                val rawMin = allValues.minOrNull() ?: 0.0
                val rawMax = allValues.maxOrNull() ?: 100.0
                val axisScale = computeWeightAxisScale(rawMin, rawMax, isImperial)
                val minVal = axisScale.minVal
                val maxVal = axisScale.maxVal
                val valRange = (maxVal - minVal).coerceAtLeast(0.1)
                val daysInMonth = month.lengthOfMonth().coerceAtLeast(28)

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
                                panOffsetPx = 0f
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
                                canvasWidthPx = sz.width.toFloat()
                                val maxPan = ((zoomScale - 1f) * canvasWidthPx).coerceAtLeast(0f)
                                if (panOffsetPx > maxPan) {
                                    panOffsetPx = maxPan
                                }
                            }
                            .pointerInput(points, daysInMonth) {
                                val touchSlop = viewConfiguration.touchSlop
                                awaitEachGesture {
                                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                                    val downPos = firstDown.position
                                    var didDragOrPinch = false
                                    var horizontalPanLocked = false
                                    var totalDx = 0f
                                    var totalDy = 0f

                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val pressed = event.changes.filter { it.pressed }
                                        if (pressed.isEmpty()) break

                                        if (pressed.size >= 2) {
                                            didDragOrPinch = true
                                            val zoomChange = event.calculateZoom()
                                            val panChange = event.calculatePan()
                                            val width = size.width.toFloat()
                                            val curZoom = latestZoomScale
                                            val curPan = latestPanOffsetPx
                                            if (width > 0f) {
                                                val centroidX = pressed.map { it.position.x }.average().toFloat()
                                                val anchorLinear = if (latestIsRtl) width - centroidX else centroidX
                                                val signedPanDelta = if (latestIsRtl) panChange.x else -panChange.x
                                                val newZoom = (curZoom * zoomChange).coerceIn(1f, 4f)
                                                val virtualAnchor = (anchorLinear + curPan) / curZoom
                                                val maxPan = ((newZoom - 1f) * width).coerceAtLeast(0f)
                                                val newPan = (virtualAnchor * newZoom - anchorLinear + signedPanDelta)
                                                    .coerceIn(0f, maxPan)
                                                zoomScale = newZoom
                                                panOffsetPx = newPan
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
                                                }
                                            }

                                            if (horizontalPanLocked) {
                                                val width = size.width.toFloat()
                                                val maxPan = ((latestZoomScale - 1f) * width).coerceAtLeast(0f)
                                                val signedDelta = if (latestIsRtl) delta.x else -delta.x
                                                panOffsetPx = (latestPanOffsetPx + signedDelta).coerceIn(0f, maxPan)
                                                if (change.positionChanged()) change.consume()
                                            }
                                        }
                                    }

                                    if (!didDragOrPinch && size.width > 0) {
                                        val scaledW = size.width.toFloat() * latestZoomScale
                                        val tapLinearX = if (latestIsRtl) size.width.toFloat() - downPos.x else downPos.x
                                        val virtualX = tapLinearX + latestPanOffsetPx
                                        val clickedDay =
                                            1f + (virtualX / scaledW) * (daysInMonth - 1).toFloat()
                                        val closest = points.minByOrNull { abs(it.dayOfMonth - clickedDay) }
                                        if (closest != null) {
                                            selectedPoint = closest
                                        }
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height
                        val scaledW = w * zoomScale
                        val maxPan = (scaledW - w).coerceAtLeast(0f)
                        val effectivePan = panOffsetPx.coerceIn(0f, maxPan)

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
                            val x = if (daysInMonth > 1) {
                                val dayFrac = (pt.dayOfMonth - 1).toFloat() / (daysInMonth - 1).toFloat()
                                dayFractionToX(dayFrac, w, zoomScale, effectivePan, isRtl)
                            } else {
                                w / 2f
                            }
                            val y = (h - ((displayVal - minVal) / valRange).toFloat() * h).coerceIn(0f, h)
                            pt to Offset(x, y)
                        }

                        if (connectedPoints.size >= 2) {
                            val lineOffsets = connectedPoints.map { pt ->
                                val displayVal = UnitConverter.kgToDisplayWeight(pt.weighIn.weightKg, isImperial)
                                val daysFromStart = ChronoUnit.DAYS.between(monthStart, pt.date).toFloat()
                                val x = if (daysInMonth > 1) {
                                    val dayFrac = daysFromStart / (daysInMonth - 1).toFloat()
                                    dayFractionToX(dayFrac, w, zoomScale, effectivePan, isRtl)
                                } else {
                                    w / 2f
                                }
                                val y = (h - ((displayVal - minVal) / valRange).toFloat() * h).coerceIn(0f, h)
                                Offset(x, y)
                            }
                            val linePath = Path().apply {
                                moveTo(lineOffsets.first().x, lineOffsets.first().y)
                                for (i in 1 until lineOffsets.size) {
                                    lineTo(lineOffsets[i].x, lineOffsets[i].y)
                                }
                            }
                            clipRect(left = 0f, top = -100f, right = w, bottom = h + 100f) {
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

                val visibleScaledW = (latestCanvasWidthPx * zoomScale).coerceAtLeast(1f)
                val visibleStartDay = if (latestCanvasWidthPx > 0f && daysInMonth > 1) {
                    (1f + (panOffsetPx / visibleScaledW) * (daysInMonth - 1))
                        .roundToInt()
                        .coerceIn(1, daysInMonth)
                } else {
                    1
                }
                val visibleEndDay = if (latestCanvasWidthPx > 0f && daysInMonth > 1) {
                    (1f + ((panOffsetPx + latestCanvasWidthPx) / visibleScaledW) * (daysInMonth - 1))
                        .roundToInt()
                        .coerceIn(visibleStartDay, daysInMonth)
                } else {
                    daysInMonth
                }
                val visibleMidDay = (visibleStartDay + visibleEndDay) / 2

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (visibleStartDay == 1) {
                            stringResource(R.string.weight_day_1)
                        } else {
                            stringResource(R.string.weight_day_n, visibleStartDay)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.weight_day_n, visibleMidDay),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.weight_day_n, visibleEndDay),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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