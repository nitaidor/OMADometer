package com.omadometer.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.util.AppLocaleHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SavedChartScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenAiSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val scope = rememberCoroutineScope()
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val systemLocale = AppLocaleHelper.systemLocale()
    val effectiveLang = state.settings.languagePreference.resolveEffective(systemLocale)
    val activeLocale = state.settings.languagePreference.toJavaLocale(systemLocale)
    val translations by app.container.foodTranslationRepository
        .observeTranslationsMap(state.settings.languagePreference)
        .collectAsStateWithLifecycle(emptyMap())

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }
    var itemToEdit by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMassDeleteConfirm by remember { mutableStateOf(false) }
    val selectedNormalizedNames = remember { mutableStateListOf<String>() }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedNormalizedNames.clear()
    }

    val filteredItems = remember(state.savedChartItems, searchQuery, translations, activeLocale) {
        val q = searchQuery.trim().lowercase()
        val matched = if (q.isEmpty()) {
            state.savedChartItems
        } else {
            state.savedChartItems.filter { item ->
                val locName = FoodTranslationRepository.localize(item.displayName, translations)
                val locUnit = FoodTranslationRepository.localize(item.friendlyUnit, translations)
                locName.lowercase().contains(q) ||
                    item.displayName.lowercase().contains(q) ||
                    locUnit.lowercase().contains(q) ||
                    item.friendlyUnit.lowercase().contains(q) ||
                    item.detailedUnit.lowercase().contains(q)
            }
        }
        FoodTranslationRepository.sortByLocalizedName(matched, translations, activeLocale)
    }

    itemToDelete?.let { target ->
        val displayTargetName = FoodTranslationRepository.localize(target.displayName, translations)
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text(stringResource(R.string.saved_chart_delete_single_title, displayTargetName)) },
            text = { Text(stringResource(R.string.saved_chart_delete_single_body)) },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { itemToDelete = null },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = {
                            viewModel.deleteSavedFood(target.normalizedName)
                            itemToDelete = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(stringResource(R.string.action_delete))
                    }
                }
            }
        )
    }

    if (showMassDeleteConfirm) {
        val count = selectedNormalizedNames.size
        AlertDialog(
            onDismissRequest = { showMassDeleteConfirm = false },
            title = {
                Text(pluralStringResource(R.plurals.entries_selected_delete_title, count, count))
            },
            text = { Text(stringResource(R.string.saved_chart_delete_mass_body)) },
            confirmButton = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showMassDeleteConfirm = false },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
                    Button(
                        onClick = {
                            viewModel.deleteSavedFoods(selectedNormalizedNames.toList())
                            showMassDeleteConfirm = false
                            isSelectionMode = false
                            selectedNormalizedNames.clear()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        )
                    ) {
                        Text(stringResource(R.string.saved_chart_delete_count_btn, count))
                    }
                }
            }
        )
    }

    if (showAddDialog || itemToEdit != null) {
        val target = itemToEdit
        SavedFoodEditorDialog(
            entity = target,
            translations = translations,
            isImperial = isImperial,
            isNonEnglish = effectiveLang != AppLanguage.EN,
            isBuiltInMode = state.settings.aiAccessMode == AiAccessMode.BUILT_IN,
            onDismiss = {
                showAddDialog = false
                itemToEdit = null
            },
            onOpenAiSettings = {
                showAddDialog = false
                itemToEdit = null
                onOpenAiSettings()
            },
            onSubmit = { name, friendlyUnit, detailedAmt, detailedUnit, cal, p, c, f, onResult ->
                scope.launch {
                    val outcome = viewModel.saveManualOrEditedSavedFood(
                        existingEntity = target,
                        enteredName = name,
                        enteredFriendlyUnit = friendlyUnit,
                        detailedAmount = detailedAmt,
                        detailedUnit = detailedUnit,
                        calories = cal,
                        proteinGrams = p,
                        carbsGrams = c,
                        fatGrams = f
                    )
                    onResult(outcome)
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        floatingActionButton = {
            if (!isSelectionMode) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = stringResource(R.string.saved_chart_add_action)
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (isSelectionMode) {
                            stringResource(R.string.saved_chart_selected_count, selectedNormalizedNames.size)
                        } else {
                            stringResource(R.string.saved_chart_title)
                        }
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (isSelectionMode) {
                                isSelectionMode = false
                                selectedNormalizedNames.clear()
                            } else {
                                onBack()
                            }
                        }
                    ) {
                        Icon(
                            imageVector = if (isSelectionMode) {
                                Icons.Default.Close
                            } else {
                                Icons.AutoMirrored.Filled.ArrowBack
                            },
                            contentDescription = stringResource(
                                if (isSelectionMode) R.string.saved_chart_cancel_selection else R.string.action_back
                            )
                        )
                    }
                },
                actions = {
                    if (isSelectionMode) {
                        val filteredKeys = filteredItems.map { it.normalizedName }
                        val allFilteredSelected = filteredKeys.isNotEmpty() &&
                            filteredKeys.all { it in selectedNormalizedNames }
                        if (filteredKeys.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    if (allFilteredSelected) {
                                        selectedNormalizedNames.removeAll(filteredKeys.toSet())
                                    } else {
                                        filteredKeys.forEach { key ->
                                            if (key !in selectedNormalizedNames) {
                                                selectedNormalizedNames.add(key)
                                            }
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.heightIn(min = 36.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (allFilteredSelected) R.string.action_deselect_all else R.string.action_select_all
                                    ),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        IconButton(
                            onClick = { showMassDeleteConfirm = true },
                            enabled = selectedNormalizedNames.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.saved_chart_delete_selected),
                                tint = if (selectedNormalizedNames.isNotEmpty()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                }
                            )
                        }
                    } else if (state.savedChartItems.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                isSelectionMode = true
                                selectedNormalizedNames.clear()
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .heightIn(min = 36.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_select),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.saved_chart_search_placeholder)) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp)
            )

            if (filteredItems.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(
                        text = if (state.savedChartItems.isEmpty()) {
                            stringResource(R.string.saved_chart_empty)
                        } else {
                            stringResource(R.string.saved_chart_no_match, searchQuery)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredItems, key = { it.normalizedName }) { item ->
                        val isSelected = item.normalizedName in selectedNormalizedNames
                        SavedConversionRow(
                            item = item,
                            translations = translations,
                            isImperial = isImperial,
                            isSelectionMode = isSelectionMode,
                            isSelected = isSelected,
                            onToggleSelect = {
                                if (isSelected) {
                                    selectedNormalizedNames.remove(item.normalizedName)
                                } else {
                                    selectedNormalizedNames.add(item.normalizedName)
                                }
                            },
                            onStartSelection = {
                                isSelectionMode = true
                                if (!isSelected) {
                                    selectedNormalizedNames.add(item.normalizedName)
                                }
                            },
                            onEdit = { itemToEdit = item },
                            onDelete = { itemToDelete = item }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedConversionRow(
    item: SavedFoodConversionEntity,
    translations: Map<String, String>,
    isImperial: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onStartSelection: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val factor = if (item.baselineFriendlyAmount > 0.0) item.baselineFriendlyAmount else 1.0
    val (dispDetailedAmt, dispDetailedUnit) = UnitConverter.displayFoodDetailed(
        canonicalAmount = item.baselineDetailedAmount / factor,
        canonicalUnit = item.detailedUnit,
        isImperial = isImperial
    )
    val normalizedCal = item.baselineCalories / factor
    val normalizedP = item.baselineProteinGrams / factor
    val normalizedC = item.baselineCarbsGrams / factor
    val normalizedF = item.baselineFatGrams / factor

    val displayTitle = FoodTranslationRepository.localize(item.displayName, translations)
    val displayFriendlyUnit = FoodTranslationRepository.localize(item.friendlyUnit, translations)
    val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, dispDetailedUnit)

    val friendlyPart = "1 $displayFriendlyUnit"
    val detailedPart = "${PortionRatioEngine.formatQuantity(dispDetailedAmt)} $localizedDetailedUnit"

    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        color = if (isSelectionMode && isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = {
                    if (isSelectionMode) {
                        onToggleSelect()
                    }
                },
                onLongClick = {
                    if (!isSelectionMode) {
                        onStartSelection()
                    }
                }
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "$friendlyPart = $detailedPart",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = stringResource(
                        R.string.kcal_macros_line,
                        PortionRatioEngine.formatCalories(normalizedCal),
                        PortionRatioEngine.formatMacro(normalizedP),
                        PortionRatioEngine.formatMacro(normalizedC),
                        PortionRatioEngine.formatMacro(normalizedF)
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() }
                )
            } else {
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = stringResource(R.string.saved_chart_edit_desc, item.displayName),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = stringResource(R.string.saved_chart_remove_desc, item.displayName),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SavedFoodEditorDialog(
    entity: SavedFoodConversionEntity?,
    translations: Map<String, String>,
    isImperial: Boolean,
    isNonEnglish: Boolean,
    isBuiltInMode: Boolean,
    onDismiss: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onSubmit: (
        name: String,
        friendlyUnit: String,
        detailedAmount: Double?,
        detailedUnit: String,
        calories: Double?,
        proteinGrams: Double?,
        carbsGrams: Double?,
        fatGrams: Double?,
        onResult: (SavedFoodSaveOutcome) -> Unit
    ) -> Unit
) {
    val context = LocalContext.current
    val isAddMode = entity == null
    val factor = if (entity != null && entity.baselineFriendlyAmount > 0.0) entity.baselineFriendlyAmount else 1.0
    val initialDispPair = remember(entity?.normalizedName, isImperial) {
        if (entity != null) {
            UnitConverter.displayFoodDetailed(
                canonicalAmount = entity.baselineDetailedAmount / factor,
                canonicalUnit = entity.detailedUnit,
                isImperial = isImperial
            )
        } else {
            100.0 to (if (isImperial) "oz" else "g")
        }
    }
    val initialLocalizedName = remember(entity?.normalizedName, translations) {
        entity?.let { FoodTranslationRepository.localize(it.displayName, translations) } ?: ""
    }
    val initialLocalizedFriendlyUnit = remember(entity?.normalizedName, translations) {
        entity?.let { FoodTranslationRepository.localize(it.friendlyUnit, translations) } ?: ""
    }

    var foodName by remember(entity?.normalizedName) { mutableStateOf(initialLocalizedName) }
    var friendlyUnit by remember(entity?.normalizedName) { mutableStateOf(initialLocalizedFriendlyUnit) }
    var selectedDetailedUnit by remember(entity?.normalizedName, isImperial) {
        mutableStateOf(initialDispPair.second)
    }
    var detailedAmount by remember(entity?.normalizedName, isImperial) {
        mutableStateOf(
            if (entity != null) {
                PortionRatioEngine.formatPreciseNumber(initialDispPair.first, maxDecimals = 3)
            } else {
                ""
            }
        )
    }
    var calories by remember(entity?.normalizedName) {
        mutableStateOf(
            entity?.let { PortionRatioEngine.formatPreciseNumber(it.baselineCalories / factor, maxDecimals = 3) } ?: ""
        )
    }
    var protein by remember(entity?.normalizedName) {
        mutableStateOf(
            entity?.let { PortionRatioEngine.formatPreciseNumber(it.baselineProteinGrams / factor, maxDecimals = 2) } ?: ""
        )
    }
    var carbs by remember(entity?.normalizedName) {
        mutableStateOf(
            entity?.let { PortionRatioEngine.formatPreciseNumber(it.baselineCarbsGrams / factor, maxDecimals = 2) } ?: ""
        )
    }
    var fat by remember(entity?.normalizedName) {
        mutableStateOf(
            entity?.let { PortionRatioEngine.formatPreciseNumber(it.baselineFatGrams / factor, maxDecimals = 2) } ?: ""
        )
    }
    var isSaving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var saveErrorNeedsAiSettings by remember { mutableStateOf(false) }

    val baseUnitOptions = if (isImperial) listOf("oz", "fl oz", "mg") else listOf("g", "mg", "ml")
    val unitOptions = remember(baseUnitOptions, initialDispPair.second) {
        if (initialDispPair.second in baseUnitOptions) {
            baseUnitOptions
        } else {
            baseUnitOptions + initialDispPair.second
        }
    }
    val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, selectedDetailedUnit)
    val needsTranslationOnSave = isNonEnglish && (
        isAddMode ||
            FoodTranslationRepository.canonicalKey(foodName) !=
            FoodTranslationRepository.canonicalKey(initialLocalizedName) ||
            FoodTranslationRepository.canonicalKey(friendlyUnit) !=
            FoodTranslationRepository.canonicalKey(initialLocalizedFriendlyUnit)
        )

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeightDp * 0.62f).dp.coerceIn(280.dp, 500.dp)

    AlertDialog(
        onDismissRequest = {
            if (!isSaving) onDismiss()
        },
        title = {
            Text(
                stringResource(
                    if (isAddMode) R.string.saved_chart_add_dialog_title else R.string.saved_chart_edit_dialog_title
                )
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = foodName,
                    onValueChange = {
                        foodName = it
                        saveError = null
                        saveErrorNeedsAiSettings = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_food_name_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    enabled = !isSaving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = friendlyUnit,
                    onValueChange = {
                        friendlyUnit = it
                        saveError = null
                        saveErrorNeedsAiSettings = false
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_unit_name_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    placeholder = {
                        Text(stringResource(R.string.saved_chart_unit_name_placeholder))
                    },
                    supportingText = {
                        val unitPreview = friendlyUnit.trim()
                            .ifBlank { stringResource(R.string.saved_chart_default_unit) }
                        Text(stringResource(R.string.saved_chart_ratio_per_unit, unitPreview))
                    },
                    enabled = !isSaving,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(R.string.saved_chart_detailed_unit_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    unitOptions.forEach { unit ->
                        FilterChip(
                            selected = selectedDetailedUnit == unit,
                            onClick = {
                                if (!isSaving) {
                                    selectedDetailedUnit = unit
                                }
                            },
                            label = { Text(AppLocaleHelper.localizeDetailedUnit(context, unit)) }
                        )
                    }
                }

                OutlinedTextField(
                    value = detailedAmount,
                    onValueChange = {
                        detailedAmount = it
                        saveError = null
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_exact_qty_label, localizedDetailedUnit),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    suffix = { Text(localizedDetailedUnit) },
                    enabled = !isSaving,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = calories,
                        onValueChange = { calories = it },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_calories_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = protein,
                        onValueChange = { protein = it },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_protein_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = carbs,
                        onValueChange = { carbs = it },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_carbs_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fat,
                        onValueChange = { fat = it },
                        label = {
                            Text(
                                text = stringResource(R.string.saved_chart_fat_label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        enabled = !isSaving,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (needsTranslationOnSave) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (isBuiltInMode) {
                                        R.string.saved_chart_translate_note_builtin
                                    } else {
                                        R.string.saved_chart_translate_note_byok
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }

                if (saveError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = saveError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (saveErrorNeedsAiSettings) {
                                OutlinedButton(
                                    onClick = onOpenAiSettings,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text(stringResource(R.string.nav_settings))
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
                Button(
                    onClick = {
                        isSaving = true
                        saveError = null
                        saveErrorNeedsAiSettings = false
                        val dAmt = detailedAmount.replace(',', '.').toDoubleOrNull()
                        val cal = if (calories.isBlank()) 0.0 else calories.replace(',', '.').toDoubleOrNull()
                        val p = if (protein.isBlank()) 0.0 else protein.replace(',', '.').toDoubleOrNull()
                        val c = if (carbs.isBlank()) 0.0 else carbs.replace(',', '.').toDoubleOrNull()
                        val f = if (fat.isBlank()) 0.0 else fat.replace(',', '.').toDoubleOrNull()

                        onSubmit(foodName, friendlyUnit, dAmt, selectedDetailedUnit, cal, p, c, f) { outcome ->
                            isSaving = false
                            when (outcome) {
                                is SavedFoodSaveOutcome.Success -> onDismiss()
                                is SavedFoodSaveOutcome.Error -> {
                                    saveError = outcome.message
                                    saveErrorNeedsAiSettings = outcome.needsAiSettings
                                }
                            }
                        }
                    },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (needsTranslationOnSave) {
                                stringResource(R.string.saved_chart_translating_saving)
                            } else {
                                stringResource(R.string.action_save)
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    } else {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    )
}
