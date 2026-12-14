package com.omadometer.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.util.AppLocaleHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedChartScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val scope = rememberCoroutineScope()
    val isImperial = UnitConverter.isImperial(state.settings.measurementUnit)
    val translations by app.container.foodTranslationRepository
        .observeTranslationsMap(state.settings.languagePreference)
        .collectAsStateWithLifecycle(emptyMap())

    var searchQuery by remember { mutableStateOf("") }
    var itemToEdit by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMassDeleteConfirm by remember { mutableStateOf(false) }
    val selectedNormalizedNames = remember { mutableStateListOf<String>() }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedNormalizedNames.clear()
    }

    val filteredItems = remember(state.savedChartItems, searchQuery, translations) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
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
    }

    itemToDelete?.let { target ->
        val displayTargetName = FoodTranslationRepository.localize(target.displayName, translations)
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text(stringResource(R.string.saved_chart_delete_single_title, displayTargetName)) },
            text = { Text(stringResource(R.string.saved_chart_delete_single_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSavedFood(target.normalizedName)
                        itemToDelete = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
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
                TextButton(
                    onClick = {
                        viewModel.deleteSavedFoods(selectedNormalizedNames.toList())
                        showMassDeleteConfirm = false
                        isSelectionMode = false
                        selectedNormalizedNames.clear()
                    }
                ) {
                    Text(
                        stringResource(R.string.saved_chart_delete_count_btn, count),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showMassDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    itemToEdit?.let { entity ->
        EditSavedFoodDialog(
            entity = entity,
            translations = translations,
            isImperial = isImperial,
            onDismiss = { itemToEdit = null },
            onSave = { updatedBaseline ->
                scope.launch {
                    app.container.foodConversionRepository.saveFromAddLookup(entity.displayName, updatedBaseline)
                }
                itemToEdit = null
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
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
                            TextButton(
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
                                }
                            ) {
                                Text(
                                    stringResource(
                                        if (allFilteredSelected) R.string.action_deselect_all else R.string.action_select_all
                                    )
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
                        TextButton(
                            onClick = {
                                isSelectionMode = true
                                selectedNormalizedNames.clear()
                            }
                        ) {
                            Text(stringResource(R.string.action_select))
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
                    contentPadding = PaddingValues(16.dp),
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

@Composable
fun EditSavedFoodDialog(
    entity: SavedFoodConversionEntity,
    translations: Map<String, String>,
    isImperial: Boolean,
    onDismiss: () -> Unit,
    onSave: (baseline: FoodBaseline) -> Unit
) {
    val context = LocalContext.current
    val factor = if (entity.baselineFriendlyAmount > 0.0) entity.baselineFriendlyAmount else 1.0
    val (dispDetailedAmt, dispDetailedUnit) = remember(entity.normalizedName, isImperial) {
        UnitConverter.displayFoodDetailed(
            canonicalAmount = entity.baselineDetailedAmount / factor,
            canonicalUnit = entity.detailedUnit,
            isImperial = isImperial
        )
    }

    val localizedTitle = FoodTranslationRepository.localize(entity.displayName, translations)
    val localizedFriendlyUnit = FoodTranslationRepository.localize(entity.friendlyUnit, translations)
    val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, dispDetailedUnit)

    var detailedAmount by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(dispDetailedAmt, maxDecimals = 3))
    }
    var calories by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(entity.baselineCalories / factor, maxDecimals = 3))
    }
    var protein by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(entity.baselineProteinGrams / factor, maxDecimals = 2))
    }
    var carbs by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(entity.baselineCarbsGrams / factor, maxDecimals = 2))
    }
    var fat by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(entity.baselineFatGrams / factor, maxDecimals = 2))
    }

    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val maxDialogHeight = (screenHeightDp * 0.58f).dp.coerceIn(260.dp, 460.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.saved_chart_edit_dialog_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = localizedTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(
                                R.string.saved_chart_ratio_per_unit,
                                localizedFriendlyUnit.ifBlank { stringResource(R.string.saved_chart_default_unit) }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = detailedAmount,
                    onValueChange = { detailedAmount = it },
                    label = {
                        Text(
                            text = stringResource(R.string.saved_chart_exact_qty_label, localizedDetailedUnit),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    suffix = { Text(localizedDetailedUnit) },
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
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val dAmt = detailedAmount.replace(',', '.').toDoubleOrNull() ?: dispDetailedAmt
                    val cal = calories.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val p = protein.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val c = carbs.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val f = fat.replace(',', '.').toDoubleOrNull() ?: 0.0

                    val baseline = UnitConverter.canonicalizeFoodBaseline(
                        FoodBaseline(
                            friendlyAmount = 1.0,
                            friendlyUnit = entity.friendlyUnit.ifBlank { "serving" },
                            detailedAmount = dAmt,
                            detailedUnit = dispDetailedUnit,
                            calories = cal,
                            proteinGrams = p,
                            carbsGrams = c,
                            fatGrams = f
                        )
                    )

                    onSave(baseline)
                }
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}