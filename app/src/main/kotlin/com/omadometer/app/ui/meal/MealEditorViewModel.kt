package com.omadometer.app.ui.meal

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.omadometer.app.EditorLaunchMode
import com.omadometer.app.MealEditorRoute
import com.omadometer.app.R
import com.omadometer.app.data.local.MealEntity
import com.omadometer.app.data.local.MealItemEntity
import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.data.repository.FoodConversionStore
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.data.repository.toBaseline
import com.omadometer.app.domain.logic.PortionRatioEngine
import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiAccessMode
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.DateFormatPreference
import com.omadometer.app.domain.model.EditableFoodItem
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.ItemLoadState
import com.omadometer.app.domain.model.NutritionTotals
import com.omadometer.app.domain.model.PortionViewMode
import com.omadometer.app.domain.model.TimeFormatPreference
import com.omadometer.app.util.AiErrorLocalizer
import com.omadometer.app.util.AppLocaleHelper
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
    private val foodTranslationRepository: FoodTranslationRepository,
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
    private val pendingBatchInputs = mutableMapOf<String, String>()

    private data class MealEditSnapshot(
        val title: String,
        val date: LocalDate,
        val minutesOfDay: Int,
        val itemsSignature: List<List<Any?>>
    )

    private var initialExistingSnapshot: MealEditSnapshot? = null

    private fun snapshotOf(state: MealEditorUiState): MealEditSnapshot = MealEditSnapshot(
        title = state.mealTitle,
        date = state.mealDate,
        minutesOfDay = state.minutesOfDay,
        itemsSignature = state.items.map { item ->
            listOf(item.id, item.name, item.scaleFactor, item.baseline)
        }
    )

    fun hasUnsavedChanges(state: MealEditorUiState): Boolean {
        return if (!state.isExistingMeal) {
            true
        } else {
            state.initialLoadState is InitialLoadState.Ready &&
                (snapshotOf(state) != initialExistingSnapshot || state.addFoodInput.isNotBlank())
        }
    }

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

    private suspend fun activeEffectiveLanguage(): AppLanguage =
        settingsRepository.getCurrentSettings().languagePreference.resolveEffective(AppLocaleHelper.systemLocale())

    private fun buildSavedFoodsContext(
        saved: List<SavedFoodConversionEntity>,
        translations: Map<String, String>,
        effectiveLanguage: AppLanguage
    ): String {
        return saved.joinToString("\n") {
            val localizedPart = if (effectiveLanguage != AppLanguage.EN) {
                val locName = FoodTranslationRepository.localize(it.displayName, translations)
                val locUnit = FoodTranslationRepository.localize(it.friendlyUnit, translations)
                val nameHint = if (locName != it.displayName) " [${effectiveLanguage.englishName}: $locName]" else ""
                val unitHint = if (locUnit != it.friendlyUnit) " [$locUnit]" else ""
                "${it.displayName}$nameHint: ${PortionRatioEngine.formatQuantity(it.baselineFriendlyAmount)} ${it.friendlyUnit}$unitHint"
            } else {
                "${it.displayName}: ${PortionRatioEngine.formatQuantity(it.baselineFriendlyAmount)} ${it.friendlyUnit}"
            }
            "$localizedPart = ${PortionRatioEngine.formatQuantity(it.baselineDetailedAmount)} ${it.detailedUnit}, ${PortionRatioEngine.formatCalories(it.baselineCalories)} kcal (P:${PortionRatioEngine.formatMacro(it.baselineProteinGrams)}g, C:${PortionRatioEngine.formatMacro(it.baselineCarbsGrams)}g, F:${PortionRatioEngine.formatMacro(it.baselineFatGrams)}g)"
        }
    }

    private suspend fun persistLocalizedPairs(
        effectiveLanguage: AppLanguage,
        pairs: List<Pair<String, String?>>
    ) {
        if (effectiveLanguage == AppLanguage.EN || pairs.isEmpty()) return
        val map = LinkedHashMap<String, String>()
        for ((eng, loc) in pairs) {
            val k = FoodTranslationRepository.canonicalKey(eng)
            val v = loc?.let { FoodTranslationRepository.canonicalKey(it) }.orEmpty()
            if (k.isNotEmpty() && v.isNotEmpty()) {
                map[k] = v
            }
        }
        if (map.isNotEmpty()) {
            foodTranslationRepository.saveTranslations(effectiveLanguage, map)
        }
    }

    private fun localizeItemFields(
        canonicalEnglishName: String,
        canonicalBaseline: FoodBaseline,
        nameLocalized: String?,
        friendlyUnitLocalized: String?,
        translations: Map<String, String>,
        effectiveLanguage: AppLanguage
    ): Pair<String, FoodBaseline> {
        if (effectiveLanguage == AppLanguage.EN) {
            return canonicalEnglishName to canonicalBaseline
        }
        val dispName = FoodTranslationRepository.localize(canonicalEnglishName, translations)
            .takeIf { it != FoodTranslationRepository.canonicalKey(canonicalEnglishName) }
            ?: nameLocalized?.trim()?.takeIf { it.isNotEmpty() }
            ?: canonicalEnglishName
        val dispFriendlyUnit = FoodTranslationRepository.localize(canonicalBaseline.friendlyUnit, translations)
            .takeIf { it != FoodTranslationRepository.canonicalKey(canonicalBaseline.friendlyUnit) }
            ?: friendlyUnitLocalized?.trim()?.takeIf { it.isNotEmpty() }
            ?: canonicalBaseline.friendlyUnit
        return dispName to canonicalBaseline.copy(friendlyUnit = dispFriendlyUnit)
    }

    private fun str(resId: Int, vararg formatArgs: Any): String {
        val ctx = settingsRepository.currentLocalizedContext()
        return if (formatArgs.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *formatArgs)
    }

    private suspend fun localizeAiError(e: GeminiApiException): String {
        val isBuiltIn = settingsRepository.getCurrentSettings().aiAccessMode == AiAccessMode.BUILT_IN
        return AiErrorLocalizer.localizeException(
            context = settingsRepository.currentLocalizedContext(),
            error = e,
            isBuiltInMode = isBuiltIn
        )
    }

    private suspend fun syncActiveKeyStatusFromAiResult(kind: GeminiErrorKind?, message: String?) {
        val currentSettings = settingsRepository.getCurrentSettings()
        if (currentSettings.aiAccessMode == AiAccessMode.BUILT_IN) {
            when (kind) {
                null -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.VALID,
                    message = str(R.string.vm_account_verified)
                )
                GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.INVALID,
                    message = message ?: str(R.string.vm_invalid_credentials)
                )
                GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateBuiltInAiStatus(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = message ?: str(R.string.vm_daily_fair_use_reached)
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
                message = str(R.string.vm_key_valid_working)
            )
            GeminiErrorKind.UNAUTHORIZED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.INVALID,
                message = message ?: str(R.string.vm_key_rejected)
            )
            GeminiErrorKind.RATE_LIMITED -> settingsRepository.updateApiKeyStatus(
                id = activeId,
                status = ApiKeyValidationStatus.RATE_LIMITED,
                message = message ?: str(R.string.vm_rate_limit_reached)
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
                        message = str(R.string.meal_error_missing_id),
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
                        message = str(R.string.meal_error_not_found),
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
            val updated = state.copy(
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
            initialExistingSnapshot = snapshotOf(updated)
            updated
        }
    }

    private suspend fun runPhotoScan(viewMode: PortionViewMode, isImperial: Boolean) {
        val uriString = route.pendingPhotoUri
        if (uriString.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = str(R.string.meal_error_no_photo),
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
                        message = str(R.string.meal_error_read_photo, e.localizedMessage ?: str(R.string.meal_error_unknown)),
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
                        message = str(R.string.meal_error_no_ai_retry),
                        canOpenSettings = true
                    )
                )
            }
            return
        }
        val (provider, apiKey) = keyPair

        try {
            val effectiveLang = activeEffectiveLanguage()
            val savedList = foodConversionRepository.getAllList()
            val existingTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val savedContext = buildSavedFoodsContext(savedList, existingTranslations, effectiveLang)

            val scanResult = foodAiClient.scanMealPhoto(
                apiKey = apiKey,
                jpegBase64 = processed.jpegBase64ForAi,
                savedFoodsContext = savedContext.ifEmpty { null },
                userNote = route.photoNote,
                provider = provider,
                targetLanguage = effectiveLang
            )
            syncActiveKeyStatusFromAiResult(null, null)

            if (effectiveLang != AppLanguage.EN) {
                val newPairs = buildList {
                    scanResult.items.forEach { dto ->
                        val base = dto.toBaseline()
                        add(dto.name to dto.nameLocalized)
                        add(base.friendlyUnit to dto.friendlyUnitLocalized)
                    }
                }
                persistLocalizedPairs(effectiveLang, newPairs)
            }
            val updatedTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)

            val editableItems = scanResult.items.map { dto ->
                val cached = foodConversionRepository.findConversion(dto.name)
                val cachedBaseline = cached?.toBaseline()
                val rawBaseline = cachedBaseline ?: dto.toBaseline()
                val scaleFactor = resolvePhotoItemScaleFactor(dto, cachedBaseline)
                val canonicalName = cached?.displayName ?: dto.name.trim()
                val (localizedName, localizedBaseline) = localizeItemFields(
                    canonicalEnglishName = canonicalName,
                    canonicalBaseline = rawBaseline,
                    nameLocalized = dto.nameLocalized,
                    friendlyUnitLocalized = dto.friendlyUnitLocalized,
                    translations = updatedTranslations,
                    effectiveLanguage = effectiveLang
                )
                val displayAmount = PortionRatioEngine.displayAmount(
                    scaleFactor = scaleFactor,
                    mode = viewMode,
                    baseline = localizedBaseline,
                    isImperial = isImperial
                )
                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = localizedName,
                    baseline = localizedBaseline,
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

            val aiTitle = scanResult.mealTitle.ifBlank { str(R.string.default_scanned_meal_title) }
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
            val localizedMsg = localizeAiError(e)
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = localizedMsg,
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
                        message = e.localizedMessage ?: str(R.string.meal_error_analyze_photo),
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
            val effectiveLang = activeEffectiveLanguage()
            val translations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val preSelectedItems = preSelected.mapNotNull { foodName ->
                val cached = foodConversionRepository.findConversion(foodName) ?: return@mapNotNull null
                val (localizedName, localizedBaseline) = localizeItemFields(
                    canonicalEnglishName = cached.displayName,
                    canonicalBaseline = cached.toBaseline(),
                    nameLocalized = null,
                    friendlyUnitLocalized = null,
                    translations = translations,
                    effectiveLanguage = effectiveLang
                )
                val (defaultFactor, defaultRawText) = defaultOneFriendlyUnit(
                    baseline = localizedBaseline,
                    activeMode = viewMode,
                    isImperial = isImperial
                )
                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = localizedName,
                    baseline = localizedBaseline,
                    scaleFactor = defaultFactor,
                    rawInputText = defaultRawText,
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = true
                )
            }

            _uiState.update { state ->
                state.copy(
                    initialLoadState = InitialLoadState.Ready,
                    mealTitle = str(R.string.default_logged_meal_title),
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
                        message = str(R.string.meal_error_no_foods_selected),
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
                        message = str(R.string.meal_error_no_ai_retry),
                        canOpenSettings = true
                    )
                )
            }
            return
        }
        val (provider, apiKey) = keyPair

        try {
            val effectiveLang = activeEffectiveLanguage()
            val savedList = foodConversionRepository.getAllList()
            val existingTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val savedContext = buildSavedFoodsContext(savedList, existingTranslations, effectiveLang)

            val batchResult = foodAiClient.analyzeTextMealList(
                apiKey = apiKey,
                rawFoodsText = rawFoodsText,
                savedFoodsContext = savedContext.ifEmpty { null },
                provider = provider,
                targetLanguage = effectiveLang
            )
            syncActiveKeyStatusFromAiResult(null, null)

            if (effectiveLang != AppLanguage.EN) {
                val newPairs = buildList {
                    batchResult.items.forEach { dto ->
                        val base = dto.toBaseline()
                        add(dto.name to dto.nameLocalized)
                        add(base.friendlyUnit to dto.friendlyUnitLocalized)
                    }
                }
                persistLocalizedPairs(effectiveLang, newPairs)
            }
            val updatedTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)

            val (aiEditableItems, matchedCanonicalNames) = mapTextBatchDtosToEditableItems(
                dtos = batchResult.items,
                viewMode = viewMode,
                isImperial = isImperial,
                updatedTranslations = updatedTranslations,
                effectiveLang = effectiveLang,
                markAsAiScanned = true
            )

            val preSelectedItems = preSelected
                .filter { foodName ->
                    val cached = foodConversionRepository.findConversion(foodName)
                    val localizedMatchName = cached?.let {
                        FoodTranslationRepository.localize(it.displayName, updatedTranslations)
                    }
                    foodName.lowercase() !in matchedCanonicalNames &&
                        aiEditableItems.none {
                            it.name.equals(foodName, ignoreCase = true) ||
                                (localizedMatchName != null && it.name.equals(localizedMatchName, ignoreCase = true))
                        }
                }
                .mapNotNull { foodName ->
                    val cached = foodConversionRepository.findConversion(foodName) ?: return@mapNotNull null
                    val (localizedName, localizedBaseline) = localizeItemFields(
                        canonicalEnglishName = cached.displayName,
                        canonicalBaseline = cached.toBaseline(),
                        nameLocalized = null,
                        friendlyUnitLocalized = null,
                        translations = updatedTranslations,
                        effectiveLanguage = effectiveLang
                    )
                    val (defaultFactor, defaultRawText) = defaultOneFriendlyUnit(
                        baseline = localizedBaseline,
                        activeMode = viewMode,
                        isImperial = isImperial
                    )
                    EditableFoodItem(
                        id = UUID.randomUUID().toString(),
                        name = localizedName,
                        baseline = localizedBaseline,
                        scaleFactor = defaultFactor,
                        rawInputText = defaultRawText,
                        loadState = ItemLoadState.Ready,
                        fromSavedChart = true
                    )
                }

            val newBaselinePairs = batchResult.items
                .filter { foodConversionRepository.findConversion(it.name) == null }
                .map { it.name to it.toBaseline() }
            foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)

            val combinedItems = preSelectedItems + aiEditableItems
            val aiTitle = batchResult.mealTitle.ifBlank { str(R.string.default_logged_meal_title) }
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
            val localizedMsg = localizeAiError(e)
            _uiState.update {
                it.copy(
                    initialLoadState = InitialLoadState.Error(
                        message = localizedMsg,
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
                        message = e.localizedMessage ?: str(R.string.meal_error_analyze_foods),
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
        pendingBatchInputs.remove(itemId)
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

    fun addSavedFoods(foodNames: List<String>) {
        if (foodNames.isEmpty()) return
        viewModelScope.launch {
            val effectiveLang = activeEffectiveLanguage()
            val translations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val current = _uiState.value
            val viewMode = current.portionViewMode
            val isImperial = current.isImperial

            val newItems = foodNames.mapNotNull { foodName ->
                val cached = foodConversionRepository.findConversion(foodName) ?: return@mapNotNull null
                val (localizedName, localizedBaseline) = localizeItemFields(
                    canonicalEnglishName = cached.displayName,
                    canonicalBaseline = cached.toBaseline(),
                    nameLocalized = null,
                    friendlyUnitLocalized = null,
                    translations = translations,
                    effectiveLanguage = effectiveLang
                )
                val (defaultFactor, defaultRawText) = defaultOneFriendlyUnit(
                    baseline = localizedBaseline,
                    activeMode = viewMode,
                    isImperial = isImperial
                )
                EditableFoodItem(
                    id = UUID.randomUUID().toString(),
                    name = localizedName,
                    baseline = localizedBaseline,
                    scaleFactor = defaultFactor,
                    rawInputText = defaultRawText,
                    loadState = ItemLoadState.Ready,
                    fromSavedChart = true,
                    isAiScannedItem = false
                )
            }

            if (newItems.isNotEmpty()) {
                _uiState.update { state ->
                    val updated = state.items + newItems
                    state.copy(
                        items = updated,
                        totals = PortionRatioEngine.sumMealTotals(updated),
                        scrollToItemId = newItems.first().id
                    )
                }
            }
        }
    }

    fun submitAddFood() {
        val rawInput = _uiState.value.addFoodInput.trim()
        if (rawInput.isEmpty()) return

        _uiState.update { it.copy(addFoodInput = "") }

        val pendingId = UUID.randomUUID().toString()
        pendingBatchInputs[pendingId] = rawInput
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

        viewModelScope.launch {
            fetchAndPopulateAddBatch(pendingId, rawInput)
        }
    }

    fun retryAddItem(itemId: String) {
        val target = _uiState.value.items.firstOrNull { it.id == itemId } ?: return
        val rawInput = pendingBatchInputs[itemId] ?: target.name
        pendingBatchInputs[itemId] = rawInput

        _uiState.update { state ->
            state.copy(
                items = state.items.map { item ->
                    if (item.id == itemId) item.copy(loadState = ItemLoadState.Loading) else item
                }
            )
        }
        viewModelScope.launch {
            fetchAndPopulateAddBatch(itemId, rawInput)
        }
    }

    private suspend fun mapTextBatchDtosToEditableItems(
        dtos: List<com.omadometer.app.data.remote.TextBatchFoodDto>,
        viewMode: PortionViewMode,
        isImperial: Boolean,
        updatedTranslations: Map<String, String>,
        effectiveLang: AppLanguage,
        markAsAiScanned: Boolean
    ): Pair<List<EditableFoodItem>, Set<String>> {
        val matchedCanonicalNames = mutableSetOf<String>()
        val items = dtos.map { dto ->
            val cached = foodConversionRepository.findConversion(dto.name)
            cached?.displayName?.let { matchedCanonicalNames += it.lowercase() }
            val rawBaseline = cached?.toBaseline() ?: dto.toBaseline()
            val explicitScaleFactor = resolveTextBatchScaleFactor(dto, rawBaseline)
            val canonicalName = cached?.displayName ?: dto.name.trim()
            val (localizedName, localizedBaseline) = localizeItemFields(
                canonicalEnglishName = canonicalName,
                canonicalBaseline = rawBaseline,
                nameLocalized = dto.nameLocalized,
                friendlyUnitLocalized = dto.friendlyUnitLocalized,
                translations = updatedTranslations,
                effectiveLanguage = effectiveLang
            )
            val (scaleFactor, rawInput) = if (explicitScaleFactor != null) {
                val shown = PortionRatioEngine.displayAmount(
                    scaleFactor = explicitScaleFactor,
                    mode = viewMode,
                    baseline = localizedBaseline,
                    isImperial = isImperial
                )
                explicitScaleFactor to PortionRatioEngine.formatQuantity(shown)
            } else {
                defaultOneFriendlyUnit(
                    baseline = localizedBaseline,
                    activeMode = viewMode,
                    isImperial = isImperial
                )
            }

            EditableFoodItem(
                id = UUID.randomUUID().toString(),
                name = localizedName,
                baseline = localizedBaseline,
                scaleFactor = scaleFactor,
                rawInputText = rawInput,
                loadState = ItemLoadState.Ready,
                fromSavedChart = cached != null,
                isAiScannedItem = markAsAiScanned
            )
        }
        return items to matchedCanonicalNames
    }

    private suspend fun fetchAndPopulateAddBatch(rowId: String, rawInput: String) {
        val keyPair = settingsRepository.getActiveApiKeyWithProvider()
        if (keyPair == null) {
            markAddRowError(rowId, str(R.string.meal_error_no_ai_short))
            return
        }
        val (provider, apiKey) = keyPair

        try {
            val effectiveLang = activeEffectiveLanguage()
            val savedList = foodConversionRepository.getAllList()
            val existingTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val savedContext = buildSavedFoodsContext(savedList, existingTranslations, effectiveLang)

            val batchResult = foodAiClient.analyzeTextMealList(
                apiKey = apiKey,
                rawFoodsText = rawInput,
                savedFoodsContext = savedContext.ifEmpty { null },
                provider = provider,
                targetLanguage = effectiveLang
            )
            syncActiveKeyStatusFromAiResult(null, null)

            if (batchResult.items.isEmpty()) {
                markAddRowError(rowId, str(R.string.meal_error_analyze_foods))
                return
            }

            if (effectiveLang != AppLanguage.EN) {
                val newPairs = buildList {
                    batchResult.items.forEach { dto ->
                        val base = dto.toBaseline()
                        add(dto.name to dto.nameLocalized)
                        add(base.friendlyUnit to dto.friendlyUnitLocalized)
                    }
                }
                persistLocalizedPairs(effectiveLang, newPairs)
            }
            val updatedTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
            val current = _uiState.value

            val (newItems, _) = mapTextBatchDtosToEditableItems(
                dtos = batchResult.items,
                viewMode = current.portionViewMode,
                isImperial = current.isImperial,
                updatedTranslations = updatedTranslations,
                effectiveLang = effectiveLang,
                markAsAiScanned = false
            )

            val newBaselinePairs = batchResult.items
                .filter { foodConversionRepository.findConversion(it.name) == null }
                .map { it.name to it.toBaseline() }
            foodConversionRepository.saveNewFromInitialAi(newBaselinePairs)

            pendingBatchInputs.remove(rowId)
            _uiState.update { state ->
                val replaced = replacePendingRowWithItems(state.items, rowId, newItems)
                    ?: return@update state
                state.copy(
                    items = replaced,
                    totals = PortionRatioEngine.sumMealTotals(replaced)
                )
            }
        } catch (e: GeminiApiException) {
            syncActiveKeyStatusFromAiResult(e.kind, e.message)
            markAddRowError(rowId, localizeAiError(e))
        } catch (e: Exception) {
            markAddRowError(rowId, e.localizedMessage ?: str(R.string.meal_error_analyze_foods))
        }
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
                    it.copy(bannerMessage = str(R.string.meal_error_no_ai))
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
                val effectiveLang = activeEffectiveLanguage()
                val savedList = foodConversionRepository.getAllList()
                val existingTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)
                val savedContext = buildSavedFoodsContext(savedList, existingTranslations, effectiveLang)
                val viewMode = _uiState.value.portionViewMode
                val isImperial = _uiState.value.isImperial

                val newAiItems: List<EditableFoodItem>
                val newAiTitle: String

                if (route.mode == EditorLaunchMode.PHOTO_SCAN) {
                    val processed = cachedProcessedPhoto ?: throw IllegalStateException(str(R.string.meal_error_photo_cache))
                    val scanResult = foodAiClient.scanMealPhoto(
                        apiKey = apiKey,
                        jpegBase64 = processed.jpegBase64ForAi,
                        savedFoodsContext = savedContext.ifEmpty { null },
                        userNote = retryNote,
                        provider = provider,
                        targetLanguage = effectiveLang
                    )
                    syncActiveKeyStatusFromAiResult(null, null)

                    if (effectiveLang != AppLanguage.EN) {
                        val pairs = buildList {
                            scanResult.items.forEach { dto ->
                                val base = dto.toBaseline()
                                add(dto.name to dto.nameLocalized)
                                add(base.friendlyUnit to dto.friendlyUnitLocalized)
                            }
                        }
                        persistLocalizedPairs(effectiveLang, pairs)
                    }
                    val updatedTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)

                    newAiItems = scanResult.items.map { dto ->
                        val cached = foodConversionRepository.findConversion(dto.name)
                        val cachedBaseline = cached?.toBaseline()
                        val rawBaseline = cachedBaseline ?: dto.toBaseline()
                        val scaleFactor = resolvePhotoItemScaleFactor(dto, cachedBaseline)
                        val canonicalName = cached?.displayName ?: dto.name.trim()
                        val (localizedName, localizedBaseline) = localizeItemFields(
                            canonicalEnglishName = canonicalName,
                            canonicalBaseline = rawBaseline,
                            nameLocalized = dto.nameLocalized,
                            friendlyUnitLocalized = dto.friendlyUnitLocalized,
                            translations = updatedTranslations,
                            effectiveLanguage = effectiveLang
                        )
                        val displayAmount = PortionRatioEngine.displayAmount(
                            scaleFactor = scaleFactor,
                            mode = viewMode,
                            baseline = localizedBaseline,
                            isImperial = isImperial
                        )
                        EditableFoodItem(
                            id = UUID.randomUUID().toString(),
                            name = localizedName,
                            baseline = localizedBaseline,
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
                    newAiTitle = scanResult.mealTitle.ifBlank { str(R.string.default_scanned_meal_title) }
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
                        provider = provider,
                        targetLanguage = effectiveLang
                    )
                    syncActiveKeyStatusFromAiResult(null, null)

                    if (effectiveLang != AppLanguage.EN) {
                        val pairs = buildList {
                            batchResult.items.forEach { dto ->
                                val base = dto.toBaseline()
                                add(dto.name to dto.nameLocalized)
                                add(base.friendlyUnit to dto.friendlyUnitLocalized)
                            }
                        }
                        persistLocalizedPairs(effectiveLang, pairs)
                    }
                    val updatedTranslations = foodTranslationRepository.getTranslationsMap(effectiveLang)

                    newAiItems = batchResult.items.map { dto ->
                        val cached = foodConversionRepository.findConversion(dto.name)
                        val rawBaseline = cached?.toBaseline() ?: dto.toBaseline()
                        val explicit = dto.explicitAmount?.takeIf { it.isFinite() && it > 0.0 }
                        val explicitScaleFactor = if (explicit != null) {
                            val isDetailedInput = dto.explicitUnitKind.equals("detailed", ignoreCase = true)
                            if (isDetailedInput) {
                                val unitForExplicit = dto.explicitUnit?.takeIf { it.isNotBlank() } ?: dto.detailedUnit
                                val (canonicalExplicit, _) = UnitConverter.canonicalizeFoodDetailed(explicit, unitForExplicit)
                                PortionRatioEngine.scaleFactorFromInput(
                                    inputAmount = canonicalExplicit,
                                    mode = PortionViewMode.DETAILED,
                                    baseline = rawBaseline,
                                    isImperial = false
                                )
                            } else {
                                PortionRatioEngine.scaleFactorFromInput(
                                    inputAmount = explicit,
                                    mode = PortionViewMode.FRIENDLY,
                                    baseline = rawBaseline,
                                    isImperial = false
                                )
                            }
                        } else {
                            null
                        }?.takeIf { it.isFinite() && it > 0.0 }
                        val canonicalName = cached?.displayName ?: dto.name.trim()
                        val (localizedName, localizedBaseline) = localizeItemFields(
                            canonicalEnglishName = canonicalName,
                            canonicalBaseline = rawBaseline,
                            nameLocalized = dto.nameLocalized,
                            friendlyUnitLocalized = dto.friendlyUnitLocalized,
                            translations = updatedTranslations,
                            effectiveLanguage = effectiveLang
                        )
                        val (scaleFactor, rawInput) = if (explicitScaleFactor != null) {
                            val shown = PortionRatioEngine.displayAmount(
                                scaleFactor = explicitScaleFactor,
                                mode = viewMode,
                                baseline = localizedBaseline,
                                isImperial = isImperial
                            )
                            explicitScaleFactor to PortionRatioEngine.formatQuantity(shown)
                        } else {
                            defaultOneFriendlyUnit(
                                baseline = localizedBaseline,
                                activeMode = viewMode,
                                isImperial = isImperial
                            )
                        }
                        EditableFoodItem(
                            id = UUID.randomUUID().toString(),
                            name = localizedName,
                            baseline = localizedBaseline,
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
                    newAiTitle = batchResult.mealTitle.ifBlank { str(R.string.default_logged_meal_title) }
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
                val localizedMsg = localizeAiError(e)
                _uiState.update {
                    it.copy(
                        isRetryingAnalysis = false,
                        bannerMessage = localizedMsg
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isRetryingAnalysis = false,
                        bannerMessage = e.localizedMessage ?: str(R.string.meal_error_reanalyze)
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
                it.copy(bannerMessage = str(R.string.meal_error_wait_loading))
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
                it.copy(bannerMessage = str(R.string.meal_error_enter_qty))
            }
            return
        }

        if (UnitConverter.isFutureLogDateTime(state.mealDate, state.minutesOfDay)) {
            _uiState.update {
                it.copy(bannerMessage = str(R.string.meal_error_future))
            }
            return
        }

        _uiState.update { it.copy(isSaving = true, bannerMessage = null) }

        viewModelScope.launch {
            try {
                val settings = settingsRepository.getCurrentSettings()
                val epochMs = existingTimestampEpochMs ?: System.currentTimeMillis()

                val resolvedTitle = state.mealTitle.trim().ifEmpty {
                    readyItems.take(3).joinToString(", ") { it.name }.ifEmpty { str(R.string.default_meal_title) }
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
                        bannerMessage = e.localizedMessage ?: str(R.string.meal_error_save)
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
                        bannerMessage = e.localizedMessage ?: str(R.string.meal_error_delete)
                    )
                }
            }
        }
    }

    companion object {
        internal fun resolveTextBatchScaleFactor(
            dto: com.omadometer.app.data.remote.TextBatchFoodDto,
            rawBaseline: FoodBaseline
        ): Double? {
            val explicit = dto.explicitAmount?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            val factor = if (dto.explicitUnitKind.equals("detailed", ignoreCase = true)) {
                val unitForExplicit = dto.explicitUnit?.takeIf { it.isNotBlank() } ?: dto.detailedUnit
                val (canonicalExplicit, _) = UnitConverter.canonicalizeFoodDetailed(explicit, unitForExplicit)
                PortionRatioEngine.scaleFactorFromInput(
                    inputAmount = canonicalExplicit,
                    mode = PortionViewMode.DETAILED,
                    baseline = rawBaseline,
                    isImperial = false
                )
            } else {
                PortionRatioEngine.scaleFactorFromInput(
                    inputAmount = explicit,
                    mode = PortionViewMode.FRIENDLY,
                    baseline = rawBaseline,
                    isImperial = false
                )
            }
            return factor?.takeIf { it.isFinite() && it > 0.0 }
        }

        internal fun replacePendingRowWithItems(
            currentItems: List<EditableFoodItem>,
            pendingRowId: String,
            replacementItems: List<EditableFoodItem>
        ): List<EditableFoodItem>? {
            if (currentItems.none { it.id == pendingRowId }) return null
            return currentItems.flatMap { item ->
                if (item.id == pendingRowId) replacementItems else listOf(item)
            }
        }

        internal fun defaultOneFriendlyUnit(
            baseline: FoodBaseline,
            activeMode: PortionViewMode,
            isImperial: Boolean
        ): Pair<Double, String> {
            val factor = PortionRatioEngine.scaleFactorFromInput(
                inputAmount = 1.0,
                mode = PortionViewMode.FRIENDLY,
                baseline = baseline,
                isImperial = false
            )?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val displayed = PortionRatioEngine.displayAmount(
                scaleFactor = factor,
                mode = activeMode,
                baseline = baseline,
                isImperial = isImperial
            )
            return factor to PortionRatioEngine.formatQuantity(displayed)
        }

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
        private val foodTranslationRepository: FoodTranslationRepository,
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
                foodTranslationRepository = foodTranslationRepository,
                settingsRepository = settingsRepository,
                foodAiClient = foodAiClient,
                imageStorageHelper = imageStorageHelper
            ) as T
        }
    }
}