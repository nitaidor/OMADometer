package com.omadometer.app.data.repository

import com.omadometer.app.data.local.SavedFoodConversionEntity
import com.omadometer.app.data.local.TextTranslationDao
import com.omadometer.app.data.local.TextTranslationEntity
import com.omadometer.app.data.remote.AiFoodRatioDto
import com.omadometer.app.data.remote.ApiKeyCheckResult
import com.omadometer.app.data.remote.AutoTargetsDto
import com.omadometer.app.data.remote.DailySummaryDto
import com.omadometer.app.data.remote.FoodAiClient
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.data.remote.PhotoMealScanDto
import com.omadometer.app.data.remote.TextBatchMealDto
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodTranslationRepositoryTest {

    private class FakeTextTranslationDao : TextTranslationDao {
        private val store = LinkedHashMap<Pair<String, String>, TextTranslationEntity>()
        private val flow = MutableStateFlow<List<TextTranslationEntity>>(emptyList())

        override fun observeForLanguage(langCode: String): Flow<List<TextTranslationEntity>> =
            flow.map { list -> list.filter { it.langCode == langCode } }

        override suspend fun getForLanguage(langCode: String): List<TextTranslationEntity> =
            store.values.filter { it.langCode == langCode }

        override suspend fun upsertAll(entities: List<TextTranslationEntity>) {
            for (e in entities) {
                store[e.sourceText to e.langCode] = e
            }
            flow.value = store.values.toList()
        }
    }

    private class FakeTranslateClient(
        private val failOnCallIndex: Int? = null
    ) : FoodAiClient {
        val calls = mutableListOf<List<String>>()

        override suspend fun validateApiKey(apiKey: String, provider: AiProvider) =
            ApiKeyCheckResult(ApiKeyValidationStatus.VALID, "Valid")

        override suspend fun scanMealPhoto(
            apiKey: String,
            jpegBase64: String,
            mimeType: String,
            savedFoodsContext: String?,
            userNote: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ): PhotoMealScanDto = error("Unused in test")

        override suspend fun analyzeTextMealList(
            apiKey: String,
            rawFoodsText: String,
            savedFoodsContext: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ): TextBatchMealDto = error("Unused in test")

        override suspend fun fetchSingleFoodRatio(
            apiKey: String,
            foodName: String,
            savedFoodsContext: String?,
            provider: AiProvider,
            targetLanguage: AppLanguage
        ): AiFoodRatioDto = error("Unused in test")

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
        ): AutoTargetsDto = error("Unused in test")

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
        ): com.omadometer.app.data.remote.DailySummaryFollowUpDto = error("Unused in test")

        override suspend fun translateFoodTerms(
            apiKey: String,
            englishTerms: List<String>,
            targetLanguage: AppLanguage,
            provider: AiProvider
        ): Map<String, String> {
            val callIndex = calls.size
            calls += englishTerms
            if (failOnCallIndex == callIndex) {
                throw GeminiApiException(GeminiErrorKind.RATE_LIMITED, 429, "Quota exceeded")
            }
            return englishTerms.associateWith { "${targetLanguage.code}:$it" }
        }
    }

    private fun foodEntity(name: String, unit: String): SavedFoodConversionEntity =
        SavedFoodConversionEntity(
            normalizedName = name.lowercase(),
            displayName = name,
            friendlyUnit = unit,
            baselineFriendlyAmount = 1.0,
            detailedUnit = "g",
            baselineDetailedAmount = 100.0,
            baselineCalories = 150.0,
            baselineProteinGrams = 10.0,
            baselineCarbsGrams = 10.0,
            baselineFatGrams = 5.0,
            updatedAtEpochMs = 1_000L
        )

    @Test
    fun analyzeAndTranslate_batchesBy60DeduplicatesAndUsesCache() = runTest {
        val dao = FakeTextTranslationDao()
        val client = FakeTranslateClient()
        val repo = FoodTranslationRepository(dao, client, clockMs = { 42_000L })

        val foods = (1..65).map { idx ->
            foodEntity("Food $idx", if (idx % 2 == 0) "piece" else "bowl")
        }

        // English requires 0 translations
        val enSummary = repo.analyzeMissingSavedFoods(foods, AppLanguage.EN)
        assertEquals(0, enSummary.batchCount)
        assertTrue(enSummary.missingTerms.isEmpty())

        // 65 food names + 2 shared units ("piece", "bowl") = 67 unique terms -> 2 batches
        val esSummary = repo.analyzeMissingSavedFoods(foods, AppLanguage.ES)
        assertEquals(67, esSummary.missingTerms.size)
        assertEquals(65, esSummary.affectedSavedFoodCount)
        assertEquals(2, esSummary.batchCount)

        val progress = mutableListOf<Pair<Int, Int>>()
        repo.translateMissingSavedFoods(
            apiKey = "key",
            provider = AiProvider.GEMINI,
            missingTerms = esSummary.missingTerms,
            targetLanguage = AppLanguage.ES,
            onBatchProgress = { done, total -> progress += done to total }
        )
        assertEquals(listOf(0 to 2, 1 to 2, 2 to 2), progress)
        assertEquals(listOf(60, 7), client.calls.map { it.size })

        // Re-analyzing for Spanish finds 0 missing terms (cached!)
        val cachedSummary = repo.analyzeMissingSavedFoods(foods, AppLanguage.ES)
        assertEquals(0, cachedSummary.missingTerms.size)
        assertEquals(0, cachedSummary.batchCount)
    }

    @Test
    fun findLocalizedMatch_matchesBothCanonicalEnglishAndTranslatedName() = runTest {
        val dao = FakeTextTranslationDao()
        val repo = FoodTranslationRepository(dao, FakeTranslateClient())
        val patty = foodEntity("Grilled Beef Patty", "patty")

        repo.saveTranslations(
            AppLanguage.HE,
            mapOf("Grilled Beef Patty" to "קציצת בקר צלויה", "patty" to "קציצה")
        )
        val map = repo.getTranslationsMap(AppLanguage.HE)

        assertNotNull(FoodTranslationRepository.findLocalizedMatch("grilled beef patty", listOf(patty), map))
        assertNotNull(FoodTranslationRepository.findLocalizedMatch("קציצת בקר צלויה", listOf(patty), map))
        assertNull(FoodTranslationRepository.findLocalizedMatch("chicken soup", listOf(patty), map))
    }

    @Test
    fun translateMissingSavedFoods_partialFailurePersistsCompletedBatchesAndThrows() = runTest {
        val dao = FakeTextTranslationDao()
        val client = FakeTranslateClient(failOnCallIndex = 1)
        val repo = FoodTranslationRepository(dao, client)

        val foods = (1..65).map { idx -> foodEntity("Item $idx", "cup") }
        val summary = repo.analyzeMissingSavedFoods(foods, AppLanguage.FR)
        assertEquals(2, summary.batchCount)

        var caught = false
        try {
            repo.translateMissingSavedFoods(
                apiKey = "key",
                provider = AiProvider.GEMINI,
                missingTerms = summary.missingTerms,
                targetLanguage = AppLanguage.FR
            )
        } catch (e: GeminiApiException) {
            caught = true
            assertEquals(GeminiErrorKind.RATE_LIMITED, e.kind)
        }
        assertTrue(caught)

        // Batch 1 (60 terms) was persisted, batch 2 (6 terms) still missing
        val remaining = repo.analyzeMissingSavedFoods(foods, AppLanguage.FR)
        assertEquals(6, remaining.missingTerms.size)
        assertEquals(1, remaining.batchCount)
    }

    @Test
    fun sortByLocalizedName_sortsAlphabeticallyInEnglishAndHebrew() {
        val items = listOf(
            foodEntity("Baked Potato", "potato"),
            foodEntity("Butter", "tbsp"),
            foodEntity("Cheddar Cheese", "slice"),
            foodEntity("Beef Burger Patty", "patty")
        )

        val enSorted = FoodTranslationRepository.sortByLocalizedName(
            items = items,
            translations = emptyMap(),
            locale = java.util.Locale.ENGLISH
        )
        assertEquals(
            listOf("Baked Potato", "Beef Burger Patty", "Butter", "Cheddar Cheese"),
            enSorted.map { it.displayName }
        )

        val heTranslations = mapOf(
            "Baked Potato" to "תפוח אדמה אפוי",
            "Butter" to "חמאה",
            "Cheddar Cheese" to "גבינת צ'דר",
            "Beef Burger Patty" to "קציצת בקר"
        )
        val heSorted = FoodTranslationRepository.sortByLocalizedName(
            items = items,
            translations = heTranslations,
            locale = java.util.Locale.forLanguageTag("he")
        )
        // ג (גבינת צ'דר), ח (חמאה), ק (קציצת בקר), ת (תפוח אדמה אפוי)
        assertEquals(
            listOf("Cheddar Cheese", "Butter", "Beef Burger Patty", "Baked Potato"),
            heSorted.map { it.displayName }
        )
    }
}
