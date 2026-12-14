package com.omadometer.app.ui.settings

import android.Manifest
import android.app.AlarmManager
import android.app.UiModeManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.data.repository.AutomaticTargetsManager
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.NutritionTargets
import com.omadometer.app.domain.model.OmadMode
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.components.OmadDatePickerDialog
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.DateTimeFormatters
import java.time.LocalDate

private val LEAD_MINUTE_OPTIONS = listOf(5, 10, 15, 30, 60)

private enum class ActiveTimePickerTarget {
    OMAD_MEAL,
    WINDOW_START,
    WINDOW_CLOSE,
    WEIGH_IN_REMINDER
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenSavedChart: () -> Unit,
    onOpenHelp: () -> Unit,
    onBack: (() -> Unit)? = null,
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
    val snackbarHostState = remember { SnackbarHostState() }

    var showApiKeysDialog by remember { mutableStateOf(false) }
    var showBuiltInAiDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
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

    if (showBuiltInAiDialog) {
        BuiltInAiDialog(
            config = settings.builtInAi,
            isSigningIn = state.isBuiltInSigningIn,
            signInError = state.builtInSignInError,
            onClearError = viewModel::clearBuiltInSignInError,
            onDismiss = {
                viewModel.clearBuiltInSignInError()
                showBuiltInAiDialog = false
            },
            onSignIn = { username, password, onSuccess ->
                viewModel.signInBuiltInAi(username, password, onSuccess)
            },
            onSignOut = viewModel::signOutBuiltInAi
        )
    }

    if (showFeedbackDialog) {
        FeedbackDialog(
            feedbackClient = app.container.feedbackClient,
            imageStorageHelper = app.container.imageStorageHelper,
            onDismiss = { showFeedbackDialog = false },
            onSentSuccess = { msg ->
                showFeedbackDialog = false
                viewModel.showStatusMessage(msg)
            }
        )
    }

    if (showAboutDialog) {
        AboutOmadometerDialog(
            onDismiss = { showAboutDialog = false }
        )
    }

