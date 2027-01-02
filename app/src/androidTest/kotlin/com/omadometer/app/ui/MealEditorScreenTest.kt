package com.omadometer.app.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.omadometer.app.EditorLaunchMode
import com.omadometer.app.MealEditorRoute
import com.omadometer.app.data.local.OmadDatabase
import com.omadometer.app.data.preferences.SettingsRepository
import com.omadometer.app.data.remote.AiFoodRatioDto
import com.omadometer.app.data.remote.ApiKeyCheckResult
import com.omadometer.app.data.remote.AutoTargetsDto
import com.omadometer.app.data.remote.DailySummaryDto
import com.omadometer.app.data.remote.DailySummaryFollowUpDto
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.PhotoMealScanDto
import com.omadometer.app.data.remote.TextBatchFoodDto
import com.omadometer.app.data.remote.TextBatchMealDto
import com.omadometer.app.data.repository.FoodConversionRepository
import com.omadometer.app.data.repository.FoodTranslationRepository
import com.omadometer.app.data.repository.MealRepository
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import com.omadometer.app.domain.model.FoodBaseline
import com.omadometer.app.domain.model.MeasurementUnitPreference
import com.omadometer.app.ui.meal.MealEditorScreen
import com.omadometer.app.ui.meal.MealEditorViewModel
import com.omadometer.app.ui.theme.OMADometerTheme
import com.omadometer.app.util.ImageStorageHelper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

private class FakeFoodAiClient : FoodAiClient {
    var batchCalls = 0
    val avocadoBatchGate = CompletableDeferred<Unit>()

    override suspend fun validateApiKey(apiKey: String, provider: AiProvider) =
        ApiKeyCheckResult(ApiKeyValidationStatus.VALID, "Key is valid and ready.")

