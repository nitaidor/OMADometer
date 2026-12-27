package com.omadometer.app.ui.settings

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.R
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.FirstDayOfWeekPreference
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.domain.model.ThemePreference
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.theme.syncApplicationNightMode
import com.omadometer.app.util.AppLocaleHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val settings = state.settings
    val vis = settings.dashboardVisibility

    val context = LocalContext.current
    val isImperial = UnitConverter.isImperial(settings.measurementUnit)
    val snackbarHostState = remember { SnackbarHostState() }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showDashboardVisibilityDialog by remember { mutableStateOf(false) }
    var showNavigationBarDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissStatusMessage()
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(R.string.settings_language_dialog_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AppLanguage.selectableLanguages.forEach { lang ->
                        val isSelected = settings.languagePreference == lang
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showLanguageDialog = false
                                    viewModel.requestLanguageChange(lang)
                                }
                                .padding(horizontal = 4.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = {
                                    showLanguageDialog = false
                                    viewModel.requestLanguageChange(lang)
                                }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = AppLocaleHelper.languageDisplayName(context, lang),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                if (lang == AppLanguage.SYSTEM) {
                                    val resolved = AppLanguage.SYSTEM.resolveEffective(AppLocaleHelper.systemLocale())
                                    Text(
                                        text = resolved.nativeName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showLanguageDialog = false },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showDashboardVisibilityDialog) {
        AlertDialog(
            onDismissRequest = { showDashboardVisibilityDialog = false },
            title = { Text(stringResource(R.string.settings_dashboard_visibility)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VisibilitySwitchRow(stringResource(R.string.settings_show_calories), vis.showCalories) {
                        viewModel.updateDashboardVisibility(vis.copy(showCalories = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_baseline), vis.showBaseline) {
                        viewModel.updateDashboardVisibility(vis.copy(showBaseline = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_activity), vis.showActivity) {
                        viewModel.updateDashboardVisibility(vis.copy(showActivity = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_daily_deficit), vis.showDailyDeficit) {
                        viewModel.updateDashboardVisibility(vis.copy(showDailyDeficit = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_protein), vis.showProtein) {
                        viewModel.updateDashboardVisibility(vis.copy(showProtein = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_carbs), vis.showCarbs) {
                        viewModel.updateDashboardVisibility(vis.copy(showCarbs = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_fat), vis.showFat) {
                        viewModel.updateDashboardVisibility(vis.copy(showFat = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_weight_goal), vis.showWeightGoal) {
                        viewModel.updateDashboardVisibility(vis.copy(showWeightGoal = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_fasting_schedule), vis.showFastingSchedule) {
                        viewModel.updateDashboardVisibility(vis.copy(showFastingSchedule = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_daily_summary), vis.showDailySummary) {
                        viewModel.updateDashboardVisibility(vis.copy(showDailySummary = it))
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showDashboardVisibilityDialog = false },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    if (showNavigationBarDialog) {
        AlertDialog(
            onDismissRequest = { showNavigationBarDialog = false },
            title = { Text(stringResource(R.string.settings_navigation_bar)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VisibilitySwitchRow(stringResource(R.string.settings_show_today_tab), vis.showTodayTab) {
                        viewModel.updateDashboardVisibility(vis.copy(showTodayTab = it))
                    }
                    VisibilitySwitchRow(stringResource(R.string.settings_show_weight_tab), vis.showWeightTab) {
                        viewModel.updateDashboardVisibility(vis.copy(showWeightTab = it))
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showNavigationBarDialog = false },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    when (val langState = state.languageSwitchState) {
        LanguageSwitchState.Idle -> Unit
        is LanguageSwitchState.ConfirmTranslation -> {
            val langName = langState.effectiveLanguage.nativeName
            val foodWord = pluralStringResource(
                R.plurals.saved_foods_count,
                langState.savedFoodCount,
                langState.savedFoodCount
            )
            val reqWord = pluralStringResource(
                R.plurals.ai_requests_count,
                langState.requestCount,
                langState.requestCount
            )
            val detail = if (langState.isBuiltInAi) {
                stringResource(R.string.lang_switch_confirm_builtin, langName, foodWord, reqWord)
            } else {
                stringResource(R.string.lang_switch_confirm_byok, langName, foodWord, reqWord)
            }
            AlertDialog(
                onDismissRequest = viewModel::dismissLanguageDialog,
                title = { Text(stringResource(R.string.lang_switch_confirm_title, langName)) },
                text = { Text(detail) },
                confirmButton = {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = viewModel::dismissLanguageDialog,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                        Button(
                            onClick = viewModel::confirmLanguageSwitch,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.lang_switch_confirm_btn))
                        }
                    }
                }
            )
        }
        is LanguageSwitchState.Translating -> {
            val langName = langState.effectiveLanguage.nativeName
            Dialog(onDismissRequest = {}) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    tonalElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.lang_switch_translating_title),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                val progressLine = if (langState.totalBatches > 1) {
                                    stringResource(
                                        R.string.lang_switch_translating_batch,
                                        langName,
                                        langState.completedBatches,
                                        langState.totalBatches
                                    )
                                } else {
                                    stringResource(R.string.lang_switch_translating_single, langName)
                                }
                                Text(
                                    text = progressLine,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            OutlinedButton(
                                onClick = viewModel::cancelLanguageSwitch,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                        }
                    }
                }
            }
        }
        is LanguageSwitchState.BlockedNoAi -> {
            val langName = langState.effectiveLanguage.nativeName
            val foodWord = pluralStringResource(
                R.plurals.saved_foods_count,
                langState.savedFoodCount,
                langState.savedFoodCount
            )
            AlertDialog(
                onDismissRequest = viewModel::dismissLanguageDialog,
                title = { Text(stringResource(R.string.lang_switch_blocked_title)) },
                text = {
                    Text(stringResource(R.string.lang_switch_blocked_body, foodWord, langName))
                },
                confirmButton = {
                    OutlinedButton(
                        onClick = viewModel::dismissLanguageDialog,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.action_ok))
                    }
                }
            )
        }
        is LanguageSwitchState.Error -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissLanguageDialog,
                title = { Text(stringResource(R.string.lang_switch_error_title)) },
                text = { Text(langState.message) },
                confirmButton = {
                    OutlinedButton(
                        onClick = viewModel::dismissLanguageDialog,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.action_ok))
                    }
                }
            )
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_appearance_section)) },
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
            // 1. Language (Standalone Card)
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showLanguageDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    stringResource(R.string.settings_language_label),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = AppLocaleHelper.languageDisplayName(context, settings.languagePreference),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 2. Theme, Units, Clock & Date Formats
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.settings_theme_label), style = MaterialTheme.typography.labelLarge)
                        val themeOptions = listOf(
                            ThemePreference.MATCH_SYSTEM to stringResource(R.string.settings_option_system),
                            ThemePreference.LIGHT to stringResource(R.string.settings_option_light),
                            ThemePreference.DARK to stringResource(R.string.settings_option_dark)
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            themeOptions.forEachIndexed { idx, (pref, label) ->
                                SegmentedButton(
                                    selected = settings.themePreference == pref,
                                    onClick = {
                                        if (settings.themePreference != pref) {
                                            viewModel.updateThemePreference(pref)
                                            syncApplicationNightMode(context, pref)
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
                        Text(stringResource(R.string.settings_units_label), style = MaterialTheme.typography.labelLarge)
                        val unitOptions = listOf(
                            MeasurementUnitPreference.MATCH_SYSTEM to stringResource(R.string.settings_option_system),
                            MeasurementUnitPreference.METRIC to stringResource(R.string.settings_option_metric),
                            MeasurementUnitPreference.IMPERIAL to stringResource(R.string.settings_option_imperial)
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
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
                                stringResource(R.string.settings_units_active_imperial)
                            } else {
                                stringResource(R.string.settings_units_active_metric)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(stringResource(R.string.settings_clock_format), style = MaterialTheme.typography.labelLarge)
                        val timeOptions = listOf(
                            TimeFormatPreference.MATCH_SYSTEM to stringResource(R.string.settings_option_system),
                            TimeFormatPreference.HOUR_24 to stringResource(R.string.settings_clock_24h),
                            TimeFormatPreference.HOUR_12 to stringResource(R.string.settings_clock_12h)
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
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
                        Text(stringResource(R.string.settings_date_format), style = MaterialTheme.typography.labelLarge)
                        val dateOptions = listOf(
                            DateFormatPreference.MATCH_SYSTEM to stringResource(R.string.settings_option_system),
                            DateFormatPreference.DD_MM_YYYY to "DD/MM/YYYY",
                            DateFormatPreference.MM_DD_YYYY to "MM/DD/YYYY"
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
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

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(stringResource(R.string.settings_first_day_of_week), style = MaterialTheme.typography.labelLarge)
                        val weekStartOptions = listOf(
                            FirstDayOfWeekPreference.MATCH_SYSTEM to stringResource(R.string.settings_option_system),
                            FirstDayOfWeekPreference.SUNDAY to stringResource(R.string.weekday_sunday),
                            FirstDayOfWeekPreference.MONDAY to stringResource(R.string.weekday_monday),
                            FirstDayOfWeekPreference.SATURDAY to stringResource(R.string.weekday_saturday)
                        )
                        DirectionalSingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            weekStartOptions.forEachIndexed { idx, (pref, label) ->
                                SegmentedButton(
                                    selected = settings.firstDayOfWeek == pref,
                                    onClick = { viewModel.updateFirstDayOfWeek(pref) },
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(idx, weekStartOptions.size)
                                ) {
                                    AutoFitSegmentedLabel(label)
                                }
                            }
                        }
                    }
                }
            }

            // 3. Home & Day Dashboard Visibility (Compact Card -> Dialog)
            item {
                val visibleCount = listOf(
                    vis.showCalories,
                    vis.showBaseline,
                    vis.showActivity,
                    vis.showDailyDeficit,
                    vis.showProtein,
                    vis.showCarbs,
                    vis.showFat,
                    vis.showWeightGoal,
                    vis.showFastingSchedule,
                    vis.showDailySummary
                ).count { it }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDashboardVisibilityDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_dashboard_visibility),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.settings_items_visible_count, visibleCount, 10),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Navigation Bar Tabs (Compact Card -> Dialog)
            item {
                val activeTabs = buildList {
                    if (vis.showTodayTab) add(stringResource(R.string.nav_today))
                    if (vis.showWeightTab) add(stringResource(R.string.nav_weight))
                }
                val navSummary = if (activeTabs.isEmpty()) {
                    stringResource(R.string.settings_nav_optional_hidden)
                } else {
                    activeTabs.joinToString(" \u00B7 ")
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showNavigationBarDialog = true }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_navigation_bar),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = navSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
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
