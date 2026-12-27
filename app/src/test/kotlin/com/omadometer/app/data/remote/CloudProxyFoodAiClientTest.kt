package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CloudProxyFoodAiClientTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun validateApiKey_sendsBasicAuthAndUpdatesQuota() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"valid":true,"message":"Signed in as alex","quota":{"used":4,"limit":30}}"""
            )
        )

        var recordedQuota: Pair<Int, Int>? = null
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { used, limit -> recordedQuota = used to limit }
        )
        val creds = CloudProxyFoodAiClient.encodeCredentials("alex", "secret123")
        val res = client.validateApiKey(creds, AiProvider.BUILT_IN)

        val recorded = server.takeRequest()
        assertEquals("/ai/verify", recorded.path)
        assertEquals("Basic $creds", recorded.getHeader("Authorization"))
        assertEquals(ApiKeyValidationStatus.VALID, res.status)
        assertEquals(4 to 30, recordedQuota)
    }

    @Test
    fun validateApiKey_maps401ToInvalidAnd429ToRateLimited() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"Bad password"}"""))
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"Daily cap","quota":{"used":30,"limit":30}}"""))

        var recordedQuota: Pair<Int, Int>? = null
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { used, limit -> recordedQuota = used to limit }
        )

        val invalid = client.validateApiKey("YWxleDpzZWNyZXQ=", AiProvider.BUILT_IN)
        assertEquals(ApiKeyValidationStatus.INVALID, invalid.status)
        assertEquals("Bad password", invalid.message)

        val limited = client.validateApiKey("YWxleDpzZWNyZXQ=", AiProvider.BUILT_IN)
        assertEquals(ApiKeyValidationStatus.RATE_LIMITED, limited.status)
        assertEquals("Daily cap", limited.message)
        assertEquals(30 to 30, recordedQuota)
    }

    @Test
    fun taskEndpoints_parseEnvelopesAndUpdateQuota() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "meal_title": "Steak & Eggs",
                    "items": [
                      {
                        "name": "Boiled Egg",
                        "friendly_amount": 2.0,
                        "friendly_unit": "egg",
                        "detailed_amount": 100.0,
                        "detailed_unit": "g",
                        "calories": 156.0,
                        "protein_g": 12.0,
                        "carbs_g": 1.2,
                        "fat_g": 10.6
                      }
                    ]
                  },
                  "quota": {"used": 5, "limit": 30}
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "resting_calories": 2450,
                    "daily_deficit_target": 500,
                    "protein_g": 145,
                    "carbs_g": 200,
                    "fat_g": 62
                  },
                  "quota": {"used": 6, "limit": 30}
                }
                """.trimIndent()
            )
        )

        val quotas = mutableListOf<Pair<Int, Int>>()
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { u, l -> quotas.add(u to l) }
        )

        val photo = client.scanMealPhoto("cred", "base64", userNote = "two eggs", provider = AiProvider.BUILT_IN)
        assertEquals("Steak & Eggs", photo.mealTitle)
        assertEquals(1, photo.items.size)
        assertEquals("Boiled Egg", photo.items.first().name)

        val targets = client.calculateNutritionTargets(
            apiKey = "cred",
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            currentWeightKg = 85.0,
            desiredWeightKg = 75.0,
            activityLevel = ActivityLevel.MODERATELY_ACTIVE,
            provider = AiProvider.BUILT_IN
        )
        assertEquals(2450, targets.restingCalories)
        assertEquals(500, targets.dailyDeficitTarget)
        assertEquals(1950, targets.toNutritionTargets().calories)
        assertEquals(listOf(5 to 30, 6 to 30), quotas)
    }

    @Test
    fun unconfiguredBaseUrl_returnsFriendlyError() = runTest {
        val emptyClient = CloudProxyFoodAiClient(baseUrl = "")
        val emptyVerify = emptyClient.validateApiKey("cred", AiProvider.BUILT_IN)
        assertEquals(ApiKeyValidationStatus.INVALID, emptyVerify.status)
        assertTrue(emptyVerify.message.contains("not configured", ignoreCase = true))

        val placeholderUrl = "https://omadometer-api.YOUR-SUBDOMAIN.workers.dev"
        assertTrue(!CloudBackendConfig.isConfigured(placeholderUrl))
        val placeholderVerify = CloudProxyFoodAiClient(baseUrl = placeholderUrl)
            .validateApiKey("cred", AiProvider.BUILT_IN)
        assertEquals(ApiKeyValidationStatus.INVALID, placeholderVerify.status)
        assertTrue(placeholderVerify.message.contains("not configured", ignoreCase = true))
    }

    @Test
    fun languageAndTranslateEndpoint_sendLanguageFieldAndParseMap() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "meal_title": "Bistec y Huevos",
                    "items": [
                      {
                        "name": "Boiled Egg",
                        "name_localized": "Huevo cocido",
                        "friendly_amount": 1.0,
                        "friendly_unit": "egg",
                        "friendly_unit_localized": "huevo",
                        "detailed_amount": 50.0,
                        "detailed_unit": "g",
                        "calories": 78.0,
                        "protein_g": 6.3,
                        "carbs_g": 0.6,
                        "fat_g": 5.3,
                        "explicit_amount": 2.0,
                        "explicit_unit_kind": "friendly",
                        "explicit_unit": "huevo"
                      }
                    ]
                  },
                  "quota": {"used": 7, "limit": 30}
                }
                """.trimIndent()
            )
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "translations": [
                      {"source": "Grilled Beef Patty", "translated": "Hamburguesa a la parrilla"}
                    ]
                  },
                  "quota": {"used": 8, "limit": 30}
                }
                """.trimIndent()
            )
        )

        val client = CloudProxyFoodAiClient(baseUrl = server.url("/").toString())
        val meal = client.analyzeTextMealList(
            apiKey = "cred",
            rawFoodsText = "2 huevos",
            savedFoodsContext = null,
            provider = AiProvider.BUILT_IN,
            targetLanguage = AppLanguage.ES
        )
        val batchReq = server.takeRequest()
        assertEquals("/ai/text-batch", batchReq.path)
        assertTrue(batchReq.body.readUtf8().contains("\"language\":\"es\""))
        assertEquals("Huevo cocido", meal.items.first().nameLocalized)
        assertEquals("huevo", meal.items.first().friendlyUnitLocalized)

        val tr = client.translateFoodTerms(
            apiKey = "cred",
            englishTerms = listOf("Grilled Beef Patty"),
            targetLanguage = AppLanguage.ES,
            provider = AiProvider.BUILT_IN
        )
        val trReq = server.takeRequest()
        assertEquals("/ai/translate", trReq.path)
        val trBody = trReq.body.readUtf8()
        assertTrue(trBody.contains("\"language\":\"es\""))
        assertTrue(trBody.contains("Grilled Beef Patty"))
        assertEquals("Hamburguesa a la parrilla", tr["Grilled Beef Patty"])
    }

    @Test
    fun translateEndpoint_404IncludesHttpStatusAndServerMessage() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(404)
                .setBody("""{"error":"Unknown AI route."}""")
        )

        val client = CloudProxyFoodAiClient(baseUrl = server.url("/").toString())
        var thrown: GeminiApiException? = null
        try {
            client.translateFoodTerms(
                apiKey = "cred",
                englishTerms = listOf("Grilled Beef Patty"),
                targetLanguage = AppLanguage.ES,
                provider = AiProvider.BUILT_IN
            )
        } catch (e: GeminiApiException) {
            thrown = e
        }

        assertEquals(GeminiErrorKind.SERVER_ERROR, thrown?.kind)
        assertEquals(404, thrown?.httpStatus)
        assertEquals("OMADometer AI server error (HTTP 404): Unknown AI route.", thrown?.message)
    }

    @Test
    fun translateEndpoint_toEnglishSendsLanguageEnAndMapsResponse() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"data":{"translations":[{"source":"ביצה קשה","translated":"Boiled Egg"},{"source":"ביצה","translated":"egg"}]},"quota":{"used":2,"limit":30}}""")
        )

        val client = CloudProxyFoodAiClient(baseUrl = server.url("/").toString())
        val tr = client.translateFoodTerms(
            apiKey = "cred",
            englishTerms = listOf("ביצה קשה", "ביצה"),
            targetLanguage = AppLanguage.EN,
            provider = AiProvider.BUILT_IN
        )
        val trReq = server.takeRequest()
        assertEquals("/ai/translate", trReq.path)
        val trBody = trReq.body.readUtf8()
        assertTrue(trBody.contains("\"language\":\"en\""))
        assertEquals("Boiled Egg", tr["ביצה קשה"])
        assertEquals("egg", tr["ביצה"])
    }

    @Test
    fun dailySummaryEndpoint_sendsContextLanguageUnitsAndUpdatesQuota() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "headline": "Steady OMAD Progress",
                    "overview": "Great discipline today.",
                    "daily_meals": "Balanced meal with high protein.",
                    "schedule_and_targets": "Inside your 2-hour window.",
                    "activity": "Morning run paired well with dinner.",
                    "weight_and_goal": null,
                    "actionable_tips": ["Keep protein high", "Walk after dinner"]
                  },
                  "quota": {"used": 9, "limit": 30}
                }
                """.trimIndent()
            )
        )

        var recordedQuota: Pair<Int, Int>? = null
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { u, l -> recordedQuota = u to l }
        )
        val dto = client.generateDailySummary(
            apiKey = "cred",
            summaryContextJson = """{"target_date":"2026-12-10"}""",
            targetLanguage = AppLanguage.HE,
            isImperial = true,
            provider = AiProvider.BUILT_IN
        )
        val req = server.takeRequest()
        assertEquals("/ai/daily-summary", req.path)
        assertEquals("Basic cred", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"summary_context_json\""))
        assertTrue(body.contains("\"language\":\"he\""))
        assertTrue(body.contains("\"units\":\"imperial\""))
        assertEquals("Steady OMAD Progress", dto.headline)
        assertEquals(9 to 30, recordedQuota)
    }

    @Test
    fun dailySummaryFollowUpEndpoint_sendsAllContextFieldsAndUpdatesQuota() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "answer": "Adding 25g of protein at your meal will bring you to target."
                  },
                  "quota": {"used": 10, "limit": 30}
                }
                """.trimIndent()
            )
        )

        var recordedQuota: Pair<Int, Int>? = null
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { u, l -> recordedQuota = u to l }
        )
        val dto = client.askDailySummaryFollowUp(
            apiKey = "cred",
            summaryContextJson = """{"target_date":"2026-12-20"}""",
            summaryJson = """{"headline":"Steady"}""",
            previousFollowUpsJson = """[{"question":"Q1","answer":"A1"}]""",
            question = "How much more protein do I need?",
            targetLanguage = AppLanguage.HE,
            isImperial = true,
            provider = AiProvider.BUILT_IN
        )
        val req = server.takeRequest()
        assertEquals("/ai/daily-summary-followup", req.path)
        assertEquals("Basic cred", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"summary_context_json\""))
        assertTrue(body.contains("\"summary_json\""))
        assertTrue(body.contains("\"previous_followups_json\""))
        assertTrue(body.contains("\"question\":\"How much more protein do I need?\""))
        assertTrue(body.contains("\"language\":\"he\""))
        assertTrue(body.contains("\"units\":\"imperial\""))
        assertEquals("Adding 25g of protein at your meal will bring you to target.", dto.answer)
        assertEquals(10 to 30, recordedQuota)
    }

    @Test
    fun autoTargetsEndpoint_sendsUserNotesAndParsesPercentageSplit() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "resting_calories": 2400,
                    "daily_deficit_target": 500,
                    "protein_pct": 30,
                    "carbs_pct": 10,
                    "fat_pct": 60,
                    "activity_protein_pct": 15,
                    "activity_carbs_pct": 5,
                    "activity_fat_pct": 80,
                    "protein_g": 143,
                    "carbs_g": 48,
                    "fat_g": 127,
                    "calories": 1900,
                    "calories_burned": 300
                  },
                  "quota": {"used": 11, "limit": 30}
                }
                """.trimIndent()
            )
        )
        val client = CloudProxyFoodAiClient(baseUrl = server.url("/").toString())
        val dto = client.calculateNutritionTargets(
            apiKey = "cred",
            sex = BiologicalSex.MALE,
            ageYears = 32,
            heightCm = 180.0,
            currentWeightKg = 88.0,
            desiredWeightKg = 78.0,
            activityLevel = ActivityLevel.LIGHTLY_ACTIVE,
            userNotes = "Low-carb keto with strength training",
            provider = AiProvider.BUILT_IN
        )
        val req = server.takeRequest()
        assertEquals("/ai/auto-targets", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"user_notes\":\"Low-carb keto with strength training\""))
        val targets = dto.toNutritionTargets()
        assertEquals(15, targets.activityProteinPct)
        assertEquals(5, targets.activityCarbsPct)
        assertEquals(80, targets.activityFatPct)
        assertEquals(143, targets.proteinGrams)
        assertEquals(48, targets.carbsGrams)
        assertEquals(127, targets.fatGrams)
    }

    @Test
    fun buildAuthHeader_supportsBasicAndPlayPurchaseToken() {
        val basicEncoded = CloudProxyFoodAiClient.encodeCredentials("alex", "secret123")
        assertEquals("Basic $basicEncoded", CloudProxyFoodAiClient.buildAuthHeader(basicEncoded))

        val playEncoded = CloudProxyFoodAiClient.encodePlayPurchaseToken("  tok_abc_123  ")
        assertEquals("play:tok_abc_123", playEncoded)
        assertEquals("Play tok_abc_123", CloudProxyFoodAiClient.buildAuthHeader(playEncoded))
    }

    @Test
    fun validateApiKey_sendsPlayAuthHeaderForPlayToken() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"valid":true,"message":"Active OMADometer AI subscription","quota":{"used":2,"limit":30}}"""
            )
        )

        var recordedQuota: Pair<Int, Int>? = null
        val client = CloudProxyFoodAiClient(
            baseUrl = server.url("/").toString(),
            onQuotaUpdated = { used, limit -> recordedQuota = used to limit }
        )
        val encoded = CloudProxyFoodAiClient.encodePlayPurchaseToken("purchase-token-xyz")
        val res = client.validateApiKey(encoded, AiProvider.BUILT_IN)

        val recorded = server.takeRequest()
        assertEquals("/ai/verify", recorded.path)
        assertEquals("Play purchase-token-xyz", recorded.getHeader("Authorization"))
        assertEquals(ApiKeyValidationStatus.VALID, res.status)
        assertEquals(2 to 30, recordedQuota)
    }
}
