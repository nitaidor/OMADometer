package com.omadometer.app.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.BuildConfig
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.remote.AppLinks
import com.omadometer.app.data.subscription.SubscriptionBillingPeriod
import com.omadometer.app.data.subscription.SubscriptionConstants
import com.omadometer.app.data.subscription.SubscriptionPlanOffer
import com.omadometer.app.data.subscription.SubscriptionUiState
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.BuiltInAiConfig
import com.omadometer.app.ui.components.AutoFitSingleLineText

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
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val subscriptionManager = app.container.subscriptionManager
    val subscriptionState by subscriptionManager.uiState.collectAsStateWithLifecycle()

    var showApiKeysDialog by remember { mutableStateOf(false) }
    var showBuiltInAiDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (BuildConfig.IS_PLAY_DISTRIBUTION) {
            subscriptionManager.refreshAll(isUserRestore = false)
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    LaunchedEffect(subscriptionState.statusMessage, subscriptionState.errorMessage) {
        val msg = subscriptionState.errorMessage ?: subscriptionState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            subscriptionManager.clearMessages()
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

    if (!BuildConfig.IS_PLAY_DISTRIBUTION && showBuiltInAiDialog) {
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
            onCheckAccount = viewModel::checkBuiltInAi,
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

            // 2. OMADometer AI Card (Subscription on Play, Account login on GitHub)
            item {
                val builtIn = settings.builtInAi
                if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                    PlaySubscriptionCard(
                        isModeActive = isBuiltInActive,
                        builtIn = builtIn,
                        subState = subscriptionState,
                        onSelectMode = { viewModel.updateAiAccessMode(AiAccessMode.BUILT_IN) },
                        onRefresh = { subscriptionManager.refreshAll(isUserRestore = false) },
                        onRestore = { subscriptionManager.refreshAll(isUserRestore = true) },
                        onSubscribe = { offer ->
                            val activity = context.findActivity()
                            if (activity != null) {
                                subscriptionManager.launchPurchase(activity, offer.offerToken)
                            }
                        },
                        onManage = { subscriptionManager.openManageSubscriptions(context) },
                        onOpenUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    )
                } else {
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
                            modifier = Modifier.padding(16.dp),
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
                                                message = builtIn.validationMessage,
                                                isAccount = true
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
                        modifier = Modifier.padding(16.dp),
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
                        }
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

@Composable
private fun PlaySubscriptionCard(
    isModeActive: Boolean,
    builtIn: BuiltInAiConfig,
    subState: SubscriptionUiState,
    onSelectMode: () -> Unit,
    onRefresh: () -> Unit,
    onRestore: () -> Unit,
    onSubscribe: (SubscriptionPlanOffer) -> Unit,
    onManage: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    val isSubscribed = subState.isSubscribed || builtIn.hasPlaySubscription
    val offers = subState.offers
    var selectedBasePlanId by remember(offers) {
        mutableStateOf(
            offers.firstOrNull { it.period == SubscriptionBillingPeriod.MONTHLY }?.basePlanId
                ?: offers.firstOrNull()?.basePlanId
        )
    }
    val selectedOffer = offers.firstOrNull { it.basePlanId == selectedBasePlanId } ?: offers.firstOrNull()

    Surface(
        shape = RoundedCornerShape(20.dp),
        tonalElevation = if (isModeActive) 3.dp else 1.dp,
        border = if (isModeActive) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        onClick = { if (!isModeActive) onSelectMode() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isSubscribed) Icons.Default.CheckCircle else Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.settings_ai_mode_built_in),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (isSubscribed) {
                    ProviderBadge(provider = AiProvider.BUILT_IN)
                }
            }

            if (isSubscribed) {
                val activePlanId = subState.activePlanId ?: builtIn.playSubscriptionPlanId
                val planLabel = when {
                    activePlanId.equals(SubscriptionConstants.BASE_PLAN_YEARLY, ignoreCase = true) ->
                        stringResource(R.string.play_sub_plan_yearly)
                    activePlanId.equals(SubscriptionConstants.BASE_PLAN_MONTHLY, ignoreCase = true) ->
                        stringResource(R.string.play_sub_plan_monthly)
                    else -> null
                }
                Text(
                    text = if (planLabel != null) {
                        "${stringResource(R.string.play_sub_active_title)} \u00B7 $planLabel"
                    } else {
                        stringResource(R.string.play_sub_active_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val used = builtIn.dailyUsed
                val limit = builtIn.dailyLimit
                if (used != null && limit != null) {
                    Text(
                        text = stringResource(R.string.settings_daily_fair_use_summary, used, limit),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ApiKeyStatusRow(
                    status = builtIn.validationStatus,
                    message = builtIn.validationMessage,
                    isAccount = true
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRefresh,
                        enabled = !subState.isLoading,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.play_sub_action_refresh),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = onManage,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.play_sub_action_manage),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            } else {
                Text(
                    text = stringResource(R.string.play_sub_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (subState.isPendingPurchase) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = stringResource(R.string.play_sub_pending_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                when {
                    subState.isLoading && offers.isEmpty() -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = stringResource(R.string.play_sub_loading_plans),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    offers.isEmpty() -> {
                        Text(
                            text = stringResource(R.string.play_sub_plans_unavailable),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.play_sub_action_retry))
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            offers.forEach { offer ->
                                val isSelected = selectedOffer?.basePlanId == offer.basePlanId
                                val title = when (offer.period) {
                                    SubscriptionBillingPeriod.MONTHLY -> stringResource(R.string.play_sub_plan_monthly)
                                    SubscriptionBillingPeriod.YEARLY -> stringResource(R.string.play_sub_plan_yearly)
                                }
                                val priceText = when (offer.period) {
                                    SubscriptionBillingPeriod.MONTHLY -> stringResource(
                                        R.string.play_sub_price_monthly,
                                        offer.formattedPrice
                                    )
                                    SubscriptionBillingPeriod.YEARLY -> stringResource(
                                        R.string.play_sub_price_yearly,
                                        offer.formattedPrice
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                    border = BorderStroke(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        }
                                    ),
                                    onClick = { selectedBasePlanId = offer.basePlanId },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = priceText,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (offer.freeTrialPeriodIso != null) {
                                            Text(
                                                text = if (offer.freeTrialDays != null && offer.freeTrialDays > 0) {
                                                    stringResource(R.string.play_sub_free_trial_days, offer.freeTrialDays)
                                                } else {
                                                    stringResource(R.string.play_sub_free_trial_generic)
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (selectedOffer != null) {
                            val hasTrial = selectedOffer.freeTrialPeriodIso != null
                            Button(
                                onClick = { onSubscribe(selectedOffer) },
                                enabled = !subState.isPurchasing && !subState.isLoading,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (subState.isPurchasing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                Text(
                                    stringResource(
                                        if (hasTrial) {
                                            R.string.play_sub_action_start_trial
                                        } else {
                                            R.string.play_sub_action_subscribe
                                        }
                                    )
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onRestore,
                    enabled = !subState.isLoading && !subState.isPurchasing,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.play_sub_action_restore))
                }

                Text(
                    text = stringResource(R.string.play_sub_renewal_disclosure),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    OutlinedButton(
                        onClick = { onOpenUrl(AppLinks.PRIVACY_POLICY_URL) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        AutoFitSingleLineText(
                            text = stringResource(R.string.about_privacy_policy),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    OutlinedButton(
                        onClick = { onOpenUrl(AppLinks.TERMS_OF_USE_URL) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        AutoFitSingleLineText(
                            text = stringResource(R.string.about_terms_of_use),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
