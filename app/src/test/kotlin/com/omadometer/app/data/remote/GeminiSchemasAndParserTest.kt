package com.omadometer.app.data.remote

import com.omadometer.app.domain.logic.UnitConverter
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GeminiSchemasAndParserTest {

    private lateinit var server: MockWebServer
    private lateinit var client: GeminiInteractionsClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = GeminiInteractionsClient(baseUrl = server.url("/").toString())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun analyzeTextMealList_usesV1BetaAndParsesExplicitAndBlankAmounts() = runTest {
        val innerJson = """
            {
              "meal_title": "Steak & Eggs",
              "items": [
                {
                  "name": "Boiled Egg",
                  "friendly_amount": 1,
                  "friendly_unit": "egg",
                  "detailed_amount": 50,
                  "detailed_unit": "g",
                  "calories": 78,
                  "protein_g": 6.3,
                  "carbs_g": 0.6,
                  "fat_g": 5.3,
                  "explicit_amount": 2,
                  "explicit_unit_kind": "friendly"
                },
                {
                  "name": "Steak",
                  "friendly_amount": 1,
                  "friendly_unit": "fillet",
                  "detailed_amount": 200,
                  "detailed_unit": "g",
                  "calories": 420,
                  "protein_g": 46,
                  "carbs_g": 0,
                  "fat_g": 24,
                  "explicit_amount": null,
                  "explicit_unit_kind": null
                }
              ]
            }
        """.trimIndent().replace("\"", "\\\"").replace("\n", "")

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "int_123",
                  "status": "completed",
                  "steps": [
                    {
                      "type": "model_output",
                      "content": [{"type": "text", "text": "$innerJson"}]
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val result = client.analyzeTextMealList("test-key", "2 boiled eggs, steak")
        val recorded = server.takeRequest()
        assertEquals("/v1beta/interactions", recorded.path)
        assertEquals("Steak & Eggs", result.mealTitle)
        assertEquals(2, result.items.size)
        assertEquals(2.0, result.items[0].explicitAmount!!, 0.001)
        assertEquals("friendly", result.items[0].explicitUnitKind)
        assertNull(result.items[1].explicitAmount)
    }

    @Test
    fun dtoToBaseline_canonicalizesUnexpectedImperialUnitsToMetric() {
        val slipDto = AiFoodRatioDto(
            name = "Steak",
            friendlyAmount = 1.0,
            friendlyUnit = "roast",
            detailedAmount = 4.0,
            detailedUnit = "lb",
            calories = 3000.0,
            proteinG = 350.0,
            carbsG = 0.0,
            fatG = 180.0
        )
        val canonical = slipDto.toBaseline()
        assertEquals("g", canonical.detailedUnit)
        assertEquals(4.0 * UnitConverter.GRAMS_PER_LB, canonical.detailedAmount, 0.01)
    }

    @Test
    fun outputsEnvelopeAnd503Fallback_workCleanly() = runTest {
        val innerJson = """
            {
              "name": "Apple",
              "friendly_amount": 1,
              "friendly_unit": "apple",
              "detailed_amount": 182,
              "detailed_unit": "g",
              "calories": 95,
              "protein_g": 0.5,
              "carbs_g": 25,
              "fat_g": 0.3
            }
        """.trimIndent().replace("\"", "\\\"").replace("\n", "")

        server.enqueue(MockResponse().setResponseCode(503).setBody("""{"error":{"message":"busy"}}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "int_fallback",
                  "status": "completed",
                  "outputs": [{"type": "text", "text": "$innerJson"}]
                }
                """.trimIndent()
            )
        )

        val ratio = client.fetchSingleFoodRatio("valid-key", "apple")
        assertEquals("Apple", ratio.name)
        assertEquals(95.0, ratio.calories, 0.001)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun validateApiKey_mapsValidInvalidAndRateLimited() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"models":[]}"""))
        val valid = client.validateApiKey("good-key")
        assertEquals(ApiKeyValidationStatus.VALID, valid.status)
        assertEquals("/v1beta/models?pageSize=1", server.takeRequest().path)

        server.enqueue(
            MockResponse().setResponseCode(400).setBody(
                """{"error":{"code":400,"message":"API key not valid. Please pass a valid API key.","status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}"""
            )
        )
        val invalid = client.validateApiKey("bad-key")
        assertEquals(ApiKeyValidationStatus.INVALID, invalid.status)
        assertEquals("API key not valid.", invalid.message)

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
        val rateLimited = client.validateApiKey("quota-key")
        assertEquals(ApiKeyValidationStatus.RATE_LIMITED, rateLimited.status)

        val empty = client.validateApiKey("   ")
        assertEquals(ApiKeyValidationStatus.INVALID, empty.status)
    }

    @Test
    fun openAiAndClaudeRouting_validateAndParseAutoTargets() = runTest {
        val baseUrl = server.url("/").toString()
        val router = RoutingFoodAiClient(
            geminiClient = client,
            claudeClient = ClaudeFoodClient(baseUrl = baseUrl),
            openAiClient = OpenAiFoodClient(baseUrl = baseUrl)
        )

        // OpenAI validation + auto targets
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        val openAiValid = router.validateApiKey("sk-test", AiProvider.OPENAI)
        assertEquals(ApiKeyValidationStatus.VALID, openAiValid.status)
        val openAiReq = server.takeRequest()
        assertEquals("/v1/models", openAiReq.path)
        assertEquals("Bearer sk-test", openAiReq.getHeader("Authorization"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "{\"resting_calories\":2450,\"daily_deficit_target\":500,\"protein_g\":155,\"carbs_g\":175,\"fat_g\":65}"
                      }
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        val openAiTargets = router.calculateNutritionTargets(
            apiKey = "sk-test",
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 178.0,
            currentWeightKg = 82.0,
            desiredWeightKg = 75.0,
            provider = AiProvider.OPENAI
        )
        val chatReq = server.takeRequest()
        assertEquals("/v1/chat/completions", chatReq.path)
        assertFalse(chatReq.body.readUtf8().contains("\"minimum\""))
        assertEquals(2450, openAiTargets.restingCalories)
        assertEquals(500, openAiTargets.dailyDeficitTarget)
        assertEquals(1950, openAiTargets.toNutritionTargets().calories)

        // Claude validation + auto targets
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"data":[]}"""))
        val claudeValid = router.validateApiKey("sk-ant-test", AiProvider.CLAUDE)
        assertEquals(ApiKeyValidationStatus.VALID, claudeValid.status)
        val claudeModelsReq = server.takeRequest()
        assertEquals("/v1/models?limit=1", claudeModelsReq.path)
        assertEquals("sk-ant-test", claudeModelsReq.getHeader("x-api-key"))

        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "content": [
                    {
                      "type": "tool_use",
                      "name": "submit_nutrition_result",
                      "input": {
                        "resting_calories": 1650,
                        "daily_deficit_target": 0,
                        "protein_g": 125,
                        "carbs_g": 145,
                        "fat_g": 55
                      }
                    }
                  ]
                }
                """.trimIndent()
            )
        )
        val claudeTargets = router.calculateNutritionTargets(
            apiKey = "sk-ant-test",
            sex = BiologicalSex.FEMALE,
            ageYears = 28,
            heightCm = 165.0,
            currentWeightKg = 64.0,
            desiredWeightKg = 58.0,
            provider = AiProvider.CLAUDE
        )
        val claudeMsgReq = server.takeRequest()
        assertEquals("/v1/messages", claudeMsgReq.path)
        assertEquals(1650, claudeTargets.restingCalories)
        assertEquals(0, claudeTargets.dailyDeficitTarget)
        assertEquals(1650, claudeTargets.toNutritionTargets().calories)
    }

    @Test
    fun httpErrors_mapToFriendlyKinds() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        try {
            client.fetchSingleFoodRatio("bad-key", "apple")
            throw AssertionError("Expected GeminiApiException")
        } catch (e: GeminiApiException) {
            assertEquals(GeminiErrorKind.UNAUTHORIZED, e.kind)
        }

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
        try {
            client.fetchSingleFoodRatio("rate-limited", "apple")
            throw AssertionError("Expected GeminiApiException")
        } catch (e: GeminiApiException) {
            assertEquals(GeminiErrorKind.RATE_LIMITED, e.kind)
        }
    }

    @Test
    fun missingApiKey_throwsImmediately() = runTest {
        try {
            client.fetchSingleFoodRatio("   ", "apple")
            throw AssertionError("Expected GeminiApiException")
        } catch (e: GeminiApiException) {
            assertEquals(GeminiErrorKind.MISSING_API_KEY, e.kind)
        }
    }

    @Test
    fun photoScanUser_includesOptionalUserNoteWhenProvided() {
        val withoutNote = AiPrompts.photoScanUser(null)
        assertEquals(AiPrompts.photoScanUser("   "), withoutNote)
        assertTrue(!withoutNote.contains("Additional context from the user"))

        val withNote = AiPrompts.photoScanUser("  Didn't eat the chicken skin  ")
        assertTrue(withNote.startsWith(withoutNote))
        assertTrue(withNote.contains("Additional context from the user"))
        assertTrue(withNote.contains("Didn't eat the chicken skin"))
    }

    @Test
    fun schemas_enforceDetailedUnitEnumAndBilingualLocalizedFields() {
        val enDetailedUnit = GeminiSchemas.singleFoodRatioSchema(AppLanguage.EN)["properties"]!!
            .jsonObject["detailed_unit"]!!.jsonObject
        val enumVals = enDetailedUnit["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("g", "mg", "ml"), enumVals)

        val enRequired = GeminiSchemas.singleFoodRatioSchema(AppLanguage.EN)["required"]!!
            .jsonArray.map { it.jsonPrimitive.content }
        assertFalse(enRequired.contains("name_localized"))
        assertFalse(enRequired.contains("friendly_unit_localized"))

        val heProps = GeminiSchemas.singleFoodRatioSchema(AppLanguage.HE)["properties"]!!.jsonObject
        assertTrue(heProps.containsKey("name_localized"))
        assertTrue(heProps.containsKey("friendly_unit_localized"))
        val heRequired = GeminiSchemas.singleFoodRatioSchema(AppLanguage.HE)["required"]!!
            .jsonArray.map { it.jsonPrimitive.content }
        assertTrue(heRequired.contains("name_localized"))
        assertTrue(heRequired.contains("friendly_unit_localized"))
    }

    @Test
    fun translateFoodTerms_sendsTranslationRequestAndMapsResponse() = runTest {
        val innerJson = """{"translations":[{"source":"Boiled Egg","translated":"Huevo cocido"},{"source":"egg","translated":"huevo"}]}"""
            .replace("\"", "\\\"")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "int_tr_1",
                  "status": "completed",
                  "steps": [
                    {
                      "type": "model_output",
                      "content": [{"type": "text", "text": "$innerJson"}]
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val translated = client.translateFoodTerms(
            apiKey = "test-key",
            englishTerms = listOf("Boiled Egg", "egg"),
            targetLanguage = AppLanguage.ES
        )
        val req = server.takeRequest()
        assertEquals("/v1beta/interactions", req.path)
        assertEquals("Huevo cocido", translated["Boiled Egg"])
        assertEquals("huevo", translated["egg"])
    }

    @Test
    fun translateFoodTerms_toEnglishSendsRequestAndMapsResponse() = runTest {
        val innerJson = """{"translations":[{"source":"חמאה","translated":"Butter"},{"source":"כף","translated":"tablespoon"}]}"""
            .replace("\"", "\\\"")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "id": "int_tr_en",
                  "status": "completed",
                  "steps": [
                    {
                      "type": "model_output",
                      "content": [{"type": "text", "text": "$innerJson"}]
                    }
                  ]
                }
                """.trimIndent()
            )
        )

        val translated = client.translateFoodTerms(
            apiKey = "test-key",
            englishTerms = listOf("חמאה", "כף"),
            targetLanguage = AppLanguage.EN
        )
        val req = server.takeRequest()
        assertEquals("/v1beta/interactions", req.path)
        assertEquals("Butter", translated["חמאה"])
        assertEquals("tablespoon", translated["כף"])
    }

    @Test
    fun dailySummarySchema_isOpenAiStrictCompatibleAndParsesNullableSections() = runTest {
        val rawSchema = GeminiSchemas.dailySummarySchema(AppLanguage.HE)
        val strictSchema = GeminiSchemas.stripConstraintsForOpenAi(rawSchema).jsonObject
        val props = strictSchema["properties"]!!.jsonObject.keys
        val required = strictSchema["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(props, required)
        assertEquals("false", strictSchema["additionalProperties"]!!.jsonPrimitive.content)

        val innerJson = """
            {
              "headline": "Strong Protein Day",
              "overview": "Solid adherence to your window with high protein.",
              "daily_meals": "Your beef and eggs kept protein high.",
              "schedule_and_targets": "You ate inside your window and hit protein.",
              "activity": null,
              "weight_and_goal": "Weight trend is moving down steadily.",
              "actionable_tips": ["Add veggies tomorrow", "Stay hydrated"]
            }
        """.trimIndent().replace("\"", "\\\"").replace("\n", "")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"ds_1","status":"completed","outputs":[{"type":"text","text":"$innerJson"}]}"""
            )
        )
        val dto = client.generateDailySummary(
            apiKey = "test-key",
            summaryContextJson = """{"target_date":"2026-12-10"}""",
            targetLanguage = AppLanguage.EN,
            isImperial = false
        )
        assertEquals("Strong Protein Day", dto.headline)
        assertNull(dto.activity)
        assertEquals("Weight trend is moving down steadily.", dto.weightAndGoal)
        assertEquals(2, dto.actionableTips.size)
    }

    @Test
    fun dailySummaryFollowUp_promptAvoidsRecapSchemaIsStrictAndParsesAnswer() = runTest {
        val sysPrompt = AiPrompts.dailySummarySystem(AppLanguage.EN, isImperial = false)
        assertTrue(sysPrompt.contains("do NOT recite or list out every food item"))

        val rawSchema = GeminiSchemas.dailySummaryFollowUpSchema(AppLanguage.HE)
        val strictSchema = GeminiSchemas.stripConstraintsForOpenAi(rawSchema).jsonObject
        val props = strictSchema["properties"]!!.jsonObject.keys
        val required = strictSchema["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(props, required)
        assertEquals("false", strictSchema["additionalProperties"]!!.jsonPrimitive.content)

        val innerJson = """{"answer":"Add leafy greens and berries tomorrow for more fiber."}"""
            .replace("\"", "\\\"")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"id":"fu_1","status":"completed","outputs":[{"type":"text","text":"$innerJson"}]}"""
            )
        )
        val dto = client.askDailySummaryFollowUp(
            apiKey = "test-key",
            summaryContextJson = """{"target_date":"2026-12-20"}""",
            summaryJson = """{"headline":"Strong Protein Day"}""",
            previousFollowUpsJson = "[]",
            question = "How can I increase fiber tomorrow?",
            targetLanguage = AppLanguage.EN,
            isImperial = false
        )
        assertEquals("Add leafy greens and berries tomorrow for more fiber.", dto.answer)
    }

    @Test
    fun savedFoodScan_schemaIsStrictAndCloudProxyRouteParsesLocalizedItems() = runTest {
        val rawSchema = GeminiSchemas.savedFoodScanSchema(AppLanguage.HE)
        val strictSchema = GeminiSchemas.stripConstraintsForOpenAi(rawSchema).jsonObject
        val itemObj = strictSchema["properties"]!!.jsonObject["items"]!!.jsonObject["items"]!!.jsonObject
        val itemProps = itemObj["properties"]!!.jsonObject.keys
        val itemReq = itemObj["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(itemProps, itemReq)
        assertTrue(itemProps.contains("name_localized"))
        assertTrue(itemProps.contains("friendly_unit_localized"))

        val proxyClient = CloudProxyFoodAiClient(baseUrl = server.url("/").toString())
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "data": {
                    "items": [
                      {
                        "name": "Spaghetti and Meatballs",
                        "friendly_amount": 1,
                        "friendly_unit": "plate",
                        "detailed_amount": 350,
                        "detailed_unit": "g",
                        "calories": 520,
                        "protein_g": 28,
                        "carbs_g": 62,
                        "fat_g": 17,
                        "name_localized": "ספגטי וקציצות",
                        "friendly_unit_localized": "צלחת"
                      }
                    ]
                  },
                  "quota": { "used": 2, "limit": 30 }
                }
                """.trimIndent()
            )
        )
        val dto = proxyClient.scanSavedFoodsFromPhoto(
            apiKey = "user:pass",
            jpegBase64 = "ZmFrZQ==",
            mode = SavedFoodScanMode.COMBINED,
            userNote = "Homemade turkey meatballs",
            provider = AiProvider.BUILT_IN,
            targetLanguage = AppLanguage.HE
        )
        val req = server.takeRequest()
        assertEquals("/ai/saved-food-scan", req.path)
        val sentBody = req.body.readUtf8()
        assertTrue(sentBody.contains("\"mode\":\"combined\""))
        assertTrue(sentBody.contains("\"language\":\"he\""))
        assertEquals(1, dto.items.size)
        assertEquals("Spaghetti and Meatballs", dto.items[0].name)
        assertEquals("ספגטי וקציצות", dto.items[0].nameLocalized)
    }

    @Test
    fun autoTargets_percentageSchemaIsStrictAndParsesDynamicActivitySplit() {
        val strictSchema = GeminiSchemas.stripConstraintsForOpenAi(GeminiSchemas.autoTargetsSchema).jsonObject
        val props = strictSchema["properties"]!!.jsonObject.keys
        val required = strictSchema["required"]!!.jsonArray.map { it.jsonPrimitive.content }.toSet()
        assertEquals(props, required)
        assertTrue(props.contains("protein_pct"))
        assertTrue(props.contains("activity_protein_pct"))

        val dto = AutoTargetsDto(
            restingCalories = 2300,
            dailyDeficitTarget = 500,
            proteinPct = 30,
            carbsPct = 40,
            fatPct = 30,
            activityProteinPct = 0,
            activityCarbsPct = 65,
            activityFatPct = 35
        )
        val targets = dto.toNutritionTargets()
        assertEquals(1800, targets.calories)
        assertEquals(135, targets.proteinGrams)
        assertEquals(180, targets.carbsGrams)
        assertEquals(60, targets.fatGrams)
        assertEquals(0, targets.activityProteinPct)
        assertEquals(65, targets.activityCarbsPct)
        assertEquals(35, targets.activityFatPct)

        val userPrompt = AiPrompts.autoTargetsUser(
            sex = BiologicalSex.MALE,
            ageYears = 30,
            heightCm = 180.0,
            currentWeightKg = 85.0,
            desiredWeightKg = 75.0,
            userNotes = "Strict keto diet"
        )
        assertTrue(userPrompt.contains("Strict keto diet"))
    }
}