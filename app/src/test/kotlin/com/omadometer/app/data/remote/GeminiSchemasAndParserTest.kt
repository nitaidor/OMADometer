package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ApiKeyValidationStatus
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":{"message":"quota"}}"""))
        val rateLimited = client.validateApiKey("quota-key")
        assertEquals(ApiKeyValidationStatus.RATE_LIMITED, rateLimited.status)

        val empty = client.validateApiKey("   ")
        assertEquals(ApiKeyValidationStatus.INVALID, empty.status)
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
}