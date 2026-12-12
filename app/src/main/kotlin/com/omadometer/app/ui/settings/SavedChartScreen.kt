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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.FoodBaseline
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

    var searchQuery by remember { mutableStateOf("") }
    var showClearConfirm by remember { mutableStateOf(false) }
    var itemToEdit by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var itemToDelete by remember { mutableStateOf<SavedFoodConversionEntity?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var showMassDeleteConfirm by remember { mutableStateOf(false) }
    val selectedNormalizedNames = remember { mutableStateListOf<String>() }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedNormalizedNames.clear()
    }

    val filteredItems = remember(state.savedChartItems, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) {
            state.savedChartItems
        } else {
            state.savedChartItems.filter { item ->
                item.displayName.lowercase().contains(q) ||
                    item.friendlyUnit.lowercase().contains(q) ||
                    item.detailedUnit.lowercase().contains(q)
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Conversion Chart?") },
            text = { Text("Saved meals will keep their own nutrition records, but + Add will query AI again for new foods.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        viewModel.clearSavedChart()
                    }
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Delete \"${target.displayName}\"?") },
            text = { Text("Saved meals will keep their own nutrition records, but + Add will query AI again for this food.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSavedFood(target.normalizedName)
                        itemToDelete = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showMassDeleteConfirm) {
        val count = selectedNormalizedNames.size
        AlertDialog(
            onDismissRequest = { showMassDeleteConfirm = false },
            title = { Text("Delete $count Selected ${if (count == 1) "Entry" else "Entries"}?") },
            text = { Text("Saved meals will keep their own nutrition records, but + Add will query AI again for these foods.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteSavedFoods(selectedNormalizedNames.toList())
                        showMassDeleteConfirm = false
                        isSelectionMode = false
                        selectedNormalizedNames.clear()
                    }
                ) {
                    Text("Delete ($count)", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showMassDeleteConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    itemToEdit?.let { entity ->
        EditSavedFoodDialog(
            entity = entity,
            isImperial = isImperial,
            onDismiss = { itemToEdit = null },
            onSave = { updatedName, updatedBaseline ->
                scope.launch {
                    val oldNorm = entity.normalizedName
                    val newNorm = FoodNameNormalizer.normalize(updatedName)
                    if (newNorm != oldNorm) {
                        app.container.foodConversionRepository.deleteEntry(oldNorm)
                    }
                    app.container.foodConversionRepository.saveFromAddLookup(updatedName, updatedBaseline)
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
                            "${selectedNormalizedNames.size} selected"
                        } else {
                            "Saved Conversion Chart"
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
                            contentDescription = if (isSelectionMode) "Cancel selection" else "Back"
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
                                Text(if (allFilteredSelected) "Deselect All" else "Select All")
                            }
                        }
                        IconButton(
                            onClick = { showMassDeleteConfirm = true },
                            enabled = selectedNormalizedNames.isNotEmpty()
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = "Delete selected",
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
                            Text("Select")
                        }
                        TextButton(onClick = { showClearConfirm = true }) {
                            Text("Clear All")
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
                placeholder = { Text("Search saved foods...") },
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
                            "No saved conversions yet. Scanned foods and + Add entries automatically save here, normalized to 1 unit."
                        } else {
                            "No saved foods match \"$searchQuery\"."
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
    isImperial: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onStartSelection: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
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

    val friendlyPart = "1 ${item.friendlyUnit}"
    val detailedPart = "${PortionRatioEngine.formatQuantity(dispDetailedAmt)} $dispDetailedUnit"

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
                    text = item.displayName,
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
                    text = "${PortionRatioEngine.formatCalories(normalizedCal)} kcal \u00B7 " +
                        "P ${PortionRatioEngine.formatMacro(normalizedP)}g \u00B7 " +
                        "C ${PortionRatioEngine.formatMacro(normalizedC)}g \u00B7 " +
                        "F ${PortionRatioEngine.formatMacro(normalizedF)}g",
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
                            contentDescription = "Edit ${item.displayName}",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Remove ${item.displayName}",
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
    isImperial: Boolean,
    onDismiss: () -> Unit,
    onSave: (displayName: String, baseline: FoodBaseline) -> Unit
) {
    val factor = if (entity.baselineFriendlyAmount > 0.0) entity.baselineFriendlyAmount else 1.0
    val (dispDetailedAmt, dispDetailedUnit) = remember(entity.normalizedName, isImperial) {
        UnitConverter.displayFoodDetailed(
            canonicalAmount = entity.baselineDetailedAmount / factor,
            canonicalUnit = entity.detailedUnit,
            isImperial = isImperial
        )
    }

    var name by remember { mutableStateOf(entity.displayName) }
    var friendlyAmount by remember { mutableStateOf("1") }
    var friendlyUnit by remember { mutableStateOf(entity.friendlyUnit) }
    var detailedAmount by remember {
        mutableStateOf(PortionRatioEngine.formatPreciseNumber(dispDetailedAmt, maxDecimals = 3))
    }
    var detailedUnit by remember { mutableStateOf(dispDetailedUnit) }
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
        title = { Text("Edit Saved Food Ratio") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ratio is saved per 1 ${friendlyUnit.ifBlank { "unit" }} for uniform display.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Food Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = friendlyAmount,
                        onValueChange = { friendlyAmount = it },
                        label = { Text("Friendly Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = friendlyUnit,
                        onValueChange = { friendlyUnit = it },
                        label = { Text("Friendly Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = detailedAmount,
                        onValueChange = { detailedAmount = it },
                        label = { Text("Exact Qty") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = detailedUnit,
                        onValueChange = { detailedUnit = it },
                        label = { Text("Exact Unit") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = calories,
                    onValueChange = { calories = it },
                    label = { Text("Calories (kcal)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = protein,
                        onValueChange = { protein = it },
                        label = { Text("Protein (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = carbs,
                        onValueChange = { carbs = it },
                        label = { Text("Carbs (g)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = fat,
                        onValueChange = { fat = it },
                        label = { Text("Fat (g)") },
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
                    val fAmt = friendlyAmount.replace(',', '.').toDoubleOrNull() ?: 1.0
                    val dAmt = detailedAmount.replace(',', '.').toDoubleOrNull() ?: 100.0
                    val cal = calories.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val p = protein.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val c = carbs.replace(',', '.').toDoubleOrNull() ?: 0.0
                    val f = fat.replace(',', '.').toDoubleOrNull() ?: 0.0

                    val normFactor = if (fAmt > 0.0) fAmt else 1.0

                    val baseline = UnitConverter.canonicalizeFoodBaseline(
                        FoodBaseline(
                            friendlyAmount = 1.0,
                            friendlyUnit = friendlyUnit.trim().ifEmpty { "serving" },
                            detailedAmount = dAmt / normFactor,
                            detailedUnit = detailedUnit.trim().ifEmpty { "g" },
                            calories = cal / normFactor,
                            proteinGrams = p / normFactor,
                            carbsGrams = c / normFactor,
                            fatGrams = f / normFactor
                        )
                    )

                    onSave(name.trim().ifEmpty { entity.displayName }, baseline)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}