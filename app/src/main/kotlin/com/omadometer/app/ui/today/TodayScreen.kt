package com.omadometer.app.ui.today

import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadPhase
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.ui.components.DailyNutritionSummaryCard
import com.omadometer.app.ui.components.MealSummaryCard
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDateTime
import kotlinx.coroutines.delay

@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onTakePhotoClick: (dateIso: String) -> Unit,
    onPickGalleryResult: (dateIso: String, uri: Uri) -> Unit,
    onLogWithoutPhotoClick: (dateIso: String) -> Unit,
    onMealClick: (dateIso: String, mealId: String) -> Unit,
    onOpenDayTimeline: (dateIso: String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickGalleryResult(state.todayDate.toString(), uri)
        }
    }

    TodayContent(
        state = state,
        isSystem24Hour = isSystem24Hour,
        onTakePhotoClick = { onTakePhotoClick(state.todayDate.toString()) },
        onPickGalleryClick = {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        onLogWithoutPhotoClick = { onLogWithoutPhotoClick(state.todayDate.toString()) },
        onMealClick = { mealId -> onMealClick(state.todayDate.toString(), mealId) },
        onOpenDayTimeline = { onOpenDayTimeline(state.todayDate.toString()) },
        onOpenSettings = onOpenSettings,
        modifier = modifier
    )
}

@Composable
fun TodayContent(
    state: TodayUiState,
    isSystem24Hour: Boolean,
    onTakePhotoClick: () -> Unit,
    onPickGalleryClick: () -> Unit,
    onLogWithoutPhotoClick: () -> Unit,
    onMealClick: (String) -> Unit,
    onOpenDayTimeline: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L)
        }
    }

    val timerStatus = remember(state.settings.omadSchedule, now, state.settings.timeFormat, isSystem24Hour) {
        OmadTimerCalculator.computeStatus(
            config = state.settings.omadSchedule,
            now = now,
            timeFormat = state.settings.timeFormat,
            isSystem24Hour = isSystem24Hour
        )
    }

    val dateFormatted = DateTimeFormatters.formatDate(state.todayDate, state.settings.dateFormat)
    val activeKey = state.settings.apiKeys.firstOrNull { it.isActive }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "OMADometer",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Today \u00B7 $dateFormatted",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onOpenDayTimeline) {
                    Text("24h View")
                }
            }
        }

        if (!state.hasActiveApiKey) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Add your Gemini API key in Settings to scan meals.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(onClick = onOpenSettings) {
                            Text("Add Key")
                        }
                    }
                }
            }
        } else if (
            activeKey != null &&
            (activeKey.validationStatus == ApiKeyValidationStatus.INVALID ||
                activeKey.validationStatus == ApiKeyValidationStatus.RATE_LIMITED)
        ) {
            item {
                val isError = activeKey.validationStatus == ApiKeyValidationStatus.INVALID
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isError) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                ) {
                    val contentTint = if (isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Warning,
                                contentDescription = null,
                                tint = contentTint
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "${activeKey.friendlyName}: ${activeKey.validationMessage ?: "Check API key in Settings."}",
                                style = MaterialTheme.typography.bodySmall,
                                color = contentTint
                            )
                        }
                        TextButton(onClick = onOpenSettings) {
                            Text("Fix Key")
                        }
                    }
                }
            }
        }

        item {
            val cardColor = when (timerStatus.phase) {
                OmadPhase.EATING_WINDOW_OPEN, OmadPhase.MEAL_TIME_NOW ->
                    MaterialTheme.colorScheme.primaryContainer
                OmadPhase.MEAL_TIME_APPROACHING ->
                    MaterialTheme.colorScheme.secondaryContainer
                OmadPhase.FASTING, OmadPhase.OFF ->
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
            }
            val contentColor = when (timerStatus.phase) {
                OmadPhase.EATING_WINDOW_OPEN, OmadPhase.MEAL_TIME_NOW ->
                    MaterialTheme.colorScheme.onPrimaryContainer
                OmadPhase.MEAL_TIME_APPROACHING ->
                    MaterialTheme.colorScheme.onSecondaryContainer
                OmadPhase.FASTING, OmadPhase.OFF ->
                    MaterialTheme.colorScheme.onSurface
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = cardColor,
                onClick = onOpenSettings
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = timerStatus.headline,
                            style = MaterialTheme.typography.labelLarge,
                            color = contentColor.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timerStatus.countdownText,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timerStatus.scheduleSubtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.8f)
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = contentColor
                    )
                }
            }
        }

        item {
            DailyNutritionSummaryCard(
                consumed = state.consumedTotals,
                targets = state.settings.targets,
                visibility = state.settings.dashboardVisibility,
                onMissingTargetClick = onOpenSettings
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Log a Meal",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onTakePhotoClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Camera")
                    }
                    FilledTonalButton(
                        onClick = onPickGalleryClick,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Gallery")
                    }
                }
                OutlinedButton(
                    onClick = onLogWithoutPhotoClick,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Log Without Photo (Enter Foods)")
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
                    text = "Today's Meals",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.meals.isNotEmpty()) {
                    Text(
                        text = "${state.meals.size} logged",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.meals.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No meals logged today yet. Snap a photo or enter your foods above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(state.meals, key = { it.meal.id }) { meal ->
                MealSummaryCard(
                    mealWithItems = meal,
                    timeFormat = state.settings.timeFormat,
                    isSystem24Hour = isSystem24Hour,
                    onClick = { onMealClick(meal.meal.id) }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun TodayContentPreview() {
    OMADometerTheme {
        TodayContent(
            state = TodayUiState(
                consumedTotals = NutritionTotals(calories = 1320.0, proteinGrams = 94.0, carbsGrams = 62.0, fatGrams = 58.0),
                settings = com.omadometer.app.data.preferences.AppSettings(
                    targets = NutritionTargets(calories = 2000, proteinGrams = 150, carbsGrams = null, fatGrams = 70),
                    dashboardVisibility = DashboardVisibilityConfig(),
                    omadSchedule = OmadScheduleConfig(
                        mode = OmadMode.EATING_WINDOW,
                        startMinutesOfDay = 17 * 60,
                        endMinutesOfDay = 19 * 60
                    )
                )
            ),
            isSystem24Hour = true,
            onTakePhotoClick = {},
            onPickGalleryClick = {},
            onLogWithoutPhotoClick = {},
            onMealClick = {},
            onOpenDayTimeline = {},
            onOpenSettings = {}
        )
    }
}