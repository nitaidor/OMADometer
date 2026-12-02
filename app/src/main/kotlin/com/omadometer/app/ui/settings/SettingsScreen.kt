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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.BuildConfig
import com.omadometer.app.OmadApplication
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.DateTimeFormatters
import kotlinx.coroutines.launch

private val LEAD_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 60)

private enum class ActiveTimePickerTarget {
    OMAD_MEAL,
    WINDOW_START,
    WINDOW_CLOSE
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSavedChart: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val schedule = settings.omadSchedule

    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val is24HourDisplay = DateTimeFormatters.is24Hour(settings.timeFormat, isSystem24Hour)
    val snackbarHostState = remember { SnackbarHostState() }

    var showApiKeysDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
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

    // Re-check exact alarm permission whenever returning to the app from System Settings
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

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    if (showApiKeysDialog) {
        ApiKeysDialog(
            keys = settings.apiKeys,
            onDismiss = { showApiKeysDialog = false },
            onAddKey = viewModel::addApiKey,
            onSelectActive = viewModel::setActiveApiKey,
            onCheckKey = viewModel::checkApiKey,
            onRenameKey = viewModel::renameApiKey,
            onDeleteKey = viewModel::deleteApiKey
        )
    }

    if (showAboutDialog) {
        AboutOmadometerDialog(
            onDismiss = { showAboutDialog = false }
        )
    }

    timePickerTarget?.let { target ->
        val initialMinutes = when (target) {
            ActiveTimePickerTarget.OMAD_MEAL -> schedule.startMinutesOfDay
            ActiveTimePickerTarget.WINDOW_START -> schedule.startMinutesOfDay
            ActiveTimePickerTarget.WINDOW_CLOSE ->
                schedule.endMinutesOfDay ?: ((schedule.startMinutesOfDay + 120) % 1440)
        }
        val dialogTitle = when (target) {
            ActiveTimePickerTarget.OMAD_MEAL -> "OMAD Meal Time"
            ActiveTimePickerTarget.WINDOW_START -> "Eating Window Starts"
            ActiveTimePickerTarget.WINDOW_CLOSE -> "Eating Window Closes"
        }
        OmadTimePickerDialog(
            initialMinutesOfDay = initialMinutes,
            is24Hour = is24HourDisplay,
            title = dialogTitle,
            onDismiss = { timePickerTarget = null },
            onConfirm = { pickedMinutes ->
                timePickerTarget = null
                val updated = when (target) {
                    ActiveTimePickerTarget.OMAD_MEAL ->
                        schedule.copy(startMinutesOfDay = pickedMinutes)
                    ActiveTimePickerTarget.WINDOW_START ->
                        schedule.copy(startMinutesOfDay = pickedMinutes)
                    ActiveTimePickerTarget.WINDOW_CLOSE ->
                        schedule.copy(endMinutesOfDay = pickedMinutes)
                }
                viewModel.updateOmadSchedule(updated)
            }
        )
    }

    var caloriesText by remember { mutableStateOf("") }
    var proteinText by remember { mutableStateOf("") }
    var carbsText by remember { mutableStateOf("") }
    var fatText by remember { mutableStateOf("") }

