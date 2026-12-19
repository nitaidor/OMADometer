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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SingleChoiceSegmentedButtonRowScope
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.util.AppLocaleHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenUserSettings: () -> Unit,
    onOpenAppearanceSettings: () -> Unit,
    onOpenSavedChart: () -> Unit,
    onOpenHelp: () -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings

    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val snackbarHostState = remember { SnackbarHostState() }

    var showApiKeysDialog by remember { mutableStateOf(false) }
    var showBuiltInAiDialog by remember { mutableStateOf(false) }
    var showFeedbackDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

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
                            text = stringResource(R.string.settings_ai_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        val aiModeOptions = listOf(
                            AiAccessMode.BUILT_IN to stringResource(R.string.settings_ai_mode_built_in),
                            AiAccessMode.BYOK to stringResource(R.string.settings_ai_mode_byok)
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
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
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = if (builtIn.isConfigured) {
                                                    builtIn.username
                                                } else {
                                                    stringResource(R.string.settings_no_omad_account)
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
                                                    text = stringResource(R.string.settings_daily_fair_use_summary, used, limit),
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Text(
                                                text = stringResource(R.string.settings_tap_manage_account),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            ApiKeyStatusRow(
                                                status = builtIn.validationStatus,
                                                message = builtIn.validationMessage
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.settings_tap_enter_credentials),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                if (builtIn.isConfigured) {
                                    TextButton(
                                        onClick = { viewModel.checkBuiltInAi() },
                                        enabled = builtIn.validationStatus != ApiKeyValidationStatus.CHECKING,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(stringResource(R.string.settings_action_check), maxLines = 1, softWrap = false)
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
                                                text = activeKey?.friendlyName ?: stringResource(R.string.settings_no_active_key),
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
                                                text = stringResource(
                                                    R.string.settings_key_preview_count,
                                                    activeKey.maskedPreview,
                                                    settings.apiKeys.size
                                                ),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = stringResource(R.string.settings_tap_to_manage),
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
                                                text = stringResource(R.string.settings_tap_add_key),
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
                                        Text(stringResource(R.string.settings_action_check_key), maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    }
                }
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

            // 3. Appearance & Display
            item {
                val themeLabel = stringResource(
                    when (settings.themePreference) {
                        ThemePreference.MATCH_SYSTEM -> R.string.settings_option_system
                        ThemePreference.LIGHT -> R.string.settings_option_light
                        ThemePreference.DARK -> R.string.settings_option_dark
                    }
                )
                val unitLabel = stringResource(
                    when (settings.measurementUnit) {
                        MeasurementUnitPreference.MATCH_SYSTEM -> R.string.settings_option_system
                        MeasurementUnitPreference.METRIC -> R.string.settings_option_metric
                        MeasurementUnitPreference.IMPERIAL -> R.string.settings_option_imperial
                    }
                )
                val langLabel = AppLocaleHelper.languageDisplayName(context, settings.languagePreference)
                SettingsNavigationRowCard(
                    icon = Icons.Default.Palette,
                    title = stringResource(R.string.settings_appearance_section),
                    subtitle = "$themeLabel \u00B7 $unitLabel \u00B7 $langLabel",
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
                        Text(
                            text = stringResource(R.string.settings_more_section),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                        )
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
