package com.omadometer.app.ui.meal

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.omadometer.app.R
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.MealWithItems
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.toBaseline
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.PortionViewMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.ui.theme.CarbsAccent
import com.omadometer.app.ui.theme.FatAccent
import com.omadometer.app.ui.theme.ProteinAccent
import com.omadometer.app.util.AppLocaleHelper
import com.omadometer.app.util.DateTimeFormatters
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MealDetailsUiState(
    val isLoading: Boolean = true,
    val mealWithItems: MealWithItems? = null,
    val portionViewMode: PortionViewMode = PortionViewMode.FRIENDLY,
    val isImperial: Boolean = false,
    val timeFormat: TimeFormatPreference = TimeFormatPreference.MATCH_SYSTEM,
    val dateFormat: DateFormatPreference = DateFormatPreference.MATCH_SYSTEM,
    val isDeleted: Boolean = false
)

class MealDetailsViewModel(
    private val mealId: String,
    private val mealRepository: MealRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(MealDetailsUiState())
    val uiState: StateFlow<MealDetailsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                settingsRepository.settingsFlow,
                mealRepository.observeMealWithItems(mealId)
            ) { settings, meal ->
                _uiState.update { current ->
                    current.copy(
                        isLoading = false,
                        mealWithItems = meal,
                        portionViewMode = if (current.isLoading) settings.portionViewMode else current.portionViewMode,
                        isImperial = UnitConverter.isImperial(settings.measurementUnit),
                        timeFormat = settings.timeFormat,
                        dateFormat = settings.dateFormat
                    )
                }
            }.collectLatest {}
        }
    }

    fun setPortionViewMode(mode: PortionViewMode) {
        _uiState.update { it.copy(portionViewMode = mode) }
    }

    fun deleteMeal() {
        viewModelScope.launch {
            mealRepository.deleteMeal(mealId)
            _uiState.update { it.copy(isDeleted = true) }
        }
    }

    class Factory(
        private val mealId: String,
        private val mealRepository: MealRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MealDetailsViewModel(mealId, mealRepository, settingsRepository) as T
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealDetailsScreen(
    viewModel: MealDetailsViewModel,
    onBack: () -> Unit,
    onEditMeal: (mealId: String, dateIso: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val isSystem24Hour = DateFormat.is24HourFormat(context)
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(state.isDeleted) {
        if (state.isDeleted) {
            onBack()
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.meal_delete_title)) },
            text = { Text(stringResource(R.string.meal_delete_confirm_details)) },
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.meal_details_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                },
                actions = {
                    if (state.mealWithItems != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.meal_delete_desc))
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (state.mealWithItems != null) {
                Surface(tonalElevation = 3.dp) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Button(
                            onClick = {
                                val meal = state.mealWithItems!!.meal
                                onEditMeal(meal.id, meal.dateIso)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.meal_edit_btn), fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val mealWithItems = state.mealWithItems
        if (mealWithItems == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(stringResource(R.string.meal_not_found), style = MaterialTheme.typography.bodyLarge)
            }
            return@Scaffold
        }

        val meal = mealWithItems.meal
        val totals = MealRepository.computeTotals(listOf(mealWithItems))
        val dateLabel = DateTimeFormatters.formatDate(meal.dateIso, state.dateFormat, context)
        val timeLabel = DateTimeFormatters.formatTime(meal.minutesOfDay, state.timeFormat, isSystem24Hour, context)
        val thumbFile = meal.thumbnailPath?.let { File(it) }?.takeIf { it.exists() }
        val detailedToggleLabel = if (state.isImperial) {
            stringResource(R.string.meal_units_detailed_imperial)
        } else {
            stringResource(R.string.meal_units_detailed_metric)
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val headerMaxHeight = (maxHeight * 0.56f).coerceAtLeast(180.dp)

            Column(modifier = Modifier.fillMaxSize()) {
                // FIXED STICKY TOP SUMMARY SECTION
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = headerMaxHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (thumbFile != null) {
                            AsyncImage(
                                model = thumbFile,
                                contentDescription = meal.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(12.dp))
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Restaurant,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = meal.title.ifBlank { stringResource(R.string.default_meal_title) },
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ReadOnlyInfoPill(
                                    icon = Icons.Default.CalendarToday,
                                    text = dateLabel
                                )
                                ReadOnlyInfoPill(
                                    icon = Icons.Default.Schedule,
                                    text = timeLabel
                                )
                            }
                        }
                    }

                    key(LocalLayoutDirection.current) {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            val options = listOf(
                                PortionViewMode.FRIENDLY to stringResource(R.string.meal_units_friendly),
                                PortionViewMode.DETAILED to detailedToggleLabel
                            )
                            options.forEachIndexed { index, (mode, label) ->
                                SegmentedButton(
                                    selected = state.portionViewMode == mode,
                                    onClick = { viewModel.setPortionViewMode(mode) },
                                    icon = {},
                                    shape = SegmentedButtonDefaults.itemShape(index, options.size)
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
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.meal_total_nutrition),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = stringResource(
                                        R.string.metric_calories_value,
                                        PortionRatioEngine.formatCalories(totals.calories)
                                    ),
                                    style = MaterialTheme.typography.titleLarge,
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
                                MacroColumn(stringResource(R.string.macro_short_p), totals.proteinGrams, ProteinAccent, Modifier.weight(1f))
                                MacroColumn(stringResource(R.string.macro_short_c), totals.carbsGrams, CarbsAccent, Modifier.weight(1f))
                                MacroColumn(stringResource(R.string.macro_short_f), totals.fatGrams, FatAccent, Modifier.weight(1f))
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.meal_food_items_count, mealWithItems.items.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                // SCROLLABLE FOOD ITEMS LIST
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(mealWithItems.items, key = { it.id }) { item ->
                        ReadOnlyFoodItemCard(
                            item = item,
                            viewMode = state.portionViewMode,
                            isImperial = state.isImperial
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadOnlyInfoPill(
    icon: ImageVector,
    text: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MacroColumn(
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

@Composable
private fun ReadOnlyFoodItemCard(
    item: MealItemEntity,
    viewMode: PortionViewMode,
    isImperial: Boolean
) {
    val context = LocalContext.current
    val baseline = item.toBaseline()
    val rawPrimaryUnit = PortionRatioEngine.displayUnit(viewMode, baseline, isImperial)
    val primaryUnit = if (viewMode == PortionViewMode.DETAILED) {
        AppLocaleHelper.localizeDetailedUnit(context, rawPrimaryUnit)
    } else {
        rawPrimaryUnit
    }
    val otherMode = when (viewMode) {
        PortionViewMode.FRIENDLY -> PortionViewMode.DETAILED
        PortionViewMode.DETAILED -> PortionViewMode.FRIENDLY
    }
    val rawOtherUnit = PortionRatioEngine.displayUnit(otherMode, baseline, isImperial)
    val otherUnit = if (otherMode == PortionViewMode.DETAILED) {
        AppLocaleHelper.localizeDetailedUnit(context, rawOtherUnit)
    } else {
        rawOtherUnit
    }

    val primaryAmount = PortionRatioEngine.displayAmount(item.scaleFactor, viewMode, baseline, isImperial)
    val otherAmount = PortionRatioEngine.displayAmount(item.scaleFactor, otherMode, baseline, isImperial)
    val nutrition = PortionRatioEngine.scaledNutrition(item.scaleFactor, baseline)

    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${PortionRatioEngine.formatQuantity(primaryAmount)} $primaryUnit" +
                        if (otherAmount != null) " (\u2248 ${PortionRatioEngine.formatQuantity(otherAmount)} $otherUnit)" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.widthIn(max = 170.dp)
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
                    text = stringResource(
                        R.string.macro_summary_line,
                        PortionRatioEngine.formatMacro(nutrition.proteinGrams),
                        PortionRatioEngine.formatMacro(nutrition.carbsGrams),
                        PortionRatioEngine.formatMacro(nutrition.fatGrams)
                    ),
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