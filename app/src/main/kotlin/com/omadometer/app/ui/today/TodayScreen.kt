package com.omadometer.app.ui.today

import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.data.local.ActivityEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.R
import com.omadometer.app.domain.logic.OmadTimerCalculator
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.DashboardVisibilityConfig
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.util.AiErrorLocalizer
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.OmadPhase
import com.omadometer.app.domain.model.OmadScheduleConfig
import com.omadometer.app.ui.components.ActivitySummaryCard
import com.omadometer.app.ui.components.BurnAccent
import com.omadometer.app.ui.components.DailyNutritionSummaryCard
import com.omadometer.app.ui.components.MealSummaryCard
import com.omadometer.app.ui.components.WeighInDialog
import com.omadometer.app.ui.summary.DailySummaryConfirmDialog
import com.omadometer.app.ui.summary.DailySummaryEmptyDayDialog
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDateTime
import kotlinx.coroutines.delay

private sealed interface HomeTimelineEntry {
    val sortMinute: Int
    val sortTimestamp: Long
    val listKey: String

    data class Meal(val data: MealWithItems) : HomeTimelineEntry {
        override val sortMinute: Int get() = data.meal.minutesOfDay
        override val sortTimestamp: Long get() = data.meal.timestampEpochMs
        override val listKey: String get() = "meal_${data.meal.id}"
    }

    data class Activity(val data: ActivityEntity) : HomeTimelineEntry {
        override val sortMinute: Int get() = data.minutesOfDay
        override val sortTimestamp: Long get() = data.timestampEpochMs
        override val listKey: String get() = "act_${data.id}"
    }
}

