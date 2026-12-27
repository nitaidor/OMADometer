package com.omadometer.app.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.domain.logic.EnergyBalanceCalculator
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.ui.components.AutoFitSingleLineText
import com.omadometer.app.ui.components.NumericOutlinedTextField
import com.omadometer.app.ui.components.OmadDatePickerDialog
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

private val LEAD_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 45, 60)

private enum class MacroInputMode {
    GRAMS,
    PERCENT
}

private sealed interface ActiveTimePickerTarget {
    data object OmadMeal : ActiveTimePickerTarget
    data class WindowStart(val index: Int) : ActiveTimePickerTarget
    data class WindowClose(val index: Int) : ActiveTimePickerTarget
    data object WeighInReminder : ActiveTimePickerTarget
    data object DailySummaryReminder : ActiveTimePickerTarget
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UserSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val schedule = settings.omadSchedule
    val profile = settings.userProfile

    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val is24HourDisplay = DateTimeFormatters.is24Hour(settings.timeFormat, isSystem24Hour)
    val isImperial = UnitConverter.isImperial(settings.measurementUnit)
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showBirthDatePicker by remember { mutableStateOf(false) }
    var timePickerTarget by remember { mutableStateOf<ActiveTimePickerTarget?>(null) }
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    var canScheduleExactAlarms by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
            } else {
                true
            }
        )
    }

    val latestSettings by rememberUpdatedState(settings)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val nowAllowed =
                    context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
                if (nowAllowed != canScheduleExactAlarms) {
                    canScheduleExactAlarms = nowAllowed
                    if (nowAllowed) {
                        app.container.reminderScheduler.rescheduleAll(
                            config = latestSettings.omadSchedule,
                            timeFormat = latestSettings.timeFormat
                        )
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingNotificationAction?.invoke()
        }
        pendingNotificationAction = null
    }

    fun runWithNotificationPermission(onPermitted: () -> Unit) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            onPermitted()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onPermitted()
        } else {
            pendingNotificationAction = onPermitted
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(state.statusMessageId, state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Long
            )
            viewModel.dismissStatusMessage()
        }
    }

    val hasAnyProfileData = profile.heightCm != null ||
        profile.birthDateIso != null ||
        profile.sex != null ||
        profile.desiredWeightKg != null ||
        profile.activityLevel != null

    var isEditingProfile by remember { mutableStateOf(false) }
    var initializedProfileMode by remember { mutableStateOf(false) }

    LaunchedEffect(state.isLoaded, hasAnyProfileData) {
        if (state.isLoaded && !initializedProfileMode) {
            isEditingProfile = !hasAnyProfileData
            initializedProfileMode = true
        }
    }

    var heightCmText by remember { mutableStateOf("") }
    var heightFeetText by remember { mutableStateOf("") }
    var heightInchesText by remember { mutableStateOf("") }
    var birthDateIso by remember { mutableStateOf<String?>(null) }
    var selectedSex by remember { mutableStateOf<BiologicalSex?>(null) }
    var selectedActivityLevel by remember { mutableStateOf<ActivityLevel?>(null) }
    var desiredWeightText by remember { mutableStateOf("") }

    fun syncProfileDraftFromSaved() {
        if (!isImperial) {
            heightCmText = profile.heightCm?.let { UnitConverter.formatDecimal(it, 1) }.orEmpty()
            heightFeetText = ""
            heightInchesText = ""
        } else {
            heightCmText = ""
            if (profile.heightCm != null) {
                val (ft, inc) = UnitConverter.cmToFeetAndInches(profile.heightCm)
                heightFeetText = ft.toString()
                heightInchesText = inc.toString()
            } else {
                heightFeetText = ""
                heightInchesText = ""
            }
        }
        birthDateIso = profile.birthDateIso
        selectedSex = profile.sex
        selectedActivityLevel = profile.activityLevel
        desiredWeightText = profile.desiredWeightKg?.let {
            UnitConverter.formatWeightValue(it, isImperial, maxDecimals = 1)
        }.orEmpty()
    }

    LaunchedEffect(profile, isImperial) {
        syncProfileDraftFromSaved()
    }

    if (showBirthDatePicker) {
        val defaultDob = birthDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now().minusYears(30)
        OmadDatePickerDialog(
            initialDate = defaultDob,
            maxDate = LocalDate.now(),
            title = stringResource(R.string.settings_dob_label),
            onDismiss = { showBirthDatePicker = false },
            onConfirm = { picked ->
                birthDateIso = picked.toString()
                showBirthDatePicker = false
            }
        )
    }

    timePickerTarget?.let { target ->
        val resolvedWindows = schedule.resolvedEatingWindows()
        val initialMinutes = when (target) {
            ActiveTimePickerTarget.OmadMeal -> schedule.startMinutesOfDay
            is ActiveTimePickerTarget.WindowStart ->
                resolvedWindows.getOrNull(target.index)?.startMinutesOfDay ?: schedule.startMinutesOfDay
            is ActiveTimePickerTarget.WindowClose ->
                resolvedWindows.getOrNull(target.index)?.endMinutesOfDay
                    ?: (schedule.endMinutesOfDay ?: ((schedule.startMinutesOfDay + 120) % 1440))
            ActiveTimePickerTarget.WeighInReminder -> schedule.weighInReminderMinutesOfDay
            ActiveTimePickerTarget.DailySummaryReminder -> schedule.dailySummaryReminderMinutesOfDay
        }
        val dialogTitle = when (target) {
            ActiveTimePickerTarget.OmadMeal -> stringResource(R.string.settings_omad_meal_picker)
            is ActiveTimePickerTarget.WindowStart -> stringResource(R.string.settings_window_start_picker)
            is ActiveTimePickerTarget.WindowClose -> stringResource(R.string.settings_window_close_picker)
            ActiveTimePickerTarget.WeighInReminder -> stringResource(R.string.settings_weighin_picker)
            ActiveTimePickerTarget.DailySummaryReminder -> stringResource(R.string.settings_daily_summary_picker)
        }
        OmadTimePickerDialog(
            initialMinutesOfDay = initialMinutes,
            is24Hour = is24HourDisplay,
            title = dialogTitle,
            onDismiss = { timePickerTarget = null },
            onConfirm = { pickedMinutes ->
                timePickerTarget = null
                when (target) {
                    ActiveTimePickerTarget.OmadMeal ->
                        viewModel.updateOmadSchedule(schedule.copy(startMinutesOfDay = pickedMinutes))
                    ActiveTimePickerTarget.WeighInReminder ->
                        viewModel.updateOmadSchedule(schedule.copy(weighInReminderMinutesOfDay = pickedMinutes))
                    ActiveTimePickerTarget.DailySummaryReminder ->
                        viewModel.updateOmadSchedule(schedule.copy(dailySummaryReminderMinutesOfDay = pickedMinutes))
                    is ActiveTimePickerTarget.WindowStart,
                    is ActiveTimePickerTarget.WindowClose -> {
                        val idx = when (target) {
                            is ActiveTimePickerTarget.WindowStart -> target.index
                            is ActiveTimePickerTarget.WindowClose -> target.index
                            else -> 0
                        }
                        val currentWindow = resolvedWindows.getOrNull(idx) ?: return@OmadTimePickerDialog
                        val candidate = if (target is ActiveTimePickerTarget.WindowStart) {
                            currentWindow.copy(startMinutesOfDay = pickedMinutes)
                        } else {
                            currentWindow.copy(endMinutesOfDay = pickedMinutes)
                        }
                        if (candidate.endMinutesOfDay <= candidate.startMinutesOfDay) {
                            viewModel.showStatusMessage(context.getString(R.string.settings_window_end_after_start))
                            return@OmadTimePickerDialog
                        }
                        val overlapsOther = resolvedWindows.withIndex().any { (otherIdx, other) ->
                            otherIdx != idx && EatingWindow.windowsOverlap(candidate, other)
                        }
                        if (overlapsOther) {
                            viewModel.showStatusMessage(context.getString(R.string.settings_window_overlap_error))
                            return@OmadTimePickerDialog
                        }
                        val nextWindows = resolvedWindows.toMutableList().apply {
                            this[idx] = candidate
                        }.sortedBy { it.startMinutesOfDay }
                        val maxDur = nextWindows.maxOf { it.durationMinutes }
                        val validCloseLeads = schedule.windowCloseLeadMinutes.filter { it < maxDur }
                        val keepCloseEnabled = schedule.notifyBeforeWindowCloseEnabled && validCloseLeads.isNotEmpty()
                        viewModel.updateOmadSchedule(
                            schedule.copy(
                                startMinutesOfDay = nextWindows.first().startMinutesOfDay,
                                endMinutesOfDay = nextWindows.first().endMinutesOfDay,
                                eatingWindows = nextWindows,
                                windowCloseLeadMinutes = validCloseLeads,
                                notifyBeforeWindowCloseEnabled = keepCloseEnabled
                            )
                        )
                    }
                }
            }
        )
    }

    var restingText by remember { mutableStateOf("") }
    var deficitText by remember { mutableStateOf("") }
    var proteinText by remember { mutableStateOf("") }
    var carbsText by remember { mutableStateOf("") }
    var fatText by remember { mutableStateOf("") }
    var macroInputMode by remember { mutableStateOf(MacroInputMode.GRAMS) }
    var proteinPctText by remember { mutableStateOf("") }
    var carbsPctText by remember { mutableStateOf("") }
    var fatPctText by remember { mutableStateOf("") }
    var showAdvancedSplit by remember { mutableStateOf(false) }
    var useCustomActivitySplit by remember { mutableStateOf(false) }
    var actProteinPctText by remember { mutableStateOf("") }
    var actCarbsPctText by remember { mutableStateOf("") }
    var actFatPctText by remember { mutableStateOf("") }
    var autoNotesDraft by remember { mutableStateOf("") }
    var isEditingAutoNotes by remember { mutableStateOf(false) }

    LaunchedEffect(profile.autoTargetsNotes) {
        autoNotesDraft = profile.autoTargetsNotes.orEmpty()
    }

    val hasAnyTargetData = settings.targets.restingCalories != null ||
        settings.targets.dailyDeficitTarget != null ||
        settings.targets.proteinGrams != null ||
        settings.targets.carbsGrams != null ||
        settings.targets.fatGrams != null

    var isEditingTargets by remember { mutableStateOf(false) }
    var initializedTargetsMode by remember { mutableStateOf(false) }

    LaunchedEffect(state.isLoaded, hasAnyTargetData) {
        if (state.isLoaded && !initializedTargetsMode) {
            isEditingTargets = !hasAnyTargetData
            initializedTargetsMode = true
        }
    }

    fun syncTargetsDraftFromSaved() {
        restingText = settings.targets.restingCalories?.toString().orEmpty()
        deficitText = settings.targets.dailyDeficitTarget?.toString().orEmpty()
        proteinText = settings.targets.proteinGrams?.toString().orEmpty()
        carbsText = settings.targets.carbsGrams?.toString().orEmpty()
        fatText = settings.targets.fatGrams?.toString().orEmpty()
        val pcts = EnergyBalanceCalculator.restDayMacroPercentages(
            settings.targets.proteinGrams,
            settings.targets.carbsGrams,
            settings.targets.fatGrams
        )
        if (pcts != null) {
            proteinPctText = pcts.first.toString()
            carbsPctText = pcts.second.toString()
            fatPctText = pcts.third.toString()
        } else {
            proteinPctText = ""
            carbsPctText = ""
            fatPctText = ""
        }
        val hasCustomSplit = settings.targets.activityProteinPct != null &&
            settings.targets.activityCarbsPct != null &&
            settings.targets.activityFatPct != null
        useCustomActivitySplit = hasCustomSplit
        if (hasCustomSplit) {
            actProteinPctText = settings.targets.activityProteinPct.toString()
            actCarbsPctText = settings.targets.activityCarbsPct.toString()
            actFatPctText = settings.targets.activityFatPct.toString()
        } else {
            val defSplit = EnergyBalanceCalculator.defaultActivityMacroSplit(
                settings.targets.proteinGrams,
                settings.targets.carbsGrams,
                settings.targets.fatGrams
            )
            actProteinPctText = defSplit.first.toString()
            actCarbsPctText = defSplit.second.toString()
            actFatPctText = defSplit.third.toString()
        }
    }

    LaunchedEffect(settings.targets) {
        syncTargetsDraftFromSaved()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.imePadding()
            )
        },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_user_section)) },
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
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms) {
                item {
                    ExactAlarmsPermissionBanner()
                }
            }

            // 1. OMAD & Fasting Schedule
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_omad_section)) {
                    val modeOptions = listOf(
                        OmadMode.OFF to stringResource(R.string.settings_omad_off),
                        OmadMode.SINGLE_MEAL_TIME to stringResource(R.string.settings_omad_single),
                        OmadMode.EATING_WINDOW to stringResource(R.string.settings_omad_window)
                    )
                    DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modeOptions.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = schedule.mode == mode,
                                onClick = {
                                    viewModel.updateOmadSchedule(schedule.copy(mode = mode))
                                },
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = modeOptions.size
                                )
                            ) {
                                AutoFitSegmentedLabel(label)
                            }
                        }
                    }

                    when (schedule.mode) {
                        OmadMode.OFF -> {
                            Text(
                                text = stringResource(R.string.settings_omad_off_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OmadMode.SINGLE_MEAL_TIME -> {
                            val timeLabel = DateTimeFormatters.formatTime(
                                schedule.startMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour,
                                context
                            )
                            ScheduleTimeRow(
                                label = stringResource(R.string.settings_daily_omad_time),
                                value = timeLabel,
                                onClick = { timePickerTarget = ActiveTimePickerTarget.OmadMeal }
                            )

                            ReminderToggleWithChips(
                                title = stringResource(R.string.settings_notify_before_meal),
                                checked = schedule.notifyBeforeMealEnabled,
                                selectedLeads = schedule.mealLeadMinutes,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        runWithNotificationPermission {
                                            val leads = schedule.mealLeadMinutes.ifEmpty { listOf(15) }
                                            viewModel.updateOmadSchedule(
                                                schedule.copy(
                                                    notifyBeforeMealEnabled = true,
                                                    mealLeadMinutes = leads
                                                )
                                            )
                                        }
                                    } else {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyBeforeMealEnabled = false)
                                        )
                                    }
                                },
                                onToggleLead = { lead ->
                                    val updated = toggleLeadMinute(schedule.mealLeadMinutes, lead)
                                    viewModel.updateOmadSchedule(
                                        schedule.copy(
                                            mealLeadMinutes = updated,
                                            notifyBeforeMealEnabled = updated.isNotEmpty()
                                        )
                                    )
                                }
                            )
                        }

                        OmadMode.EATING_WINDOW -> {
                            val windows = schedule.resolvedEatingWindows()
                            val maxWindowDuration = windows.maxOfOrNull { it.durationMinutes } ?: 0
                            val disabledCloseLeads = LEAD_MINUTE_OPTIONS
                                .filter { it >= maxWindowDuration }
                                .toSet()
                            val closeHint = if (
                                schedule.notifyBeforeWindowCloseEnabled &&
                                windows.any { w ->
                                    schedule.windowCloseLeadMinutes.any { it >= w.durationMinutes }
                                }
                            ) {
                                stringResource(R.string.settings_window_close_lead_hint)
                            } else {
                                null
                            }

                            windows.forEachIndexed { index, window ->
                                val startLabel = DateTimeFormatters.formatTime(
                                    window.startMinutesOfDay,
                                    settings.timeFormat,
                                    isSystem24Hour,
                                    context
                                )
                                val closeLabel = DateTimeFormatters.formatTime(
                                    window.endMinutesOfDay,
                                    settings.timeFormat,
                                    isSystem24Hour,
                                    context
                                )
                                if (windows.size == 1) {
                                    ScheduleTimeRow(
                                        label = stringResource(R.string.settings_window_starts),
                                        value = startLabel,
                                        onClick = { timePickerTarget = ActiveTimePickerTarget.WindowStart(index) }
                                    )
                                    ScheduleTimeRow(
                                        label = stringResource(R.string.settings_window_closes),
                                        value = closeLabel,
                                        onClick = { timePickerTarget = ActiveTimePickerTarget.WindowClose(index) }
                                    )
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.settings_window_numbered, index + 1),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                IconButton(
                                                    onClick = {
                                                        val nextWindows = windows.toMutableList().apply { removeAt(index) }
                                                        val nextMaxDur = nextWindows.maxOf { it.durationMinutes }
                                                        val validCloseLeads = schedule.windowCloseLeadMinutes.filter { it < nextMaxDur }
                                                        viewModel.updateOmadSchedule(
                                                            schedule.copy(
                                                                startMinutesOfDay = nextWindows.first().startMinutesOfDay,
                                                                endMinutesOfDay = nextWindows.first().endMinutesOfDay,
                                                                eatingWindows = nextWindows,
                                                                windowCloseLeadMinutes = validCloseLeads,
                                                                notifyBeforeWindowCloseEnabled =
                                                                    schedule.notifyBeforeWindowCloseEnabled && validCloseLeads.isNotEmpty()
                                                            )
                                                        )
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = stringResource(R.string.settings_remove_eating_window_desc),
                                                        modifier = Modifier.size(18.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            ScheduleTimeRow(
                                                label = stringResource(R.string.settings_window_starts),
                                                value = startLabel,
                                                onClick = { timePickerTarget = ActiveTimePickerTarget.WindowStart(index) }
                                            )
                                            ScheduleTimeRow(
                                                label = stringResource(R.string.settings_window_closes),
                                                value = closeLabel,
                                                onClick = { timePickerTarget = ActiveTimePickerTarget.WindowClose(index) }
                                            )
                                        }
                                    }
                                }
                            }

                            if (windows.size < EatingWindow.MAX_WINDOWS) {
                                OutlinedButton(
                                    onClick = {
                                        val suggested = EatingWindow.suggestNextWindow(windows)
                                        if (suggested == null) {
                                            viewModel.showStatusMessage(context.getString(R.string.settings_window_no_free_slot))
                                        } else {
                                            val nextWindows = (windows + suggested).sortedBy { it.startMinutesOfDay }
                                            viewModel.updateOmadSchedule(
                                                schedule.copy(
                                                    startMinutesOfDay = nextWindows.first().startMinutesOfDay,
                                                    endMinutesOfDay = nextWindows.first().endMinutesOfDay,
                                                    eatingWindows = nextWindows
                                                )
                                            )
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.settings_add_eating_window))
                                }
                            }

                            ReminderToggleWithChips(
                                title = stringResource(R.string.settings_notify_before_window_start),
                                checked = schedule.notifyBeforeWindowStartEnabled,
                                selectedLeads = schedule.windowStartLeadMinutes,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        runWithNotificationPermission {
                                            val leads = schedule.windowStartLeadMinutes.ifEmpty { listOf(15) }
                                            viewModel.updateOmadSchedule(
                                                schedule.copy(
                                                    notifyBeforeWindowStartEnabled = true,
                                                    windowStartLeadMinutes = leads
                                                )
                                            )
                                        }
                                    } else {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyBeforeWindowStartEnabled = false)
                                        )
                                    }
                                },
                                onToggleLead = { lead ->
                                    val updated = toggleLeadMinute(schedule.windowStartLeadMinutes, lead)
                                    viewModel.updateOmadSchedule(
                                        schedule.copy(
                                            windowStartLeadMinutes = updated,
                                            notifyBeforeWindowStartEnabled = updated.isNotEmpty()
                                        )
                                    )
                                }
                            )

                            ReminderToggleWithChips(
                                title = stringResource(R.string.settings_notify_before_window_close),
                                checked = schedule.notifyBeforeWindowCloseEnabled,
                                selectedLeads = schedule.windowCloseLeadMinutes,
                                disabledLeads = disabledCloseLeads,
                                helperNote = closeHint,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        val validExisting = schedule.windowCloseLeadMinutes.filter { it < maxWindowDuration }
                                        val defaultLead = LEAD_MINUTE_OPTIONS.firstOrNull { it == 15 && it < maxWindowDuration }
                                            ?: LEAD_MINUTE_OPTIONS.lastOrNull { it < maxWindowDuration }
                                        if (validExisting.isEmpty() && defaultLead == null) {
                                            viewModel.showStatusMessage(context.getString(R.string.settings_window_close_lead_hint))
                                        } else {
                                            runWithNotificationPermission {
                                                val leads = validExisting.ifEmpty { listOfNotNull(defaultLead) }
                                                viewModel.updateOmadSchedule(
                                                    schedule.copy(
                                                        notifyBeforeWindowCloseEnabled = true,
                                                        windowCloseLeadMinutes = leads
                                                    )
                                                )
                                            }
                                        }
                                    } else {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyBeforeWindowCloseEnabled = false)
                                        )
                                    }
                                },
                                onToggleLead = { lead ->
                                    if (lead in disabledCloseLeads) return@ReminderToggleWithChips
                                    val updated = toggleLeadMinute(schedule.windowCloseLeadMinutes, lead)
                                        .filter { it < maxWindowDuration }
                                    viewModel.updateOmadSchedule(
                                        schedule.copy(
                                            windowCloseLeadMinutes = updated,
                                            notifyBeforeWindowCloseEnabled = updated.isNotEmpty()
                                        )
                                    )
                                }
                            )
                        }
                    }
                }
            }

            // 2. Weigh-In Reminder
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_weighin_reminder_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_daily_weighin_reminder),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = schedule.notifyWeighInEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    runWithNotificationPermission {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyWeighInEnabled = true)
                                        )
                                    }
                                } else {
                                    viewModel.updateOmadSchedule(
                                        schedule.copy(notifyWeighInEnabled = false)
                                    )
                                }
                            }
                        )
                    }

                    if (schedule.notifyWeighInEnabled) {
                        ScheduleTimeRow(
                            label = stringResource(R.string.settings_daily_summary_reminder_time),
                            value = DateTimeFormatters.formatTime(
                                schedule.weighInReminderMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour,
                                context
                            ),
                            onClick = { timePickerTarget = ActiveTimePickerTarget.WeighInReminder }
                        )
                    }
                }
            }

            // 3. Daily Summary Reminder
            item {
                SettingsSectionCard(title = stringResource(R.string.settings_daily_summary_reminder_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.settings_daily_summary_reminder_title),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        Switch(
                            checked = schedule.notifyDailySummaryEnabled,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    runWithNotificationPermission {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyDailySummaryEnabled = true)
                                        )
                                    }
                                } else {
                                    viewModel.updateOmadSchedule(
                                        schedule.copy(notifyDailySummaryEnabled = false)
                                    )
                                }
                            }
                        )
                    }

                    if (schedule.notifyDailySummaryEnabled) {
                        ScheduleTimeRow(
                            label = stringResource(R.string.settings_daily_summary_reminder_time),
                            value = DateTimeFormatters.formatTime(
                                schedule.dailySummaryReminderMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour,
                                context
                            ),
                            onClick = { timePickerTarget = ActiveTimePickerTarget.DailySummaryReminder }
                        )
                    }
                }
            }

            // 3. Daily Nutrition Targets
            item {
                val isAuto = profile.automaticTargetsEnabled
                val missingFields = AutomaticTargetsManager.missingProfileFields(
                    profile = profile,
                    latestWeightKg = state.latestWeighIn?.weightKg,
                    context = context
                )
                val notSetLabel = stringResource(R.string.label_not_set)

                SettingsSectionCard(title = stringResource(R.string.settings_targets_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 38.dp)
                                .clickable { viewModel.setAutomaticTargetsEnabled(!isAuto) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                Checkbox(
                                    checked = isAuto,
                                    onCheckedChange = { viewModel.setAutomaticTargetsEnabled(it) }
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoFitSingleLineText(
                                text = stringResource(R.string.settings_auto_targets_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                minScale = 0.58f,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (isAuto && missingFields.isEmpty()) {
                            if (state.isAutoTargetsCalculating) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.settings_calculating_ai_targets),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                    OutlinedButton(
                                        onClick = viewModel::recalculateAutomaticTargetsNow,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                        modifier = Modifier.heightIn(min = 36.dp)
                                    ) {
                                        AutoFitSingleLineText(
                                            text = stringResource(R.string.settings_recalculate_now),
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary,
                                            minScale = 0.72f
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isAuto && missingFields.isNotEmpty()) {
                        Text(
                            text = stringResource(
                                R.string.settings_auto_targets_missing,
                                missingFields.joinToString(", ")
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (isAuto) {
                        val savedNotesNorm = profile.autoTargetsNotes?.trim().orEmpty()
                        val notesChanged = autoNotesDraft.trim() != savedNotesNorm
                        if (savedNotesNorm.isNotEmpty() && !isEditingAutoNotes) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_auto_notes_saved_label),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                                            OutlinedButton(
                                                onClick = {
                                                    autoNotesDraft = savedNotesNorm
                                                    isEditingAutoNotes = true
                                                },
                                                enabled = !state.isAutoTargetsCalculating,
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.heightIn(min = 30.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Edit,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = stringResource(R.string.action_edit),
                                                    style = MaterialTheme.typography.labelMedium
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = savedNotesNorm,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = autoNotesDraft,
                                onValueChange = { if (it.length <= 400) autoNotesDraft = it },
                                label = { Text(stringResource(R.string.settings_auto_notes_label)) },
                                placeholder = { Text(stringResource(R.string.settings_auto_notes_placeholder)) },
                                minLines = 2,
                                maxLines = 4,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewAboveIme()
                            )
                            if (notesChanged || (isEditingAutoNotes && savedNotesNorm.isNotEmpty())) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            focusManager.clearFocus()
                                            autoNotesDraft = savedNotesNorm
                                            isEditingAutoNotes = false
                                        },
                                        enabled = !state.isAutoTargetsCalculating
                                    ) {
                                        Text(stringResource(R.string.action_cancel))
                                    }
                                    Button(
                                        onClick = {
                                            focusManager.clearFocus()
                                            viewModel.updateAutoTargetsNotes(autoNotesDraft)
                                            isEditingAutoNotes = false
                                        },
                                        enabled = notesChanged && !state.isAutoTargetsCalculating,
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                        modifier = Modifier.heightIn(min = 38.dp)
                                    ) {
                                        Text(stringResource(R.string.settings_auto_notes_save))
                                    }
                                }
                            }
                        }
                    }

                    if (isAuto || !isEditingTargets) {
                        val restPcts = EnergyBalanceCalculator.restDayMacroPercentages(
                            settings.targets.proteinGrams,
                            settings.targets.carbsGrams,
                            settings.targets.fatGrams
                        )
                        val hasAnyMacro = settings.targets.proteinGrams != null ||
                            settings.targets.carbsGrams != null ||
                            settings.targets.fatGrams != null
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.settings_baseline_burn_label),
                                    value = settings.targets.restingCalories?.let {
                                        stringResource(R.string.metric_calories_value, it.toString())
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.settings_deficit_target_label),
                                    value = when (val d = settings.targets.dailyDeficitTarget) {
                                        null -> notSetLabel
                                        0 -> stringResource(R.string.metric_maintain)
                                        else -> stringResource(R.string.metric_calories_value, d.toString())
                                    }
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.metric_protein),
                                    value = settings.targets.proteinGrams?.let { g ->
                                        if (restPcts != null) {
                                            stringResource(R.string.settings_macro_grams_pct, g, restPcts.first)
                                        } else {
                                            stringResource(R.string.metric_grams_value, g.toString())
                                        }
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.metric_carbs),
                                    value = settings.targets.carbsGrams?.let { g ->
                                        if (restPcts != null) {
                                            stringResource(R.string.settings_macro_grams_pct, g, restPcts.second)
                                        } else {
                                            stringResource(R.string.metric_grams_value, g.toString())
                                        }
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.metric_fat),
                                    value = settings.targets.fatGrams?.let { g ->
                                        if (restPcts != null) {
                                            stringResource(R.string.settings_macro_grams_pct, g, restPcts.third)
                                        } else {
                                            stringResource(R.string.metric_grams_value, g.toString())
                                        }
                                    } ?: notSetLabel
                                )
                                if (settings.targets.hasDynamicEnergyModel && hasAnyMacro) {
                                    val (actP, actC, actF) = EnergyBalanceCalculator.resolveEffectiveActivitySplit(settings.targets)
                                    ProfileReadOnlyRow(
                                        label = stringResource(R.string.settings_activity_split_label),
                                        value = stringResource(R.string.settings_activity_split_value, actP, actC, actF)
                                    )
                                }

                                if (!isAuto) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    OutlinedButton(
                                        onClick = {
                                            syncTargetsDraftFromSaved()
                                            isEditingTargets = true
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 44.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.settings_edit_targets))
                                    }
                                }
                            }
                        }
                    } else {
                        val parsedResting = restingText.toIntOrNull()?.takeIf { it > 0 }
                        val parsedDeficit = deficitText.toIntOrNull()?.coerceAtLeast(0)
                        val restDayBudget = parsedResting?.let { (it - (parsedDeficit ?: 0)).coerceAtLeast(1) }

                        Text(
                            text = stringResource(R.string.settings_targets_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        TargetNumberField(
                            value = restingText,
                            onValueChange = { restingText = it.filter(Char::isDigit) },
                            label = stringResource(R.string.settings_baseline_burn_field),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = stringResource(R.string.settings_baseline_burn_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TargetNumberField(
                            value = deficitText,
                            onValueChange = { deficitText = it.filter(Char::isDigit) },
                            label = stringResource(R.string.settings_deficit_target_field),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = stringResource(R.string.settings_deficit_target_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val modeOptions = listOf(MacroInputMode.GRAMS, MacroInputMode.PERCENT)
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            modeOptions.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = macroInputMode == mode,
                                    onClick = {
                                        if (macroInputMode != mode) {
                                            if (mode == MacroInputMode.PERCENT) {
                                                val anyG = proteinText.isNotBlank() || carbsText.isNotBlank() || fatText.isNotBlank()
                                                if (anyG) {
                                                    val pG = proteinText.toIntOrNull() ?: 0
                                                    val cG = carbsText.toIntOrNull() ?: 0
                                                    val fG = fatText.toIntOrNull() ?: 0
                                                    val pcts = EnergyBalanceCalculator.restDayMacroPercentages(pG, cG, fG)
                                                    if (pcts != null) {
                                                        proteinPctText = pcts.first.toString()
                                                        carbsPctText = pcts.second.toString()
                                                        fatPctText = pcts.third.toString()
                                                    }
                                                } else {
                                                    proteinPctText = ""
                                                    carbsPctText = ""
                                                    fatPctText = ""
                                                }
                                            } else {
                                                val anyP = proteinPctText.isNotBlank() || carbsPctText.isNotBlank() || fatPctText.isNotBlank()
                                                if (anyP && restDayBudget != null) {
                                                    val pP = proteinPctText.toIntOrNull() ?: 0
                                                    val cP = carbsPctText.toIntOrNull() ?: 0
                                                    val fP = fatPctText.toIntOrNull() ?: 0
                                                    proteinText = ((restDayBudget * pP / 100.0) / 4.0).roundToInt().toString()
                                                    carbsText = ((restDayBudget * cP / 100.0) / 4.0).roundToInt().toString()
                                                    fatText = ((restDayBudget * fP / 100.0) / 9.0).roundToInt().toString()
                                                } else if (!anyP) {
                                                    proteinText = ""
                                                    carbsText = ""
                                                    fatText = ""
                                                }
                                            }
                                            macroInputMode = mode
                                        }
                                    },
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, modeOptions.size)
                                ) {
                                    AutoFitSegmentedLabel(
                                        text = stringResource(
                                            when (mode) {
                                                MacroInputMode.GRAMS -> R.string.settings_macro_mode_grams
                                                MacroInputMode.PERCENT -> R.string.settings_macro_mode_percent
                                            }
                                        )
                                    )
                                }
                            }
                        }

                        val hasAnyMacroInput = if (macroInputMode == MacroInputMode.GRAMS) {
                            proteinText.isNotBlank() || carbsText.isNotBlank() || fatText.isNotBlank()
                        } else {
                            proteinPctText.isNotBlank() || carbsPctText.isNotBlank() || fatPctText.isNotBlank()
                        }

                        if (macroInputMode == MacroInputMode.GRAMS) {
                            val pG = proteinText.toIntOrNull() ?: 0
                            val cG = carbsText.toIntOrNull() ?: 0
                            val fG = fatText.toIntOrNull() ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = proteinText,
                                        onValueChange = { proteinText = it.filter(Char::isDigit) },
                                        label = stringResource(R.string.saved_chart_protein_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val pct = ((pG * 4.0 / restDayBudget) * 100.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_pct, pct),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = carbsText,
                                        onValueChange = { carbsText = it.filter(Char::isDigit) },
                                        label = stringResource(R.string.saved_chart_carbs_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val pct = ((cG * 4.0 / restDayBudget) * 100.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_pct, pct),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = fatText,
                                        onValueChange = { fatText = it.filter(Char::isDigit) },
                                        label = stringResource(R.string.saved_chart_fat_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val pct = ((fG * 9.0 / restDayBudget) * 100.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_pct, pct),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            val pP = proteinPctText.toIntOrNull() ?: 0
                            val cP = carbsPctText.toIntOrNull() ?: 0
                            val fP = fatPctText.toIntOrNull() ?: 0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = proteinPctText,
                                        onValueChange = { proteinPctText = it.filter(Char::isDigit).take(3) },
                                        label = stringResource(R.string.settings_protein_pct_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val g = ((restDayBudget * pP / 100.0) / 4.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_grams, g),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = carbsPctText,
                                        onValueChange = { carbsPctText = it.filter(Char::isDigit).take(3) },
                                        label = stringResource(R.string.settings_carbs_pct_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val g = ((restDayBudget * cP / 100.0) / 4.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_grams, g),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    TargetNumberField(
                                        value = fatPctText,
                                        onValueChange = { fatPctText = it.filter(Char::isDigit).take(3) },
                                        label = stringResource(R.string.settings_fat_pct_label),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (restDayBudget != null && hasAnyMacroInput) {
                                        val g = ((restDayBudget * fP / 100.0) / 9.0).roundToInt()
                                        Text(
                                            text = stringResource(R.string.settings_macro_preview_grams, g),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 4.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val macrosValid: Boolean = if (!hasAnyMacroInput) {
                            true
                        } else if (restDayBudget == null) {
                            Text(
                                text = stringResource(R.string.settings_macro_need_budget),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            false
                        } else if (macroInputMode == MacroInputMode.PERCENT) {
                            val sumPct = (proteinPctText.toIntOrNull() ?: 0) +
                                (carbsPctText.toIntOrNull() ?: 0) +
                                (fatPctText.toIntOrNull() ?: 0)
                            val ok = sumPct == 100
                            val statusText = when {
                                ok -> stringResource(R.string.settings_macro_pct_total_ok)
                                sumPct < 100 -> stringResource(R.string.settings_macro_pct_total_left, sumPct, 100 - sumPct)
                                else -> stringResource(R.string.settings_macro_pct_total_over, sumPct, sumPct - 100)
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            ok
                        } else {
                            val validation = EnergyBalanceCalculator.validateManualMacroGrams(
                                restDayBudgetKcal = restDayBudget,
                                proteinGrams = proteinText.toIntOrNull() ?: 0,
                                carbsGrams = carbsText.toIntOrNull() ?: 0,
                                fatGrams = fatText.toIntOrNull() ?: 0
                            )
                            val statusText = when {
                                validation.isValid -> stringResource(
                                    R.string.settings_macro_kcal_total_ok,
                                    validation.macroCalories,
                                    validation.budgetCalories,
                                    validation.percentOfBudget
                                )
                                validation.diffCalories < 0 -> stringResource(
                                    R.string.settings_macro_kcal_total_left,
                                    validation.macroCalories,
                                    validation.budgetCalories,
                                    validation.percentOfBudget,
                                    abs(validation.diffCalories)
                                )
                                else -> stringResource(
                                    R.string.settings_macro_kcal_total_over,
                                    validation.macroCalories,
                                    validation.budgetCalories,
                                    validation.percentOfBudget,
                                    validation.diffCalories
                                )
                            }
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = if (validation.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            validation.isValid
                        }

                        // Resolve draft macro grams for smart activity split preview
                        val previewP: Int? = if (!hasAnyMacroInput) {
                            null
                        } else if (macroInputMode == MacroInputMode.GRAMS) {
                            proteinText.toIntOrNull() ?: 0
                        } else {
                            restDayBudget?.let { ((it * (proteinPctText.toIntOrNull() ?: 0) / 100.0) / 4.0).roundToInt() }
                        }
                        val previewC: Int? = if (!hasAnyMacroInput) {
                            null
                        } else if (macroInputMode == MacroInputMode.GRAMS) {
                            carbsText.toIntOrNull() ?: 0
                        } else {
                            restDayBudget?.let { ((it * (carbsPctText.toIntOrNull() ?: 0) / 100.0) / 4.0).roundToInt() }
                        }
                        val previewF: Int? = if (!hasAnyMacroInput) {
                            null
                        } else if (macroInputMode == MacroInputMode.GRAMS) {
                            fatText.toIntOrNull() ?: 0
                        } else {
                            restDayBudget?.let { ((it * (fatPctText.toIntOrNull() ?: 0) / 100.0) / 9.0).roundToInt() }
                        }
                        val smartDefaultSplit = EnergyBalanceCalculator.defaultActivityMacroSplit(previewP, previewC, previewF)

                        val actSplitSum = (actProteinPctText.toIntOrNull() ?: 0) +
                            (actCarbsPctText.toIntOrNull() ?: 0) +
                            (actFatPctText.toIntOrNull() ?: 0)
                        val splitValid = !useCustomActivitySplit || !hasAnyMacroInput || actSplitSum == 100

                        if (hasAnyMacroInput) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { showAdvancedSplit = !showAdvancedSplit },
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_advanced_activity_split),
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            imageVector = if (showAdvancedSplit) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    if (showAdvancedSplit) {
                                        Text(
                                            text = stringResource(R.string.settings_activity_split_hint),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.settings_activity_split_default_summary,
                                                smartDefaultSplit.first,
                                                smartDefaultSplit.second,
                                                smartDefaultSplit.third
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    val next = !useCustomActivitySplit
                                                    useCustomActivitySplit = next
                                                    if (next && actProteinPctText.isBlank() && actCarbsPctText.isBlank() && actFatPctText.isBlank()) {
                                                        actProteinPctText = smartDefaultSplit.first.toString()
                                                        actCarbsPctText = smartDefaultSplit.second.toString()
                                                        actFatPctText = smartDefaultSplit.third.toString()
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = useCustomActivitySplit,
                                                onCheckedChange = { checked ->
                                                    useCustomActivitySplit = checked
                                                    if (checked && actProteinPctText.isBlank() && actCarbsPctText.isBlank() && actFatPctText.isBlank()) {
                                                        actProteinPctText = smartDefaultSplit.first.toString()
                                                        actCarbsPctText = smartDefaultSplit.second.toString()
                                                        actFatPctText = smartDefaultSplit.third.toString()
                                                    }
                                                }
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = stringResource(R.string.settings_activity_split_customize),
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                        }

                                        if (useCustomActivitySplit) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                TargetNumberField(
                                                    value = actProteinPctText,
                                                    onValueChange = { actProteinPctText = it.filter(Char::isDigit).take(3) },
                                                    label = stringResource(R.string.settings_p_pct_short),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TargetNumberField(
                                                    value = actCarbsPctText,
                                                    onValueChange = { actCarbsPctText = it.filter(Char::isDigit).take(3) },
                                                    label = stringResource(R.string.settings_c_pct_short),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                TargetNumberField(
                                                    value = actFatPctText,
                                                    onValueChange = { actFatPctText = it.filter(Char::isDigit).take(3) },
                                                    label = stringResource(R.string.settings_f_pct_short),
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            val splitStatus = when {
                                                actSplitSum == 100 -> stringResource(R.string.settings_macro_pct_total_ok)
                                                actSplitSum < 100 -> stringResource(R.string.settings_macro_pct_total_left, actSplitSum, 100 - actSplitSum)
                                                else -> stringResource(R.string.settings_macro_pct_total_over, actSplitSum, actSplitSum - 100)
                                            }
                                            Text(
                                                text = splitStatus,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = if (actSplitSum == 100) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hasAnyTargetData) {
                                OutlinedButton(
                                    onClick = {
                                        syncTargetsDraftFromSaved()
                                        isEditingTargets = false
                                    },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    AutoFitSegmentedLabel(stringResource(R.string.action_cancel))
                                }
                            }
                            Button(
                                enabled = macrosValid && splitValid,
                                onClick = {
                                    focusManager.clearFocus()
                                    val resting = parsedResting
                                    val deficit = parsedDeficit
                                    val baseBudget = restDayBudget
                                    val finalMacros: Triple<Int?, Int?, Int?> = if (!hasAnyMacroInput) {
                                        Triple(null, null, null)
                                    } else if (macroInputMode == MacroInputMode.GRAMS) {
                                        Triple(
                                            proteinText.toIntOrNull() ?: 0,
                                            carbsText.toIntOrNull() ?: 0,
                                            fatText.toIntOrNull() ?: 0
                                        )
                                    } else {
                                        val (pG, cG, fG) = EnergyBalanceCalculator.gramsFromPercentages(
                                            budgetKcal = (baseBudget ?: 0).toDouble(),
                                            proteinPct = proteinPctText.toIntOrNull() ?: 0,
                                            carbsPct = carbsPctText.toIntOrNull() ?: 0,
                                            fatPct = fatPctText.toIntOrNull() ?: 0
                                        )
                                        Triple(pG, cG, fG)
                                    }
                                    val saveCustomSplit = hasAnyMacroInput && useCustomActivitySplit && actSplitSum == 100
                                    val newTargets = NutritionTargets(
                                        calories = baseBudget,
                                        proteinGrams = finalMacros.first,
                                        carbsGrams = finalMacros.second,
                                        fatGrams = finalMacros.third,
                                        caloriesBurned = null,
                                        restingCalories = resting,
                                        dailyDeficitTarget = deficit,
                                        activityProteinPct = if (saveCustomSplit) (actProteinPctText.toIntOrNull() ?: 0) else null,
                                        activityCarbsPct = if (saveCustomSplit) (actCarbsPctText.toIntOrNull() ?: 0) else null,
                                        activityFatPct = if (saveCustomSplit) (actFatPctText.toIntOrNull() ?: 0) else null
                                    )
                                    viewModel.updateTargets(newTargets)
                                    val hasAnyNewTarget = newTargets.restingCalories != null ||
                                        newTargets.dailyDeficitTarget != null ||
                                        newTargets.proteinGrams != null ||
                                        newTargets.carbsGrams != null ||
                                        newTargets.fatGrams != null
                                    isEditingTargets = !hasAnyNewTarget
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                AutoFitSegmentedLabel(stringResource(R.string.settings_save_targets))
                            }
                            OutlinedButton(
                                onClick = {
                                    restingText = ""
                                    deficitText = ""
                                    proteinText = ""
                                    carbsText = ""
                                    fatText = ""
                                    proteinPctText = ""
                                    carbsPctText = ""
                                    fatPctText = ""
                                    useCustomActivitySplit = false
                                    actProteinPctText = ""
                                    actCarbsPctText = ""
                                    actFatPctText = ""
                                    viewModel.updateTargets(NutritionTargets())
                                    isEditingTargets = true
                                },
                                modifier = Modifier.heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                AutoFitSegmentedLabel(stringResource(R.string.settings_clear_targets))
                            }
                        }
                    }
                }
            }

            // 4. Body Profile
            item {
                val notSetLabel = stringResource(R.string.label_not_set)
                SettingsSectionCard(title = stringResource(R.string.settings_body_profile_section)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MonitorWeight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = state.latestWeighIn?.let {
                                    stringResource(
                                        R.string.settings_latest_weighin,
                                        UnitConverter.formatWeight(context, it.weightKg, isImperial)
                                    )
                                } ?: stringResource(R.string.settings_no_weighin_yet),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            state.latestWeighIn?.let { latest ->
                                Text(
                                    text = DateTimeFormatters.formatDateTime(
                                        dateIso = latest.dateIso,
                                        minutesOfDay = latest.minutesOfDay,
                                        datePreference = settings.dateFormat,
                                        timePreference = settings.timeFormat,
                                        isSystem24Hour = isSystem24Hour,
                                        context = context
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (state.isLoaded && !isEditingProfile && hasAnyProfileData) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.settings_height_label),
                                    value = profile.heightCm?.let {
                                        UnitConverter.formatHeight(context, it, isImperial)
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.settings_dob_label),
                                    value = profile.birthDateIso?.let { iso ->
                                        val age = UnitConverter.computeAgeYears(iso)
                                        val formatted = DateTimeFormatters.formatDate(iso, settings.dateFormat, context)
                                        if (age != null) {
                                            stringResource(R.string.settings_dob_age_format, formatted, age)
                                        } else {
                                            formatted
                                        }
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.profile_biological_sex),
                                    value = when (profile.sex) {
                                        BiologicalSex.MALE -> stringResource(R.string.sex_male)
                                        BiologicalSex.FEMALE -> stringResource(R.string.sex_female)
                                        null -> notSetLabel
                                    }
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.profile_activity_level),
                                    value = profile.activityLevel?.let { level ->
                                        stringResource(
                                            when (level) {
                                                ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary
                                                ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active
                                                ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active
                                                ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active
                                            }
                                        )
                                    } ?: notSetLabel
                                )
                                ProfileReadOnlyRow(
                                    label = stringResource(R.string.settings_desired_weight_label),
                                    value = profile.desiredWeightKg?.let {
                                        UnitConverter.formatWeight(context, it, isImperial)
                                    } ?: notSetLabel
                                )

                                Spacer(modifier = Modifier.height(4.dp))

                                OutlinedButton(
                                    onClick = {
                                        syncProfileDraftFromSaved()
                                        isEditingProfile = true
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.settings_edit_profile_goal))
                                }
                            }
                        }
                    } else {
                        if (!isImperial) {
                            NumericOutlinedTextField(
                                value = heightCmText,
                                onValueChange = { heightCmText = it },
                                label = { Text(stringResource(R.string.profile_height_cm_label)) },
                                placeholder = { Text(stringResource(R.string.profile_height_cm_placeholder)) },
                                suffix = { Text(stringResource(R.string.unit_cm)) },
                                keyboardType = KeyboardType.Decimal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .bringIntoViewAboveIme(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                NumericOutlinedTextField(
                                    value = heightFeetText,
                                    onValueChange = { heightFeetText = it.filter(Char::isDigit) },
                                    label = { Text(stringResource(R.string.profile_height_ft_label)) },
                                    placeholder = { Text("5") },
                                    suffix = { Text(stringResource(R.string.unit_ft)) },
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier
                                        .weight(1f)
                                        .bringIntoViewAboveIme(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                NumericOutlinedTextField(
                                    value = heightInchesText,
                                    onValueChange = { heightInchesText = it.filter(Char::isDigit) },
                                    label = { Text(stringResource(R.string.profile_height_inches_label)) },
                                    placeholder = { Text("9") },
                                    suffix = { Text(stringResource(R.string.unit_in)) },
                                    keyboardType = KeyboardType.Number,
                                    modifier = Modifier
                                        .weight(1f)
                                        .bringIntoViewAboveIme(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        val dobText = birthDateIso?.let { iso ->
                            val age = UnitConverter.computeAgeYears(iso)
                            val formatted = DateTimeFormatters.formatDate(iso, settings.dateFormat, context)
                            if (age != null) {
                                stringResource(R.string.settings_dob_age_format, formatted, age)
                            } else {
                                formatted
                            }
                        } ?: notSetLabel

                        OutlinedButton(
                            onClick = { showBirthDatePicker = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.profile_dob_button, dobText))
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.profile_biological_sex),
                                style = MaterialTheme.typography.labelLarge
                            )
                            val sexOptions = listOf(BiologicalSex.MALE, BiologicalSex.FEMALE)
                            DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                sexOptions.forEachIndexed { idx, sex ->
                                    SegmentedButton(
                                        selected = selectedSex == sex,
                                        onClick = { selectedSex = sex },
                                        icon = {},
                                        shape = SegmentedButtonDefaults.itemShape(idx, sexOptions.size)
                                    ) {
                                        Text(
                                            text = stringResource(
                                                when (sex) {
                                                    BiologicalSex.MALE -> R.string.sex_male
                                                    BiologicalSex.FEMALE -> R.string.sex_female
                                                }
                                            ),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = stringResource(R.string.profile_activity_level),
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = stringResource(R.string.profile_activity_level_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            ActivityLevel.entries.forEach { level ->
                                val isSelected = selectedActivityLevel == level
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedActivityLevel = level }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(
                                                    when (level) {
                                                        ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary
                                                        ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active
                                                        ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active
                                                        ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active
                                                    }
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onSurface
                                                }
                                            )
                                            Text(
                                                text = stringResource(
                                                    when (level) {
                                                        ActivityLevel.SEDENTARY -> R.string.activity_level_sedentary_desc
                                                        ActivityLevel.LIGHTLY_ACTIVE -> R.string.activity_level_lightly_active_desc
                                                        ActivityLevel.MODERATELY_ACTIVE -> R.string.activity_level_moderately_active_desc
                                                        ActivityLevel.VERY_ACTIVE -> R.string.activity_level_very_active_desc
                                                    }
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (isSelected) {
                                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                        androidx.compose.material3.RadioButton(
                                            selected = isSelected,
                                            onClick = { selectedActivityLevel = level }
                                        )
                                    }
                                }
                            }
                        }

                        val weightUnitStr = UnitConverter.weightUnitLabel(context, isImperial)
                        NumericOutlinedTextField(
                            value = desiredWeightText,
                            onValueChange = { desiredWeightText = it },
                            label = { Text(stringResource(R.string.settings_desired_weight_field, weightUnitStr)) },
                            placeholder = { Text(stringResource(R.string.settings_desired_weight_hint)) },
                            suffix = { Text(weightUnitStr) },
                            keyboardType = KeyboardType.Decimal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .bringIntoViewAboveIme(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (hasAnyProfileData) {
                                OutlinedButton(
                                    onClick = {
                                        syncProfileDraftFromSaved()
                                        isEditingProfile = false
                                    },
                                    modifier = Modifier.heightIn(min = 44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    AutoFitSegmentedLabel(stringResource(R.string.action_cancel))
                                }
                            }
                            Button(
                                onClick = {
                                    focusManager.clearFocus()
                                    val resolvedHeightCm = if (!isImperial) {
                                        val parsed = heightCmText.replace(',', '.').trim().toDoubleOrNull()
                                        if (heightCmText.isBlank()) null else parsed?.takeIf { it > 0.0 }
                                    } else {
                                        val ft = heightFeetText.trim().toIntOrNull()
                                        val inc = heightInchesText.trim().toIntOrNull() ?: 0
                                        if (heightFeetText.isBlank() && heightInchesText.isBlank()) {
                                            null
                                        } else if (ft != null && ft >= 0 && inc in 0..11 && (ft > 0 || inc > 0)) {
                                            UnitConverter.feetAndInchesToCm(ft, inc)
                                        } else {
                                            profile.heightCm
                                        }
                                    }

                                    val resolvedDesiredKg = if (desiredWeightText.isBlank()) {
                                        null
                                    } else {
                                        desiredWeightText.replace(',', '.').trim().toDoubleOrNull()
                                            ?.takeIf { it > 0.0 }
                                            ?.let { UnitConverter.displayWeightToKg(it, isImperial) }
                                            ?: profile.desiredWeightKg
                                    }

                                    viewModel.updateUserProfile(
                                        profile.copy(
                                            heightCm = resolvedHeightCm,
                                            birthDateIso = birthDateIso,
                                            sex = selectedSex,
                                            activityLevel = selectedActivityLevel,
                                            desiredWeightKg = resolvedDesiredKg
                                        )
                                    )
                                    isEditingProfile = false
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                AutoFitSegmentedLabel(stringResource(R.string.settings_save_profile_goal))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileReadOnlyRow(
    label: String,
    value: String
) {
    val notSetLabel = stringResource(R.string.label_not_set)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            color = if (value == notSetLabel) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

@Composable
private fun ScheduleTimeRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Default.Schedule, contentDescription = null)
                Spacer(modifier = Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium)
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ReminderToggleWithChips(
    title: String,
    checked: Boolean,
    selectedLeads: List<Int>,
    onCheckedChange: (Boolean) -> Unit,
    onToggleLead: (Int) -> Unit,
    disabledLeads: Set<Int> = emptySet(),
    helperNote: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (checked) {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                LEAD_MINUTE_OPTIONS.chunked(3).forEach { rowLeads ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowLeads.forEach { lead ->
                            val isEnabled = lead !in disabledLeads
                            FilterChip(
                                selected = lead in selectedLeads && isEnabled,
                                enabled = isEnabled,
                                onClick = { onToggleLead(lead) },
                                modifier = Modifier.weight(1f),
                                label = {
                                    AutoFitSingleLineText(
                                        text = stringResource(R.string.settings_lead_minutes_chip, lead),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LocalContentColor.current,
                                        modifier = Modifier.fillMaxWidth(),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            )
                        }
                    }
                }
            }
            if (!helperNote.isNullOrBlank()) {
                Text(
                    text = helperNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TargetNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    NumericOutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text(stringResource(R.string.settings_unset)) },
        enabled = enabled,
        keyboardType = KeyboardType.Number,
        modifier = modifier.bringIntoViewAboveIme(),
        shape = RoundedCornerShape(12.dp)
    )
}

private fun Modifier.bringIntoViewAboveIme(): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    val extraBottomPx = with(density) { 24.dp.toPx() }
    var isFocused by remember { mutableStateOf(false) }
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(isFocused, imeBottom) {
        if (isFocused && imeBottom > 0) {
            if (fieldSize.width > 0 && fieldSize.height > 0) {
                requester.bringIntoView(
                    Rect(
                        left = 0f,
                        top = 0f,
                        right = fieldSize.width.toFloat(),
                        bottom = fieldSize.height.toFloat() + extraBottomPx
                    )
                )
            } else {
                requester.bringIntoView()
            }
        }
    }

    this
        .bringIntoViewRequester(requester)
        .onSizeChanged { fieldSize = it }
        .onFocusChanged { isFocused = it.isFocused }
}

@Composable
private fun ExactAlarmsPermissionBanner() {
    val context = LocalContext.current
    val contentTint = MaterialTheme.colorScheme.onErrorContainer
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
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
                    text = stringResource(R.string.settings_exact_alarm_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentTint
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    val exactIntent = Intent(
                        AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                        Uri.parse("package:${context.packageName}")
                    )
                    runCatching { context.startActivity(exactIntent) }.onFailure {
                        val appDetailsIntent = Intent(
                            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:${context.packageName}")
                        )
                        runCatching { context.startActivity(appDetailsIntent) }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                border = BorderStroke(1.dp, contentTint.copy(alpha = 0.55f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = contentTint)
            ) {
                Text(stringResource(R.string.action_allow))
            }
        }
    }
}

private fun toggleLeadMinute(current: List<Int>, target: Int): List<Int> {
    return if (target in current) {
        current.filterNot { it == target }
    } else {
        (current + target).distinct().sorted()
    }
}
