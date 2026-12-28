package com.omadometer.app.ui.components

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerFormatter
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.omadometer.app.R
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.DeficitStatus
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.EnergyBalanceResult
import com.omadometer.app.domain.logic.EnergyBarSegments
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.FirstDayOfWeekPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.theme.CarbsAccent
import com.omadometer.app.ui.theme.EnergyBarBlue
import com.omadometer.app.ui.theme.EnergyBarGrayDark
import com.omadometer.app.ui.theme.EnergyBarGrayLight
import com.omadometer.app.ui.theme.EnergyBarGreen
import com.omadometer.app.ui.theme.EnergyBarOrange
import com.omadometer.app.ui.theme.EnergyBarRed
import com.omadometer.app.ui.theme.FatAccent
import com.omadometer.app.ui.theme.ProteinAccent
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt

val BurnAccent = Color(0xFFFF7043)

val LocalFirstDayOfWeek = compositionLocalOf { FirstDayOfWeekPreference.MATCH_SYSTEM }

/**
 * Numeric OutlinedTextField that keeps left-to-right digit/decimal ordering (so ".25" never flips
 * to "25." in RTL), preserves natural right-edge alignment in RTL (left-edge in LTR), and places
 * the cursor at the end of the number when entering the field in RTL even if the user taps the
 * empty area to the left of the right-aligned digits.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NumericOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    keyboardType: KeyboardType = KeyboardType.Decimal,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    alwaysShowTopLabel: Boolean = false,
    contentPadding: PaddingValues = OutlinedTextFieldDefaults.contentPadding(),
    onFocusChanged: ((Boolean) -> Unit)? = null
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(text = value, selection = TextRange(value.length)))
    }
    var isFocused by remember { mutableStateOf(false) }
    var pendingEndSnapOnFocus by remember { mutableStateOf(false) }

    val effectiveValue = if (textFieldValue.text == value) {
        textFieldValue
    } else {
        TextFieldValue(text = value, selection = TextRange(value.length))
    }

    SideEffect {
        if (textFieldValue.text != value) {
            textFieldValue = effectiveValue
        }
    }

    val handleValueChange: (TextFieldValue) -> Unit = { incoming ->
        val resolved = if (
            isRtl &&
            pendingEndSnapOnFocus &&
            incoming.text == textFieldValue.text &&
            incoming.selection.collapsed
        ) {
            pendingEndSnapOnFocus = false
            incoming.copy(selection = TextRange(incoming.text.length))
        } else {
            if (incoming.text != textFieldValue.text) {
                pendingEndSnapOnFocus = false
            }
            incoming
        }
        textFieldValue = resolved
        if (resolved.text != value) {
            onValueChange(resolved.text)
        }
    }

    val focusModifier = Modifier.onFocusChanged { state ->
        if (state.isFocused && !isFocused && isRtl) {
            pendingEndSnapOnFocus = true
            textFieldValue = textFieldValue.copy(selection = TextRange(textFieldValue.text.length))
        } else if (!state.isFocused) {
            pendingEndSnapOnFocus = false
        }
        isFocused = state.isFocused
        onFocusChanged?.invoke(state.isFocused)
    }

    if (!alwaysShowTopLabel) {
        OutlinedTextField(
            value = effectiveValue,
            onValueChange = handleValueChange,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            suffix = suffix,
            textStyle = LocalTextStyle.current.copy(
                textDirection = TextDirection.Ltr,
                textAlign = if (isRtl) TextAlign.Right else TextAlign.Left
            ),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            shape = shape,
            modifier = modifier.then(focusModifier)
        )
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        val colors = OutlinedTextFieldDefaults.colors()
        val textColor = if (enabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }
        val mergedTextStyle = LocalTextStyle.current.merge(MaterialTheme.typography.bodyLarge).copy(
            color = textColor,
            textDirection = TextDirection.Ltr,
            textAlign = if (isRtl) TextAlign.Right else TextAlign.Left
        )
        BasicTextField(
            value = effectiveValue,
            onValueChange = handleValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = mergedTextStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            interactionSource = interactionSource,
            modifier = modifier
                .then(if (label != null) Modifier.padding(top = 8.dp) else Modifier)
                .defaultMinSize(minHeight = OutlinedTextFieldDefaults.MinHeight)
                .then(focusModifier),
            decorationBox = { innerTextField ->
                OutlinedTextFieldDefaults.DecorationBox(
                    // Keep the notched top label floating even when the field is empty and unfocused.
                    value = effectiveValue.text.ifEmpty { "\u200B" },
                    visualTransformation = VisualTransformation.None,
                    innerTextField = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            propagateMinConstraints = true,
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (effectiveValue.text.isEmpty() && placeholder != null) {
                                placeholder()
                            }
                            innerTextField()
                        }
                    },
                    label = label,
                    placeholder = null,
                    leadingIcon = leadingIcon,
                    suffix = if (effectiveValue.text.isNotEmpty()) suffix else null,
                    singleLine = true,
                    enabled = enabled,
                    isError = false,
                    interactionSource = interactionSource,
                    colors = colors,
                    contentPadding = contentPadding,
                    container = {
                        OutlinedTextFieldDefaults.Container(
                            enabled = enabled,
                            isError = false,
                            interactionSource = interactionSource,
                            colors = colors,
                            shape = shape
                        )
                    }
                )
            }
        )
    }
}

fun deficitStatusColor(status: DeficitStatus): Color = when (status) {
    DeficitStatus.ON_TARGET_GREEN -> EnergyBarGreen
    DeficitStatus.PARTIAL_DEFICIT_ORANGE -> EnergyBarOrange
    DeficitStatus.GAINING_RED -> EnergyBarRed
}

@Composable
fun EnergyBalanceBar(
    segments: EnergyBarSegments?,
    modifier: Modifier = Modifier
) {
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val grayColor = if (isDarkSurface) EnergyBarGrayDark else EnergyBarGrayLight
    val separatorColor = MaterialTheme.colorScheme.surfaceColorAtElevation(2.dp)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        if (segments == null) {
            drawRect(color = grayColor.copy(alpha = 0.35f), size = size)
            return@Canvas
        }

        if (segments.isAllRed) {
            drawRect(color = EnergyBarRed, size = size)
            return@Canvas
        }

        val ordered = buildList {
            if (segments.blueFraction > 0f) add(EnergyBarBlue to segments.blueFraction)
            if (segments.grayFraction > 0f) add(grayColor to segments.grayFraction)
            if (segments.orangeFraction > 0f) add(EnergyBarOrange to segments.orangeFraction)
            if (segments.greenFraction > 0f) add(EnergyBarGreen to segments.greenFraction)
        }
        val totalFraction = ordered.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        if (!isRtl) {
            var x = 0f
            ordered.forEachIndexed { idx, (color, frac) ->
                val segW = if (idx == ordered.lastIndex) (w - x).coerceAtLeast(0f) else (w * (frac / totalFraction))
                drawRect(color = color, topLeft = Offset(x, 0f), size = Size(segW, h))
                x += segW
            }
        } else {
            var rightX = w
            ordered.forEachIndexed { idx, (color, frac) ->
                val segW = if (idx == ordered.lastIndex) rightX.coerceAtLeast(0f) else (w * (frac / totalFraction))
                val leftX = (rightX - segW).coerceAtLeast(0f)
                drawRect(color = color, topLeft = Offset(leftX, 0f), size = Size(segW, h))
                rightX = leftX
            }
        }

        val eatenFraction = ((segments.blueFraction + segments.orangeFraction) / totalFraction).coerceIn(0f, 1f)
        if (eatenFraction > 0.001f && eatenFraction < 0.999f) {
            val lineW = 2.dp.toPx()
            val cx = if (!isRtl) w * eatenFraction else w * (1f - eatenFraction)
            drawRect(
                color = separatorColor,
                topLeft = Offset(cx - lineW / 2f, 0f),
                size = Size(lineW, h)
            )
        }
    }
}

@Composable
fun DailyNutritionSummaryCard(
    consumed: NutritionTotals,
    targets: NutritionTargets,
    visibility: DashboardVisibilityConfig,
    modifier: Modifier = Modifier,
    caloriesBurned: Double = 0.0,
    isLegacyDay: Boolean = false,
    unsetTargetSubtitle: String = stringResource(R.string.metric_for_this_date),
    onMissingTargetClick: (() -> Unit)? = null
) {
    val anyVisible = visibility.showCalories ||
        visibility.showBaseline || visibility.showActivity || visibility.showDailyDeficit ||
        visibility.showProtein || visibility.showCarbs || visibility.showFat

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!anyVisible) {
                Text(
                    text = stringResource(R.string.metric_all_hidden),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            if (isLegacyDay) {
                if (visibility.showCalories) {
                    CaloriesHeadlineSection(
                        consumedKcal = consumed.calories,
                        targetKcal = targets.calories,
                        unsetTargetSubtitle = unsetTargetSubtitle,
                        onMissingTargetClick = onMissingTargetClick
                    )
                }
                MacroRowSection(
                    consumed = consumed,
                    targets = targets,
                    visibility = visibility
                )
                if (visibility.showActivity) {
                    LegacyActivitySummarySection(
                        burnedKcal = caloriesBurned,
                        burnedTargetKcal = targets.caloriesBurned
                    )
                }
                return@Column
            }

            val energy = EnergyBalanceCalculator.compute(
                targets = targets,
                eatenCalories = consumed.calories,
                activityCalories = caloriesBurned
            )

            if (visibility.showCalories) {
                EnergyCaloriesHeadlineSection(
                    consumedKcal = consumed.calories,
                    energy = energy,
                    unsetTargetSubtitle = unsetTargetSubtitle,
                    onMissingTargetClick = onMissingTargetClick
                )
            }

            val showAnyEnergyCard = visibility.showBaseline || visibility.showActivity || visibility.showDailyDeficit
            if (showAnyEnergyCard) {
                EnergyBalanceCardsRow(
                    targets = targets,
                    energy = energy,
                    activityCalories = caloriesBurned,
                    visibility = visibility,
                    onMissingTargetClick = onMissingTargetClick
                )
            }

            MacroRowSection(
                consumed = consumed,
                targets = targets,
                visibility = visibility,
                activityCalories = caloriesBurned
            )
        }
    }
}

@Composable
private fun MacroRowSection(
    consumed: NutritionTotals,
    targets: NutritionTargets,
    visibility: DashboardVisibilityConfig,
    activityCalories: Double = 0.0
) {
    val effectiveMacros = EnergyBalanceCalculator.computeDynamicMacroTargets(
        targets = targets,
        activityCalories = activityCalories
    )
    data class MacroDisplaySpec(
        val tagSuffix: String,
        val label: String,
        val consumedGrams: Double,
        val targetGrams: Int?,
        val accent: Color
    )
    val visibleMacros = buildList {
        if (visibility.showProtein) {
            add(MacroDisplaySpec("protein", stringResource(R.string.metric_protein), consumed.proteinGrams, effectiveMacros.proteinGrams, ProteinAccent))
        }
        if (visibility.showCarbs) {
            add(MacroDisplaySpec("carbs", stringResource(R.string.metric_carbs), consumed.carbsGrams, effectiveMacros.carbsGrams, CarbsAccent))
        }
        if (visibility.showFat) {
            add(MacroDisplaySpec("fat", stringResource(R.string.metric_fat), consumed.fatGrams, effectiveMacros.fatGrams, FatAccent))
        }
    }

    if (visibleMacros.isNotEmpty()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            visibleMacros.forEach { spec ->
                MacroTargetCard(
                    tagSuffix = spec.tagSuffix,
                    label = spec.label,
                    consumedGrams = spec.consumedGrams,
                    targetGrams = spec.targetGrams,
                    accent = spec.accent,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}


@Composable
private fun EnergyCaloriesHeadlineSection(
    consumedKcal: Double,
    energy: EnergyBalanceResult?,
    unsetTargetSubtitle: String,
    onMissingTargetClick: (() -> Unit)?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calories_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.metric_calories_eaten),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.metric_calories_value, PortionRatioEngine.formatCalories(consumedKcal)),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (energy != null) {
                val budgetRounded = energy.calorieBudget.roundToInt()
                val remaining = budgetRounded - consumedKcal.roundToInt()
                val remainingLabel = if (remaining >= 0) {
                    stringResource(R.string.metric_calories_left, remaining)
                } else {
                    stringResource(R.string.metric_calories_over, -remaining)
                }
                val remainingColor = when {
                    remaining >= 0 -> MaterialTheme.colorScheme.primary
                    energy.deficitStatus == DeficitStatus.GAINING_RED -> EnergyBarRed
                    else -> EnergyBarOrange
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = remainingLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = remainingColor
                    )
                    Text(
                        text = stringResource(R.string.metric_target_kcal, budgetRounded),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                if (onMissingTargetClick != null) {
                    OutlinedButton(
                        onClick = onMissingTargetClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("calories_target_unset")
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = stringResource(R.string.metric_no_target_set),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = stringResource(R.string.metric_tap_to_configure),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .alpha(0.45f)
                            .testTag("calories_target_unset")
                    ) {
                        Text(
                            text = stringResource(R.string.metric_no_target_set),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = unsetTargetSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        EnergyBalanceBar(segments = energy?.barSegments)
    }
}

@Composable
private fun EnergyBalanceCardsRow(
    targets: NutritionTargets,
    energy: EnergyBalanceResult?,
    activityCalories: Double,
    visibility: DashboardVisibilityConfig,
    onMissingTargetClick: (() -> Unit)?
) {
    val context = LocalContext.current
    val deficitTarget = targets.dailyDeficitTarget
    val deficitSubtitle = when {
        deficitTarget == null -> stringResource(R.string.metric_no_target_short)
        deficitTarget == 0 -> stringResource(R.string.metric_target_maintain)
        else -> stringResource(R.string.metric_target_lose_kcal, deficitTarget)
    }
    val deficitValue = if (energy != null) {
        EnergyBalanceCalculator.formatActualDeficit(context, energy.actualDeficit)
    } else {
        "--"
    }
    val deficitAccent = if (energy != null) {
        deficitStatusColor(energy.deficitStatus)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (visibility.showBaseline) {
            val resting = targets.restingCalories?.takeIf { it > 0 }
            val clickableUnset = resting == null && onMissingTargetClick != null
            EnergyMetricCard(
                tagSuffix = "baseline",
                label = stringResource(R.string.metric_baseline),
                labelColor = MaterialTheme.colorScheme.primary,
                value = if (resting != null) {
                    stringResource(R.string.metric_calories_value, resting.toString())
                } else {
                    stringResource(R.string.label_not_set)
                },
                valueColor = if (resting != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                subtitle = if (resting != null) {
                    stringResource(R.string.metric_estimated)
                } else if (clickableUnset) {
                    stringResource(R.string.metric_tap_to_set_short)
                } else {
                    stringResource(R.string.metric_estimated)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (clickableUnset) Modifier.clickable(onClick = onMissingTargetClick!!) else Modifier)
            )
        }
        if (visibility.showActivity) {
            EnergyMetricCard(
                tagSuffix = "activity",
                label = stringResource(R.string.metric_activity),
                labelColor = BurnAccent,
                value = stringResource(R.string.metric_calories_value, PortionRatioEngine.formatCalories(activityCalories)),
                valueColor = MaterialTheme.colorScheme.onSurface,
                subtitle = stringResource(R.string.metric_burned_subtitle),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
        if (visibility.showDailyDeficit) {
            EnergyMetricCard(
                tagSuffix = "deficit",
                label = stringResource(R.string.metric_deficit),
                labelColor = deficitAccent,
                value = deficitValue,
                valueColor = if (energy != null) deficitAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                subtitle = deficitSubtitle,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun EnergyMetricCard(
    tagSuffix: String,
    label: String,
    labelColor: Color,
    value: String,
    valueColor: Color,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag("energy_card_$tagSuffix"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            var valueScale by remember(value) { mutableFloatStateOf(1f) }
            val baseSize = MaterialTheme.typography.titleSmall.fontSize
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontSize = baseSize * valueScale,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                onTextLayout = { result ->
                    if (result.didOverflowWidth && valueScale > 0.65f) {
                        valueScale = (valueScale * 0.90f).coerceAtLeast(0.65f)
                    }
                }
            )
            var subtitleScale by remember(subtitle) { mutableFloatStateOf(1f) }
            val subtitleBaseSize = MaterialTheme.typography.labelSmall.fontSize
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                fontSize = subtitleBaseSize * subtitleScale,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                onTextLayout = { result ->
                    if (result.didOverflowWidth && subtitleScale > 0.65f) {
                        subtitleScale = (subtitleScale * 0.90f).coerceAtLeast(0.65f)
                    }
                }
            )
        }
    }
}

@Composable
private fun CaloriesHeadlineSection(
    consumedKcal: Double,
    targetKcal: Int?,
    unsetTargetSubtitle: String,
    onMissingTargetClick: (() -> Unit)?
) {
    val consumedRounded = consumedKcal.roundToInt()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("calories_section"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.metric_calories_eaten),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.metric_calories_value, PortionRatioEngine.formatCalories(consumedKcal)),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (targetKcal != null && targetKcal > 0) {
                val remaining = targetKcal - consumedRounded
                val remainingLabel = if (remaining >= 0) {
                    stringResource(R.string.metric_calories_left, remaining)
                } else {
                    stringResource(R.string.metric_calories_over, -remaining)
                }
                val remainingColor = if (remaining >= 0) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = remainingLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = remainingColor
                    )
                    Text(
                        text = stringResource(R.string.metric_target_kcal, targetKcal),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                if (onMissingTargetClick != null) {
                    OutlinedButton(
                        onClick = onMissingTargetClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("calories_target_unset")
                    ) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = stringResource(R.string.metric_no_target_set),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Text(
                                text = stringResource(R.string.metric_tap_to_configure),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier
                            .alpha(0.45f)
                            .testTag("calories_target_unset")
                    ) {
                        Text(
                            text = stringResource(R.string.metric_no_target_set),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = unsetTargetSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (targetKcal != null && targetKcal > 0) {
            val progress = (consumedKcal / targetKcal.toDouble()).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (consumedKcal > targetKcal) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                drawStopIndicator = {},
                gapSize = 0.dp
            )
        } else {
            LinearProgressIndicator(
                progress = { 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .alpha(0.30f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                drawStopIndicator = {},
                gapSize = 0.dp
            )
        }
    }
}

@Composable
private fun LegacyActivitySummarySection(
    burnedKcal: Double,
    burnedTargetKcal: Int?
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("legacy_activity_section")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocalFireDepartment,
                        contentDescription = null,
                        tint = BurnAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.metric_activity),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = stringResource(R.string.metric_calories_value, PortionRatioEngine.formatCalories(burnedKcal)),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = BurnAccent,
                    maxLines = 1,
                    softWrap = false
                )
            }
            if (burnedTargetKcal != null && burnedTargetKcal > 0) {
                val progress = (burnedKcal / burnedTargetKcal.toDouble()).toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = BurnAccent,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
                Text(
                    text = stringResource(R.string.metric_target_kcal, burnedTargetKcal),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}


@Composable
private fun MacroTargetCard(
    tagSuffix: String,
    label: String,
    consumedGrams: Double,
    targetGrams: Int?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag("macro_card_$tagSuffix"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = stringResource(R.string.metric_grams_value, PortionRatioEngine.formatMacro(consumedGrams)),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (targetGrams != null && targetGrams > 0) {
                val progress = (consumedGrams / targetGrams.toDouble()).toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = accent,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
                Text(
                    text = stringResource(R.string.metric_of_grams_target, targetGrams),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                LinearProgressIndicator(
                    progress = { 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .alpha(0.28f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    drawStopIndicator = {},
                    gapSize = 0.dp
                )
                Text(
                    text = stringResource(R.string.metric_no_target_short),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .alpha(0.45f)
                        .testTag("macro_target_unset_$tagSuffix")
                )
            }
        }
    }
}


@Composable
fun MealSummaryCard(
    mealWithItems: MealWithItems,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val totals = MealRepository.computeTotals(listOf(mealWithItems))
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = mealWithItems.meal.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour,
        context = context
    )
    val thumbFile = mealWithItems.meal.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (thumbFile != null) {
                AsyncImage(
                    model = thumbFile,
                    contentDescription = mealWithItems.meal.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Restaurant,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = mealWithItems.meal.title.ifBlank { stringResource(R.string.default_meal_title) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.kcal_macros_line,
                        PortionRatioEngine.formatCalories(totals.calories),
                        PortionRatioEngine.formatMacro(totals.proteinGrams),
                        PortionRatioEngine.formatMacro(totals.carbsGrams),
                        PortionRatioEngine.formatMacro(totals.fatGrams)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = context.resources.getQuantityString(
                        R.plurals.items_count,
                        mealWithItems.items.size,
                        mealWithItems.items.size
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}


@Composable
fun ActivitySummaryCard(
    activity: ActivityEntity,
    timeFormat: TimeFormatPreference,
    isSystem24Hour: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = activity.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour,
        context = context
    )

    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(BurnAccent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.DirectionsRun,
                    contentDescription = null,
                    tint = BurnAccent
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activity.title.ifBlank { stringResource(R.string.default_activity_title) },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(
                        R.string.metric_calories_burned_short,
                        PortionRatioEngine.formatCalories(activity.caloriesBurned)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = BurnAccent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!activity.notes.isNullOrBlank()) {
                    Text(
                        text = activity.notes,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogMealSourceSheet(
    onDismiss: () -> Unit,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onTextClick: () -> Unit,
    onActivityClick: (() -> Unit)? = null
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = if (onActivityClick != null) {
                    stringResource(R.string.sheet_log_meal_or_activity)
                } else {
                    stringResource(R.string.sheet_log_a_meal)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.sheet_take_photo)) },
                supportingContent = { Text(stringResource(R.string.sheet_take_photo_desc)) },
                leadingContent = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onCameraClick()
                }
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.sheet_choose_gallery)) },
                supportingContent = { Text(stringResource(R.string.sheet_choose_gallery_desc)) },
                leadingContent = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onGalleryClick()
                }
            )
            ListItem(
                headlineContent = { Text(stringResource(R.string.sheet_log_without_photo)) },
                supportingContent = { Text(stringResource(R.string.sheet_log_without_photo_desc)) },
                leadingContent = { Icon(Icons.Default.EditNote, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onTextClick()
                }
            )
            if (onActivityClick != null) {
                ListItem(
                    headlineContent = { Text(stringResource(R.string.sheet_log_activity)) },
                    supportingContent = { Text(stringResource(R.string.sheet_log_activity_desc)) },
                    leadingContent = {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = null,
                            tint = BurnAccent
                        )
                    },
                    modifier = Modifier.clickable {
                        onDismiss()
                        onActivityClick()
                    }
                )
            }
        }
    }
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OmadTimePickerDialog(
    initialMinutesOfDay: Int,
    is24Hour: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
    maxMinutesOfDay: Int? = null
) {
    val context = LocalContext.current
    val clamped = ((initialMinutesOfDay % 1440) + 1440) % 1440
    val state = rememberTimePickerState(
        initialHour = clamped / 60,
        initialMinute = clamped % 60,
        is24Hour = is24Hour
    )
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimePicker(state = state)
                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        val picked = state.hour * 60 + state.minute
                        if (maxMinutesOfDay != null && picked > maxMinutesOfDay) {
                            errorMessage = context.getString(R.string.error_future_time_select)
                        } else {
                            errorMessage = null
                            onConfirm(picked)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OmadDatePickerDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    maxDate: LocalDate? = null,
    title: String? = null
) {
    val activeContext = LocalContext.current
    val activeResources = LocalResources.current
    val activeConfig = LocalConfiguration.current
    val activeLayoutDir = LocalLayoutDirection.current
    val activeLocale = remember(activeConfig, activeContext) {
        AppLocaleHelper.localeOf(activeContext)
    }
    val firstDayOfWeekPref = LocalFirstDayOfWeek.current
    val pickerLocale = remember(activeLocale, firstDayOfWeekPref) {
        val resolvedFirstDay = AppLocaleHelper.resolveFirstDayOfWeek(firstDayOfWeekPref)
        FirstDayOfWeekPreference.applyResolvedFirstDay(activeLocale, resolvedFirstDay)
    }
    val pickerConfig = remember(activeConfig, pickerLocale) {
        Configuration(activeConfig).apply { setLocale(pickerLocale) }
    }
    val baseFormatter = remember { DatePickerDefaults.dateFormatter() }
    val lockedFormatter = remember(baseFormatter, activeLocale) {
        object : DatePickerFormatter {
            override fun formatMonthYear(monthMillis: Long?, locale: Locale): String? =
                baseFormatter.formatMonthYear(monthMillis, activeLocale)

            override fun formatDate(
                dateMillis: Long?,
                locale: Locale,
                forContentDescription: Boolean
            ): String? = baseFormatter.formatDate(dateMillis, activeLocale, forContentDescription)
        }
    }

    val clampedInitial = if (maxDate != null && initialDate.isAfter(maxDate)) maxDate else initialDate
    val initialMillis = clampedInitial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val selectableDates = remember(maxDate) {
        if (maxDate == null) {
            object : SelectableDates {}
        } else {
            val maxYear = maxDate.year
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    val candidate = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                    return !candidate.isAfter(maxDate)
                }

                override fun isSelectableYear(year: Int): Boolean = year <= maxYear
            }
        }
    }
    key(pickerLocale.toLanguageTag(), maxDate) {
        CompositionLocalProvider(
            LocalContext provides activeContext,
            LocalResources provides activeResources,
            LocalConfiguration provides pickerConfig,
            LocalLayoutDirection provides activeLayoutDir
        ) {
            val state = rememberDatePickerState(
                initialSelectedDateMillis = initialMillis,
                selectableDates = selectableDates
            )
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                        Button(
                            onClick = {
                                val selected = state.selectedDateMillis?.let {
                                    Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                                } ?: clampedInitial
                                val finalDate = if (maxDate != null && selected.isAfter(maxDate)) maxDate else selected
                                onConfirm(finalDate)
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.action_ok))
                        }
                    }
                }
            ) {
                DatePicker(
                    state = state,
                    dateFormatter = lockedFormatter,
                    title = if (title != null) {
                        {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(PaddingValues(start = 24.dp, end = 12.dp, top = 16.dp))
                            )
                        }
                    } else {
                        {
                            DatePickerDefaults.DatePickerTitle(
                                displayMode = state.displayMode,
                                modifier = Modifier.padding(PaddingValues(start = 24.dp, end = 12.dp, top = 16.dp))
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
fun DiscardConfirmationDialog(
    title: String,
    body: String,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(
                    text = stringResource(R.string.action_discard),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(stringResource(R.string.action_keep_editing))
            }
        }
    )
}