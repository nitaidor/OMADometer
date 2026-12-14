package com.omadometer.app.ui.meal

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.EditorLaunchMode
import com.omadometer.app.MealEditorRoute
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.data.repository.FoodConversionStore
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.toBaseline
import com.omadometer.app.domain.logic.FoodNameNormalizer
import com.omadometer.app.domain.logic.ParsedAddFoodInput
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.ItemLoadState
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.PortionViewMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.ImageStorageHelper
import com.omadometer.app.util.ProcessedMealImage
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface InitialLoadState {
    data object Loading : InitialLoadState
    data object Ready : InitialLoadState
    data class Error(
        val message: String,
        val canOpenSettings: Boolean
    ) : InitialLoadState
}

data class MealEditorUiState(
    val initialLoadState: InitialLoadState = InitialLoadState.Loading,
    val isExistingMeal: Boolean = false,
    val mealId: String = UUID.randomUUID().toString(),
    val mealTitle: String = "",
    val mealDate: LocalDate = LocalDate.now(),
    val minutesOfDay: Int = LocalTime.now().let { it.hour * 60 + it.minute },
    val thumbnailPath: String? = null,
    val sourceType: String = "MANUAL",
    val portionViewMode: PortionViewMode = PortionViewMode.FRIENDLY,
    val isImperial: Boolean = false,
    val items: List<EditableFoodItem> = emptyList(),
    val totals: NutritionTotals = NutritionTotals.ZERO,
    val addFoodInput: String = "",
    val scrollToItemId: String? = null,
    val dateFormat: DateFormatPreference = DateFormatPreference.MATCH_SYSTEM,
    val timeFormat: TimeFormatPreference = TimeFormatPreference.MATCH_SYSTEM,
    val isSaving: Boolean = false,
    val isDeleting: Boolean = false,
    val isRetryingAnalysis: Boolean = false,
    val canRetryWithContext: Boolean = false,
    val bannerMessage: String? = null,
    val completedAndExit: Boolean = false
)

