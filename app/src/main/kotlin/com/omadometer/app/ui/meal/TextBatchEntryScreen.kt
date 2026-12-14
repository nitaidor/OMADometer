package com.omadometer.app.ui.meal

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.util.AppLocaleHelper

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TextBatchEntryScreen(
    targetDateLabel: String,
    hasActiveApiKey: Boolean,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onProceed: (newFoodsText: String, preSelectedSavedNames: List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val savedFoods by app.container.foodConversionRepository.observeAll()
        .collectAsStateWithLifecycle(emptyList())
    val settings by app.container.settingsRepository.settingsFlow
        .collectAsStateWithLifecycle(AppSettings())
    val translations by app.container.foodTranslationRepository
        .observeTranslationsMap(settings.languagePreference)
        .collectAsStateWithLifecycle(emptyMap())
    val isImperial = UnitConverter.isImperial(settings.measurementUnit)

    // Using Foundation TextFieldState prevents Samsung Keyboard Enter duplication / IME glitches
    val foodsTextState = rememberTextFieldState()
    val selectedSaved = remember { mutableStateListOf<SavedFoodConversionEntity>() }
    var showSavedMenuSheet by remember { mutableStateOf(false) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    if (showSavedMenuSheet) {
        ModalBottomSheet(
            sheetState = sheetState,
            onDismissRequest = { showSavedMenuSheet = false }
        ) {
            var search by remember { mutableStateOf("") }
            val filtered = remember(savedFoods, search, translations) {
                if (search.isBlank()) savedFoods else savedFoods.filter {
                    val locName = FoodTranslationRepository.localize(it.displayName, translations)
                    locName.contains(search, ignoreCase = true) ||
                        it.displayName.contains(search, ignoreCase = true)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.picker_saved_foods_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.picker_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (savedFoods.isEmpty()) {
                                stringResource(R.string.picker_empty_saved)
                            } else {
                                stringResource(R.string.picker_no_search_match, search)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val sheetListMaxHeight = (screenHeightDp * 0.42f).dp.coerceIn(180.dp, 340.dp)
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .heightIn(max = sheetListMaxHeight),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.normalizedName }) { food ->
                            val isSelected = selectedSaved.any { it.normalizedName == food.normalizedName }
                            val (detAmt, detUnit) = UnitConverter.displayFoodDetailed(
                                canonicalAmount = food.baselineDetailedAmount,
                                canonicalUnit = food.detailedUnit,
                                isImperial = isImperial
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                tonalElevation = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isSelected) {
                                            selectedSaved.removeAll { it.normalizedName == food.normalizedName }
                                        } else {
                                            selectedSaved.add(food)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val localizedFoodName = FoodTranslationRepository.localize(food.displayName, translations)
                                        val localizedFriendlyUnit = FoodTranslationRepository.localize(food.friendlyUnit, translations)
                                        val localizedDetailedUnit = AppLocaleHelper.localizeDetailedUnit(context, detUnit)
                                        Text(
                                            text = localizedFoodName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "1 $localizedFriendlyUnit = ${PortionRatioEngine.formatQuantity(detAmt)} $localizedDetailedUnit",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = stringResource(
                                                R.string.metric_calories_value,
                                                PortionRatioEngine.formatCalories(food.baselineCalories)
                                            ),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = stringResource(R.string.label_selected),
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { showSavedMenuSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(stringResource(R.string.picker_done_count, selectedSaved.size))
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    val currentText = foodsTextState.text.toString()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.batch_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        bottomBar = {
            val hasText = currentText.isNotBlank()
            val hasSaved = selectedSaved.isNotEmpty()
            val canProceed = hasText || hasSaved
            Surface(tonalElevation = 3.dp) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Button(
                        onClick = {
                            onProceed(
                                currentText.trim(),
                                selectedSaved.map { it.displayName }
                            )
                        },
                        enabled = canProceed,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        if (!hasText && hasSaved) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.batch_continue_saved),
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (hasSaved) {
                                    stringResource(R.string.batch_get_foods_mixed, selectedSaved.size)
                                } else {
                                    stringResource(R.string.batch_get_foods)
                                },
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val useScrollLayout = maxHeight < 380.dp || selectedSaved.isNotEmpty()
            val scrollState = rememberScrollState()
            val textFieldBringIntoView = remember { BringIntoViewRequester() }
            var isTextFieldFocused by remember { mutableStateOf(false) }

            LaunchedEffect(useScrollLayout, isTextFieldFocused) {
                if (useScrollLayout && isTextFieldFocused) {
                    textFieldBringIntoView.bringIntoView()
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (useScrollLayout) Modifier.verticalScroll(scrollState) else Modifier)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            Text(
                text = stringResource(R.string.batch_target_date, targetDateLabel),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )

            if (!hasActiveApiKey && currentText.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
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
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.batch_no_ai_warning),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        TextButton(onClick = onOpenSettings) {
                            Text(stringResource(R.string.action_settings))
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.batch_intro_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = stringResource(R.string.batch_intro_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // SECTION 1: NEW FOODS TEXT BOX
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (useScrollLayout) Modifier else Modifier.weight(1f)),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.batch_new_foods_label),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    state = foodsTextState,
                    label = { Text(stringResource(R.string.batch_new_foods_field_label)) },
                    placeholder = {
                        Text(stringResource(R.string.batch_new_foods_placeholder))
                    },
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (useScrollLayout) Modifier.height(130.dp) else Modifier.weight(1f))
                        .bringIntoViewRequester(textFieldBringIntoView)
                        .onFocusChanged { isTextFieldFocused = it.isFocused },
                    shape = RoundedCornerShape(16.dp)
                )
            }

            // SECTION 2: PICK FROM SAVED CONVERSIONS MENU
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.batch_saved_section_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = { showSavedMenuSheet = true },
                        modifier = Modifier.heightIn(min = 42.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedSaved.isEmpty()) {
                                stringResource(R.string.batch_browse_saved)
                            } else {
                                stringResource(R.string.batch_browse_count, selectedSaved.size)
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (selectedSaved.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.batch_selected_from_chart, selectedSaved.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        selectedSaved.forEach { food ->
                            InputChip(
                                selected = true,
                                onClick = {},
                                label = {
                                    Text(FoodTranslationRepository.localize(food.displayName, translations))
                                },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(R.string.action_remove),
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clickable { selectedSaved.remove(food) }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
        }
    }
}