    LaunchedEffect(settings.targets) {
        caloriesText = settings.targets.calories?.toString().orEmpty()
        proteinText = settings.targets.proteinGrams?.toString().orEmpty()
        carbsText = settings.targets.carbsGrams?.toString().orEmpty()
        fatText = settings.targets.fatGrams?.toString().orEmpty()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = { Text("Settings") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (onBack == null) {
                item {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 1. Theme Selection
            item {
                SettingsSectionCard(title = "Appearance & Theme") {
                    val themeOptions = listOf(
                        ThemePreference.MATCH_SYSTEM to "System",
                        ThemePreference.LIGHT to "Light",
                        ThemePreference.DARK to "Dark"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        themeOptions.forEachIndexed { idx, (pref, label) ->
                            SegmentedButton(
                                selected = settings.themePreference == pref,
                                onClick = {
                                    scope.launch {
                                        app.container.settingsRepository.updateThemePreference(pref)
                                    }
                                },
                                shape = SegmentedButtonDefaults.itemShape(idx, themeOptions.size)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 2. Gemini API Keys (whole card opens dialog; Check Key stays independent)
            item {
                val activeKey = settings.apiKeys.firstOrNull { it.isActive }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    onClick = { showApiKeysDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Gemini API Keys",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Key, contentDescription = null)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = activeKey?.friendlyName ?: "No active API key",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (activeKey != null) {
                                            "${activeKey.maskedPreview} (${settings.apiKeys.size} saved) \u00B7 Tap to manage"
                                        } else {
                                            "Tap here to add your Gemini API key"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (activeKey != null) {
                                        ApiKeyStatusRow(
                                            status = activeKey.validationStatus,
                                            message = activeKey.validationMessage
                                        )
                                    }
                                }
                            }
                            if (activeKey != null) {
                                TextButton(
                                    onClick = { viewModel.checkActiveApiKey() },
                                    enabled = activeKey.validationStatus != ApiKeyValidationStatus.CHECKING
                                ) {
                                    Text("Check Key")
                                }
                            }
                        }
                    }
                }
            }

            // 3. OMAD / Fasting Schedule & Alerts
            item {
                SettingsSectionCard(title = "OMAD & Fasting Schedule") {
                    val modeOptions = listOf(
                        OmadMode.OFF to "Off",
                        OmadMode.SINGLE_MEAL_TIME to "OMAD Meal",
                        OmadMode.EATING_WINDOW to "Window"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        modeOptions.forEachIndexed { index, (mode, label) ->
                            SegmentedButton(
                                selected = schedule.mode == mode,
                                onClick = {
                                    viewModel.updateOmadSchedule(schedule.copy(mode = mode))
                                },
                                shape = SegmentedButtonDefaults.itemShape(
                                    index = index,
                                    count = modeOptions.size
                                )
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    when (schedule.mode) {
                        OmadMode.OFF -> {
                            Text(
                                text = "Fasting timer and reminders are turned off.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        OmadMode.SINGLE_MEAL_TIME -> {
                            val timeLabel = DateTimeFormatters.formatTime(
                                schedule.startMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour
                            )
                            ScheduleTimeRow(
                                label = "Daily OMAD Meal Time",
                                value = timeLabel,
                                onClick = { timePickerTarget = ActiveTimePickerTarget.OMAD_MEAL }
                            )

                            ReminderToggleWithChips(
                                title = "Notify before meal",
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
                            val startLabel = DateTimeFormatters.formatTime(
                                schedule.startMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour
                            )
                            val closeMin = schedule.endMinutesOfDay ?: ((schedule.startMinutesOfDay + 120) % 1440)
                            val closeLabel = DateTimeFormatters.formatTime(
                                closeMin,
                                settings.timeFormat,
                                isSystem24Hour
                            )

                            ScheduleTimeRow(
                                label = "Window Starts",
                                value = startLabel,
                                onClick = { timePickerTarget = ActiveTimePickerTarget.WINDOW_START }
                            )
                            ScheduleTimeRow(
                                label = "Window Closes",
                                value = closeLabel,
                                onClick = { timePickerTarget = ActiveTimePickerTarget.WINDOW_CLOSE }
                            )

                            ReminderToggleWithChips(
                                title = "Notify before window starts",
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
                                title = "Notify before window closes",
                                checked = schedule.notifyBeforeWindowCloseEnabled,
                                selectedLeads = schedule.windowCloseLeadMinutes,
                                onCheckedChange = { enable ->
                                    if (enable) {
                                        runWithNotificationPermission {
                                            val leads = schedule.windowCloseLeadMinutes.ifEmpty { listOf(15) }
                                            viewModel.updateOmadSchedule(
                                                schedule.copy(
                                                    notifyBeforeWindowCloseEnabled = true,
                                                    windowCloseLeadMinutes = leads
                                                )
                                            )
                                        }
                                    } else {
                                        viewModel.updateOmadSchedule(
                                            schedule.copy(notifyBeforeWindowCloseEnabled = false)
                                        )
                                    }
                                },
                                onToggleLead = { lead ->
                                    val updated = toggleLeadMinute(schedule.windowCloseLeadMinutes, lead)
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

                    val anyAlertsEnabled = when (schedule.mode) {
                        OmadMode.OFF -> false
                        OmadMode.SINGLE_MEAL_TIME -> schedule.notifyBeforeMealEnabled
                        OmadMode.EATING_WINDOW ->
                            schedule.notifyBeforeWindowStartEnabled || schedule.notifyBeforeWindowCloseEnabled
                    }
                    if (anyAlertsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Exact alarms permission is off (alerts may vary by a few minutes).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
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
                                }
                            ) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }

            // 4. Daily Nutrition Targets
            item {
                SettingsSectionCard(title = "Daily Nutrition Targets") {
                    Text(
                        text = "Leave any field empty to keep its target section grayed out. Updating targets preserves past days' targets.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TargetNumberField(
                            value = caloriesText,
                            onValueChange = { caloriesText = it.filter(Char::isDigit) },
                            label = "Calories (kcal)",
                            modifier = Modifier.weight(1f)
                        )
                        TargetNumberField(
                            value = proteinText,
                            onValueChange = { proteinText = it.filter(Char::isDigit) },
                            label = "Protein (g)",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TargetNumberField(
                            value = carbsText,
                            onValueChange = { carbsText = it.filter(Char::isDigit) },
                            label = "Carbs (g)",
                            modifier = Modifier.weight(1f)
                        )
                        TargetNumberField(
                            value = fatText,
                            onValueChange = { fatText = it.filter(Char::isDigit) },
                            label = "Fat (g)",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                viewModel.updateTargets(
                                    NutritionTargets(
                                        calories = caloriesText.toIntOrNull(),
                                        proteinGrams = proteinText.toIntOrNull(),
                                        carbsGrams = carbsText.toIntOrNull(),
                                        fatGrams = fatText.toIntOrNull()
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Save Targets")
                        }
                        OutlinedButton(
                            onClick = {
                                caloriesText = ""
                                proteinText = ""
                                carbsText = ""
                                fatText = ""
                                viewModel.updateTargets(NutritionTargets())
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Clear")
                        }
                    }
                }
            }

            // 5. Home Dashboard Visibility
            item {
                val vis = settings.dashboardVisibility
                SettingsSectionCard(title = "Home Dashboard Visibility") {
                    Text(
                        text = "Choose which daily metrics appear on Today and Day View.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    VisibilitySwitchRow("Show Calories", vis.showCalories) {
                        viewModel.updateDashboardVisibility(vis.copy(showCalories = it))
                    }
                    VisibilitySwitchRow("Show Protein", vis.showProtein) {
                        viewModel.updateDashboardVisibility(vis.copy(showProtein = it))
                    }
                    VisibilitySwitchRow("Show Carbs", vis.showCarbs) {
                        viewModel.updateDashboardVisibility(vis.copy(showCarbs = it))
                    }
                    VisibilitySwitchRow("Show Fat", vis.showFat) {
                        viewModel.updateDashboardVisibility(vis.copy(showFat = it))
                    }
                }
            }

            // 6. Date & Time Display
            item {
                SettingsSectionCard(title = "Date & Time Display") {
                    Text("Clock Format", style = MaterialTheme.typography.labelLarge)
                    val timeOptions = listOf(
                        TimeFormatPreference.MATCH_SYSTEM to "System",
                        TimeFormatPreference.HOUR_24 to "24-hour",
                        TimeFormatPreference.HOUR_12 to "12-hour"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        timeOptions.forEachIndexed { idx, (pref, label) ->
                            SegmentedButton(
                                selected = settings.timeFormat == pref,
                                onClick = { viewModel.updateTimeFormat(pref) },
                                shape = SegmentedButtonDefaults.itemShape(idx, timeOptions.size)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Date Format", style = MaterialTheme.typography.labelLarge)
                    val dateOptions = listOf(
                        DateFormatPreference.MATCH_SYSTEM to "System",
                        DateFormatPreference.DD_MM_YYYY to "DD/MM/YYYY",
                        DateFormatPreference.MM_DD_YYYY to "MM/DD/YYYY"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        dateOptions.forEachIndexed { idx, (pref, label) ->
                            SegmentedButton(
                                selected = settings.dateFormat == pref,
                                onClick = { viewModel.updateDateFormat(pref) },
                                shape = SegmentedButtonDefaults.itemShape(idx, dateOptions.size)
                            ) {
                                Text(label, maxLines = 1)
                            }
                        }
                    }
                }
            }

            // 7. Saved Food Conversion Chart
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.TableChart,
                    title = "Saved Food Conversion Chart",
                    subtitle = "${state.savedChartItems.size} food ratio${if (state.savedChartItems.size == 1) "" else "s"} cached for instant + Add",
                    onClick = onOpenSavedChart
                )
            }

            // 8. About OMADometer
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.Info,
                    title = "About OMADometer",
                    subtitle = "Version ${BuildConfig.VERSION_NAME} \u00B7 MIT License & GitHub",
                    onClick = { showAboutDialog = true }
                )
            }

            // 9. Check for Updates
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.SystemUpdate,
                    title = "Check for Updates",
                    subtitle = "Installed: v${BuildConfig.VERSION_NAME}",
                    onClick = { app.container.updateManager.checkForUpdatesManual() }
                )
            }
        }
    }
}

@Composable
private fun SettingsNavigationRowCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(icon, contentDescription = null)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null
            )
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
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
            Row(verticalAlignment = Alignment.CenterVertically) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderToggleWithChips(
    title: String,
    checked: Boolean,
    selectedLeads: List<Int>,
    onCheckedChange: (Boolean) -> Unit,
    onToggleLead: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
        if (checked) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LEAD_MINUTE_OPTIONS.forEach { lead ->
                    FilterChip(
                        selected = lead in selectedLeads,
                        onClick = { onToggleLead(lead) },
                        label = { Text("${lead}m before") }
                    )
                }
            }
        }
    }
}

@Composable
private fun TargetNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text("Unset") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
        shape = RoundedCornerShape(12.dp)
    )
}

@Composable
private fun VisibilitySwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun toggleLeadMinute(current: List<Int>, target: Int): List<Int> {
    return if (target in current) {
        current.filterNot { it == target }
    } else {
        (current + target).distinct().sorted()
    }
}