    val hasAnyProfileData = profile.heightCm != null ||
        profile.birthDateIso != null ||
        profile.sex != null ||
        profile.desiredWeightKg != null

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
            onDismiss = { showBirthDatePicker = false },
            onConfirm = { picked ->
                birthDateIso = picked.toString()
                showBirthDatePicker = false
            }
        )
    }

    timePickerTarget?.let { target ->
        val initialMinutes = when (target) {
            ActiveTimePickerTarget.OMAD_MEAL -> schedule.startMinutesOfDay
            ActiveTimePickerTarget.WINDOW_START -> schedule.startMinutesOfDay
            ActiveTimePickerTarget.WINDOW_CLOSE ->
                schedule.endMinutesOfDay ?: ((schedule.startMinutesOfDay + 120) % 1440)
            ActiveTimePickerTarget.WEIGH_IN_REMINDER -> schedule.weighInReminderMinutesOfDay
        }
        val dialogTitle = when (target) {
            ActiveTimePickerTarget.OMAD_MEAL -> "OMAD Meal Time"
            ActiveTimePickerTarget.WINDOW_START -> "Eating Window Starts"
            ActiveTimePickerTarget.WINDOW_CLOSE -> "Eating Window Closes"
            ActiveTimePickerTarget.WEIGH_IN_REMINDER -> "Daily Weigh-In Reminder"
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
                    ActiveTimePickerTarget.WEIGH_IN_REMINDER ->
                        schedule.copy(weighInReminderMinutesOfDay = pickedMinutes)
                }
                viewModel.updateOmadSchedule(updated)
            }
        )
    }

    var caloriesText by remember { mutableStateOf("") }
    var proteinText by remember { mutableStateOf("") }
    var carbsText by remember { mutableStateOf("") }
    var fatText by remember { mutableStateOf("") }
    var burnedText by remember { mutableStateOf("") }

    val hasAnyTargetData = settings.targets.calories != null ||
        settings.targets.proteinGrams != null ||
        settings.targets.carbsGrams != null ||
        settings.targets.fatGrams != null ||
        settings.targets.caloriesBurned != null

    var isEditingTargets by remember { mutableStateOf(false) }
    var initializedTargetsMode by remember { mutableStateOf(false) }

    LaunchedEffect(state.isLoaded, hasAnyTargetData) {
        if (state.isLoaded && !initializedTargetsMode) {
            isEditingTargets = !hasAnyTargetData
            initializedTargetsMode = true
        }
    }

    fun syncTargetsDraftFromSaved() {
        caloriesText = settings.targets.calories?.toString().orEmpty()
        proteinText = settings.targets.proteinGrams?.toString().orEmpty()
        carbsText = settings.targets.carbsGrams?.toString().orEmpty()
        fatText = settings.targets.fatGrams?.toString().orEmpty()
        burnedText = settings.targets.caloriesBurned?.toString().orEmpty()
    }

    LaunchedEffect(settings.targets) {
        syncTargetsDraftFromSaved()
    }

    val anyExactAlertsEnabled = schedule.notifyWeighInEnabled || when (schedule.mode) {
        OmadMode.OFF -> false
        OmadMode.SINGLE_MEAL_TIME -> schedule.notifyBeforeMealEnabled
        OmadMode.EATING_WINDOW ->
            schedule.notifyBeforeWindowStartEnabled || schedule.notifyBeforeWindowCloseEnabled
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

            // 1. AI & API Keys
            item {
                val isBuiltInMode = settings.aiAccessMode == AiAccessMode.BUILT_IN
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    onClick = {
                        if (isBuiltInMode) {
                            viewModel.clearBuiltInSignInError()
                            showBuiltInAiDialog = true
                        } else {
                            showApiKeysDialog = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "AI & API Keys",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        val aiModeOptions = listOf(
                            AiAccessMode.BUILT_IN to "Built-in AI",
                            AiAccessMode.BYOK to "BYOK"
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            aiModeOptions.forEachIndexed { idx, (mode, label) ->
                                SegmentedButton(
                                    selected = settings.aiAccessMode == mode,
                                    onClick = { viewModel.updateAiAccessMode(mode) },
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, aiModeOptions.size)
                                ) {
                                    AutoFitSegmentedLabel(label)
                                }
                            }
                        }

                        if (isBuiltInMode) {
                            val builtIn = settings.builtInAi
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.AccountCircle, contentDescription = null)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (builtIn.isConfigured) {
                                                    builtIn.username
                                                } else {
                                                    "No OMADometer account"
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (builtIn.isConfigured) {
                                                ProviderBadge(provider = AiProvider.BUILT_IN)
                                            }
                                        }
                                        if (builtIn.isConfigured) {
                                            val used = builtIn.dailyUsed
                                            val limit = builtIn.dailyLimit
                                            if (used != null && limit != null) {
                                                Text(
                                                    text = "Daily fair-use: $used / $limit used today",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "Tap to manage account",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                            ApiKeyStatusRow(
                                                status = builtIn.validationStatus,
                                                message = builtIn.validationMessage
                                            )
                                        } else {
                                            Text(
                                                text = "Tap to enter username & password",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (builtIn.isConfigured) {
                                    TextButton(
                                        onClick = { viewModel.checkBuiltInAi() },
                                        enabled = builtIn.validationStatus != ApiKeyValidationStatus.CHECKING
                                    ) {
                                        Text("Check", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        } else {
                            val activeKey = settings.apiKeys.firstOrNull { it.isActive }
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
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = activeKey?.friendlyName ?: "No active API key",
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (activeKey != null) {
                                                ProviderBadge(provider = activeKey.provider)
                                            }
                                        }
                                        if (activeKey != null) {
                                            Text(
                                                text = "${activeKey.maskedPreview} (${settings.apiKeys.size} saved)",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "Tap to manage",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                            ApiKeyStatusRow(
                                                status = activeKey.validationStatus,
                                                message = activeKey.validationMessage
                                            )
                                        } else {
                                            Text(
                                                text = "Tap to add a Gemini, Claude, or ChatGPT key",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (activeKey != null) {
                                    TextButton(
                                        onClick = { viewModel.checkActiveApiKey() },
                                        enabled = activeKey.validationStatus != ApiKeyValidationStatus.CHECKING
                                    ) {
                                        Text("Check Key", maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 2. Body Profile & Weigh-In Reminder
            item {
                SettingsSectionCard(title = "Body Profile & Weigh-In Reminder") {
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
                                    "Latest weigh-in: ${UnitConverter.formatWeight(it.weightKg, isImperial)}"
                                } ?: "No weigh-in logged yet (log on Home or Weight tab)",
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
                                        isSystem24Hour = isSystem24Hour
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
                                    label = "Height",
                                    value = profile.heightCm?.let {
                                        UnitConverter.formatHeight(it, isImperial)
                                    } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Date of Birth",
                                    value = profile.birthDateIso?.let { iso ->
                                        val age = UnitConverter.computeAgeYears(iso)
                                        val formatted = DateTimeFormatters.formatDate(iso, settings.dateFormat)
                                        if (age != null) "$formatted ($age years)" else formatted
                                    } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Biological Sex",
                                    value = profile.sex?.displayName ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Desired Weight",
                                    value = profile.desiredWeightKg?.let {
                                        UnitConverter.formatWeight(it, isImperial)
                                    } ?: "Not set"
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
                                    Text("Edit Profile & Goal")
                                }
                            }
                        }
                    } else {
                        if (!isImperial) {
                            OutlinedTextField(
                                value = heightCmText,
                                onValueChange = { heightCmText = it },
                                label = { Text("Height (cm)") },
                                placeholder = { Text("e.g. 175") },
                                suffix = { Text("cm") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = heightFeetText,
                                    onValueChange = { heightFeetText = it.filter(Char::isDigit) },
                                    label = { Text("Height (ft)") },
                                    placeholder = { Text("5") },
                                    suffix = { Text("ft") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                OutlinedTextField(
                                    value = heightInchesText,
                                    onValueChange = { heightInchesText = it.filter(Char::isDigit) },
                                    label = { Text("Inches") },
                                    placeholder = { Text("9") },
                                    suffix = { Text("in") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }

                        val dobText = birthDateIso?.let { iso ->
                            val age = UnitConverter.computeAgeYears(iso)
                            val formatted = DateTimeFormatters.formatDate(iso, settings.dateFormat)
                            if (age != null) "$formatted ($age years)" else formatted
                        } ?: "Not set"

                        OutlinedButton(
                            onClick = { showBirthDatePicker = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 46.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Date of Birth: $dobText")
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Biological Sex",
                                style = MaterialTheme.typography.labelLarge
                            )
                            val sexOptions = listOf(BiologicalSex.MALE, BiologicalSex.FEMALE)
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                sexOptions.forEachIndexed { idx, sex ->
                                    SegmentedButton(
                                        selected = selectedSex == sex,
                                        onClick = { selectedSex = sex },
                                        icon = {},
                                        shape = SegmentedButtonDefaults.itemShape(idx, sexOptions.size)
                                    ) {
                                        Text(sex.displayName, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = desiredWeightText,
                            onValueChange = { desiredWeightText = it },
                            label = { Text("Desired Weight (${UnitConverter.weightUnitLabel(isImperial)})") },
                            placeholder = { Text("Optional goal weight") },
                            suffix = { Text(UnitConverter.weightUnitLabel(isImperial)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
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
                                    AutoFitSegmentedLabel("Cancel")
                                }
                            }
                            Button(
                                onClick = {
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
                                AutoFitSegmentedLabel("Save Profile & Goal")
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Daily weigh-in reminder",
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
                            label = "Weigh-In Reminder Time",
                            value = DateTimeFormatters.formatTime(
                                schedule.weighInReminderMinutesOfDay,
                                settings.timeFormat,
                                isSystem24Hour
                            ),
                            onClick = { timePickerTarget = ActiveTimePickerTarget.WEIGH_IN_REMINDER }
                        )
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms) {
                            ExactAlarmsPermissionBanner()
                        }
                    }
                }
            }

            // 3. Daily Nutrition Targets
            item {
                val isAuto = profile.automaticTargetsEnabled
                val missingFields = AutomaticTargetsManager.missingProfileFields(
                    profile = profile,
                    latestWeightKg = state.latestWeighIn?.weightKg
                )

                SettingsSectionCard(title = "Daily Nutrition Targets") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setAutomaticTargetsEnabled(!isAuto) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isAuto,
                            onCheckedChange = { viewModel.setAutomaticTargetsEnabled(it) }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Automatic Targets (AI)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Automatically pulls your latest weigh-in, height, age (from date of birth), biological sex, and desired weight (if set) to ask your active AI for recommended daily food intake & active burn targets.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (isAuto) {
                        if (missingFields.isNotEmpty()) {
                            Text(
                                text = "Missing for automatic targets: ${missingFields.joinToString(", ")}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (state.isAutoTargetsCalculating) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Calculating AI targets...",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    TextButton(onClick = viewModel::recalculateAutomaticTargetsNow) {
                                        Text("Recalculate Now")
                                    }
                                }
                            }
                        }
                    }

                    if (isAuto || !isEditingTargets) {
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
                                    label = "Calories",
                                    value = settings.targets.calories?.let { "$it kcal" } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Protein",
                                    value = settings.targets.proteinGrams?.let { "${it}g" } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Carbs",
                                    value = settings.targets.carbsGrams?.let { "${it}g" } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Fat",
                                    value = settings.targets.fatGrams?.let { "${it}g" } ?: "Not set"
                                )
                                ProfileReadOnlyRow(
                                    label = "Daily Burn Target",
                                    value = settings.targets.caloriesBurned?.let { "$it kcal" } ?: "Not set"
                                )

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
                                        Text("Edit Targets")
                                    }
                                }
                            }
                        }
                    } else {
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
                        TargetNumberField(
                            value = burnedText,
                            onValueChange = { burnedText = it.filter(Char::isDigit) },
                            label = "Daily Burn Target (kcal)",
                            modifier = Modifier.fillMaxWidth()
                        )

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
                                    AutoFitSegmentedLabel("Cancel")
                                }
                            }
                            Button(
                                onClick = {
                                    val newTargets = NutritionTargets(
                                        calories = caloriesText.toIntOrNull(),
                                        proteinGrams = proteinText.toIntOrNull(),
                                        carbsGrams = carbsText.toIntOrNull(),
                                        fatGrams = fatText.toIntOrNull(),
                                        caloriesBurned = burnedText.toIntOrNull()
                                    )
                                    viewModel.updateTargets(newTargets)
                                    val hasAnyNewTarget = newTargets.calories != null ||
                                        newTargets.proteinGrams != null ||
                                        newTargets.carbsGrams != null ||
                                        newTargets.fatGrams != null ||
                                        newTargets.caloriesBurned != null
                                    isEditingTargets = !hasAnyNewTarget
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                AutoFitSegmentedLabel("Save Targets")
                            }
                            OutlinedButton(
                                onClick = {
                                    caloriesText = ""
                                    proteinText = ""
                                    carbsText = ""
                                    fatText = ""
                                    burnedText = ""
                                    viewModel.updateTargets(NutritionTargets())
                                    isEditingTargets = true
                                },
                                modifier = Modifier.heightIn(min = 44.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                AutoFitSegmentedLabel("Clear")
                            }
                        }
                    }
                }
            }

            // 4. OMAD & Fasting Schedule
            item {
                SettingsSectionCard(title = "OMAD & Fasting Schedule") {
                    val modeOptions = listOf(
                        OmadMode.OFF to "Off",
                        OmadMode.SINGLE_MEAL_TIME to "OMAD",
                        OmadMode.EATING_WINDOW to "Window"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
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
                                text = "Fasting timer and meal/window reminders are turned off.",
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

                    if (anyExactAlertsEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canScheduleExactAlarms) {
                        ExactAlarmsPermissionBanner()
                    }
                }
            }

            // 5. Saved Food Conversion Chart
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.TableChart,
                    title = "Saved Food Conversion Chart",
                    subtitle = "${state.savedChartItems.size} food ratio${if (state.savedChartItems.size == 1) "" else "s"} cached for instant + Add",
                    onClick = onOpenSavedChart
                )
            }

            // 6. Appearance & Display
            item {
                val vis = settings.dashboardVisibility
                SettingsSectionCard(title = "Appearance & Display") {
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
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
                                    if (settings.themePreference != pref) {
                                        viewModel.updateThemePreference(pref)
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            val uiModeManager = context.getSystemService(UiModeManager::class.java)
                                            val mode = when (pref) {
                                                ThemePreference.MATCH_SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                                                ThemePreference.LIGHT -> UiModeManager.MODE_NIGHT_NO
                                                ThemePreference.DARK -> UiModeManager.MODE_NIGHT_YES
                                            }
                                            uiModeManager?.setApplicationNightMode(mode)
                                        }
                                    }
                                },
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(idx, themeOptions.size)
                            ) {
                                Text(label, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Measurement Units", style = MaterialTheme.typography.labelLarge)
                    val unitOptions = listOf(
                        MeasurementUnitPreference.MATCH_SYSTEM to "System",
                        MeasurementUnitPreference.METRIC to "Metric",
                        MeasurementUnitPreference.IMPERIAL to "Imperial"
                    )
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        unitOptions.forEachIndexed { idx, (pref, label) ->
                            SegmentedButton(
                                selected = settings.measurementUnit == pref,
                                onClick = { viewModel.updateMeasurementUnit(pref) },
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(idx, unitOptions.size)
                            ) {
                                AutoFitSegmentedLabel(label)
                            }
                        }
                    }
                    Text(
                        text = if (isImperial) {
                            "Active: Imperial (lbs, ft/in, oz, fl oz)"
                        } else {
                            "Active: Metric (kg, cm, g, ml)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(4.dp))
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
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(idx, timeOptions.size)
                            ) {
                                AutoFitSegmentedLabel(label)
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
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(idx, dateOptions.size)
                            ) {
                                AutoFitSegmentedLabel(label)
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text("Home & Day Dashboard Visibility", style = MaterialTheme.typography.labelLarge)
                    VisibilitySwitchRow("Show Calories Eaten", vis.showCalories) {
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
                    VisibilitySwitchRow("Show Calories Burned & Net", vis.showCaloriesBurned) {
                        viewModel.updateDashboardVisibility(vis.copy(showCaloriesBurned = it))
                    }
                    VisibilitySwitchRow("Show Weight & Remaining Goal", vis.showWeightGoal) {
                        viewModel.updateDashboardVisibility(vis.copy(showWeightGoal = it))
                    }
                }
            }

            // 7. Help (above Report & About)
            item {
                SettingsNavigationRowCard(
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    title = "Help",
                    subtitle = null,
                    onClick = onOpenHelp
                )
            }

            // 8. Report a Bug / Suggest a Feature
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.BugReport,
                    title = "Report a Bug / Suggest a Feature",
                    subtitle = null,
                    onClick = { showFeedbackDialog = true }
                )
            }

            // 9. About OMADometer
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.Info,
                    title = "About OMADometer",
                    subtitle = null,
                    onClick = { showAboutDialog = true }
                )
            }

            // 9. Check for Updates
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.SystemUpdate,
                    title = "Check for Updates",
                    subtitle = null,
                    onClick = { app.container.updateManager.checkForUpdatesManual() }
                )
            }
        }
    }
}

@Composable
private fun ProfileReadOnlyRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (value == "Not set") {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.onSurface
            }
        )
    }
}

@Composable
private fun SettingsNavigationRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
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
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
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
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        placeholder = { Text("Unset") },
        enabled = enabled,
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ExactAlarmsPermissionBanner() {
    val context = LocalContext.current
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

@Composable
private fun AutoFitSegmentedLabel(text: String) {
    var scale by remember(text) { mutableFloatStateOf(1f) }
    val baseSize = MaterialTheme.typography.labelLarge.fontSize
    Text(
        text = text,
        maxLines = 1,
        softWrap = false,
        fontSize = baseSize * scale,
        onTextLayout = { result ->
            if (result.didOverflowWidth && scale > 0.72f) {
                scale = (scale * 0.92f).coerceAtLeast(0.72f)
            }
        }
    )
}

private fun toggleLeadMinute(current: List<Int>, target: Int): List<Int> {
    return if (target in current) {
        current.filterNot { it == target }
    } else {
        (current + target).distinct().sorted()
    }
}