    override suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        savedFoodsContext: String?,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ) = PhotoMealScanDto("Meal", emptyList())

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto {
        batchCalls++
        if (batchCalls == 1) {
            return TextBatchMealDto(
                mealTitle = "Test Meal",
                items = listOf(
                    TextBatchFoodDto(
                        name = "Cooked Rice",
                        friendlyAmount = 3.0,
                        friendlyUnit = "spoons",
                        detailedAmount = 30.0,
                        detailedUnit = "g",
                        calories = 39.0,
                        proteinG = 0.8,
                        carbsG = 8.4,
                        fatG = 0.1,
                        explicitAmount = 3.0,
                        explicitUnitKind = "friendly"
                    )
                )
            )
        }
        avocadoBatchGate.await()
        return TextBatchMealDto(
            mealTitle = "Added Items",
            items = listOf(
                TextBatchFoodDto(
                    name = "Avocado",
                    friendlyAmount = 1.0,
                    friendlyUnit = "half",
                    detailedAmount = 75.0,
                    detailedUnit = "g",
                    calories = 120.0,
                    proteinG = 1.5,
                    carbsG = 6.0,
                    fatG = 11.0
                ),
                TextBatchFoodDto(
                    name = "Toast",
                    friendlyAmount = 1.0,
                    friendlyUnit = "slice",
                    detailedAmount = 30.0,
                    detailedUnit = "g",
                    calories = 80.0,
                    proteinG = 3.0,
                    carbsG = 15.0,
                    fatG = 1.0
                )
            )
        )
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto = error("Unused in MealEditorScreen add flow")

    override suspend fun calculateNutritionTargets(
        apiKey: String,
        sex: BiologicalSex,
        ageYears: Int,
        heightCm: Double,
        currentWeightKg: Double,
        desiredWeightKg: Double?,
        activityLevel: com.omadometer.app.domain.model.ActivityLevel,
        userNotes: String?,
        provider: AiProvider
    ) = AutoTargetsDto(
        restingCalories = 2350,
        dailyDeficitTarget = 350,
        proteinG = 150,
        carbsG = 180,
        fatG = 65
    )

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto = error("Unused in test")

    override suspend fun askDailySummaryFollowUp(
        apiKey: String,
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryFollowUpDto = error("Unused in test")
}

class MealEditorScreenTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun savedFoodsMultiSelect_isInstant_andBatchAddExpandsMultipleItems() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, OmadDatabase::class.java)
            .allowMainThreadQueries().build()
        val settingsRepo = SettingsRepository(app)
        val chartRepo = FoodConversionRepository(db.foodConversionDao())
        val mealRepo = MealRepository(db)
        val fakeAi = FakeFoodAiClient()
        val translationRepo = FoodTranslationRepository(db.textTranslationDao(), fakeAi)

        val (prevUnit, testKey) = runBlocking {
            val previous = settingsRepo.getCurrentSettings().measurementUnit
            settingsRepo.updateMeasurementUnit(MeasurementUnitPreference.METRIC)
            val saved = settingsRepo.addApiKey("test-key-12345", "Test", AiProvider.GEMINI)
            chartRepo.saveFromAddLookup(
                "Boiled Egg",
                FoodBaseline(1.0, "egg", 50.0, "g", 78.0, 6.3, 0.6, 5.3)
            )
            previous to saved
        }

        try {
            val vm = MealEditorViewModel(
                route = MealEditorRoute(
                    mode = EditorLaunchMode.TEXT_BATCH,
                    targetDateIso = "2026-11-30",
                    initialFoodsText = "3 spoons rice"
                ),
                mealRepository = mealRepo,
                foodConversionRepository = chartRepo,
                settingsRepository = settingsRepo,
                foodAiClient = fakeAi,
                foodTranslationRepository = translationRepo,
                imageStorageHelper = ImageStorageHelper(app)
            )

            composeRule.setContent {
                OMADometerTheme {
                    MealEditorScreen(viewModel = vm, onBack = {}, onOpenSettings = {})
                }
            }

            composeRule.waitUntil(5_000) {
                try {
                    composeRule.onNodeWithText("Cooked Rice").assertIsDisplayed()
                    true
                } catch (_: Throwable) {
                    false
                }
            }

            // Toggle Friendly <-> Detailed updates Cooked Rice from 3 -> 30
            composeRule.onNodeWithText("Detailed (g / ml)").performClick()
            composeRule.onNodeWithText("30").assertIsDisplayed()

            // Pick from Saved Foods sheet -> zero extra AI call
            composeRule.onNodeWithTag("browse_saved_foods_btn").performClick()
            composeRule.onNodeWithText("Boiled Egg").performClick()
            composeRule.onNodeWithText("Done (1 selected)").performClick()
            composeRule.waitUntil(5_000) {
                try {
                    composeRule.onNodeWithText("Boiled Egg").assertIsDisplayed()
                    true
                } catch (_: Throwable) {
                    false
                }
            }
            assertEquals(1, fakeAi.batchCalls)

            // Typed multi-item add -> always calls analyzeTextMealList and shows spinner
            val batchInput = "Avocado, Toast"
            composeRule.onNodeWithTag("add_food_input").performTextReplacement(batchInput)
            composeRule.onNodeWithTag("add_food_submit").performClick()
            composeRule.onNodeWithTag("row_spinner_$batchInput").assertIsDisplayed()
            composeRule.onNodeWithTag("qty_input_Cooked Rice").performTextReplacement("60")
            composeRule.onAllNodesWithText("78 kcal").onFirst().assertIsDisplayed()

            // Complete AI response -> expands single pending row into multiple ready rows
            fakeAi.avocadoBatchGate.complete(Unit)
            composeRule.waitUntil(5_000) {
                try {
                    composeRule.onNodeWithTag("qty_input_Avocado").assertIsDisplayed()
                    composeRule.onNodeWithTag("qty_input_Toast").assertIsDisplayed()
                    true
                } catch (_: Throwable) {
                    false
                }
            }
            assertEquals(2, fakeAi.batchCalls)
        } finally {
            runBlocking {
                settingsRepo.updateMeasurementUnit(prevUnit)
                settingsRepo.deleteApiKey(testKey.id)
            }
            db.close()
        }
    }
}