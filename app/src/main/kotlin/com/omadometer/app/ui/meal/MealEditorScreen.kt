package com.omadometer.app.ui.meal

import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.omadometer.app.OmadApplication
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.ItemLoadState
import com.omadometer.app.domain.model.PortionViewMode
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

@OptIn(ExperimentalMaterial3Api::class)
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
    var showSavedFoodsSheet by remember { mutableStateOf(false) }
    var isTitleFocused by remember { mutableStateOf(false) }
    var isAddInputFocused by remember { mutableStateOf(false) }
    var isItemQtyFocused by remember { mutableStateOf(false) }

    val savedFoodsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeightDp = LocalConfiguration.current.screenHeightDp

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
            listState.animateScrollToItem(itemIndex)
            viewModel.consumeScrollTarget()
        }
    }

    if (showDatePicker) {
        OmadDatePickerDialog(
            initialDate = state.mealDate,
            maxDate = LocalDate.now(),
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
            title = "Meal Time",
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
            title = { Text("Delete Meal?") },
            text = { Text("This will remove the meal and recalculate that day's calorie & macro totals.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        viewModel.deleteMeal()
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel")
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
            title = { Text("Retry with Additional Context") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Add details or corrections (e.g., \"didn't eat the chicken skin\", \"remove the fries\", \"rice was 1 cup\"). Manually added and saved foods will be kept.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = retryContextInput,
                        onValueChange = { retryContextInput = it },
                        label = { Text("Additional context") },
                        placeholder = { Text("e.g., \"Didn't eat the skin, remove fries\"") },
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
            val filtered = remember(savedFoods, search) {
                if (search.isBlank()) savedFoods else savedFoods.filter {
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
                    text = "Pick From Saved Foods",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search saved food...") },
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
                            text = if (savedFoods.isEmpty()) "No saved foods in your conversion chart yet." else "No foods match \"$search\".",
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
                            val (detAmt, detUnit) = UnitConverter.displayFoodDetailed(
                                canonicalAmount = food.baselineDetailedAmount,
                                canonicalUnit = food.detailedUnit,
                                isImperial = state.isImperial
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                tonalElevation = 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showSavedFoodsSheet = false
                                        viewModel.onAddFoodInputChanged(food.displayName)
                                        viewModel.submitAddFood()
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
                                        Text(
                                            text = food.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "1 ${food.friendlyUnit} = ${PortionRatioEngine.formatQuantity(detAmt)} $detUnit",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${PortionRatioEngine.formatCalories(food.baselineCalories)} kcal",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = { showSavedFoodsSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Close")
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
                    Text(if (state.isExistingMeal) "Edit Meal" else "Review Meal")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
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
                                contentDescription = "Delete Meal"
                            )
                        }
                    }
                    if (state.initialLoadState is InitialLoadState.Ready) {
                        TextButton(
                            onClick = viewModel::saveMeal,
                            enabled = !state.isSaving && !state.isDeleting
                        ) {
                            if (state.isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text("Save", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (showBottomAddBar) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = state.addFoodInput,
                            onValueChange = viewModel::onAddFoodInputChanged,
                            placeholder = {
                                Text(
                                    text = "+ Add food (e.g. 3 eggs)",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { viewModel.submitAddFood() }),
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { isAddInputFocused = it.isFocused }
                                .testTag("add_food_input"),
                            shape = RoundedCornerShape(14.dp)
                        )
                        FilledIconButton(
                            onClick = viewModel::submitAddFood,
                            enabled = state.addFoodInput.isNotBlank(),
                            modifier = Modifier.testTag("add_food_submit")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Add food")
                        }
                        if (savedFoods.isNotEmpty()) {
                            IconButton(onClick = { showSavedFoodsSheet = true }) {
                                Icon(Icons.Default.MenuBook, contentDescription = "Saved Foods")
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
                            text = "Analyzing meal with AI...",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Estimating friendly units, exact ratios, calories, and macros.",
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
                            text = "Could not load meal",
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
                                Text("Retry")
                            }
                            if (loadState.canOpenSettings) {
                                OutlinedButton(onClick = onOpenSettings) {
                                    Text("Settings")
                                }
                            }
                        }
                    }
                }
            }

            InitialLoadState.Ready -> {
                val dateLabel = DateTimeFormatters.formatDate(state.mealDate, state.dateFormat)
                val timeLabel = DateTimeFormatters.formatTime(
                    minutesOfDay = state.minutesOfDay,
                    preference = state.timeFormat,
                    isSystem24Hour = isSystem24Hour
                )
                val thumbFile = state.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
                val detailedToggleLabel = if (state.isImperial) {
                    "Detailed (oz / fl oz)"
                } else {
                    "Detailed (g / ml)"
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    val useCompactHeader = isImeVisible &&
                        !isTitleFocused &&
                        (isItemQtyFocused || isAddInputFocused || maxHeight < 440.dp)

                    Column(modifier = Modifier.fillMaxSize()) {
                        if (useCompactHeader) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Total: ${PortionRatioEngine.formatCalories(state.totals.calories)} kcal",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "P ${PortionRatioEngine.formatMacro(state.totals.proteinGrams)}g \u00B7 " +
                                            "C ${PortionRatioEngine.formatMacro(state.totals.carbsGrams)}g \u00B7 " +
                                            "F ${PortionRatioEngine.formatMacro(state.totals.fatGrams)}g",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        } else {
                            // FIXED STICKY TOP SECTION
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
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
                                        label = { Text("Meal Title") },
                                        minLines = 1,
                                        maxLines = 4,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        modifier = Modifier
                                            .weight(1f)
                                            .onFocusChanged { isTitleFocused = it.isFocused },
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

                                SingleChoiceSegmentedButtonRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("portion_mode_toggle")
                                ) {
                                    val options = listOf(
                                        PortionViewMode.FRIENDLY to "Friendly Units",
                                        PortionViewMode.DETAILED to detailedToggleLabel
                                    )
                                    options.forEachIndexed { index, (mode, label) ->
                                        SegmentedButton(
                                            selected = state.portionViewMode == mode,
                                            onClick = { viewModel.onPortionViewModeChanged(mode) },
                                            icon = {},
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = index,
                                                count = options.size
                                            )
                                        ) {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Meal Total",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            Text(
                                                text = "${PortionRatioEngine.formatCalories(state.totals.calories)} kcal",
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
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            MacroBadge("P", state.totals.proteinGrams, ProteinAccent, Modifier.weight(1f))
                                            MacroBadge("C", state.totals.carbsGrams, CarbsAccent, Modifier.weight(1f))
                                            MacroBadge("F", state.totals.fatGrams, FatAccent, Modifier.weight(1f))
                                        }
                                    }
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
                                            Text("Re-analyzing with context...")
                                        } else {
                                            Icon(
                                                imageVector = Icons.Default.Refresh,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Retry Analysis with Additional Context")
                                        }
                                    }
                                }
                            }
                        }

                        // SCROLLABLE FOOD ITEMS LIST
                        if (state.items.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "No items in this meal yet. Add one below.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(state.items, key = { it.id }) { item ->
                                    EditableFoodItemRow(
                                        item = item,
                                        portionViewMode = state.portionViewMode,
                                        isImperial = state.isImperial,
                                        onQuantityFocusChanged = { focused ->
                                            isItemQtyFocused = focused
                                        },
                                        onQuantityChange = { viewModel.onItemQuantityChanged(item.id, it) },
                                        onRetry = { viewModel.retryAddItem(item.id) },
                                        onRemove = { viewModel.removeItem(item.id) }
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
        Text(
            text = "${PortionRatioEngine.formatMacro(grams)}g",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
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
    onRemove: () -> Unit
) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()

    Surface(
        shape = RoundedCornerShape(16.dp),
        tonalElevation = 1.dp,
        modifier = Modifier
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
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Fetching portion ratio & macros...",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Close, contentDescription = "Cancel")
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
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = load.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    IconButton(onClick = onRetry) {
                        Icon(Icons.Default.Refresh, contentDescription = "Retry")
                    }
                    IconButton(onClick = onRemove) {
                        Icon(Icons.Default.Close, contentDescription = "Remove")
                    }
                }
            }

            ItemLoadState.Ready -> {
                val baseline = item.baseline ?: return@Surface
                val activeUnit = PortionRatioEngine.displayUnit(portionViewMode, baseline, isImperial)
                val otherMode = when (portionViewMode) {
                    PortionViewMode.FRIENDLY -> PortionViewMode.DETAILED
                    PortionViewMode.DETAILED -> PortionViewMode.FRIENDLY
                }
                val otherUnit = PortionRatioEngine.displayUnit(otherMode, baseline, isImperial)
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
                    "Ratio: ${PortionRatioEngine.formatQuantity(basePrimaryAmt)} $activeUnit = ${PortionRatioEngine.formatQuantity(baseOtherAmt)} $otherUnit"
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
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (item.fromSavedChart) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = "Chart",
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
                                contentDescription = "Remove ${item.name}",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedTextField(
                            value = item.rawInputText,
                            onValueChange = onQuantityChange,
                            placeholder = { Text("0") },
                            suffix = { Text(activeUnit) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier
                                .weight(1f)
                                .onFocusChanged { focusState ->
                                    onQuantityFocusChanged(focusState.isFocused)
                                    if (focusState.isFocused) {
                                        scope.launch {
                                            delay(120)
                                            bringIntoViewRequester.bringIntoView()
                                        }
                                    }
                                }
                                .testTag("qty_input_${item.name}"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "${PortionRatioEngine.formatCalories(nutrition.calories)} kcal",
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
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "P ${PortionRatioEngine.formatMacro(nutrition.proteinGrams)}g \u00B7 " +
                                    "C ${PortionRatioEngine.formatMacro(nutrition.carbsGrams)}g \u00B7 " +
                                    "F ${PortionRatioEngine.formatMacro(nutrition.fatGrams)}g",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}