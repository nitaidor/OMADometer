package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedFoodTextScanTest {

    private class RecordingClient(val label: String) : FoodAiClient {
        var lastRawFoodsText: String? = null
        var lastMode: SavedFoodScanMode? = null
        var lastLanguage: AppLanguage? = null

        override suspend fun validateApiKey(apiKey: String, provider: AiProvider) =
            ApiKeyCheckResult(ApiKeyValidationStatus.VALID, "ok")

        override suspend fun scanMealPhoto(
            apiKey: String,
            jpegBase64: String,
            mimeType: String,
            savedFoodsContext: String?,
            userNote: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ) = PhotoMealScanDto("Meal", emptyList())

        override suspend fun scanSavedFoodsFromText(
            apiKey: String,
            rawFoodsText: String,
            mode: SavedFoodScanMode,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ): SavedFoodScanDto {
            lastRawFoodsText = rawFoodsText
            lastMode = mode
            lastLanguage = targetLanguage
            return SavedFoodScanDto(
                items = listOf(
                    AiFoodRatioDto(
                        name = label,
                        friendlyAmount = 1.0,
                        friendlyUnit = "serving",
                        detailedAmount = 100.0,
                        detailedUnit = "g",
                        calories = 150.0,
                        proteinG = 10.0,
                        carbsG = 12.0,
                        fatG = 6.0
                    )
                )
            )
        }

        override suspend fun analyzeTextMealList(
            apiKey: String,
            rawFoodsText: String,
            savedFoodsContext: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ) = TextBatchMealDto("Meal", emptyList())

        override suspend fun fetchSingleFoodRatio(
            apiKey: String,
            foodName: String,
            savedFoodsContext: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ) = AiFoodRatioDto("Food", 1.0, "serving", 100.0, "g", 100.0, 5.0, 10.0, 4.0)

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
        ) = AutoTargetsDto(restingCalories = 2000, dailyDeficitTarget = 300, proteinG = 150, carbsG = 150, fatG = 60)

        override suspend fun generateDailySummary(
            apiKey: String,
            summaryContextJson: String,
            targetLanguage: AppLanguage,
            isImperial: Boolean,
            provider: AiProvider
        ): DailySummaryDto = error("Unused")

        override suspend fun askDailySummaryFollowUp(
            apiKey: String,
            summaryContextJson: String,
            summaryJson: String,
            previousFollowUpsJson: String,
            question: String,
            targetLanguage: AppLanguage,
            isImperial: Boolean,
            provider: AiProvider
        ): DailySummaryFollowUpDto = error("Unused")
    }

    @Test
    fun savedFoodTextPrompts_separateModeEnAndIw_haveNoEmDashes() {
        val sysEn = AiPrompts.savedFoodTextSystem(SavedFoodScanMode.SEPARATE, AppLanguage.EN)
        val userEn = AiPrompts.savedFoodTextUser("Greek yogurt, sourdough slice", SavedFoodScanMode.SEPARATE)
        val sysHe = AiPrompts.savedFoodTextSystem(SavedFoodScanMode.SEPARATE, AppLanguage.HE)

        assertTrue(sysEn.contains("SEPARATE ITEMS"))
        assertTrue(sysEn.contains("friendly_amount = 1.0"))
        assertTrue(userEn.contains("separate Saved Food baseline"))
        assertTrue(userEn.contains("Greek yogurt, sourdough slice"))
        assertTrue(sysHe.contains("Hebrew"))
        assertFalse(sysEn.contains('\u2014'))
        assertFalse(userEn.contains('\u2014'))
        assertFalse(sysHe.contains('\u2014'))
    }

    @Test
    fun savedFoodTextPrompts_combinedModeEnAndHe_requireSingleItemAndNoEmDashes() {
        val sysEn = AiPrompts.savedFoodTextSystem(SavedFoodScanMode.COMBINED, AppLanguage.EN)
        val userEn = AiPrompts.savedFoodTextUser("50g oats, 1 scoop whey, 200ml almond milk", SavedFoodScanMode.COMBINED)
        val sysHe = AiPrompts.savedFoodTextSystem(SavedFoodScanMode.COMBINED, AppLanguage.HE)

        assertTrue(sysEn.contains("SINGLE COMBINED FOOD"))
        assertTrue(sysEn.contains("EXACTLY 1 entry"))
        assertTrue(userEn.contains("ONE single Saved Food baseline"))
        assertTrue(userEn.contains("50g oats"))
        assertTrue(sysHe.contains("Hebrew"))
        assertFalse(sysEn.contains('\u2014'))
        assertFalse(userEn.contains('\u2014'))
        assertFalse(sysHe.contains('\u2014'))
    }

    @Test
    fun routingClient_scanSavedFoodsFromText_delegatesToExpectedProvider() = runBlocking {
        val gemini = RecordingClient("gemini")
        val claude = RecordingClient("claude")
        val openai = RecordingClient("openai")
        val builtIn = RecordingClient("builtin")
        val routing = RoutingFoodAiClient(
            geminiClient = gemini,
            claudeClient = claude,
            openAiClient = openai,
            builtInClient = builtIn
        )

        val cases = listOf(
            AiProvider.GEMINI to gemini,
            AiProvider.CLAUDE to claude,
            AiProvider.OPENAI to openai,
            AiProvider.BUILT_IN to builtIn
        )

        for ((provider, target) in cases) {
            val result = routing.scanSavedFoodsFromText(
                apiKey = "key-${target.label}",
                rawFoodsText = "Protein oats",
                mode = SavedFoodScanMode.COMBINED,
                provider = provider,
                targetLanguage = AppLanguage.HE
            )
            assertEquals(target.label, result.items.single().name)
            assertEquals("Protein oats", target.lastRawFoodsText)
            assertEquals(SavedFoodScanMode.COMBINED, target.lastMode)
            assertEquals(AppLanguage.HE, target.lastLanguage)
        }
    }
}
