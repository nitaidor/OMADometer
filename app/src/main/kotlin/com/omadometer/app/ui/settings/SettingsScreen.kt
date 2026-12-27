package com.omadometer.app.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.BuildConfig
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.BackupFrequency
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.ui.theme.isDeviceSystemInDarkTheme
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.time.DayOfWeek
import java.time.format.TextStyle as JavaTextStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAiSettings: () -> Unit,
    onOpenUserSettings: () -> Unit,
    onOpenSchedulesSettings: () -> Unit,
    onOpenAppearanceSettings: () -> Unit,
    onOpenSavedChart: () -> Unit,
    onOpenBackupSettings: () -> Unit = {},
    onOpenHelp: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings

    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val snackbarHostState = remember { SnackbarHostState() }

    var showFeedbackDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (onBack != null) {
                TopAppBar(
                    title = { Text(stringResource(R.string.settings_title)) },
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
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // 1. AI & API Keys
            item {
                val aiSummary = if (settings.aiAccessMode == AiAccessMode.BUILT_IN) {
                    val builtInLabel = stringResource(R.string.settings_ai_mode_built_in)
                    val builtIn = settings.builtInAi
                    if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                        if (builtIn.isConfigured) {
                            val activeLabel = stringResource(R.string.play_sub_summary_active)
                            val used = builtIn.dailyUsed
                            val limit = builtIn.dailyLimit
                            if (used != null && limit != null) {
                                "\u2066$builtInLabel \u00B7 $activeLabel \u00B7 $used/$limit\u2069"
                            } else {
                                "\u2066$builtInLabel \u00B7 $activeLabel\u2069"
                            }
                        } else {
                            "\u2066$builtInLabel\u2069 \u00B7 ${stringResource(R.string.play_sub_summary_inactive)}"
                        }
                    } else if (builtIn.isConfigured) {
                        val used = builtIn.dailyUsed
                        val limit = builtIn.dailyLimit
                        if (used != null && limit != null) {
                            "\u2066$builtInLabel \u00B7 ${builtIn.username} \u00B7 $used/$limit\u2069"
                        } else {
                            "\u2066$builtInLabel \u00B7 ${builtIn.username}\u2069"
                        }
                    } else {
                        "\u2066$builtInLabel\u2069 \u00B7 ${stringResource(R.string.settings_no_omad_account)}"
                    }
                } else {
                    val byokLabel = stringResource(R.string.settings_ai_mode_byok)
                    val activeKey = settings.apiKeys.firstOrNull { it.isActive }
                    if (activeKey != null) {
                        "\u2066$byokLabel \u00B7 ${activeKey.provider.displayName} \u00B7 ${activeKey.friendlyName}\u2069"
                    } else {
                        "\u2066$byokLabel\u2069 \u00B7 ${stringResource(R.string.settings_no_active_key)}"
                    }
                }
                SettingsNavigationRowCard(
                    icon = Icons.Default.AutoAwesome,
                    title = stringResource(R.string.settings_ai_section_title),
                    subtitle = aiSummary,
                    onClick = onOpenAiSettings
                )
            }

            // 2. User Settings
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.Person,
                    title = stringResource(R.string.settings_user_section),
                    subtitle = stringResource(R.string.settings_user_section_subtitle),
                    onClick = onOpenUserSettings
                )
            }

            // 3. Schedules & Reminders
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.Schedule,
                    title = stringResource(R.string.settings_schedules_section),
                    subtitle = stringResource(R.string.settings_schedules_section_subtitle),
                    onClick = onOpenSchedulesSettings
                )
            }

            // 3. Appearance & Display
            item {
                val isDarkActive = when (settings.themePreference) {
                    ThemePreference.DARK -> true
                    ThemePreference.LIGHT -> false
                    ThemePreference.MATCH_SYSTEM -> isDeviceSystemInDarkTheme()
                }
                val themeLabel = stringResource(
                    if (isDarkActive) R.string.settings_option_dark else R.string.settings_option_light
                )
                val unitLabel = stringResource(
                    if (UnitConverter.isImperial(settings.measurementUnit)) {
                        R.string.settings_option_imperial
                    } else {
                        R.string.settings_option_metric
                    }
                )
                val langLabel = settings.languagePreference
                    .resolveEffective(AppLocaleHelper.systemLocale())
                    .nativeName
                val clockLabel = stringResource(
                    if (DateTimeFormatters.is24Hour(context, settings.timeFormat)) {
                        R.string.settings_clock_24h
                    } else {
                        R.string.settings_clock_12h
                    }
                )
                val dateLabel = when (
                    DateTimeFormatters.effectiveDateFormatPattern(
                        preference = settings.dateFormat,
                        locale = AppLocaleHelper.systemLocale()
                    )
                ) {
                    "MM/DD/YYYY" -> stringResource(R.string.settings_date_summary_month_day)
                    "YYYY/MM/DD" -> stringResource(R.string.settings_date_summary_year_month_day)
                    else -> stringResource(R.string.settings_date_summary_day_month)
                }
                val effectiveFirstDay = AppLocaleHelper.resolveFirstDayOfWeek(settings.firstDayOfWeek)
                val firstDayLabel = when (effectiveFirstDay) {
                    DayOfWeek.SUNDAY -> stringResource(R.string.weekday_sunday)
                    DayOfWeek.MONDAY -> stringResource(R.string.weekday_monday)
                    DayOfWeek.SATURDAY -> stringResource(R.string.weekday_saturday)
                    else -> effectiveFirstDay.getDisplayName(
                        JavaTextStyle.FULL,
                        settings.languagePreference.toJavaLocale(AppLocaleHelper.systemLocale())
                    )
                }
                SettingsNavigationRowCard(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_appearance_section),
                    subtitle = "$langLabel \u00B7 $themeLabel \u00B7 $unitLabel \u00B7 $clockLabel \u00B7 $dateLabel \u00B7 $firstDayLabel",
                    onClick = onOpenAppearanceSettings
                )
            }

            // 4. Saved Food Conversion Chart
            item {
                SettingsNavigationRowCard(
                    icon = Icons.Default.TableChart,
                    title = stringResource(R.string.saved_chart_title),
                    subtitle = pluralStringResource(
                        R.plurals.saved_foods_ratio_count,
                        state.savedChartItems.size,
                        state.savedChartItems.size
                    ),
                    onClick = onOpenSavedChart
                )
            }

            // 5. Backup & Restore
            item {
                val backupCfg = settings.backupConfig
                val backupSubtitle = when (backupCfg.frequency) {
                    BackupFrequency.OFF -> stringResource(R.string.settings_omad_off)
                    BackupFrequency.DAILY -> {
                        val t = DateTimeFormatters.formatTime(
                            backupCfg.minutesOfDay,
                            settings.timeFormat,
                            android.text.format.DateFormat.is24HourFormat(context),
                            context
                        )
                        "${stringResource(R.string.backup_freq_daily)} \u00B7 $t"
                    }
                    BackupFrequency.WEEKLY -> {
                        val locale = AppLocaleHelper.localeOf(context)
                        val dayName = backupCfg.dayOfWeek.getDisplayName(JavaTextStyle.SHORT, locale)
                        val t = DateTimeFormatters.formatTime(
                            backupCfg.minutesOfDay,
                            settings.timeFormat,
                            android.text.format.DateFormat.is24HourFormat(context),
                            context
                        )
                        "${stringResource(R.string.backup_freq_weekly)} \u00B7 $dayName $t"
                    }
                }
                SettingsNavigationRowCard(
                    icon = Icons.Default.Backup,
                    title = stringResource(R.string.backup_screen_title),
                    subtitle = backupSubtitle,
                    onClick = onOpenBackupSettings
                )
            }

            // 5. More (grouped card)
            item {
                @Suppress("DEPRECATION")
                val helpIcon = Icons.Filled.HelpOutline
                val dividerColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsGroupedActionRow(
                            icon = helpIcon,
                            title = stringResource(R.string.settings_help),
                            onClick = onOpenHelp
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = dividerColor
                        )
                        SettingsGroupedActionRow(
                            icon = Icons.Default.BugReport,
                            title = stringResource(R.string.settings_report_feedback),
                            onClick = { showFeedbackDialog = true }
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = dividerColor
                        )
                        SettingsGroupedActionRow(
                            icon = Icons.Default.Info,
                            title = stringResource(R.string.settings_about),
                            onClick = { showAboutDialog = true }
                        )
                        if (app.container.updateManager.isSupported) {
                            HorizontalDivider(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                color = dividerColor
                            )
                            SettingsGroupedActionRow(
                                icon = Icons.Default.SystemUpdate,
                                title = stringResource(R.string.settings_check_updates),
                                onClick = { app.container.updateManager.checkForUpdatesManual() }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupedActionRow(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Icon(icon, contentDescription = null)
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null
        )
    }
}

@Composable
internal fun SettingsNavigationRowCard(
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
internal fun SettingsSectionCard(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectionalSingleChoiceSegmentedButtonRow(
    modifier: Modifier = Modifier,
    content: @Composable SingleChoiceSegmentedButtonRowScope.() -> Unit
) {
    key(LocalLayoutDirection.current) {
        SingleChoiceSegmentedButtonRow(
            modifier = modifier,
            content = content
        )
    }
}

@Composable
internal fun AutoFitSegmentedLabel(text: String) {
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
