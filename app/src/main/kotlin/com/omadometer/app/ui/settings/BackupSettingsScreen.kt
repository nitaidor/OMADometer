package com.omadometer.app.ui.settings

import android.app.AlarmManager
import android.content.Intent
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
import androidx.compose.material.icons.filled.SaveAlt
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
import kotlinx.coroutines.launch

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
            val docName = runCatching { DocumentFile.fromTreeUri(context, treeUri)?.name }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { null }
                ?: context.getString(R.string.backup_folder_selected_fallback)

            scope.launch {
                container.settingsRepository.updateBackupFolder(treeUri.toString(), docName)
                val updated = container.settingsRepository.getCurrentSettings().backupConfig
                container.backupScheduler.rescheduleFromConfig(updated, container.settingsRepository)
                showMessage(context.getString(R.string.backup_folder_saved, docName))
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(BackupManager.ZIP_MIME_TYPE)
    ) { targetUri ->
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
        contract = ActivityResultContracts.OpenDocument()
    ) { sourceUri ->
        if (sourceUri != null) {
            pendingRestoreUri = sourceUri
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
            onDismissRequest = { if (!isWorking) pendingRestoreUri = null },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = { Text(stringResource(R.string.backup_restore_confirm_body)) },
            confirmButton = {
                Button(
                    enabled = !isWorking,
                    onClick = {
                        scope.launch {
                            isWorking = true
                            val result = container.backupManager.restoreFromZipUri(restoreUri)
                            isWorking = false
                            pendingRestoreUri = null
                            when (result) {
                                RestoreResult.Success -> {
                                    val launchIntent = context.packageManager
                                        .getLaunchIntentForPackage(context.packageName)
                                    val component = launchIntent?.component
                                    if (component != null) {
                                        val restartIntent = Intent.makeRestartActivityTask(component)
                                        context.startActivity(restartIntent)
                                        Runtime.getRuntime().exit(0)
                                    } else {
                                        showMessage(context.getString(R.string.backup_restore_success))
                                    }
                                }
                                is RestoreResult.Error -> showMessage(result.message)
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
                    onClick = { pendingRestoreUri = null },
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

            // 1. Backup Destination Folder
            item {
                SettingsSectionCard(title = stringResource(R.string.backup_folder_section)) {
                    Text(
                        text = stringResource(R.string.backup_folder_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }
            }

            // 2. Automatic Backup Schedule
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
                        if (backupConfig.folderUri.isNullOrBlank()) {
                            Text(
                                text = stringResource(R.string.backup_need_folder_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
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

            // 3. Manual Backup & Restore
            item {
                SettingsSectionCard(title = stringResource(R.string.backup_manual_section)) {
                    Text(
                        text = stringResource(R.string.backup_manual_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        enabled = !isWorking,
                        onClick = {
                            if (!backupConfig.folderUri.isNullOrBlank()) {
                                scope.launch {
                                    isWorking = true
                                    val res = container.backupManager.runManualBackupToConfiguredFolder()
                                    isWorking = false
                                    when (res) {
                                        is BackupResult.Success -> showMessage(
                                            context.getString(R.string.backup_manual_success, res.fileName)
                                        )
                                        is BackupResult.Error -> showMessage(res.message)
                                    }
                                }
                            } else {
                                createDocumentLauncher.launch(BackupManager.manualBackupFileName())
                            }
                        },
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

                    if (!backupConfig.folderUri.isNullOrBlank()) {
                        OutlinedButton(
                            enabled = !isWorking,
                            onClick = { createDocumentLauncher.launch(BackupManager.manualBackupFileName()) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.backup_save_copy_btn))
                        }
                    }

                    OutlinedButton(
                        enabled = !isWorking,
                        onClick = {
                            restoreDocumentLauncher.launch(
                                arrayOf(BackupManager.ZIP_MIME_TYPE, "application/octet-stream", "*/*")
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.backup_restore_btn))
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
        }
    }
}
