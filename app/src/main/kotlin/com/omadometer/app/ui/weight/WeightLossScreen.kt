package com.omadometer.app.ui.weight

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.data.local.WeighInEntity
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.WeighInDialog
import com.omadometer.app.ui.components.formatSignedNetCalories
import com.omadometer.app.util.DateTimeFormatters
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

@Composable
fun WeightLossScreen(
    viewModel: WeightLossViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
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

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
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
                                label = stringResource(R.string.weight_avg_burned),
                                value = stringResource(
                                    R.string.metric_calories_negative,
                                    PortionRatioEngine.formatCalories(state.avgCaloriesBurned)
                                ),
                                valueColor = BurnAccent,
                                modifier = Modifier.weight(1f)
                            )
                            MonthStatChip(
                                label = stringResource(R.string.weight_avg_net),
                                value = if (state.loggedDaysCount > 0) {
                                    formatSignedNetCalories(context, state.avgCaloriesEaten, state.avgCaloriesBurned)
                                } else {
                                    stringResource(R.string.metric_net_zero)
                                },
                                valueColor = MaterialTheme.colorScheme.primary,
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
                val span = (rawMax - rawMin).coerceAtLeast(if (isImperial) 4.0 else 2.0)
                val pad = span * 0.18
                val minVal = (floor((rawMin - pad) / 10.0) * 10.0).coerceAtLeast(0.0)
                val maxValRaw = ceil((rawMax + pad) / 10.0) * 10.0
                val maxVal = if (((maxValRaw - minVal).roundToInt() % 20) != 0) {
                    maxValRaw + 10.0
                } else {
                    maxValRaw
                }
                val valRange = (maxVal - minVal).coerceAtLeast(20.0)
                val daysInMonth = month.lengthOfMonth().coerceAtLeast(28)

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
                        Text(
                            text = UnitConverter.formatDecimal(maxVal, 0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = UnitConverter.formatDecimal((minVal + maxVal) / 2.0, 0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = UnitConverter.formatDecimal(minVal, 0),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .weight(1f)
                            .height(170.dp)
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                            .pointerInput(points, daysInMonth) {
                                detectTapGestures { tapOffset ->
                                    if (size.width <= 0) return@detectTapGestures
                                    val clickedDay =
                                        1f + (tapOffset.x / size.width.toFloat()) * (daysInMonth - 1).toFloat()
                                    val closest = points.minByOrNull { abs(it.dayOfMonth - clickedDay) }
                                    if (closest != null) {
                                        selectedPoint = closest
                                    }
                                }
                            }
                    ) {
                        val w = size.width
                        val h = size.height

                        // 3 horizontal gridlines
                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val y = h * frac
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
                                ((pt.dayOfMonth - 1).toFloat() / (daysInMonth - 1).toFloat()) * w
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
                                    (daysFromStart / (daysInMonth - 1).toFloat()) * w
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

                        pointOffsets.forEach { (pt, center) ->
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

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.weight_day_1),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.weight_day_n, daysInMonth / 2),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = stringResource(R.string.weight_day_n, daysInMonth),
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