@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onTakePhotoClick: (dateIso: String) -> Unit,
    onPickGalleryResult: (dateIso: String, uri: Uri) -> Unit,
    onLogWithoutPhotoClick: (dateIso: String) -> Unit,
    onLogActivityClick: (dateIso: String) -> Unit,
    onMealClick: (dateIso: String, mealId: String) -> Unit,
    onActivityClick: (dateIso: String, activityId: String) -> Unit,
    onOpenWeightTab: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAiSettings: () -> Unit = onOpenSettings,
    onOpenSchedulesSettings: () -> Unit = onOpenSettings,
    onOpenDailySummary: (dateIso: String, autoGenerate: Boolean) -> Unit = { _, _ -> }
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val snackbarHostState = remember { SnackbarHostState() }
    var showWeighInDialog by remember { mutableStateOf(false) }
    var showSummaryEmptyDialog by remember { mutableStateOf(false) }
    var showSummaryConfirmDialog by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPickGalleryResult(state.todayDate.toString(), uri)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    if (showWeighInDialog) {
        WeighInDialog(
            existingProfile = state.settings.userProfile,
            isImperial = isImperial,
            timeFormat = state.settings.timeFormat,
            dateFormat = state.settings.dateFormat,
            isSystem24Hour = isSystem24Hour,
            initialDate = state.todayDate,
            onDismiss = { showWeighInDialog = false },
            onSave = { weightKg, date, minutes, updatedProfile ->
                showWeighInDialog = false
                viewModel.logWeighIn(weightKg, date, minutes, updatedProfile)
            }
        )
    }

    val todayDateIso = state.todayDate.toString()
    val todayDateLabel = DateTimeFormatters.formatDate(state.todayDate, state.settings.dateFormat, context)
    val hasEntriesToday = state.meals.isNotEmpty() ||
        state.activities.isNotEmpty() ||
        state.todayLatestWeighIn != null

    if (showSummaryEmptyDialog) {
        DailySummaryEmptyDayDialog(
            dateLabel = todayDateLabel,
            onDismiss = { showSummaryEmptyDialog = false }
        )
    }

    if (showSummaryConfirmDialog) {
        DailySummaryConfirmDialog(
            dateLabel = todayDateLabel,
            isRegenerate = false,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            onDismiss = { showSummaryConfirmDialog = false },
            onConfirm = {
                showSummaryConfirmDialog = false
                onOpenDailySummary(todayDateIso, true)
            }
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        TodayContent(
            state = state,
            isSystem24Hour = isSystem24Hour,
            isImperial = isImperial,
            onTakePhotoClick = { onTakePhotoClick(state.todayDate.toString()) },
            onPickGalleryClick = {
                photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onLogWithoutPhotoClick = { onLogWithoutPhotoClick(state.todayDate.toString()) },
            onLogActivityClick = { onLogActivityClick(state.todayDate.toString()) },
            onWeighInClick = { showWeighInDialog = true },
            onOpenWeightTab = onOpenWeightTab,
            onMealClick = { mealId -> onMealClick(state.todayDate.toString(), mealId) },
            onActivityClick = { activityId -> onActivityClick(state.todayDate.toString(), activityId) },
            onOpenSettings = onOpenSettings,
            onOpenAiSettings = onOpenAiSettings,
            onOpenSchedulesSettings = onOpenSchedulesSettings,
            onDailySummaryClick = {
                when {
                    state.todayDailySummary != null -> onOpenDailySummary(todayDateIso, false)
                    !hasEntriesToday -> showSummaryEmptyDialog = true
                    else -> showSummaryConfirmDialog = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
        )
    }
}

@Composable
fun TodayContent(
    state: TodayUiState,
    isSystem24Hour: Boolean,
    isImperial: Boolean,
    onTakePhotoClick: () -> Unit,
    onPickGalleryClick: () -> Unit,
    onLogWithoutPhotoClick: () -> Unit,
    onLogActivityClick: () -> Unit,
    onWeighInClick: () -> Unit,
    onOpenWeightTab: () -> Unit,
    onMealClick: (String) -> Unit,
    onActivityClick: (String) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAiSettings: () -> Unit = onOpenSettings,
    onOpenSchedulesSettings: () -> Unit = onOpenSettings,
    onDailySummaryClick: () -> Unit = {}
) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L)
        }
    }

    val context = LocalContext.current
    val timerStatus = remember(state.settings.omadSchedule, now, state.settings.timeFormat, isSystem24Hour, context) {
        OmadTimerCalculator.computeStatus(
            context = context,
            config = state.settings.omadSchedule,
            now = now,
            timeFormat = state.settings.timeFormat,
            isSystem24Hour = isSystem24Hour
        )
    }

    val activeKey = state.settings.apiKeys.firstOrNull { it.isActive }

    val entries = remember(state.meals, state.activities) {
        (state.meals.map { HomeTimelineEntry.Meal(it) } +
            state.activities.map { HomeTimelineEntry.Activity(it) })
            .sortedWith(compareByDescending<HomeTimelineEntry> { it.sortMinute }.thenByDescending { it.sortTimestamp })
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Left,
                    modifier = Modifier.fillMaxWidth()
                )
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
                                text = stringResource(R.string.home_setup_ai_prompt),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val setupTint = MaterialTheme.colorScheme.onTertiaryContainer
                        OutlinedButton(
                            onClick = onOpenAiSettings,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, setupTint.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = setupTint)
                        ) {
                            Text(stringResource(R.string.home_action_setup))
                        }
                    }
                }
            }
        } else if (state.settings.aiAccessMode == AiAccessMode.BUILT_IN) {
            val builtIn = state.settings.builtInAi
            if (builtIn.isConfigured &&
                (builtIn.validationStatus == ApiKeyValidationStatus.INVALID ||
                    builtIn.validationStatus == ApiKeyValidationStatus.RATE_LIMITED)
            ) {
                item {
                    val isError = builtIn.validationStatus == ApiKeyValidationStatus.INVALID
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
                                    text = stringResource(
                                        R.string.home_builtin_issue_prefix,
                                        AiErrorLocalizer.localizeStatus(
                                            context = LocalContext.current,
                                            status = builtIn.validationStatus,
                                            rawMessage = builtIn.validationMessage,
                                            isAccount = true
                                        )
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = contentTint
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedButton(
                                onClick = onOpenAiSettings,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                border = BorderStroke(1.dp, contentTint.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = contentTint)
                            ) {
                                Text(stringResource(R.string.home_action_fix))
                            }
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
                                text = stringResource(
                                    R.string.home_key_issue_format,
                                    activeKey.friendlyName,
                                    AiErrorLocalizer.localizeStatus(
                                        context = LocalContext.current,
                                        status = activeKey.validationStatus,
                                        rawMessage = activeKey.validationMessage,
                                        isAccount = false
                                    )
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = contentTint
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onOpenAiSettings,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            border = BorderStroke(1.dp, contentTint.copy(alpha = 0.55f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = contentTint)
                        ) {
                            Text(stringResource(R.string.home_action_fix_key))
                        }
                    }
                }
            }
        }

        if (state.settings.dashboardVisibility.showFastingSchedule) {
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
                    shape = RoundedCornerShape(18.dp),
                    color = cardColor,
                    onClick = onOpenSchedulesSettings
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = timerStatus.headline,
                                style = MaterialTheme.typography.labelMedium,
                                color = contentColor.copy(alpha = 0.85f)
                            )
                            Text(
                                text = timerStatus.countdownText,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = contentColor
                            )
                            Text(
                                text = timerStatus.scheduleSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = contentColor.copy(alpha = 0.8f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Schedule,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = contentColor
                        )
                    }
                }
            }
        }

        item {
            DailyNutritionSummaryCard(
                consumed = state.consumedTotals,
                caloriesBurned = state.caloriesBurned,
                targets = state.settings.targets,
                visibility = state.settings.dashboardVisibility,
                isLegacyDay = false,
                onMissingTargetClick = onOpenSettings
            )
        }

        if (state.settings.dashboardVisibility.showWeightGoal) {
            item {
                val latestWeight = state.latestWeighInOverall
                val desiredKg = state.settings.userProfile.desiredWeightKg
                val heightCm = state.settings.userProfile.heightCm
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    tonalElevation = 2.dp,
                    onClick = onOpenWeightTab,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MonitorWeight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val weightBmiDisplay = latestWeight?.let {
                                    val weightText = UnitConverter.formatWeight(context, it.weightKg, isImperial)
                                    val bmiText = UnitConverter.formatBmi(context, it.weightKg, heightCm)
                                    if (bmiText != null) {
                                        stringResource(R.string.home_weight_bmi_format, weightText, bmiText)
                                    } else {
                                        stringResource(R.string.home_weight_only_format, weightText)
                                    }
                                } ?: stringResource(R.string.home_no_weighin_logged)
                                var weightBmiScale by remember(weightBmiDisplay) {
                                    mutableFloatStateOf(1f)
                                }
                                Text(
                                    text = weightBmiDisplay,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = MaterialTheme.typography.titleSmall.fontSize * weightBmiScale,
                                    maxLines = 1,
                                    softWrap = false,
                                    onTextLayout = { result ->
                                        if (result.didOverflowWidth && weightBmiScale > 0.65f) {
                                            weightBmiScale = (weightBmiScale * 0.92f).coerceAtLeast(0.65f)
                                        }
                                    }
                                )
                                when {
                                    latestWeight != null && desiredKg != null -> {
                                        Text(
                                            text = UnitConverter.formatRemainingWeight(
                                                context = context,
                                                currentKg = latestWeight.weightKg,
                                                desiredKg = desiredKg,
                                                isImperial = isImperial
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    desiredKg != null -> {
                                        Text(
                                            text = stringResource(
                                                R.string.home_goal_format,
                                                UnitConverter.formatWeight(context, desiredKg, isImperial)
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    else -> {
                                        Text(
                                            text = stringResource(R.string.home_set_desired_weight_settings),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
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
                                if (state.isAutoTargetsUpdating) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Text(
                                            text = stringResource(R.string.home_updating_ai_targets),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        FilledTonalButton(
                            onClick = onWeighInClick,
                            modifier = Modifier.heightIn(min = 40.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(stringResource(R.string.action_weigh_in), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Daily Summary card below Weight card, above Log a Meal or Activity
        if (state.settings.dashboardVisibility.showDailySummary) {
            item {
                val savedSummary = state.todayDailySummary
                val hasAnyTodayEntry = state.meals.isNotEmpty() ||
                    state.activities.isNotEmpty() ||
                    state.todayLatestWeighIn != null
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (savedSummary != null) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    },
                    onClick = onDailySummaryClick
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = if (savedSummary != null) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            }
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.daily_summary_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (savedSummary != null) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                            Text(
                                text = when {
                                    savedSummary != null -> savedSummary.headline
                                    hasAnyTodayEntry -> stringResource(R.string.daily_summary_home_generate_prompt)
                                    else -> stringResource(R.string.daily_summary_home_empty_prompt)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (savedSummary != null) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = if (savedSummary != null) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.home_log_section_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onTakePhotoClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_camera), maxLines = 1, softWrap = false)
                    }
                    FilledTonalButton(
                        onClick = onPickGalleryClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_gallery), maxLines = 1, softWrap = false)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onLogWithoutPhotoClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.EditNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.home_log_without_photo_btn), maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onLogActivityClick,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocalFireDepartment,
                            contentDescription = null,
                            tint = BurnAccent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.metric_activity), maxLines = 1, softWrap = false)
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
                    text = stringResource(R.string.home_todays_entries),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (entries.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.home_entries_logged_count, entries.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (entries.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.home_no_entries_today),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
        } else {
            items(entries, key = { it.listKey }) { entry ->
                when (entry) {
                    is HomeTimelineEntry.Meal -> {
                        MealSummaryCard(
                            mealWithItems = entry.data,
                            timeFormat = state.settings.timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            onClick = { onMealClick(entry.data.meal.id) }
                        )
                    }
                    is HomeTimelineEntry.Activity -> {
                        ActivitySummaryCard(
                            activity = entry.data,
                            timeFormat = state.settings.timeFormat,
                            isSystem24Hour = isSystem24Hour,
                            onClick = { onActivityClick(entry.data.id) }
                        )
                    }
                }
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
                caloriesBurned = 350.0,
                settings = com.omadometer.app.data.preferences.AppSettings(
                    targets = NutritionTargets(calories = 2000, proteinGrams = 150, carbsGrams = null, fatGrams = 70, caloriesBurned = 400),
                    dashboardVisibility = DashboardVisibilityConfig(),
                    omadSchedule = OmadScheduleConfig(
                        mode = OmadMode.EATING_WINDOW,
                        startMinutesOfDay = 17 * 60,
                        endMinutesOfDay = 19 * 60
                    )
                )
            ),
            isSystem24Hour = true,
            isImperial = false,
            onTakePhotoClick = {},
            onPickGalleryClick = {},
            onLogWithoutPhotoClick = {},
            onLogActivityClick = {},
            onWeighInClick = {},
            onOpenWeightTab = {},
            onMealClick = {},
            onActivityClick = {},
            onOpenSettings = {}
        )
    }
}