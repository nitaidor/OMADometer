package com.omadometer.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.theme.CarbsAccent
import com.omadometer.app.ui.theme.FatAccent
import com.omadometer.app.ui.theme.ProteinAccent
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

@Composable
fun DailyNutritionSummaryCard(
    consumed: NutritionTotals,
    targets: NutritionTargets,
    visibility: DashboardVisibilityConfig,
    modifier: Modifier = Modifier,
    unsetTargetSubtitle: String = "For this date",
    onMissingTargetClick: (() -> Unit)? = null
) {
    val anyVisible = visibility.showCalories || visibility.showProtein ||
        visibility.showCarbs || visibility.showFat

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!anyVisible) {
                Text(
                    text = "All dashboard nutrition metrics are hidden in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                return@Column
            }

            if (visibility.showCalories) {
                CaloriesHeadlineSection(
                    consumedKcal = consumed.calories,
                    targetKcal = targets.calories,
                    unsetTargetSubtitle = unsetTargetSubtitle,
                    onMissingTargetClick = onMissingTargetClick
                )
            }

            val visibleMacros = buildList {
                if (visibility.showProtein) add(Triple("Protein", consumed.proteinGrams to targets.proteinGrams, ProteinAccent))
                if (visibility.showCarbs) add(Triple("Carbs", consumed.carbsGrams to targets.carbsGrams, CarbsAccent))
                if (visibility.showFat) add(Triple("Fat", consumed.fatGrams to targets.fatGrams, FatAccent))
            }

            if (visibleMacros.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    visibleMacros.forEach { (label, pair, accent) ->
                        MacroTargetCard(
                            label = label,
                            consumedGrams = pair.first,
                            targetGrams = pair.second,
                            accent = accent,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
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
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header row: short labels only so huge calorie numbers below never crush the target column
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = "Calories",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (targetKcal != null && targetKcal > 0) {
                val remaining = targetKcal - consumedRounded
                val remainingLabel = if (remaining >= 0) "$remaining kcal left" else "${-remaining} kcal over"
                val remainingColor = if (remaining >= 0) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = remainingLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = remainingColor
                    )
                    Text(
                        text = "Target: $targetKcal kcal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val subtitle = if (onMissingTargetClick != null) "Tap to configure" else unsetTargetSubtitle
                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier
                        .alpha(0.45f)
                        .testTag("calories_target_unset")
                        .then(
                            if (onMissingTargetClick != null) {
                                Modifier.clickable(onClick = onMissingTargetClick)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Text(
                        text = "No target set",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Full-width calorie value underneath: wraps cleanly for giant numbers with zero blank space
        Text(
            text = "${PortionRatioEngine.formatCalories(consumedKcal)} kcal",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(2.dp))

        if (targetKcal != null && targetKcal > 0) {
            val progress = (consumedKcal / targetKcal.toDouble()).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (consumedKcal > targetKcal) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        } else {
            LinearProgressIndicator(
                progress = { 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .alpha(0.30f),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MacroTargetCard(
    label: String,
    consumedGrams: Double,
    targetGrams: Int?,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.testTag("macro_card_${label.lowercase()}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "${PortionRatioEngine.formatMacro(consumedGrams)}g",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (targetGrams != null && targetGrams > 0) {
                val progress = (consumedGrams / targetGrams.toDouble()).toFloat().coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = accent
                )
                Text(
                    text = "of ${targetGrams}g",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LinearProgressIndicator(
                    progress = { 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .alpha(0.28f),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "No target",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .alpha(0.45f)
                        .testTag("macro_target_unset_${label.lowercase()}")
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
    val totals = MealRepository.computeTotals(listOf(mealWithItems))
    val timeLabel = DateTimeFormatters.formatTime(
        minutesOfDay = mealWithItems.meal.minutesOfDay,
        preference = timeFormat,
        isSystem24Hour = isSystem24Hour
    )
    val thumbFile = mealWithItems.meal.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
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
                        text = mealWithItems.meal.title.ifBlank { "Meal" },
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
                    text = "${PortionRatioEngine.formatCalories(totals.calories)} kcal \u00B7 " +
                        "P ${PortionRatioEngine.formatMacro(totals.proteinGrams)}g \u00B7 " +
                        "C ${PortionRatioEngine.formatMacro(totals.carbsGrams)}g \u00B7 " +
                        "F ${PortionRatioEngine.formatMacro(totals.fatGrams)}g",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${mealWithItems.items.size} item${if (mealWithItems.items.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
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
    onTextClick: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(bottom = 24.dp)) {
            Text(
                text = "Log a Meal",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
            )
            ListItem(
                headlineContent = { Text("Take Photo") },
                supportingContent = { Text("Scan your plate with Camera + Gemini AI") },
                leadingContent = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onCameraClick()
                }
            )
            ListItem(
                headlineContent = { Text("Choose from Gallery") },
                supportingContent = { Text("Pick an existing meal photo to scan") },
                leadingContent = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onGalleryClick()
                }
            )
            ListItem(
                headlineContent = { Text("Log Without Photo") },
                supportingContent = { Text("Enter foods in a list for one batch AI lookup") },
                leadingContent = { Icon(Icons.Default.EditNote, contentDescription = null) },
                modifier = Modifier.clickable {
                    onDismiss()
                    onTextClick()
                }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmadTimePickerDialog(
    initialMinutesOfDay: Int,
    is24Hour: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    val clamped = ((initialMinutesOfDay % 1440) + 1440) % 1440
    val state = rememberTimePickerState(
        initialHour = clamped / 60,
        initialMinute = clamped % 60,
        is24Hour = is24Hour
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { TimePicker(state = state) },
        confirmButton = {
            TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmadDatePickerDialog(
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val initialMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val selected = state.selectedDateMillis?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                } ?: initialDate
                onConfirm(selected)
            }) {
                Text("OK")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    ) {
        DatePicker(state = state)
    }
}