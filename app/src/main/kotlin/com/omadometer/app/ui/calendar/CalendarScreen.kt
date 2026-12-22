package com.omadometer.app.ui.calendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.theme.EnergyBarOrange
import com.omadometer.app.util.DateTimeFormatters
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
        onPreviousMonth = viewModel::previousMonth,
        onNextMonth = viewModel::nextMonth,
        onJumpToday = viewModel::jumpToCurrentMonth,
        onDateClick = { date -> onDateClick(date.toString()) },
        modifier = modifier
    )
}

@Composable
fun CalendarContent(
    state: CalendarUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onDateClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val monthLabel = DateTimeFormatters.formatMonthYear(state.displayedMonth, context)
    val isCurrentMonth = state.displayedMonth == YearMonth.from(state.today)

    val cells: List<LocalDate?> = remember(state.displayedMonth) {
        val firstDay = state.displayedMonth.atDay(1)
        val leadingEmpty = firstDay.dayOfWeek.value % 7
        val list = MutableList<LocalDate?>(leadingEmpty) { null }
        for (d in 1..state.displayedMonth.lengthOfMonth()) {
            list += state.displayedMonth.atDay(d)
        }
        while (list.size % 7 != 0) {
            list += null
        }
        list
    }
    val weeks = remember(cells) { cells.chunked(7) }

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
                if (!isCurrentMonth) {
                    TextButton(onClick = onJumpToday) {
                        Text(stringResource(R.string.calendar_this_month))
                    }
                }
            }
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
                    IconButton(onClick = onPreviousMonth) {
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
                    IconButton(onClick = onNextMonth) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.calendar_next_month)
                        )
                    }
                }
            }
        }

        item {
            val weekdayLabels = DateTimeFormatters.sundayFirstWeekdayShortLabels(context)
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
        }

        item {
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
                                    isToday = date == state.today,
                                    summary = state.daySummaries[date],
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