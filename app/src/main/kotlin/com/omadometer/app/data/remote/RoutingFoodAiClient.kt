package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex

class RoutingFoodAiClient(
    private val geminiClient: FoodAiClient = GeminiInteractionsClient(),
    private val claudeClient: FoodAiClient = ClaudeFoodClient(),
    private val openAiClient: FoodAiClient = OpenAiFoodClient(),
    private val builtInClient: FoodAiClient = CloudProxyFoodAiClient()
) : FoodAiClient {

    private fun delegateFor(provider: AiProvider): FoodAiClient = when (provider) {
        AiProvider.GEMINI -> geminiClient
        AiProvider.CLAUDE -> claudeClient
        AiProvider.OPENAI -> openAiClient
        AiProvider.BUILT_IN -> builtInClient
    }

    override suspend fun validateApiKey(
        apiKey: String,
        provider: AiProvider
    ): ApiKeyCheckResult = delegateFor(provider).validateApiKey(apiKey, provider)

    override suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        savedFoodsContext: String?,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): PhotoMealScanDto = delegateFor(provider).scanMealPhoto(
        apiKey = apiKey,
        jpegBase64 = jpegBase64,
        mimeType = mimeType,
        savedFoodsContext = savedFoodsContext,
        userNote = userNote,
        provider = provider,
        targetLanguage = targetLanguage
    )

    override suspend fun scanSavedFoodsFromPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        mode: SavedFoodScanMode,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto = delegateFor(provider).scanSavedFoodsFromPhoto(
        apiKey = apiKey,
        jpegBase64 = jpegBase64,
        mimeType = mimeType,
        mode = mode,
        userNote = userNote,
        provider = provider,
        targetLanguage = targetLanguage
    )

    override suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto = delegateFor(provider).scanSavedFoodsFromText(
        apiKey = apiKey,
        rawFoodsText = rawFoodsText,
        mode = mode,
        provider = provider,
        targetLanguage = targetLanguage
    )

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto = delegateFor(provider).analyzeTextMealList(
        apiKey = apiKey,
        rawFoodsText = rawFoodsText,
        savedFoodsContext = savedFoodsContext,
        provider = provider,
        targetLanguage = targetLanguage
    )

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto = delegateFor(provider).fetchSingleFoodRatio(
        apiKey = apiKey,
        foodName = foodName,
        savedFoodsContext = savedFoodsContext,
        provider = provider,
        targetLanguage = targetLanguage
    )

    override suspend fun calculateNutritionTargets(
        apiKey: String,
        sex: BiologicalSex,
        ageYears: Int,
        heightCm: Double,
        currentWeightKg: Double,
        desiredWeightKg: Double?,
        activityLevel: ActivityLevel,
        userNotes: String?,
        provider: AiProvider
    ): AutoTargetsDto = delegateFor(provider).calculateNutritionTargets(
        apiKey = apiKey,
        sex = sex,
        ageYears = ageYears,
        heightCm = heightCm,
        currentWeightKg = currentWeightKg,
        desiredWeightKg = desiredWeightKg,
        activityLevel = activityLevel,
        userNotes = userNotes,
        provider = provider
    )

    override suspend fun translateFoodTerms(
        apiKey: String,
        englishTerms: List<String>,
        targetLanguage: AppLanguage,
        provider: AiProvider
    ): Map<String, String> = delegateFor(provider).translateFoodTerms(
        apiKey = apiKey,
        englishTerms = englishTerms,
        targetLanguage = targetLanguage,
        provider = provider
    )

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto = delegateFor(provider).generateDailySummary(
        apiKey = apiKey,
        summaryContextJson = summaryContextJson,
        targetLanguage = targetLanguage,
        isImperial = isImperial,
        provider = provider
    )

    override suspend fun askDailySummaryFollowUp(
        apiKey: String,
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryFollowUpDto = delegateFor(provider).askDailySummaryFollowUp(
        apiKey = apiKey,
        summaryContextJson = summaryContextJson,
        summaryJson = summaryJson,
        previousFollowUpsJson = previousFollowUpsJson,
        question = question,
        targetLanguage = targetLanguage,
        isImperial = isImperial,
        provider = provider
    )
}