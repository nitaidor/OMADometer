package com.omadometer.app.ui.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val snackbarHostState = remember { SnackbarHostState() }

    var showApiKeysDialog by remember { mutableStateOf(false) }
    var showBuiltInAiDialog by remember { mutableStateOf(false) }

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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_ai_section_title)) },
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
            val isBuiltInActive = settings.aiAccessMode == AiAccessMode.BUILT_IN
            val isByokActive = !isBuiltInActive

            // 1. Mode Switch Card
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val aiModeOptions = listOf(
                        AiAccessMode.BUILT_IN to stringResource(R.string.settings_ai_mode_built_in),
                        AiAccessMode.BYOK to stringResource(R.string.settings_ai_mode_byok)
                    )
                    DirectionalSingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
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
                }
            }

            // 2. OMADometer AI Account Card
            item {
                val builtIn = settings.builtInAi
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = if (isBuiltInActive) 3.dp else 1.dp,
                    border = if (isBuiltInActive) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        null
                    },
                    onClick = {
                        viewModel.clearBuiltInSignInError()
                        showBuiltInAiDialog = true
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .alpha(if (isBuiltInActive) 1f else 0.72f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_ai_mode_built_in),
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
                    }
                }
            }

            // 3. BYOK API Keys Card
            item {
                val activeKey = settings.apiKeys.firstOrNull { it.isActive }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = if (isByokActive) 3.dp else 1.dp,
                    border = if (isByokActive) {
                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                    } else {
                        null
                    },
                    onClick = { showApiKeysDialog = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(16.dp)
                            .alpha(if (isByokActive) 1f else 0.72f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_ai_mode_byok),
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
    }
}