class MealEditorViewModel(
    private val route: MealEditorRoute,
    private val mealRepository: MealRepository,
    private val foodConversionRepository: FoodConversionStore,
    private val settingsRepository: SettingsRepository,
    private val foodAiClient: FoodAiClient,
    private val imageStorageHelper: ImageStorageHelper
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        MealEditorUiState(
            mealId = route.mealId ?: UUID.randomUUID().toString(),
            mealDate = runCatching { LocalDate.parse(route.targetDateIso) }.getOrDefault(LocalDate.now()),
            isExistingMeal = route.mode == EditorLaunchMode.EDIT_EXISTING
        )
    )
    val uiState: StateFlow<MealEditorUiState> = _uiState.asStateFlow()

    private var cachedProcessedPhoto: ProcessedMealImage? = null
    private var existingTimestampEpochMs: Long? = null
    private var lastAiMealTitle: String? = null
    private val accumulatedContextNotes = mutableListOf<String>().apply {
        route.photoNote?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
    }
    private val pendingParsedInputs = mutableMapOf<String, ParsedAddFoodInput>()

    init {
        viewModelScope.launch {
            settingsRepository.settingsFlow.collect { settings ->
                val imperialNow = UnitConverter.isImperial(settings.measurementUnit)
                _uiState.update { state ->
                    val updatedItems = if (state.isImperial != imperialNow &&
                        state.portionViewMode == PortionViewMode.DETAILED
                    ) {
                        state.items.map { item ->
                            val baseline = item.baseline ?: return@map item
                            val newText = if (item.scaleFactor != null) {
                                val displayed = PortionRatioEngine.displayAmount(
                                    scaleFactor = item.scaleFactor,
                                    mode = state.portionViewMode,
                                    baseline = baseline,
                                    isImperial = imperialNow
                                )
                                PortionRatioEngine.formatQuantity(displayed)
                            } else {
                                ""
                            }
                            item.copy(rawInputText = newText)
                        }
                    } else {
                        state.items
                    }
                    state.copy(
                        dateFormat = settings.dateFormat,
                        timeFormat = settings.timeFormat,
                        isImperial = imperialNow,
                        items = updatedItems
                    )
                }
            }
        }
        runInitialLoad()
    }

    fun retryInitialLoad() {
        runInitialLoad()
    }

    fun consumeScrollTarget() {
        _uiState.update { it.copy(scrollToItemId = null) }
    }

    private fun runInitialLoad() {
        viewModelScope.launch {
            val settings = settingsRepository.getCurrentSettings()
            val preferredMode = settings.portionViewMode
            val isImperial = UnitConverter.isImperial(settings.measurementUnit)
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Loading,
                    portionViewMode = preferredMode,
                    isImperial = isImperial,
                    dateFormat = settings.dateFormat,
                    timeFormat = settings.timeFormat
                )
            }

            when (route.mode) {
                EditorLaunchMode.EDIT_EXISTING -> loadExistingMeal(preferredMode, isImperial)
                EditorLaunchMode.PHOTO_SCAN -> runPhotoScan(preferredMode, isImperial)
                EditorLaunchMode.TEXT_BATCH -> runTextBatch(preferredMode, isImperial)
            }
        }
    }

    private fun buildSavedFoodsContext(saved: List<SavedFoodConversionEntity>): String {
        return saved.joinToString("\n") {
            "${it.displayName}: ${PortionRatioEngine.formatQuantity(it.baselineFriendlyAmount)} ${it.friendlyUnit} = ${PortionRatioEngine.formatQuantity(it.baselineDetailedAmount)} ${it.detailedUnit}, ${PortionRatioEngine.formatCalories(it.baselineCalories)} kcal (P:${PortionRatioEngine.formatMacro(it.baselineProteinGrams)}g, C:${PortionRatioEngine.formatMacro(it.baselineCarbsGrams)}g, F:${PortionRatioEngine.formatMacro(it.baselineFatGrams)}g)"
        }
    }

    private suspend fun syncActiveKeyStatusFromAiResult(kind: GeminiErrorKind?, message: String?) {
        val currentSettings = settingsRepository.getCurrentSettings()
        if (currentSettings.aiAccessMode == AiAccessMode.BUILT_IN) {
            when (kind) {
                null -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.VALID,
                    message = "Account verified."
                )
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.INVALID,
                    message = message ?: "Invalid Built-in AI username or password."
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message ?: "Daily fair-use limit reached."
                )
                else -> Unit
            }
            return
        }
        val activeId = currentSettings.activeApiKeyId ?: return
        when (kind) {
            null -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.VALID,
                message = "Key is valid and working."
            )
            GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.INVALID,
                message = message ?: "API key rejected."
            )
            GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.RATE_LIMITED,
                message = message ?: "Rate limit reached."
            )
            else -> Unit
        }
    }

    private suspend fun loadExistingMeal(viewMode: PortionViewMode, isImperial: Boolean) {
        val mealId = route.mealId
        if (mealId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "Missing meal identifier.",
                        canOpenSettings = false
                    )
                )
            }
            return
        }
        val mealWithItems = mealRepository.getMealWithItems(mealId)
        if (mealWithItems == null) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "Meal could not be found.",
                        canOpenSettings = false
                    )
                )
            }
            return
        }

        existingTimestampEpochMs = mealWithItems.meal.timestampEpochMs

        val sortedItems = mealWithItems.items.sortedBy { it.sortOrder }.map { entity ->
            val baseline = entity.toBaseline()
            val displayAmount = PortionRatioEngine.displayAmount(
                scaleFactor = entity.scaleFactor,
                mode = viewMode,
                baseline = baseline,
                isImperial = isImperial
            )
            EditableFoodItem(
                id = entity.id,
                name = entity.name,
                baseline = baseline,
                scaleFactor = entity.scaleFactor,
                rawInputText = PortionRatioEngine.formatQuantity(displayAmount),
                loadState = ItemLoadState.Ready,
                fromSavedChart = false
            )
        }

        _uiState.update { state ->
            state.copy(
                initialLoadState = InitialLoadState.Ready,
                isExistingMeal = true,
                mealId = mealWithItems.meal.id,
                mealTitle = mealWithItems.meal.title,
                mealDate = runCatching { LocalDate.parse(mealWithItems.meal.dateIso) }
                    .getOrDefault(LocalDate.now()),
                minutesOfDay = mealWithItems.meal.minutesOfDay,
                thumbnailPath = mealWithItems.meal.thumbnailPath,
                sourceType = mealWithItems.meal.sourceType,
                items = sortedItems,
                totals = PortionRatioEngine.sumMealTotals(sortedItems)
            )
        }
    }

    private suspend fun runPhotoScan(viewMode: PortionViewMode, isImperial: Boolean) {
        val uriString = route.pendingPhotoUri
        if (uriString.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "No meal photo was selected.",
                        canOpenSettings = false
                    )
                )
            }
            return
        }

        val processed = try {
            cachedProcessedPhoto ?: imageStorageHelper.processImageUri(Uri.parse(uriString)).also {
                cachedProcessedPhoto = it
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "Could not read photo: ${e.localizedMessage ?: "unknown error"}",
                        canOpenSettings = false
                    )
                )
            }
            return
        }

        _uiState.update {
            it.copy(
                thumbnailPath = processed.thumbnailPath,
                sourceType = "PHOTO_SCAN"
            )
        }

        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (keyPair == null) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "No active OMADometer account or API key configured. Sign in or add a key in Settings, then tap Retry.",
                        canOpenSettings = true
                    )
                )
            }
            return
        }
        val (provider, apiKey) = keyPair

        try {
            val savedList = foodConversionRepository.getAllList()
            val savedContext = buildSavedFoodsContext(savedList)

            val scanResult = foodAiClient.scanMealPhoto(
                apiKey = apiKey,
                jpegBase64 = processed.jpegBase64ForAi,
                savedFoodsContext = savedContext.ifEmpty { null },
                userNote = route.photoNote,
                provider = provider
            )
            syncActiveKeyStatusFromAiResult(null, null)

            val editableItems = scanResult.items.map { dto ->
                val cached = foodConversionRepository.findConversion(dto.name)
                val cachedBaseline = cached?.toBaseline()
                val baseline = cachedBaseline ?: dto.toBaseline()
                val scaleFactor = resolvePhotoItemScaleFactor(dto, cachedBaseline)
                val displayAmount = PortionRatioEngine.displayAmount(
                    scaleFactor = scaleFactor,
                    mode = viewMode,
                    baseline = baseline,
                    isImperial = isImperial
                )
                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = cached?.displayName ?: dto.name.trim(),
                    baseline = baseline,
                    scaleFactor = scaleFactor,
                    rawInputText = PortionRatioEngine.formatQuantity(displayAmount),
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = cached != null,
                    isAiScannedItem = true
                )
            }

            val newBaselinePairs = scanResult.items
                .filter { foodConversionRepository.findConversion(it.name) == null }
                .map { it.name to it.toBaseline() }
            foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)

            val aiTitle = scanResult.mealTitle.ifBlank { "Scanned Meal" }
            lastAiMealTitle = aiTitle

            _uiState.update { state ->
                state.copy(
                    initialLoadState = InitialLoadState.Ready,
                    mealTitle = aiTitle,
                    items = editableItems,
                    totals = PortionRatioEngine.sumMealTotals(editableItems),
                    canRetryWithContext = true
                )
            }
        } catch (e: GeminiApiException) {
            syncActiveKeyStatusFromAiResult(e.kind, e.message)
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = e.message,
                        canOpenSettings = e.kind == GeminiErrorKind.MISSING_API_KEY ||
                            e.kind == GeminiErrorKind.UNAUTHORIZED ||
                            e.kind == GeminiErrorKind.RATE_LIMITED
                    )
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = e.localizedMessage ?: "Failed to analyze photo.",
                        canOpenSettings = false
                    )
                )
            }
        }
    }

    private suspend fun runTextBatch(viewMode: PortionViewMode, isImperial: Boolean) {
        val rawFoodsText = route.initialFoodsText?.trim().orEmpty()
        val preSelected = route.preSelectedSavedFoodNames
        _uiState.update { it.copy(sourceType = "TEXT_BATCH") }

        if (rawFoodsText.isEmpty() && preSelected.isNotEmpty()) {
            val preSelectedItems = preSelected.mapNotNull { foodName ->
                val cached = foodConversionRepository.findConversion(foodName) ?: return@mapNotNull null
                val baseline = cached.toBaseline()
                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = cached.displayName,
                    baseline = baseline,
                    scaleFactor = null,
                    rawInputText = "",
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = true
                )
            }

            _uiState.update { state ->
                state.copy(
                    initialLoadState = InitialLoadState.Ready,
                    mealTitle = "Logged Meal",
                    items = preSelectedItems,
                    totals = PortionRatioEngine.sumMealTotals(preSelectedItems)
                )
            }
            return
        }

        if (rawFoodsText.isEmpty() && preSelected.isEmpty()) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "No food items selected or entered.",
                        canOpenSettings = false
                    )
                )
            }
            return
        }

        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (keyPair == null) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = "No active OMADometer account or API key configured. Sign in or add a key in Settings, then tap Retry.",
                        canOpenSettings = true
                    )
                )
            }
            return
        }
        val (provider, apiKey) = keyPair

        try {
            val savedList = foodConversionRepository.getAllList()
            val savedContext = buildSavedFoodsContext(savedList)

            val batchResult = foodAiClient.analyzeTextMealList(
                apiKey = apiKey,
                rawFoodsText = rawFoodsText,
                savedFoodsContext = savedContext.ifEmpty { null },
                provider = provider
            )
            syncActiveKeyStatusFromAiResult(null, null)

            val aiEditableItems = batchResult.items.map { dto ->
                val cached = foodConversionRepository.findConversion(dto.name)
                val baseline = cached?.toBaseline() ?: dto.toBaseline()
                val explicit = dto.explicitAmount?.takeIf { it.isFinite() && it >= 0.0 }
                val scaleFactor = if (explicit != null) {
                    val isDetailedInput = dto.explicitUnitKind.equals("detailed", ignoreCase = true)
                    if (isDetailedInput) {
                        val unitForExplicit = dto.explicitUnit?.takeIf { it.isNotBlank() } ?: dto.detailedUnit
                        val (canonicalExplicit, _) = UnitConverter.canonicalizeFoodDetailed(explicit, unitForExplicit)
                        PortionRatioEngine.scaleFactorFromInput(
                            inputAmount = canonicalExplicit,
                            mode = PortionViewMode.DETAILED,
                            baseline = baseline,
                            isImperial = false
                        )
                    } else {
                        PortionRatioEngine.scaleFactorFromInput(
                            inputAmount = explicit,
                            mode = PortionViewMode.FRIENDLY,
                            baseline = baseline,
                            isImperial = false
                        )
                    }
                } else {
                    null
                }
                val rawInput = if (scaleFactor != null) {
                    val shown = PortionRatioEngine.displayAmount(
                        scaleFactor = scaleFactor,
                        mode = viewMode,
                        baseline = baseline,
                        isImperial = isImperial
                    )
                    PortionRatioEngine.formatQuantity(shown)
                } else {
                    ""
                }

                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = cached?.displayName ?: dto.name.trim(),
                    baseline = baseline,
                    scaleFactor = scaleFactor,
                    rawInputText = rawInput,
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = cached != null,
                    isAiScannedItem = true
                )
            }

            val preSelectedItems = preSelected
                .filter { foodName -> aiEditableItems.none { it.name.equals(foodName, ignoreCase = true) } }
                .mapNotNull { foodName ->
                    val cached = foodConversionRepository.findConversion(foodName) ?: return@mapNotNull null
                    EditableFoodItem(
                        id = UUID.randomUUID().toString(),
                        name = cached.displayName,
                        baseline = cached.toBaseline(),
                        scaleFactor = null,
                        rawInputText = "",
                        loadState = ItemLoadState.Ready,
                        fromSavedChart = true
                    )
                }

            val newBaselinePairs = batchResult.items
                .filter { foodConversionRepository.findConversion(it.name) == null }
                .map { it.name to it.toBaseline() }
            foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)

            val combinedItems = preSelectedItems + aiEditableItems
            val aiTitle = batchResult.mealTitle.ifBlank { "Logged Meal" }
            lastAiMealTitle = aiTitle

            _uiState.update { state ->
                state.copy(
                    initialLoadState = InitialLoadState.Ready,
                    mealTitle = aiTitle,
                    items = combinedItems,
                    totals = PortionRatioEngine.sumMealTotals(combinedItems),
                    canRetryWithContext = true
                )
            }
        } catch (e: GeminiApiException) {
            syncActiveKeyStatusFromAiResult(e.kind, e.message)
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = e.message,
                        canOpenSettings = e.kind == GeminiErrorKind.MISSING_API_KEY ||
                            e.kind == GeminiErrorKind.UNAUTHORIZED ||
                            e.kind == GeminiErrorKind.RATE_LIMITED
                    )
                )
            }
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = e.localizedMessage ?: "Failed to analyze foods.",
                        canOpenSettings = false
                    )
                )
            }
        }
    }

    fun onTitleChanged(title: String) {
        val sanitized = title.replace("\n", "").replace("\r", "")
        _uiState.update { it.copy(mealTitle = sanitized) }
    }

    fun onDateChanged(date: LocalDate) {
        val today = LocalDate.now()
        val clampedDate = if (date.isAfter(today)) today else date
        _uiState.update { state ->
            state.copy(
                mealDate = clampedDate,
                minutesOfDay = UnitConverter.clampLogMinutes(clampedDate, state.minutesOfDay, today)
            )
        }
    }

    fun onMinutesOfDayChanged(minutes: Int) {
        val normalized = ((minutes % 1440) + 1440) % 1440
        _uiState.update { state ->
            state.copy(minutesOfDay = UnitConverter.clampLogMinutes(state.mealDate, normalized))
        }
    }

    fun onPortionViewModeChanged(newMode: PortionViewMode) {
        if (_uiState.value.portionViewMode == newMode) return
        viewModelScope.launch {
            settingsRepository.updatePortionViewMode(newMode)
        }
        _uiState.update { state ->
            val updatedItems = state.items.map { item ->
                val baseline = item.baseline ?: return@map item
                val newText = if (item.scaleFactor != null) {
                    val displayed = PortionRatioEngine.displayAmount(
                        scaleFactor = item.scaleFactor,
                        mode = newMode,
                        baseline = baseline,
                        isImperial = state.isImperial
                    )
                    PortionRatioEngine.formatQuantity(displayed)
                } else {
                    ""
                }
                item.copy(rawInputText = newText)
            }
            state.copy(
                portionViewMode = newMode,
                items = updatedItems,
                totals = PortionRatioEngine.sumMealTotals(updatedItems)
            )
        }
    }

    fun onItemQuantityChanged(itemId: String, rawText: String) {
        _uiState.update { state ->
            val mode = state.portionViewMode
            val isImperial = state.isImperial
            val updatedItems = state.items.map { item ->
                if (item.id != itemId) return@map item
                val baseline = item.baseline ?: return@map item
                val normalizedText = rawText.replace(',', '.')
                val parsed = if (normalizedText.isBlank()) {
                    null
                } else {
                    normalizedText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 }
                }
                val newScaleFactor = PortionRatioEngine.scaleFactorFromInput(
                    inputAmount = parsed,
                    mode = mode,
                    baseline = baseline,
                    isImperial = isImperial
                )
                item.copy(
                    rawInputText = rawText,
                    scaleFactor = newScaleFactor
                )
            }
            state.copy(
                items = updatedItems,
                totals = PortionRatioEngine.sumMealTotals(updatedItems)
            )
        }
    }

    fun removeItem(itemId: String) {
        pendingParsedInputs.remove(itemId)
        _uiState.update { state ->
            val remaining = state.items.filterNot { it.id == itemId }
            state.copy(
                items = remaining,
                totals = PortionRatioEngine.sumMealTotals(remaining)
            )
        }
    }

    fun onAddFoodInputChanged(text: String) {
        _uiState.update { it.copy(addFoodInput = text) }
    }

    fun submitAddFood() {
        val rawInput = _uiState.value.addFoodInput.trim()
        if (rawInput.isEmpty()) return

        val parsed = FoodNameNormalizer.parseAddFoodInput(rawInput)
        val foodQuery = parsed.foodQuery.ifEmpty { rawInput }

        _uiState.update { it.copy(addFoodInput = "") }

        viewModelScope.launch {
            val cached = foodConversionRepository.findConversion(foodQuery)
            if (cached != null) {
                val baseline = cached.toBaseline()
                val current = _uiState.value
                val (scaleFactor, rawText) = resolveInitialQuantity(
                    parsed = parsed,
                    baseline = baseline,
                    activeMode = current.portionViewMode,
                    isImperial = current.isImperial
                )
                val newId = UUID.randomUUID().toString()
                val newItem = EditableFoodItem(
                    id = newId,
                    name = cached.displayName,
                    baseline = baseline,
                    scaleFactor = scaleFactor,
                    rawInputText = rawText,
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = true
                )
                _uiState.update { state ->
                    val updated = state.items + newItem
                    state.copy(
                        items = updated,
                        totals = PortionRatioEngine.sumMealTotals(updated),
                        scrollToItemId = newId
                    )
                }
                return@launch
            }

            val pendingId = UUID.randomUUID().toString()
            pendingParsedInputs[pendingId] = parsed
            val pendingRow = EditableFoodItem(
                id = pendingId,
                name = rawInput,
                baseline = null,
                scaleFactor = null,
                rawInputText = "",
                loadState = ItemLoadState.Loading,
                fromSavedChart = false
            )
            _uiState.update { state ->
                state.copy(
                    items = state.items + pendingRow,
                    scrollToItemId = pendingId
                )
            }

            fetchAndPopulateAddRow(pendingId, parsed)
        }
    }

    fun retryAddItem(itemId: String) {
        val target = _uiState.value.items.firstOrNull { it.id == itemId } ?: return
        val parsed = pendingParsedInputs[itemId] ?: FoodNameNormalizer.parseAddFoodInput(target.name)
        pendingParsedInputs[itemId] = parsed

        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId) item.copy(loadState = ItemLoadState.Loading) else item
                }
            )
        }
        viewModelScope.launch {
            fetchAndPopulateAddRow(itemId, parsed)
        }
    }

    private suspend fun fetchAndPopulateAddRow(rowId: String, parsed: ParsedAddFoodInput) {
        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (keyPair == null) {
            markAddRowError(rowId, "No active OMADometer account or API key. Sign in or add a key in Settings.")
            return
        }
        val (provider, apiKey) = keyPair

        val queryFood = parsed.foodQuery.ifEmpty { parsed.originalInput }
        try {
            val dto = foodAiClient.fetchSingleFoodRatio(
                apiKey = apiKey,
                foodName = queryFood,
                provider = provider
            )
            syncActiveKeyStatusFromAiResult(null, null)

            val rawDisplayName = dto.name.trim().ifEmpty { queryFood }
            val matchedExisting = foodConversionRepository.findConversion(rawDisplayName)
            val baseline = matchedExisting?.toBaseline() ?: dto.toBaseline()
            val displayName = matchedExisting?.displayName ?: rawDisplayName

            if (matchedExisting == null) {
                foodConversionRepository.saveNewFromInitialAi(listOf(displayName to baseline))
            }

            pendingParsedInputs.remove(rowId)
            _uiState.update { state ->
                val (scaleFactor, rawText) = resolveInitialQuantity(
                    parsed = parsed,
                    baseline = baseline,
                    activeMode = state.portionViewMode,
                    isImperial = state.isImperial
                )
                val updated = state.items.map { item ->
                    if (item.id != rowId) return@map item
                    item.copy(
                        name = displayName,
                        baseline = baseline,
                        scaleFactor = scaleFactor,
                        rawInputText = rawText,
                        loadState = ItemLoadState.Ready,
                        fromSavedChart = matchedExisting != null
                    )
                }
                state.copy(
                    items = updated,
                    totals = PortionRatioEngine.sumMealTotals(updated)
                )
            }
        } catch (e: GeminiApiException) {
            syncActiveKeyStatusFromAiResult(e.kind, e.message)
            markAddRowError(rowId, e.message)
        } catch (e: Exception) {
            markAddRowError(rowId, e.localizedMessage ?: "Failed to fetch food ratio.")
        }
    }

    private fun resolveInitialQuantity(
        parsed: ParsedAddFoodInput,
        baseline: FoodBaseline,
        activeMode: PortionViewMode,
        isImperial: Boolean
    ): Pair<Double?, String> {
        val amount = parsed.explicitAmount?.takeIf { it.isFinite() && it > 0.0 } ?: return null to ""
        val inputMode = parsed.explicitUnitKind ?: PortionViewMode.FRIENDLY
        // ParsedAddFoodInput already converted any detailed quantity (oz/lb/kg/l/fl oz) into canonical metric
        val factor = PortionRatioEngine.scaleFactorFromInput(
            inputAmount = amount,
            mode = inputMode,
            baseline = baseline,
            isImperial = false
        ) ?: return null to ""
        val displayed = PortionRatioEngine.displayAmount(
            scaleFactor = factor,
            mode = activeMode,
            baseline = baseline,
            isImperial = isImperial
        )
        return factor to PortionRatioEngine.formatQuantity(displayed)
    }

    private fun markAddRowError(rowId: String, message: String) {
        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == rowId) item.copy(loadState = ItemLoadState.Error(message)) else item
                }
            )
        }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    fun retryAnalysisWithContext(additionalContext: String) {
        val trimmedContext = additionalContext.trim()
        if (trimmedContext.isEmpty()) return

        val currentState = _uiState.value
        if (!currentState.canRetryWithContext || currentState.isRetryingAnalysis) return

        viewModelScope.launch {
            val keyPair = settingsRepository.getActiveApiKeyWithProvider()
            if (keyPair == null) {
                _uiState.update {
                    it.copy(bannerMessage = "No active OMADometer account or API key configured. Sign in or add a key in Settings.")
                }
                return@launch
            }
            val (provider, apiKey) = keyPair

            _uiState.update { it.copy(isRetryingAnalysis = true, bannerMessage = null) }

            val previousAiItems = currentState.items.filter { it.isAiScannedItem }
            val manualOrSavedItems = currentState.items.filterNot { it.isAiScannedItem }
            val allNotes = accumulatedContextNotes + trimmedContext
            val previousItemsSummary = if (previousAiItems.isEmpty()) {
                "None"
            } else {
                previousAiItems.joinToString(", ") { item ->
                    val qty = item.rawInputText.trim()
                    if (qty.isNotEmpty()) "${item.name} ($qty)" else item.name
                }
            }
            val retryNote = "Previous AI detection: [$previousItemsSummary]. " +
                "User correction / additional context: ${allNotes.joinToString(" | ")}. " +
                "Update, fix, or remove detected foods accordingly."

            try {
                val savedList = foodConversionRepository.getAllList()
                val savedContext = buildSavedFoodsContext(savedList)
                val viewMode = _uiState.value.portionViewMode
                val isImperial = _uiState.value.isImperial

                val newAiItems: List<EditableFoodItem>
                val newAiTitle: String

                if (route.mode == EditorLaunchMode.PHOTO_SCAN) {
                    val processed = cachedProcessedPhoto ?: throw IllegalStateException("Photo is no longer cached.")
                    val scanResult = foodAiClient.scanMealPhoto(
                        apiKey = apiKey,
                        jpegBase64 = processed.jpegBase64ForAi,
                        savedFoodsContext = savedContext.ifEmpty { null },
                        userNote = retryNote,
                        provider = provider
                    )
                    syncActiveKeyStatusFromAiResult(null, null)

                    newAiItems = scanResult.items.map { dto ->
                        val cached = foodConversionRepository.findConversion(dto.name)
                        val cachedBaseline = cached?.toBaseline()
                        val baseline = cachedBaseline ?: dto.toBaseline()
                        val scaleFactor = resolvePhotoItemScaleFactor(dto, cachedBaseline)
                        val displayAmount = PortionRatioEngine.displayAmount(
                            scaleFactor = scaleFactor,
                            mode = viewMode,
                            baseline = baseline,
                            isImperial = isImperial
                        )
                        EditableFoodItem(
                            id = UUID.randomUUID().toString(),
                            name = cached?.displayName ?: dto.name.trim(),
                            baseline = baseline,
                            scaleFactor = scaleFactor,
                            rawInputText = PortionRatioEngine.formatQuantity(displayAmount),
                            loadState = ItemLoadState.Ready,
                            fromSavedChart = cached != null,
                            isAiScannedItem = true
                        )
                    }
                    val newBaselinePairs = scanResult.items
                        .filter { foodConversionRepository.findConversion(it.name) == null }
                        .map { it.name to it.toBaseline() }
                    foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)
                    newAiTitle = scanResult.mealTitle.ifBlank { "Scanned Meal" }
                } else {
                    val originalText = route.initialFoodsText?.trim().orEmpty()
                    val retryPromptText = buildString {
                        append("Original food list: ")
                        append(originalText)
                        append("\n")
                        append(retryNote)
                        append("\nIf the correction specifies or changes a weight, volume, or count for any food, set explicit_amount, explicit_unit_kind, and explicit_unit to that exact amount.")
                    }
                    val batchResult = foodAiClient.analyzeTextMealList(
                        apiKey = apiKey,
                        rawFoodsText = retryPromptText,
                        savedFoodsContext = savedContext.ifEmpty { null },
                        provider = provider
                    )
                    syncActiveKeyStatusFromAiResult(null, null)

                    newAiItems = batchResult.items.map { dto ->
                        val cached = foodConversionRepository.findConversion(dto.name)
                        val baseline = cached?.toBaseline() ?: dto.toBaseline()
                        val explicit = dto.explicitAmount?.takeIf { it.isFinite() && it >= 0.0 }
                        val scaleFactor = if (explicit != null) {
                            val isDetailedInput = dto.explicitUnitKind.equals("detailed", ignoreCase = true)
                            if (isDetailedInput) {
                                val unitForExplicit = dto.explicitUnit?.takeIf { it.isNotBlank() } ?: dto.detailedUnit
                                val (canonicalExplicit, _) = UnitConverter.canonicalizeFoodDetailed(explicit, unitForExplicit)
                                PortionRatioEngine.scaleFactorFromInput(
                                    inputAmount = canonicalExplicit,
                                    mode = PortionViewMode.DETAILED,
                                    baseline = baseline,
                                    isImperial = false
                                )
                            } else {
                                PortionRatioEngine.scaleFactorFromInput(
                                    inputAmount = explicit,
                                    mode = PortionViewMode.FRIENDLY,
                                    baseline = baseline,
                                    isImperial = false
                                )
                            }
                        } else {
                            null
                        }
                        val rawInput = if (scaleFactor != null) {
                            val shown = PortionRatioEngine.displayAmount(
                                scaleFactor = scaleFactor,
                                mode = viewMode,
                                baseline = baseline,
                                isImperial = isImperial
                            )
                            PortionRatioEngine.formatQuantity(shown)
                        } else {
                            ""
                        }
                        EditableFoodItem(
                            id = UUID.randomUUID().toString(),
                            name = cached?.displayName ?: dto.name.trim(),
                            baseline = baseline,
                            scaleFactor = scaleFactor,
                            rawInputText = rawInput,
                            loadState = ItemLoadState.Ready,
                            fromSavedChart = cached != null,
                            isAiScannedItem = true
                        )
                    }
                    val newBaselinePairs = batchResult.items
                        .filter { foodConversionRepository.findConversion(it.name) == null }
                        .map { it.name to it.toBaseline() }
                    foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)
                    newAiTitle = batchResult.mealTitle.ifBlank { "Logged Meal" }
                }

                accumulatedContextNotes.add(trimmedContext)
                val previousAiTitle = lastAiMealTitle
                lastAiMealTitle = newAiTitle

                _uiState.update { state ->
                    val mergedItems = newAiItems + manualOrSavedItems
                    val shouldUpdateTitle = state.mealTitle.isBlank() ||
                        (previousAiTitle != null && state.mealTitle == previousAiTitle)
                    state.copy(
                        isRetryingAnalysis = false,
                        mealTitle = if (shouldUpdateTitle) newAiTitle else state.mealTitle,
                        items = mergedItems,
                        totals = PortionRatioEngine.sumMealTotals(mergedItems)
                    )
                }
            } catch (e: GeminiApiException) {
                syncActiveKeyStatusFromAiResult(e.kind, e.message)
                _uiState.update {
                    it.copy(
                        isRetryingAnalysis = false,
                        bannerMessage = e.message
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRetryingAnalysis = false,
                        bannerMessage = e.localizedMessage ?: "Failed to re-analyze meal."
                    )
                }
            }
        }
    }

    fun saveMeal() {
        val state = _uiState.value
        if (state.isSaving || state.isDeleting) return

        if (state.items.any { it.loadState is ItemLoadState.Loading }) {
            _uiState.update {
                it.copy(bannerMessage = "Please wait for loading food items to finish, or remove them.")
            }
            return
        }

        val readyItems = state.items.filter { item ->
            item.loadState is ItemLoadState.Ready &&
                item.baseline != null &&
                (item.scaleFactor ?: 0.0) > 0.0
        }

        if (readyItems.isEmpty()) {
            _uiState.update {
                it.copy(bannerMessage = "Enter a quantity greater than 0 for at least one food item.")
            }
            return
        }

        if (UnitConverter.isFutureLogDateTime(state.mealDate, state.minutesOfDay)) {
            _uiState.update {
                it.copy(bannerMessage = "Cannot log a meal in the future.")
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, bannerMessage = null) }

        viewModelScope.launch {
            try {
                val settings = settingsRepository.getCurrentSettings()
                val epochMs = existingTimestampEpochMs ?: System.currentTimeMillis()

                val resolvedTitle = state.mealTitle.trim().ifEmpty {
                    readyItems.take(3).joinToString(", ") { it.name }.ifEmpty { "Meal" }
                }

                val mealEntity = MealEntity(
                    id = state.mealId,
                    dateIso = state.mealDate.toString(),
                    timestampEpochMs = epochMs,
                    minutesOfDay = state.minutesOfDay,
                    title = resolvedTitle,
                    thumbnailPath = state.thumbnailPath,
                    sourceType = state.sourceType
                )

                val itemEntities = readyItems.mapIndexed { index, item ->
                    val baseline = UnitConverter.canonicalizeFoodBaseline(item.baseline!!)
                    MealItemEntity(
                        id = item.id,
                        mealId = state.mealId,
                        sortOrder = index,
                        name = item.name,
                        friendlyUnit = baseline.friendlyUnit,
                        baselineFriendlyAmount = baseline.friendlyAmount,
                        detailedUnit = baseline.detailedUnit,
                        baselineDetailedAmount = baseline.detailedAmount,
                        baselineCalories = baseline.calories,
                        baselineProteinGrams = baseline.proteinGrams,
                        baselineCarbsGrams = baseline.carbsGrams,
                        baselineFatGrams = baseline.fatGrams,
                        scaleFactor = item.scaleFactor!!
                    )
                }

                mealRepository.saveMeal(
                    meal = mealEntity,
                    items = itemEntities,
                    fallbackSchedule = settings.omadSchedule,
                    fallbackTargets = settings.targets
                )

                cachedProcessedPhoto = null
                accumulatedContextNotes.clear()
                _uiState.update { it.copy(isSaving = false, canRetryWithContext = false, completedAndExit = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        bannerMessage = e.localizedMessage ?: "Could not save meal."
                    )
                }
            }
        }
    }

    fun deleteMeal() {
        val state = _uiState.value
        if (!state.isExistingMeal || state.isDeleting || state.isSaving) return
        _uiState.update { it.copy(isDeleting = true) }
        viewModelScope.launch {
            try {
                mealRepository.deleteMeal(state.mealId)
                _uiState.update { it.copy(isDeleting = false, completedAndExit = true) }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDeleting = false,
                        bannerMessage = e.localizedMessage ?: "Failed to delete meal."
                    )
                }
            }
        }
    }

    companion object {
        internal fun resolvePhotoItemScaleFactor(
            dto: com.omadometer.app.data.remote.AiFoodRatioDto,
            cachedBaseline: FoodBaseline?
        ): Double {
            if (cachedBaseline == null) return 1.0
            val dtoBaseline = dto.toBaseline()
            val cachedCanon = UnitConverter.canonicalizeFoodBaseline(cachedBaseline)

            if (cachedCanon.detailedAmount > 0.0 && dtoBaseline.detailedAmount > 0.0) {
                val dtoUnit = dtoBaseline.detailedUnit.trim().lowercase()
                val cachedUnit = cachedCanon.detailedUnit.trim().lowercase()
                val dtoInCachedUnit = when {
                    dtoUnit == cachedUnit -> dtoBaseline.detailedAmount
                    dtoUnit == "g" && cachedUnit == "mg" -> dtoBaseline.detailedAmount * 1000.0
                    dtoUnit == "mg" && cachedUnit == "g" -> dtoBaseline.detailedAmount / 1000.0
                    else -> null
                }
                if (dtoInCachedUnit != null && dtoInCachedUnit > 0.0 && dtoInCachedUnit.isFinite()) {
                    return (dtoInCachedUnit / cachedCanon.detailedAmount).coerceAtLeast(0.001)
                }
            }

            if (cachedCanon.friendlyAmount > 0.0 &&
                dtoBaseline.friendlyAmount > 0.0 &&
                dtoBaseline.friendlyUnit.trim().equals(cachedCanon.friendlyUnit.trim(), ignoreCase = true)
            ) {
                return (dtoBaseline.friendlyAmount / cachedCanon.friendlyAmount).coerceAtLeast(0.001)
            }

            return 1.0
        }
    }

    class Factory(
        private val route: MealEditorRoute,
        private val mealRepository: MealRepository,
        private val foodConversionRepository: FoodConversionStore,
        private val settingsRepository: SettingsRepository,
        private val foodAiClient: FoodAiClient,
        private val imageStorageHelper: ImageStorageHelper
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MealEditorViewModel(
                route = route,
                mealRepository = mealRepository,
                foodConversionRepository = foodConversionRepository,
                settingsRepository = settingsRepository,
                foodAiClient = foodAiClient,
                imageStorageHelper = imageStorageHelper
            ) as T
        }
    }
}