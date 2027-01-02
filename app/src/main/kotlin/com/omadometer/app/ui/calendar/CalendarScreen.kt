package com.omadometer.app.ui.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.domain.model.TimePeriodRange
import com.omadometer.app.ui.components.AutoFitSingleLineText
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.PeriodModeSelector
import com.omadometer.app.ui.components.PeriodNutritionAveragesCard
import com.omadometer.app.ui.components.ReturnToCurrentPeriodButton
import com.omadometer.app.ui.theme.EnergyBarOrange
import com.omadometer.app.util.DateTimeFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun CalendarScreen(
    viewModel: CalendarViewModel,
    onDateClick: (dateIso: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    CalendarContent(
        state = state,
        onSelectMode = viewModel::setPeriodMode,
        onPreviousPeriod = viewModel::previousPeriod,
        onNextPeriod = viewModel::nextPeriod,
        onJumpToday = viewModel::jumpToCurrentPeriod,
        onMonthClick = viewModel::openYearMonthPopup,
        onDismissMonthPopup = viewModel::closeYearMonthPopup,
        onDateClick = { date -> onDateClick(date.toString()) },
        modifier = modifier
    )
}

@Composable
fun CalendarContent(
    state: CalendarUiState,
    onSelectMode: (TimePeriodMode) -> Unit,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onJumpToday: () -> Unit,
    onMonthClick: (YearMonth) -> Unit,
    onDismissMonthPopup: () -> Unit,
    onDateClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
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

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.calendar_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                if (!isCurrentPeriod) {
                    ReturnToCurrentPeriodButton(
                        periodMode = state.periodMode,
                        onClick = onJumpToday
                    )
                }
            }
        }

        item {
            PeriodModeSelector(
                selectedMode = state.periodMode,
                onSelectMode = onSelectMode
            )
        }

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
                    IconButton(onClick = onPreviousPeriod) {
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
                    IconButton(onClick = onNextPeriod) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_next_month)
                        )
                    }
                }
            }
        }

        when (state.periodMode) {
            TimePeriodMode.WEEK -> {
                item {
                    val weekDates = remember(state.periodStart) {
                        (0L..6L).map { state.periodStart.plusDays(it) }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        weekDates.forEach { date ->
                            CalendarWeekDayRow(
                                date = date,
                                isToday = date == state.today,
                                summary = state.daySummaries[date],
                                dateFormat = state.settings.dateFormat,
                                onClick = { onDateClick(date) }
                            )
                        }
                    }
                }
            }

            TimePeriodMode.MONTH -> {
                item {
                    CalendarMonthGrid(
                        displayedMonth = YearMonth.from(state.periodStart),
                        today = state.today,
                        firstDayOfWeek = state.firstDayOfWeek,
                        daySummaries = state.daySummaries,
                        onDateClick = onDateClick
                    )
                }
            }

            TimePeriodMode.YEAR -> {
                item {
                    val currentYearMonth = YearMonth.from(state.today)
                    val rows = remember(state.monthSummaries) { state.monthSummaries.chunked(3) }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        rows.forEach { rowMonths ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowMonths.forEach { monthSummary ->
                                    CalendarMonthCard(
                                        summary = monthSummary,
                                        isCurrentMonth = monthSummary.yearMonth == currentYearMonth,
                                        onClick = { onMonthClick(monthSummary.yearMonth) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - rowMonths.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Period Nutrition Averages Card (Moved from WeightLossScreen)
        item {
            PeriodNutritionAveragesCard(
                periodMode = state.periodMode,
                loggedDaysCount = state.loggedDaysCount,
                avgCaloriesEaten = state.avgCaloriesEaten,
                avgActivityCalories = state.avgActivityCalories,
                avgDailyDeficit = state.avgDailyDeficit,
                avgProteinGrams = state.avgProteinGrams,
                avgCarbsGrams = state.avgCarbsGrams,
                avgFatGrams = state.avgFatGrams
            )
        }
    }

    val openedMonth = state.openedYearMonth
    if (state.periodMode == TimePeriodMode.YEAR && openedMonth != null) {
        YearMonthFolderDialog(
            openedMonth = openedMonth,
            today = state.today,
            firstDayOfWeek = state.firstDayOfWeek,
            daySummaries = state.openedMonthDaySummaries,
            monthSummary = state.openedMonthSummary,
            onSelectMonth = onMonthClick,
            onDateClick = onDateClick,
            onDismiss = onDismissMonthPopup
        )
    }
}

@Composable
private fun CalendarMonthGrid(
    displayedMonth: YearMonth,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    daySummaries: Map<LocalDate, CalendarDaySummary>,
    onDateClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val weekdayLabels = DateTimeFormatters.orderedWeekdayShortLabels(firstDayOfWeek, context)
    val cells: List<LocalDate?> = remember(displayedMonth, firstDayOfWeek) {
        val firstDay = displayedMonth.atDay(1)
        val leadingEmpty = TimePeriodRange.leadingEmptyDays(firstDay, firstDayOfWeek)
        val list = MutableList<LocalDate?>(leadingEmpty) { null }
        for (d in 1..displayedMonth.lengthOfMonth()) {
            list += displayedMonth.atDay(d)
        }
        while (list.size % 7 != 0) {
            list += null
        }
        list
    }
    val weeks = remember(cells) { cells.chunked(7) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            weekdayLabels.forEach { dayName ->
                Text(
                    text = dayName,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            weeks.forEach { week ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 58.dp)
                            )
                        } else {
                            CalendarDayCell(
                                date = date,
                                isToday = date == today,
                                summary = daySummaries[date],
                                onClick = { onDateClick(date) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YearMonthFolderDialog(
    openedMonth: YearMonth,
    today: LocalDate,
    firstDayOfWeek: DayOfWeek,
    daySummaries: Map<LocalDate, CalendarDaySummary>,
    monthSummary: CalendarMonthSummary?,
    onSelectMonth: (YearMonth) -> Unit,
    onDateClick: (LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .padding(vertical = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onSelectMonth(openedMonth.minusMonths(1)) },
                        enabled = openedMonth.monthValue > 1
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.calendar_prev_month)
                        )
                    }
                    AutoFitSingleLineText(
                        text = DateTimeFormatters.formatMonthYear(openedMonth, context),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                        minScale = 0.72f,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onSelectMonth(openedMonth.plusMonths(1)) },
                        enabled = openedMonth.monthValue < 12
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_next_month)
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.action_close)
                        )
                    }
                }

                CalendarMonthGrid(
                    displayedMonth = openedMonth,
                    today = today,
                    firstDayOfWeek = firstDayOfWeek,
                    daySummaries = daySummaries,
                    onDateClick = onDateClick
                )

                if (monthSummary != null) {
                    PeriodNutritionAveragesCard(
                        periodMode = TimePeriodMode.MONTH,
                        loggedDaysCount = monthSummary.loggedDaysCount,
                        avgCaloriesEaten = monthSummary.avgCaloriesEaten,
                        avgActivityCalories = monthSummary.avgActivityCalories,
                        avgDailyDeficit = monthSummary.avgDailyDeficit,
                        avgProteinGrams = monthSummary.avgProteinGrams,
                        avgCarbsGrams = monthSummary.avgCarbsGrams,
                        avgFatGrams = monthSummary.avgFatGrams
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarWeekDayRow(
    date: LocalDate,
    isToday: Boolean,
    summary: CalendarDaySummary?,
    dateFormat: DateFormatPreference,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val hasMeals = (summary?.mealCount ?: 0) > 0
    val hasBurn = (summary?.totalCaloriesBurned ?: 0.0) > 0.0
    val resting = summary?.restingCalories?.takeIf { it > 0 }
    val dynamicResult = if (hasMeals && resting != null && summary != null) {
        EnergyBalanceCalculator.compute(
            restingCalories = resting,
            dailyDeficitTarget = summary.dailyDeficitTarget,
            eatenCalories = summary.totalCalories,
            activityCalories = summary.totalCaloriesBurned
        )
    } else {
        null
    }
    val legacyTarget = summary?.targetCalories
    val legacyOverTarget = hasMeals && dynamicResult == null && legacyTarget != null && legacyTarget > 0 &&
        (summary?.totalCalories ?: 0.0) > legacyTarget

    val bgColor = when {
        dynamicResult != null -> when (dynamicResult.deficitStatus) {
            DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
            DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange.copy(alpha = 0.18f)
            DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        }
        hasMeals && legacyOverTarget -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
        hasMeals -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        hasBurn -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
        isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    }

    val border = if (isToday) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    val dayTitle = "${DateTimeFormatters.formatShortWeekday(date.dayOfWeek, context)} \u00B7 ${
        DateTimeFormatters.formatDate(date, dateFormat, context)
    }"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = border
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = dayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isToday || hasMeals || hasBurn) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!hasMeals && !hasBurn) {
                    Text(
                        text = stringResource(R.string.calendar_no_entries),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    val eatenText = if (hasMeals && summary != null) {
                        stringResource(
                            R.string.metric_calories_value,
                            PortionRatioEngine.formatCalories(summary.totalCalories)
                        )
                    } else null
                    val burnText = if (hasBurn && summary != null) {
                        "-${stringResource(R.string.metric_calories_value, PortionRatioEngine.formatCalories(summary.totalCaloriesBurned))}"
                    } else null
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (eatenText != null) {
                            Text(
                                text = eatenText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (burnText != null) {
                            Text(
                                text = burnText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BurnAccent
                            )
                        }
                    }
                }
            }

            if (dynamicResult != null) {
                val badgeBg = when (dynamicResult.deficitStatus) {
                    DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.primaryContainer
                    DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange.copy(alpha = 0.25f)
                    DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.errorContainer
                }
                val badgeFg = when (dynamicResult.deficitStatus) {
                    DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.onPrimaryContainer
                    DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange
                    DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.onErrorContainer
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = badgeBg
                ) {
                    AutoFitSingleLineText(
                        text = EnergyBalanceCalculator.formatActualDeficit(context, dynamicResult.actualDeficit),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg,
                        minScale = 0.65f,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarMonthCard(
    summary: CalendarMonthSummary,
    isCurrentMonth: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val hasData = summary.loggedDaysCount > 0
    val avgDeficit = summary.avgDailyDeficit
    val status = avgDeficit?.let { EnergyBalanceCalculator.statusFromAverageDeficit(it) }

    val bgColor = when {
        status == DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        status == DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange.copy(alpha = 0.22f)
        status == DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        hasData -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
        isCurrentMonth -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    }
    val valueColor = when {
        status == DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.onPrimaryContainer
        status == DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange
        status == DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.onErrorContainer
        hasData -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val border = if (isCurrentMonth) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Surface(
        modifier = modifier
            .heightIn(min = 82.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AutoFitSingleLineText(
                text = DateTimeFormatters.formatShortMonth(summary.yearMonth.month, context),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (isCurrentMonth) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                minScale = 0.7f
            )
            if (hasData) {
                AutoFitSingleLineText(
                    text = if (avgDeficit != null) {
                        EnergyBalanceCalculator.formatActualDeficit(context, avgDeficit)
                    } else {
                        stringResource(
                            R.string.metric_calories_value,
                            PortionRatioEngine.formatCalories(summary.avgCaloriesEaten)
                        )
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = valueColor,
                    minScale = 0.55f
                )
                AutoFitSingleLineText(
                    text = pluralStringResource(
                        R.plurals.logged_days_count,
                        summary.loggedDaysCount,
                        summary.loggedDaysCount
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    minScale = 0.65f
                )
            } else {
                Text(
                    text = "--",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isToday: Boolean,
    summary: CalendarDaySummary?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasMeals = (summary?.mealCount ?: 0) > 0
    val hasBurn = (summary?.totalCaloriesBurned ?: 0.0) > 0.0
    val resting = summary?.restingCalories?.takeIf { it > 0 }
    val dynamicResult = if (hasMeals && resting != null && summary != null) {
        EnergyBalanceCalculator.compute(
            restingCalories = resting,
            dailyDeficitTarget = summary.dailyDeficitTarget,
            eatenCalories = summary.totalCalories,
            activityCalories = summary.totalCaloriesBurned
        )
    } else {
        null
    }
    val legacyTarget = summary?.targetCalories
    val legacyOverTarget = hasMeals && dynamicResult == null && legacyTarget != null && legacyTarget > 0 &&
        (summary?.totalCalories ?: 0.0) > legacyTarget

    val bgColor = when {
        dynamicResult != null -> when (dynamicResult.deficitStatus) {
            DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
            DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange.copy(alpha = 0.24f)
            DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
        }
        hasMeals && legacyOverTarget -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
        hasMeals -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
        hasBurn -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
        isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    }

    val border = if (isToday) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
    } else {
        null
    }

    Surface(
        modifier = modifier
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = border
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "${date.dayOfMonth}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isToday || hasMeals || hasBurn) FontWeight.Bold else FontWeight.Medium,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )

            if (hasMeals && summary != null) {
                Text(
                    text = PortionRatioEngine.formatCalories(summary.totalCalories),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    color = when {
                        dynamicResult != null -> when (dynamicResult.deficitStatus) {
                            DeficitStatus.ON_TARGET_GREEN -> MaterialTheme.colorScheme.onPrimaryContainer
                            DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange
                            DeficitStatus.GAINING_RED -> MaterialTheme.colorScheme.onErrorContainer
                        }
                        legacyOverTarget -> MaterialTheme.colorScheme.onErrorContainer
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
            }

            if (hasBurn && summary != null) {
                Text(
                    text = "-${PortionRatioEngine.formatCalories(summary.totalCaloriesBurned)}",
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    color = BurnAccent
                )
            }
        }
    }
}
