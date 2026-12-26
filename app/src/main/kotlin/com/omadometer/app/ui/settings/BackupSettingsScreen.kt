package com.omadometer.app.ui.settings

import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.MainActivity
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.backup.BackupManager
import com.omadometer.app.data.backup.BackupResult
import com.omadometer.app.data.backup.RestoreResult
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.domain.model.BackupFrequency
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BackupSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val container = app.container
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(
        initialValue = AppSettings()
    )
    val backupConfig = settings.backupConfig
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val is24HourDisplay = DateTimeFormatters.is24Hour(settings.timeFormat, isSystem24Hour)
    val activeLocale = AppLocaleHelper.localeOf(context)

    var showTimePicker by remember { mutableStateOf(false) }
    var isWorking by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreFileName by remember { mutableStateOf<String?>(null) }

    var canScheduleExactAlarms by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
            } else {
                true
            }
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val nowAllowed =
                    context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
                if (nowAllowed != canScheduleExactAlarms) {
                    canScheduleExactAlarms = nowAllowed
                    if (nowAllowed) {
                        scope.launch {
                            container.backupScheduler.rescheduleFromConfig(
                                backupConfig,
                                container.settingsRepository
                            )
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Long)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(treeUri, flags) }

            scope.launch {
                val resolved = withContext(Dispatchers.IO) {
                    val treeDir = runCatching { DocumentFile.fromTreeUri(context, treeUri) }.getOrNull()
                    val pickedName = treeDir?.name?.takeIf { it.isNotBlank() }
                        ?: treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null }
                        ?: context.getString(R.string.backup_folder_selected_fallback)
                    val targetDir = treeDir?.let { BackupManager.resolveBackupDirectory(it, createIfMissing = true) }
                    val ok = targetDir != null && targetDir.exists() && targetDir.canWrite()
                    ok to BackupManager.formatFolderDisplayName(pickedName)
                }
                val (ok, displayLabel) = resolved
                if (!ok) {
                    showMessage(context.getString(R.string.backup_error_folder_access))
                    return@launch
                }
                container.settingsRepository.updateBackupFolder(treeUri.toString(), displayLabel)
                val updated = container.settingsRepository.getCurrentSettings().backupConfig
                container.backupScheduler.rescheduleFromConfig(updated, container.settingsRepository)
                showMessage(context.getString(R.string.backup_folder_saved, displayLabel))
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val targetUri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (targetUri != null) {
            scope.launch {
                isWorking = true
                val res = container.backupManager.runManualBackupToDocumentUri(targetUri)
                isWorking = false
                when (res) {
                    is BackupResult.Success -> showMessage(context.getString(R.string.backup_manual_success, res.fileName))
                    is BackupResult.Error -> showMessage(res.message)
                }
            }
        }
    }

    val restoreDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val sourceUri = if (result.resultCode == Activity.RESULT_OK) result.data?.data else null
        if (sourceUri != null) {
            scope.launch {
                val displayName = withContext(Dispatchers.IO) {
                    BackupManager.resolveDisplayName(context, sourceUri)
                }
                if (!BackupManager.isValidBackupFileName(displayName)) {
                    showMessage(context.getString(R.string.backup_error_invalid_file))
                } else {
                    pendingRestoreFileName = displayName
                    pendingRestoreUri = sourceUri
                }
            }
        }
    }

    fun launchManualBackupPicker() {
        scope.launch {
            val initialUri = withContext(Dispatchers.IO) {
                BackupManager.resolveInitialPickerUri(context, backupConfig.folderUri)
            }
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = BackupManager.BACKUP_MIME_TYPE
                putExtra(Intent.EXTRA_TITLE, BackupManager.manualBackupFileName())
                if (initialUri != null) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
            createDocumentLauncher.launch(intent)
        }
    }

    fun launchRestorePicker() {
        scope.launch {
            val initialUri = withContext(Dispatchers.IO) {
                BackupManager.resolveInitialPickerUri(context, backupConfig.folderUri)
            }
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                if (initialUri != null) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
            restoreDocumentLauncher.launch(intent)
        }
    }

    if (showTimePicker) {
        OmadTimePickerDialog(
            initialMinutesOfDay = backupConfig.minutesOfDay,
            is24Hour = is24HourDisplay,
            title = stringResource(R.string.backup_time_picker_title),
            onDismiss = { showTimePicker = false },
            onConfirm = { pickedMinutes ->
                showTimePicker = false
                scope.launch {
                    container.settingsRepository.updateBackupSchedule(
                        frequency = backupConfig.frequency,
                        minutesOfDay = pickedMinutes,
                        dayOfWeek = backupConfig.dayOfWeek
                    )
                    val updated = container.settingsRepository.getCurrentSettings().backupConfig
                    container.backupScheduler.rescheduleFromConfig(updated, container.settingsRepository)
                }
            }
        )
    }

    pendingRestoreUri?.let { restoreUri ->
        AlertDialog(
            onDismissRequest = {
                if (!isWorking) {
                    pendingRestoreUri = null
                    pendingRestoreFileName = null
                }
            },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pendingRestoreFileName?.let { fileName ->
                        Text(
                            text = stringResource(R.string.backup_restore_file_label, fileName),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(stringResource(R.string.backup_restore_confirm_body))
                }
            },
            confirmButton = {
                Button(
                    enabled = !isWorking,
                    onClick = {
                        val restoredFileName = pendingRestoreFileName
                        scope.launch {
                            isWorking = true
                            val result = container.backupManager.restoreFromZipUri(restoreUri)
                            when (result) {
                                RestoreResult.Success -> {
                                    app.reloadAfterRestore()
                                    pendingRestoreUri = null
                                    pendingRestoreFileName = null
                                    isWorking = false
                                    val restartIntent = Intent(context, MainActivity::class.java).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                                        putExtra(MainActivity.EXTRA_RESTORE_SUCCESS, true)
                                        if (!restoredFileName.isNullOrBlank()) {
                                            putExtra(MainActivity.EXTRA_RESTORE_FILE_NAME, restoredFileName)
                                        }
                                    }
                                    val hostActivity = context.findActivity()
                                    if (hostActivity != null) {
                                        hostActivity.startActivity(restartIntent)
                                        hostActivity.finish()
                                    } else {
                                        context.startActivity(restartIntent)
                                    }
                                }
                                is RestoreResult.Error -> {
                                    isWorking = false
                                    pendingRestoreUri = null
                                    pendingRestoreFileName = null
                                    showMessage(result.message)
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.backup_restore_action))
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = !isWorking,
                    onClick = {
                        pendingRestoreUri = null
                        pendingRestoreFileName = null
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    fun formatEpoch(epochMs: Long?): String {
        if (epochMs == null) return context.getString(R.string.backup_never)
        val zdt = Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault())
        val dateStr = DateTimeFormatters.formatDate(zdt.toLocalDate(), settings.dateFormat, context)
        val mins = zdt.hour * 60 + zdt.minute
        val timeStr = DateTimeFormatters.formatTime(mins, settings.timeFormat, isSystem24Hour, context)
        return "$dateStr \u00B7 $timeStr"
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.backup_screen_title)) },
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !canScheduleExactAlarms &&
                backupConfig.frequency != BackupFrequency.OFF
            ) {
                item {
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
                                Icon(Icons.Default.Warning, contentDescription = null, tint = contentTint)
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
                                    runCatching { context.startActivity(exactIntent) }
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
            }

            // 1. Automatic Backup (includes Destination Folder when enabled)
            item {
                SettingsSectionCard(title = stringResource(R.string.backup_auto_section)) {
                    val freqOptions = listOf(
                        BackupFrequency.OFF to stringResource(R.string.settings_omad_off),
                        BackupFrequency.DAILY to stringResource(R.string.backup_freq_daily),
                        BackupFrequency.WEEKLY to stringResource(R.string.backup_freq_weekly)
                    )
                    DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        freqOptions.forEachIndexed { idx, (freq, label) ->
                            SegmentedButton(
                                selected = backupConfig.frequency == freq,
                                onClick = {
                                    if (backupConfig.frequency != freq) {
                                        scope.launch {
                                            container.settingsRepository.updateBackupSchedule(
                                                frequency = freq,
                                                minutesOfDay = backupConfig.minutesOfDay,
                                                dayOfWeek = backupConfig.dayOfWeek
                                            )
                                            val updated = container.settingsRepository.getCurrentSettings().backupConfig
                                            container.backupScheduler.rescheduleFromConfig(
                                                updated,
                                                container.settingsRepository
                                            )
                                        }
                                    }
                                },
                                icon = {},
                                shape = SegmentedButtonDefaults.itemShape(idx, freqOptions.size)
                            ) {
                                AutoFitSegmentedLabel(label)
                            }
                        }
                    }

                    if (backupConfig.frequency != BackupFrequency.OFF) {
                        Text(
                            text = stringResource(R.string.backup_folder_label),
                            style = MaterialTheme.typography.labelLarge
                        )
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = backupConfig.folderDisplayName
                                            ?: stringResource(R.string.backup_folder_not_selected),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (backupConfig.folderDisplayName != null) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        color = if (backupConfig.folderDisplayName != null) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = { folderPickerLauncher.launch(null) },
                                    enabled = !isWorking,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(stringResource(R.string.backup_choose_folder))
                                }
                            }
                        }

                        if (backupConfig.folderUri.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.backup_need_folder_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        backupConfig.lastBackupError?.let { err ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }

                        if (backupConfig.frequency == BackupFrequency.WEEKLY) {
                            val firstDow = AppLocaleHelper.resolveFirstDayOfWeek(settings.firstDayOfWeek)
                            val daysOrdered = (0L..6L).map { firstDow.plus(it) }
                            Text(
                                text = stringResource(R.string.backup_day_of_week_label),
                                style = MaterialTheme.typography.labelLarge
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                daysOrdered.forEach { dow ->
                                    FilterChip(
                                        selected = backupConfig.dayOfWeek == dow,
                                        onClick = {
                                            scope.launch {
                                                container.settingsRepository.updateBackupSchedule(
                                                    frequency = backupConfig.frequency,
                                                    minutesOfDay = backupConfig.minutesOfDay,
                                                    dayOfWeek = dow
                                                )
                                                val updated = container.settingsRepository.getCurrentSettings().backupConfig
                                                container.backupScheduler.rescheduleFromConfig(
                                                    updated,
                                                    container.settingsRepository
                                                )
                                            }
                                        },
                                        label = {
                                            Text(dow.getDisplayName(TextStyle.SHORT, activeLocale))
                                        }
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTimePicker = true }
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
                                    Text(
                                        text = stringResource(R.string.backup_time_label),
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                Text(
                                    text = DateTimeFormatters.formatTime(
                                        backupConfig.minutesOfDay,
                                        settings.timeFormat,
                                        isSystem24Hour,
                                        context
                                    ),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        Text(
                            text = stringResource(R.string.backup_auto_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.backup_last_auto_label),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = formatEpoch(backupConfig.lastAutoBackupEpochMs),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = stringResource(R.string.backup_next_auto_label),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (!backupConfig.folderUri.isNullOrBlank()) {
                                            formatEpoch(backupConfig.nextBackupTriggerEpochMs)
                                        } else {
                                            stringResource(R.string.label_not_set)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. Manual Backup
            item {
                SettingsSectionCard(title = stringResource(R.string.backup_manual_section)) {
                    Text(
                        text = stringResource(R.string.backup_manual_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        enabled = !isWorking,
                        onClick = { launchManualBackupPicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (isWorking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(stringResource(R.string.backup_now_btn))
                    }

                    backupConfig.lastManualBackupEpochMs?.let { lastManualMs ->
                        Text(
                            text = stringResource(R.string.backup_last_manual_label, formatEpoch(lastManualMs)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 3. Restore
            item {
                SettingsSectionCard(title = stringResource(R.string.backup_restore_section)) {
                    Text(
                        text = stringResource(R.string.backup_restore_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        enabled = !isWorking,
                        onClick = { launchRestorePicker() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 46.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_restore_btn))
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
