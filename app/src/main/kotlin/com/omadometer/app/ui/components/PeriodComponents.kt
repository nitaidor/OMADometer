package com.omadometer.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.omadometer.app.R
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.TimePeriodMode
import com.omadometer.app.ui.theme.CarbsAccent
import com.omadometer.app.ui.theme.FatAccent
import com.omadometer.app.ui.theme.ProteinAccent
import kotlin.math.roundToInt

@Composable
fun AutoFitSingleLineText(
    text: String,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    minScale: Float = 0.55f
) {
    val resolvedColor = color.takeOrElse {
        style.color.takeOrElse { LocalContentColor.current }
    }
    val maxFontSize = if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val minFontSize = (maxFontSize.value * minScale).coerceAtLeast(6f).coerceAtMost(maxFontSize.value).sp
    BasicText(
        text = text,
        style = style.copy(
            color = resolvedColor,
            fontWeight = fontWeight ?: style.fontWeight,
            textAlign = textAlign ?: style.textAlign,
            lineHeight = TextUnit.Unspecified
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(
            minFontSize = minFontSize,
            maxFontSize = maxFontSize,
            stepSize = 0.5.sp
        ),
        modifier = modifier
    )
}

@Composable
fun PeriodStatChip(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AutoFitSingleLineText(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                textAlign = TextAlign.Center,
                minScale = 0.52f,
                modifier = Modifier.fillMaxWidth()
            )
            AutoFitSingleLineText(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                minScale = 0.6f,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun ReturnToCurrentPeriodButton(
    periodMode: TimePeriodMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val labelRes = when (periodMode) {
        TimePeriodMode.WEEK -> R.string.weight_return_current_week
        TimePeriodMode.MONTH -> R.string.weight_return_current_month
        TimePeriodMode.YEAR -> R.string.weight_return_current_year
    }
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelMedium,
            lineHeight = 13.sp,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

@Composable
fun PeriodModeSelector(
    selectedMode: TimePeriodMode,
    onSelectMode: (TimePeriodMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val options = listOf(
                TimePeriodMode.WEEK to R.string.period_week,
                TimePeriodMode.MONTH to R.string.period_month,
                TimePeriodMode.YEAR to R.string.period_year
            )
            options.forEach { (mode, labelRes) ->
                val isSelected = selectedMode == mode
                TextButton(
                    onClick = { onSelectMode(mode) },
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp),
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            Color.Transparent
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                ) {
                    AutoFitSingleLineText(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        minScale = 0.65f
                    )
                }
            }
        }
    }
}

@Composable
fun PeriodNutritionAveragesCard(
    periodMode: TimePeriodMode,
    loggedDaysCount: Int,
    avgCaloriesEaten: Double,
    avgActivityCalories: Double,
    avgDailyDeficit: Double?,
    avgProteinGrams: Double = 0.0,
    avgCarbsGrams: Double = 0.0,
    avgFatGrams: Double = 0.0,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val titleRes = when (periodMode) {
        TimePeriodMode.WEEK -> R.string.calendar_weekly_averages
        TimePeriodMode.MONTH -> R.string.calendar_monthly_averages
        TimePeriodMode.YEAR -> R.string.calendar_yearly_averages
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = modifier.fillMaxWidth()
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
                        R.plurals.logged_days_count,
                        loggedDaysCount,
                        loggedDaysCount
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val avgEatenBase = stringResource(
                    R.string.metric_calories_value,
                    PortionRatioEngine.formatCalories(avgCaloriesEaten)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_eaten),
                    value = stringResource(R.string.weight_delta_per_day, avgEatenBase),
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                val avgActivityBase = stringResource(
                    R.string.metric_calories_value,
                    PortionRatioEngine.formatCalories(avgActivityCalories)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_activity),
                    value = stringResource(R.string.weight_delta_per_day, avgActivityBase),
                    valueColor = BurnAccent,
                    modifier = Modifier.weight(1f)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_deficit),
                    value = if (avgDailyDeficit != null) {
                        val base = EnergyBalanceCalculator.formatActualDeficit(context, avgDailyDeficit)
                        if (avgDailyDeficit.roundToInt() != 0) {
                            stringResource(R.string.weight_delta_per_day, base)
                        } else {
                            base
                        }
                    } else {
                        "--"
                    },
                    valueColor = if (avgDailyDeficit != null) {
                        deficitStatusColor(EnergyBalanceCalculator.statusFromAverageDeficit(avgDailyDeficit))
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val avgProteinBase = stringResource(
                    R.string.metric_grams_value,
                    PortionRatioEngine.formatMacro(avgProteinGrams)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_protein),
                    value = stringResource(R.string.weight_delta_per_day, avgProteinBase),
                    valueColor = ProteinAccent,
                    modifier = Modifier.weight(1f)
                )
                val avgCarbsBase = stringResource(
                    R.string.metric_grams_value,
                    PortionRatioEngine.formatMacro(avgCarbsGrams)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_carbs),
                    value = stringResource(R.string.weight_delta_per_day, avgCarbsBase),
                    valueColor = CarbsAccent,
                    modifier = Modifier.weight(1f)
                )
                val avgFatBase = stringResource(
                    R.string.metric_grams_value,
                    PortionRatioEngine.formatMacro(avgFatGrams)
                )
                PeriodStatChip(
                    label = stringResource(R.string.weight_avg_fat),
                    value = stringResource(R.string.weight_delta_per_day, avgFatBase),
                    valueColor = FatAccent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
