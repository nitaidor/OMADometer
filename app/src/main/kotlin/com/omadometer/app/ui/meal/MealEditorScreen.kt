package com.omadometer.app.ui.meal

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omadometer.app.OmadApplication
import com.omadometer.app.R
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.preferences.AppSettings
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.ItemLoadState
import com.omadometer.app.domain.model.PortionViewMode
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.ui.components.AutoFitSingleLineText
import com.omadometer.app.ui.components.DiscardConfirmationDialog
import com.omadometer.app.ui.components.NumericOutlinedTextField
import com.omadometer.app.ui.components.OmadDatePickerDialog
import com.omadometer.app.ui.components.OmadTimePickerDialog
import com.omadometer.app.ui.theme.CarbsAccent
import com.omadometer.app.ui.theme.FatAccent
import com.omadometer.app.ui.theme.ProteinAccent
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MealEditorScreen(
    viewModel: MealEditorViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val app = context.applicationContext as OmadApplication
    val savedFoods by app.container.foodConversionRepository.observeAll()
        .collectAsStateWithLifecycle(emptyList())
    val settings by app.container.settingsRepository.settingsFlow
        .collectAsStateWithLifecycle(AppSettings())
    val translations by app.container.foodTranslationRepository
        .observeTranslationsMap(settings.languagePreference)
        .collectAsStateWithLifecycle(emptyMap())

    val isSystem24Hour = DateFormat.is24HourFormat(context)
    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    var showRetryContextDialog by remember { mutableStateOf(false) }
    var retryContextInput by remember { mutableStateOf("") }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var showSavedFoodsSheet by remember { mutableStateOf(false) }
    var isAddInputFocused by remember { mutableStateOf(false) }
    var focusedQtyItemId by remember { mutableStateOf<String?>(null) }

    val savedFoodsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

    val shouldConfirmBack = !state.completedAndExit &&
        !state.isSaving &&
        !state.isDeleting &&
        viewModel.hasUnsavedChanges(state)

    val handleBack = {
        if (state.isSaving || state.isDeleting) {
            Unit
        } else if (shouldConfirmBack) {
            showDiscardConfirm = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = !state.completedAndExit && (shouldConfirmBack || state.isSaving || state.isDeleting)) {
        handleBack()
    }

    if (showDiscardConfirm) {
        DiscardConfirmationDialog(
            title = stringResource(
                if (state.isExistingMeal) R.string.discard_changes_title else R.string.discard_meal_title
            ),
            body = stringResource(
                if (state.isExistingMeal) R.string.discard_changes_body else R.string.discard_meal_body
            ),
            onKeepEditing = { showDiscardConfirm = false },
            onDiscard = {
                showDiscardConfirm = false
                onBack()
            }
        )
    }

    LaunchedEffect(state.completedAndExit) {
        if (state.completedAndExit) {
            onBack()
        }
    }

    LaunchedEffect(state.bannerMessage) {
        val msg = state.bannerMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    LaunchedEffect(state.scrollToItemId, state.items.size) {
        val targetId = state.scrollToItemId ?: return@LaunchedEffect
        val itemIndex = state.items.indexOfFirst { it.id == targetId }
        if (itemIndex >= 0) {
            // +3 because indices 0, 1, 2 are top header, unit toggle, and meal total.
            listState.animateScrollToItem(itemIndex + 3)
            viewModel.consumeScrollTarget()
        }
    }

    if (showDatePicker) {
        OmadDatePickerDialog(
            initialDate = state.mealDate,
            maxDate = LocalDate.now(),
            title = stringResource(R.string.meal_date_title),
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                showDatePicker = false
                viewModel.onDateChanged(picked)
            }
        )
    }

    if (showTimePicker) {
        val today = LocalDate.now()
        OmadTimePickerDialog(
            initialMinutesOfDay = state.minutesOfDay,
            is24Hour = DateTimeFormatters.is24Hour(state.timeFormat, isSystem24Hour),
            title = stringResource(R.string.meal_time_title),
            maxMinutesOfDay = if (state.mealDate == today) UnitConverter.currentMinutesOfDay() else null,
            onDismiss = { showTimePicker = false },
            onConfirm = { pickedMinutes ->
                showTimePicker = false
                viewModel.onMinutesOfDayChanged(pickedMinutes)
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.meal_delete_title)) },
            text = { Text(stringResource(R.string.meal_delete_confirm_editor)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteMeal()
                    }
                ) {
                    Text(stringResource(R.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showRetryContextDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!state.isRetryingAnalysis) {
                    showRetryContextDialog = false
                }
            },
            title = { Text(stringResource(R.string.meal_retry_context_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.meal_retry_context_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = retryContextInput,
                        onValueChange = { retryContextInput = it },
                        label = { Text(stringResource(R.string.meal_retry_context_label)) },
                        placeholder = { Text(stringResource(R.string.meal_retry_context_placeholder)) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val note = retryContextInput.trim()
                        if (note.isNotEmpty()) {
                            showRetryContextDialog = false
                            retryContextInput = ""
                            viewModel.retryAnalysisWithContext(note)
                        }
                    },
                    enabled = retryContextInput.trim().isNotEmpty() && !state.isRetryingAnalysis
                ) {
                    Text("Re-analyze")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRetryContextDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showSavedFoodsSheet) {
        ModalBottomSheet(
            sheetState = savedFoodsSheetState,
            onDismissRequest = { showSavedFoodsSheet = false }
        ) {
            var search by remember { mutableStateOf("") }
            val selectedSaved = remember { mutableStateListOf<SavedFoodConversionEntity>() }
            val savedListState = rememberLazyListState()
            LaunchedEffect(search) {
                savedListState.scrollToItem(0)
            }
            val activeLocale = settings.languagePreference.toJavaLocale(AppLocaleHelper.systemLocale())
            val filtered = remember(savedFoods, search, translations, activeLocale) {
                val matched = if (search.isBlank()) savedFoods else savedFoods.filter {
                    val locName = FoodTranslationRepository.localize(it.displayName, translations)
                    locName.contains(search, ignoreCase = true) ||
                        it.displayName.contains(search, ignoreCase = true)
                }
                FoodTranslationRepository.sortByLocalizedName(matched, translations, activeLocale)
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
                        state = savedListState,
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
                                isImperial = state.isImperial
                            )
                            Surface(
                                onClick = {
                                    if (isSelected) {
                                        selectedSaved.removeAll { it.normalizedName == food.normalizedName }
                                    } else {
                                        selectedSaved.add(food)
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                tonalElevation = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                                modifier = Modifier.fillMaxWidth()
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
                    onClick = {
                        if (selectedSaved.isNotEmpty()) {
                            viewModel.addSavedFoods(selectedSaved.map { it.displayName })
                        }
                        showSavedFoodsSheet = false
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (selectedSaved.isEmpty()) {
                            stringResource(R.string.action_close)
                        } else {
                            stringResource(R.string.picker_done_count, selectedSaved.size)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }

    val showBottomAddBar = state.initialLoadState is InitialLoadState.Ready &&
        (!isImeVisible || isAddInputFocused)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.isExistingMeal) {
                            stringResource(R.string.meal_edit_btn)
                        } else {
                            stringResource(R.string.meal_review_title)
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (state.isExistingMeal && state.initialLoadState is InitialLoadState.Ready) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = !state.isSaving && !state.isDeleting
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = stringResource(R.string.meal_delete_desc)
                            )
                        }
                    }
                    if (state.initialLoadState is InitialLoadState.Ready) {
                        OutlinedButton(
                            onClick = viewModel::saveMeal,
                            enabled = !state.isSaving && !state.isDeleting,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(stringResource(R.string.action_save), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (showBottomAddBar) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = state.addFoodInput,
                            onValueChange = viewModel::onAddFoodInputChanged,
                            label = { Text(stringResource(R.string.meal_add_food_desc)) },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.batch_new_foods_placeholder),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            minLines = if (isAddInputFocused || state.addFoodInput.isNotBlank()) 2 else 1,
                            maxLines = 5,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { isAddInputFocused = it.isFocused }
                                .testTag("add_food_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (savedFoods.isNotEmpty()) {
                                FilledTonalButton(
                                    onClick = { showSavedFoodsSheet = true },
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 40.dp)
                                        .testTag("browse_saved_foods_btn"),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoFitSingleLineText(
                                        text = stringResource(R.string.batch_browse_saved),
                                        style = LocalTextStyle.current,
                                        color = LocalContentColor.current,
                                        minScale = 0.65f
                                    )
                                }
                            }
                            Button(
                                onClick = viewModel::submitAddFood,
                                enabled = state.addFoodInput.isNotBlank(),
                                modifier = (if (savedFoods.isNotEmpty()) Modifier.weight(1f) else Modifier.fillMaxWidth())
                                    .heightIn(min = 40.dp)
                                    .testTag("add_food_submit"),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                AutoFitSingleLineText(
                                    text = stringResource(R.string.meal_add_food_desc),
                                    style = LocalTextStyle.current,
                                    color = LocalContentColor.current,
                                    minScale = 0.65f
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        when (val loadState = state.initialLoadState) {
            InitialLoadState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = stringResource(R.string.meal_analyzing_ai),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.meal_analyzing_ai_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            is InitialLoadState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.meal_could_not_load),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = loadState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = viewModel::retryInitialLoad) {
                                Icon(Icons.Default.Refresh, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_retry))
                            }
                            if (loadState.canOpenSettings) {
                                OutlinedButton(onClick = onOpenSettings) {
                                    Text(stringResource(R.string.action_settings))
                                }
                            }
                        }
                    }
                }
            }

            InitialLoadState.Ready -> {
                val dateLabel = DateTimeFormatters.formatDate(state.mealDate, state.dateFormat, context)
                val timeLabel = DateTimeFormatters.formatTime(
                    minutesOfDay = state.minutesOfDay,
                    preference = state.timeFormat,
                    isSystem24Hour = isSystem24Hour,
                    context = context
                )
                val thumbFile = state.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                val detailedToggleLabel = if (state.isImperial) {
                    stringResource(R.string.meal_units_detailed_imperial)
                } else {
                    stringResource(R.string.meal_units_detailed_metric)
                }

                val isEditingQuantity = focusedQtyItemId != null && state.items.any { it.id == focusedQtyItemId }
                val showPinnedUnitToggle = isImeVisible && isEditingQuantity
                val toggleContent: @Composable () -> Unit = {
                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        PortionModeToggleRow(
                            selectedMode = state.portionViewMode,
                            detailedLabel = detailedToggleLabel,
                            onSelect = viewModel::onPortionViewModeChanged,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item(key = "meal_editor_top") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (thumbFile != null) {
                                    AsyncImage(
                                        model = thumbFile,
                                        contentDescription = state.mealTitle,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                    )
                                }
                                OutlinedTextField(
                                    value = state.mealTitle,
                                    onValueChange = viewModel::onTitleChanged,
                                    label = { Text(stringResource(R.string.meal_title_label)) },
                                    minLines = 1,
                                    maxLines = 4,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AssistChip(
                                    onClick = { showDatePicker = true },
                                    label = { Text(dateLabel, maxLines = 1, softWrap = false) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.CalendarToday,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                                AssistChip(
                                    onClick = { showTimePicker = true },
                                    label = { Text(timeLabel, maxLines = 1, softWrap = false) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                )
                            }

                            if (state.canRetryWithContext) {
                                OutlinedButton(
                                    onClick = { showRetryContextDialog = true },
                                    enabled = !state.isRetryingAnalysis && !state.isSaving && !state.isDeleting,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (state.isRetryingAnalysis) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(stringResource(R.string.meal_reanalyzing))
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(stringResource(R.string.meal_retry_with_context_btn))
                                    }
                                }
                            }
                        }
                    }

                    if (showPinnedUnitToggle) {
                        stickyHeader(key = "meal_editor_unit_toggle") {
                            toggleContent()
                        }
                    } else {
                        item(key = "meal_editor_unit_toggle") {
                            toggleContent()
                        }
                    }

                    item(key = "meal_editor_total") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.meal_total_card),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.metric_calories_value,
                                            PortionRatioEngine.formatCalories(state.totals.calories)
                                        ),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    MacroBadge(stringResource(R.string.macro_short_p), state.totals.proteinGrams, ProteinAccent, Modifier.weight(1f))
                                    MacroBadge(stringResource(R.string.macro_short_c), state.totals.carbsGrams, CarbsAccent, Modifier.weight(1f))
                                    MacroBadge(stringResource(R.string.macro_short_f), state.totals.fatGrams, FatAccent, Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (state.items.isEmpty()) {
                        item(key = "meal_empty_items") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(top = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.meal_empty_items),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(16.dp)
                                )
                            }
                        }
                    } else {
                        items(state.items, key = { it.id }) { item ->
                            EditableFoodItemRow(
                                item = item,
                                portionViewMode = state.portionViewMode,
                                isImperial = state.isImperial,
                                onQuantityFocusChanged = { focused ->
                                    if (focused) {
                                        focusedQtyItemId = item.id
                                    } else if (focusedQtyItemId == item.id) {
                                        focusedQtyItemId = null
                                    }
                                },
                                onQuantityChange = { viewModel.onItemQuantityChanged(item.id, it) },
                                onRetry = { viewModel.retryAddItem(item.id) },
                                onRemove = { viewModel.removeItem(item.id) },
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PortionModeToggleRow(
    selectedMode: PortionViewMode,
    detailedLabel: String,
    onSelect: (PortionViewMode) -> Unit,
    modifier: Modifier = Modifier
) {
    key(LocalLayoutDirection.current) {
        SingleChoiceSegmentedButtonRow(
            modifier = modifier
                .fillMaxWidth()
                .testTag("portion_mode_toggle")
        ) {
            val options = listOf(
                PortionViewMode.FRIENDLY to stringResource(R.string.meal_units_friendly),
                PortionViewMode.DETAILED to detailedLabel
            )
            options.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = selectedMode == mode,
                    onClick = { onSelect(mode) },
                    icon = {},
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = options.size
                    )
                ) {
                    AutoFitSingleLineText(
                        text = label,
                        style = LocalTextStyle.current,
                        color = LocalContentColor.current,
                        minScale = 0.55f
                    )
                }
            }
        }
    }
}

@Composable
private fun MacroBadge(
    label: String,
    grams: Double,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
        val gramsText = stringResource(R.string.metric_grams_value, PortionRatioEngine.formatMacro(grams))
        val baseSize = MaterialTheme.typography.bodyMedium.fontSize
        var fontSize by remember(gramsText, baseSize) { mutableStateOf(baseSize) }
        Text(
            text = gramsText,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = fontSize),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (result.hasVisualOverflow && fontSize > 10.sp) {
                    fontSize = (fontSize.value - 1f).coerceAtLeast(10f).sp
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EditableFoodItemRow(
    item: EditableFoodItem,
    portionViewMode: PortionViewMode,
    isImperial: Boolean,
    onQuantityFocusChanged: (Boolean) -> Unit,
    onQuantityChange: (String) -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(bringIntoViewRequester)
            .testTag("food_row_${item.name}")
    ) {
        when (val load = item.loadState) {
            ItemLoadState.Loading -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .size(22.dp)
                                .testTag("row_spinner_${item.name}"),
                            strokeWidth = 2.5.dp
                        )
                        Column {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.meal_fetching_ratio),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_cancel))
                    }
                }
            }

            is ItemLoadState.Error -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = load.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Default.Refresh, contentDescription = stringResource(R.string.action_retry))
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_remove))
                    }
                }
            }

            ItemLoadState.Ready -> {
                val baseline = item.baseline ?: return@Surface
                val rawActiveUnit = PortionRatioEngine.displayUnit(portionViewMode, baseline, isImperial)
                val activeUnit = if (portionViewMode == PortionViewMode.DETAILED) {
                    AppLocaleHelper.localizeDetailedUnit(context, rawActiveUnit)
                } else {
                    rawActiveUnit
                }
                val otherMode = when (portionViewMode) {
                    PortionViewMode.FRIENDLY -> PortionViewMode.DETAILED
                    PortionViewMode.DETAILED -> PortionViewMode.FRIENDLY
                }
                val rawOtherUnit = PortionRatioEngine.displayUnit(otherMode, baseline, isImperial)
                val otherUnit = if (otherMode == PortionViewMode.DETAILED) {
                    AppLocaleHelper.localizeDetailedUnit(context, rawOtherUnit)
                } else {
                    rawOtherUnit
                }
                val otherAmount = PortionRatioEngine.displayAmount(
                    scaleFactor = item.scaleFactor,
                    mode = otherMode,
                    baseline = baseline,
                    isImperial = isImperial
                )
                val otherFormatted = if (otherAmount != null) {
                    "${PortionRatioEngine.formatQuantity(otherAmount)} $otherUnit"
                } else {
                    val basePrimaryAmt = PortionRatioEngine.displayAmount(1.0, portionViewMode, baseline, isImperial)
                    val baseOtherAmt = PortionRatioEngine.displayAmount(1.0, otherMode, baseline, isImperial)
                    stringResource(
                        R.string.meal_ratio_format,
                        PortionRatioEngine.formatQuantity(basePrimaryAmt),
                        activeUnit,
                        PortionRatioEngine.formatQuantity(baseOtherAmt),
                        otherUnit
                    )
                }
                val nutrition = PortionRatioEngine.scaledNutrition(item.scaleFactor, baseline)

                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.fromSavedChart) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = stringResource(R.string.meal_chart_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(R.string.meal_remove_item_desc, item.name),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        NumericOutlinedTextField(
                            value = item.rawInputText,
                            onValueChange = onQuantityChange,
                            placeholder = { Text("0") },
                            suffix = { Text(activeUnit) },
                            keyboardType = KeyboardType.Decimal,
                            onFocusChanged = { focused ->
                                onQuantityFocusChanged(focused)
                                if (focused) {
                                    scope.launch {
                                        delay(120)
                                        bringIntoViewRequester.bringIntoView()
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("qty_input_${item.name}"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.metric_calories_value,
                                    PortionRatioEngine.formatCalories(nutrition.calories)
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (otherAmount != null) "\u2248 $otherFormatted" else otherFormatted,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.macro_summary_line,
                                    PortionRatioEngine.formatMacro(nutrition.proteinGrams),
                                    PortionRatioEngine.formatMacro(nutrition.carbsGrams),
                                    PortionRatioEngine.formatMacro(nutrition.fatGrams)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.End,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}