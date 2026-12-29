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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.model.EatingWindow
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.notifications.OmadReminderScheduler
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.DateTimeFormatters

private val LEAD_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 45, 60)

private sealed interface ScheduleTimePickerTarget {
    data object WeighInReminder : ScheduleTimePickerTarget
    data object DailySummaryReminder : ScheduleTimePickerTarget
}

private data class WindowEditorState(
    val editingIndex: Int?,
    val initialWindow: EatingWindow
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchedulesSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val schedule = settings.omadSchedule

    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val is24HourDisplay = DateTimeFormatters.is24Hour(settings.timeFormat, isSystem24Hour)
    val snackbarHostState = remember { SnackbarHostState() }

    var timePickerTarget by remember { mutableStateOf<ScheduleTimePickerTarget?>(null) }
    var showOmadMealEditor by remember { mutableStateOf(false) }
    var windowEditorState by remember { mutableStateOf<WindowEditorState?>(null) }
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
    var areNotificationsEnabled by remember {
        mutableStateOf(OmadReminderScheduler.areReminderNotificationsEnabled(context))
    }

    val latestSettings by rememberUpdatedState(settings)

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                areNotificationsEnabled = OmadReminderScheduler.areReminderNotificationsEnabled(context)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        areNotificationsEnabled = OmadReminderScheduler.areReminderNotificationsEnabled(context)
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

    timePickerTarget?.let { target ->
        val initialMinutes = when (target) {
            ScheduleTimePickerTarget.WeighInReminder -> schedule.weighInReminderMinutesOfDay
            ScheduleTimePickerTarget.DailySummaryReminder -> schedule.dailySummaryReminderMinutesOfDay
        }
        val dialogTitle = when (target) {
            ScheduleTimePickerTarget.WeighInReminder -> stringResource(R.string.settings_weighin_picker)
            ScheduleTimePickerTarget.DailySummaryReminder -> stringResource(R.string.settings_daily_summary_picker)
        }
        OmadTimePickerDialog(
            initialMinutesOfDay = initialMinutes,
            is24Hour = is24HourDisplay,
            title = dialogTitle,
            onDismiss = { timePickerTarget = null },
            onConfirm = { pickedMinutes ->
                timePickerTarget = null
                when (target) {
                    ScheduleTimePickerTarget.WeighInReminder ->
                        viewModel.updateOmadSchedule(schedule.copy(weighInReminderMinutesOfDay = pickedMinutes))
                    ScheduleTimePickerTarget.DailySummaryReminder ->
                        viewModel.updateOmadSchedule(schedule.copy(dailySummaryReminderMinutesOfDay = pickedMinutes))
                }
            }
        )
    }

    if (showOmadMealEditor) {
        OmadMealEditorDialog(
            initialMinutes = schedule.startMinutesOfDay,
            initialNotifyEnabled = schedule.notifyBeforeMealEnabled,
            initialLeads = schedule.mealLeadMinutes,
            is24HourDisplay = is24HourDisplay,
            onRequestNotificationPermission = ::runWithNotificationPermission,
            onDismiss = { showOmadMealEditor = false },
            onSave = { minutes, notifyEnabled, leads ->
                viewModel.updateOmadSchedule(
                    schedule.copy(
                        startMinutesOfDay = minutes,
                        notifyBeforeMealEnabled = notifyEnabled && leads.isNotEmpty(),
                        mealLeadMinutes = leads
                    )
                )
                showOmadMealEditor = false
            }
        )
    }

    windowEditorState?.let { editor ->
        val windows = schedule.resolvedEatingWindows()
        val editingIndex = editor.editingIndex
        val otherWindows = if (editingIndex == null) {
            windows
        } else {
            windows.filterIndexed { idx, _ -> idx != editingIndex }
        }
        val isAdding = editingIndex == null
        val canDelete = !isAdding && windows.size > 1
        val windowNumber = if (editingIndex != null) editingIndex + 1 else windows.size + 1

        EatingWindowEditorDialog(
            initialWindow = editor.initialWindow,
            windowNumber = windowNumber,
            isAdding = isAdding,
            totalWindows = windows.size,
            canDelete = canDelete,
            otherWindows = otherWindows,
            is24HourDisplay = is24HourDisplay,
            onRequestNotificationPermission = ::runWithNotificationPermission,
            onDismiss = { windowEditorState = null },
            onSave = { savedWindow ->
                val rawNext = if (editingIndex == null) {
                    windows + savedWindow
                } else {
                    windows.toMutableList().apply { this[editingIndex] = savedWindow }
                }
                val sanitized = EatingWindow.sanitizeReminders(rawNext)
                viewModel.updateOmadSchedule(
                    schedule.copy(
                        startMinutesOfDay = sanitized.first().startMinutesOfDay,
                        endMinutesOfDay = sanitized.first().endMinutesOfDay,
                        eatingWindows = sanitized
                    )
                )
                windowEditorState = null
            },
            onDelete = if (editingIndex != null && windows.size > 1) {
                {
                    val rawNext = windows.filterIndexed { idx, _ -> idx != editingIndex }
                    val sanitized = EatingWindow.sanitizeReminders(rawNext)
                    viewModel.updateOmadSchedule(
                        schedule.copy(
                            startMinutesOfDay = sanitized.first().startMinutesOfDay,
                            endMinutesOfDay = sanitized.first().endMinutesOfDay,
                            eatingWindows = sanitized
                        )
                    )
                    windowEditorState = null
                }
            } else {
                null
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_schedules_section)) },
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
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (!areNotificationsEnabled) {
                item {
                    NotificationsPermissionBanner()
                }
            }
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
                            val reminderSummary = if (
                                schedule.notifyBeforeMealEnabled && schedule.mealLeadMinutes.isNotEmpty()
                            ) {
                                val leadsText = schedule.mealLeadMinutes.sorted().joinToString(", ") { lead ->
                                    context.getString(R.string.settings_lead_minutes_chip, lead)
                                }
                                stringResource(R.string.settings_omad_reminders_short, leadsText)
                            } else {
                                null
                            }

                            Surface(
                                onClick = { showOmadMealEditor = true },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_daily_omad_time),
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = timeLabel,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (!reminderSummary.isNullOrBlank()) {
                                        Text(
                                            text = reminderSummary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(start = 26.dp)
                                        )
                                    }
                                }
                            }
                        }

                        OmadMode.EATING_WINDOW -> {
                            val windows = schedule.resolvedEatingWindows()
                            windows.forEachIndexed { index, window ->
                                val title = if (windows.size == 1) {
                                    stringResource(R.string.timeline_band_eating_window)
                                } else {
                                    stringResource(R.string.settings_window_numbered, index + 1)
                                }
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
                                val reminderParts = buildList {
                                    if (window.notifyBeforeStartEnabled && window.startLeadMinutes.isNotEmpty()) {
                                        val leadsText = window.startLeadMinutes.sorted().joinToString(", ") { lead ->
                                            context.getString(R.string.settings_lead_minutes_chip, lead)
                                        }
                                        add(stringResource(R.string.settings_window_reminders_open_short, leadsText))
                                    }
                                    if (window.notifyBeforeCloseEnabled && window.closeLeadMinutes.isNotEmpty()) {
                                        val leadsText = window.closeLeadMinutes.sorted().joinToString(", ") { lead ->
                                            context.getString(R.string.settings_lead_minutes_chip, lead)
                                        }
                                        add(stringResource(R.string.settings_window_reminders_close_short, leadsText))
                                    }
                                }

                                Surface(
                                    onClick = {
                                        windowEditorState = WindowEditorState(
                                            editingIndex = index,
                                            initialWindow = window
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Schedule,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Text(
                                                text = title,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "\u2066$startLabel \u2013 $closeLabel\u2069",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        if (reminderParts.isNotEmpty()) {
                                            Text(
                                                text = reminderParts.joinToString(" \u00B7 "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 26.dp)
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
                                            windowEditorState = WindowEditorState(
                                                editingIndex = null,
                                                initialWindow = suggested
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
                            onClick = { timePickerTarget = ScheduleTimePickerTarget.WeighInReminder }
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
                            onClick = { timePickerTarget = ScheduleTimePickerTarget.DailySummaryReminder }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OmadMealEditorDialog(
    initialMinutes: Int,
    initialNotifyEnabled: Boolean,
    initialLeads: List<Int>,
    is24HourDisplay: Boolean,
    onRequestNotificationPermission: (() -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (minutes: Int, notifyEnabled: Boolean, leads: List<Int>) -> Unit
) {
    val context = LocalContext.current
    var draftMinutes by remember(initialMinutes) { mutableIntStateOf(initialMinutes) }
    var draftNotifyEnabled by remember(initialNotifyEnabled) { mutableStateOf(initialNotifyEnabled) }
    var draftLeads by remember(initialLeads) { mutableStateOf(initialLeads) }
    var showTimePicker by remember { mutableStateOf(false) }

    if (showTimePicker) {
        OmadTimePickerDialog(
            initialMinutesOfDay = draftMinutes,
            is24Hour = is24HourDisplay,
            title = stringResource(R.string.settings_omad_meal_picker),
            onDismiss = { showTimePicker = false },
            onConfirm = { picked ->
                draftMinutes = picked
                showTimePicker = false
            }
        )
    }

    val draftTimeLabel = DateTimeFormatters.formatTime(
        draftMinutes,
        TimeFormatPreference.MATCH_SYSTEM,
        is24HourDisplay,
        context
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_omad_edit_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScheduleTimeRow(
                    label = stringResource(R.string.settings_daily_omad_time),
                    value = draftTimeLabel,
                    onClick = { showTimePicker = true }
                )
                ReminderToggleWithChips(
                    title = stringResource(R.string.settings_notify_before_meal),
                    checked = draftNotifyEnabled,
                    selectedLeads = draftLeads,
                    onCheckedChange = { enable ->
                        if (enable) {
                            onRequestNotificationPermission {
                                draftLeads = draftLeads.ifEmpty { listOf(15) }
                                draftNotifyEnabled = true
                            }
                        } else {
                            draftNotifyEnabled = false
                        }
                    },
                    onToggleLead = { lead ->
                        val updated = toggleLeadMinute(draftLeads, lead)
                        draftLeads = updated
                        draftNotifyEnabled = updated.isNotEmpty()
                    }
                )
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
                    onClick = { onSave(draftMinutes, draftNotifyEnabled, draftLeads) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EatingWindowEditorDialog(
    initialWindow: EatingWindow,
    windowNumber: Int,
    isAdding: Boolean,
    totalWindows: Int,
    canDelete: Boolean,
    otherWindows: List<EatingWindow>,
    is24HourDisplay: Boolean,
    onRequestNotificationPermission: (() -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (EatingWindow) -> Unit,
    onDelete: (() -> Unit)?
) {
    val context = LocalContext.current
    var draftStart by remember(initialWindow) { mutableIntStateOf(initialWindow.startMinutesOfDay) }
    var draftEnd by remember(initialWindow) { mutableIntStateOf(initialWindow.endMinutesOfDay) }
    var draftStartEnabled by remember(initialWindow) { mutableStateOf(initialWindow.notifyBeforeStartEnabled) }
    var draftStartLeads by remember(initialWindow) { mutableStateOf(initialWindow.startLeadMinutes) }
    var draftCloseEnabled by remember(initialWindow) { mutableStateOf(initialWindow.notifyBeforeCloseEnabled) }
    var draftCloseLeads by remember(initialWindow) { mutableStateOf(initialWindow.closeLeadMinutes) }
    var showStartPicker by remember { mutableStateOf(false) }
    var showClosePicker by remember { mutableStateOf(false) }

    val draftWindow = EatingWindow(
        startMinutesOfDay = draftStart,
        endMinutesOfDay = draftEnd,
        notifyBeforeStartEnabled = draftStartEnabled,
        startLeadMinutes = draftStartLeads,
        notifyBeforeCloseEnabled = draftCloseEnabled,
        closeLeadMinutes = draftCloseLeads
    )

    val endBeforeOrEqualStart = draftEnd <= draftStart
    val overlapsOther = !endBeforeOrEqualStart && otherWindows.any { EatingWindow.windowsOverlap(draftWindow, it) }
    val isValid = !endBeforeOrEqualStart && !overlapsOther

    val disabledStartLeads = remember(draftStart, draftEnd, otherWindows) {
        EatingWindow.disabledStartLeads(draftWindow, otherWindows, LEAD_MINUTE_OPTIONS)
    }
    val disabledCloseLeads = remember(draftStart, draftEnd) {
        EatingWindow.disabledCloseLeads(draftWindow, LEAD_MINUTE_OPTIONS)
    }

    if (showStartPicker) {
        OmadTimePickerDialog(
            initialMinutesOfDay = draftStart,
            is24Hour = is24HourDisplay,
            title = stringResource(R.string.settings_window_start_picker),
            onDismiss = { showStartPicker = false },
            onConfirm = { picked ->
                draftStart = picked
                showStartPicker = false
            }
        )
    }

    if (showClosePicker) {
        OmadTimePickerDialog(
            initialMinutesOfDay = draftEnd,
            is24Hour = is24HourDisplay,
            title = stringResource(R.string.settings_window_close_picker),
            onDismiss = { showClosePicker = false },
            onConfirm = { picked ->
                draftEnd = picked
                showClosePicker = false
            }
        )
    }

    val dialogTitle = when {
        isAdding -> stringResource(R.string.settings_add_eating_window)
        totalWindows == 1 -> stringResource(R.string.settings_window_edit_single)
        else -> stringResource(R.string.settings_window_edit_numbered, windowNumber)
    }

    val startLabel = DateTimeFormatters.formatTime(
        draftStart,
        TimeFormatPreference.MATCH_SYSTEM,
        is24HourDisplay,
        context
    )
    val closeLabel = DateTimeFormatters.formatTime(
        draftEnd,
        TimeFormatPreference.MATCH_SYSTEM,
        is24HourDisplay,
        context
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(dialogTitle) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ScheduleTimeRow(
                    label = stringResource(R.string.settings_window_starts),
                    value = startLabel,
                    onClick = { showStartPicker = true }
                )
                ScheduleTimeRow(
                    label = stringResource(R.string.settings_window_closes),
                    value = closeLabel,
                    onClick = { showClosePicker = true }
                )

                if (endBeforeOrEqualStart) {
                    Text(
                        text = stringResource(R.string.settings_window_end_after_start),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (overlapsOther) {
                    Text(
                        text = stringResource(R.string.settings_window_overlap_error),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                ReminderToggleWithChips(
                    title = stringResource(R.string.settings_notify_before_window_start),
                    checked = draftStartEnabled,
                    selectedLeads = draftStartLeads,
                    disabledLeads = disabledStartLeads,
                    helperNote = if (draftStartEnabled && disabledStartLeads.isNotEmpty()) {
                        stringResource(R.string.settings_window_start_leads_unavailable)
                    } else {
                        null
                    },
                    helperNoteColor = MaterialTheme.colorScheme.error,
                    onCheckedChange = { enable ->
                        if (enable) {
                            val validExisting = draftStartLeads.filterNot { it in disabledStartLeads }
                            val fallbackLead = listOf(15, 10, 5).firstOrNull { it !in disabledStartLeads } ?: 0
                            onRequestNotificationPermission {
                                draftStartLeads = validExisting.ifEmpty { listOf(fallbackLead) }
                                draftStartEnabled = true
                            }
                        } else {
                            draftStartEnabled = false
                        }
                    },
                    onToggleLead = { lead ->
                        if (lead in disabledStartLeads) return@ReminderToggleWithChips
                        val updated = toggleLeadMinute(draftStartLeads, lead)
                        draftStartLeads = updated
                        draftStartEnabled = updated.isNotEmpty()
                    }
                )

                ReminderToggleWithChips(
                    title = stringResource(R.string.settings_notify_before_window_close),
                    checked = draftCloseEnabled,
                    selectedLeads = draftCloseLeads,
                    disabledLeads = disabledCloseLeads,
                    helperNote = if (draftCloseEnabled && disabledCloseLeads.isNotEmpty()) {
                        stringResource(R.string.settings_window_close_leads_unavailable)
                    } else {
                        null
                    },
                    helperNoteColor = MaterialTheme.colorScheme.error,
                    onCheckedChange = { enable ->
                        if (enable) {
                            val validExisting = draftCloseLeads.filterNot { it in disabledCloseLeads }
                            val fallbackLead = listOf(15, 10, 5).firstOrNull { it !in disabledCloseLeads } ?: 0
                            onRequestNotificationPermission {
                                draftCloseLeads = validExisting.ifEmpty { listOf(fallbackLead) }
                                draftCloseEnabled = true
                            }
                        } else {
                            draftCloseEnabled = false
                        }
                    },
                    onToggleLead = { lead ->
                        if (lead in disabledCloseLeads) return@ReminderToggleWithChips
                        val updated = toggleLeadMinute(draftCloseLeads, lead)
                        draftCloseLeads = updated
                        draftCloseEnabled = updated.isNotEmpty()
                    }
                )
            }
        },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canDelete && onDelete != null) {
                    OutlinedButton(
                        onClick = onDelete,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_delete))
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = { onSave(draftWindow) },
                    enabled = isValid,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    )
}

@Composable
private fun ScheduleTimeRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false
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
    helperNote: String? = null,
    helperNoteColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    Text(
                                        text = stringResource(R.string.settings_lead_minutes_chip, lead),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = LocalContentColor.current,
                                        maxLines = 1,
                                        softWrap = false,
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
                    color = helperNoteColor
                )
            }
        }
    }
}

@Composable
private fun NotificationsPermissionBanner() {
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
                    text = stringResource(R.string.settings_notifications_off_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentTint
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            OutlinedButton(
                onClick = {
                    val notifIntent = Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                        putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                    }
                    runCatching { context.startActivity(notifIntent) }.onFailure {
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
