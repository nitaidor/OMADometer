package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ApiKeyValidationStatus
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class GeminiErrorKind {
    MISSING_API_KEY,
    UNAUTHORIZED,
    RATE_LIMITED,
    INVALID_REQUEST,
    SERVER_ERROR,
    NETWORK,
    PARSE_ERROR
}

class GeminiApiException(
    val kind: GeminiErrorKind,
    val httpStatus: Int? = null,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)

data class ApiKeyCheckResult(
    val status: ApiKeyValidationStatus,
    val message: String
)

interface FoodAiClient {
    suspend fun validateApiKey(apiKey: String): ApiKeyCheckResult

    suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String = "image/jpeg",
        savedFoodsContext: String? = null
    ): PhotoMealScanDto

    suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String? = null
    ): TextBatchMealDto

    suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String? = null
    ): AiFoodRatioDto
}

@Serializable
private data class InteractionResponseDto(
    val id: String? = null,
    val status: String? = null,
    val steps: List<InteractionStepDto> = emptyList(),
    val outputs: List<InteractionContentDto> = emptyList(),
    val errors: List<InteractionErrorDto> = emptyList()
)

@Serializable
private data class InteractionStepDto(
    val type: String? = null,
    val content: List<InteractionContentDto> = emptyList()
)

@Serializable
private data class InteractionContentDto(
    val type: String? = null,
    val text: String? = null
)

@Serializable
private data class InteractionErrorDto(
    val code: String? = null,
    val message: String? = null
)

class GeminiInteractionsClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val modelName: String = DEFAULT_MODEL,
    private val httpClient: OkHttpClient = defaultHttpClient()
) : FoodAiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun validateApiKey(apiKey: String): ApiKeyCheckResult = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.INVALID,
                message = "API key is empty."
            )
        }

        val endpoint = baseUrl.trimEnd('/') + "/v1beta/models?pageSize=1"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", trimmedKey)
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (io: IOException) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.NETWORK_ERROR,
                message = "Network error while checking key: ${io.localizedMessage ?: "connection failed"}"
            )
        }

        response.use { res ->
            val bodyString = res.body.string()
            if (res.isSuccessful) {
                return@withContext ApiKeyCheckResult(
                    status = ApiKeyValidationStatus.VALID,
                    message = "Key is valid and ready."
                )
            }

            val snippet = extractErrorMessageSnippet(bodyString)
            return@withContext when {
                res.code == 401 || res.code == 403 || isInvalidApiKeyBody(res.code, bodyString) ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Invalid or unauthorized API key (HTTP ${res.code})." }
                    )
                res.code == 429 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.RATE_LIMITED,
                        message = "Quota or rate limit reached (HTTP 429)."
                    )
                res.code >= 500 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.NETWORK_ERROR,
                        message = "Gemini server error (HTTP ${res.code}) while validating."
                    )
                else ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Key rejected (HTTP ${res.code})." }
                    )
            }
        }
    }

    override suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        savedFoodsContext: String?
    ): PhotoMealScanDto {
        val chartContextPrompt = if (!savedFoodsContext.isNullOrBlank()) {
            "\n\nUSER'S SAVED FOOD CONVERSION CHART:\n$savedFoodsContext\nCRITICAL: If any detected food item matches a food in the user's saved chart above, you MUST use that exact food name, friendly unit, detailed unit, and baseline calories/macros."
        } else {
            ""
        }

        val systemInstruction = """
            You are a nutrition and portion estimation assistant.
            Analyze the meal photo and identify each distinct food visible.
            For EVERY food item:
            1. Estimate the visible portion in BOTH:
               - a natural household/friendly unit tailored to that specific food (e.g., spoons, teaspoons, cup, slice, egg, piece, fillet)
               - an appropriate precise metric unit tailored to that specific food (e.g., g, mg, ml)
            2. Provide realistic calories, protein_g, carbs_g, and fat_g for that estimated visible portion.
            3. Ensure friendly_amount > 0 and detailed_amount > 0.$chartContextPrompt
        """.trimIndent()

        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "image")
                put("data", jpegBase64)
                put("mime_type", mimeType)
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", "List all foods in this meal photo with friendly portions, exact metric equivalents, calories, and macronutrients.")
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = systemInstruction,
            input = input,
            schema = GeminiSchemas.photoScanSchema
        )
        return decodeJson(rawOutput)
    }

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?
    ): TextBatchMealDto {
        val chartContextPrompt = if (!savedFoodsContext.isNullOrBlank()) {
            "\n\nUSER'S SAVED FOOD CONVERSION CHART:\n$savedFoodsContext\nCRITICAL: If any item matches a food in the user's saved chart above, use that exact food name, friendly unit, detailed unit, and baseline calories/macros."
        } else {
            ""
        }

        val systemInstruction = """
            You are a nutrition and portion ratio assistant.
            The user entered a list of foods they ate (without a photo).
            For EVERY food item in the list:
            1. Return a clean baseline conversion entry with a food-appropriate friendly unit (e.g., spoons, egg, slice, cup, piece) and precise metric unit (e.g., g, mg, ml), plus calories, protein_g, carbs_g, and fat_g for that baseline portion (friendly_amount > 0, detailed_amount > 0).
            2. CRITICAL: Check whether the user explicitly typed a quantity for that specific food, written as digits OR English words (e.g., '2 boiled eggs', 'four boiled eggs', 'half an avocado', 'two slices of pizza', '150g steak', '3 spoons rice'):
               - If they wrote a quantity (whether in digits or English words like 'one', 'two', 'three', 'four', 'half', etc.), convert that quantity into a numeric Double for explicit_amount (e.g., 4.0 for 'four boiled eggs', 0.5 for 'half an avocado', 2.0 for 'two slices pizza') and set explicit_unit_kind to 'friendly' or 'detailed' matching the unit they wrote (and ensure the food's unit matches).
               - If they wrote NO quantity (e.g., 'boiled eggs', 'steak', 'rice'), set explicit_amount to null and explicit_unit_kind to null.$chartContextPrompt
        """.trimIndent()

        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", "Analyze these foods and return their baseline conversion ratios and any explicit quantities:\n$rawFoodsText")
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = systemInstruction,
            input = input,
            schema = GeminiSchemas.textBatchSchema
        )
        return decodeJson(rawOutput)
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?
    ): AiFoodRatioDto {
        val chartContextPrompt = if (!savedFoodsContext.isNullOrBlank()) {
            "\n\nUSER'S SAVED FOOD CONVERSION CHART:\n$savedFoodsContext\nCRITICAL: If the requested food matches or is a synonym/variant of a food in the user's saved chart above, you MUST return that exact saved food name, friendly unit, detailed unit, and baseline calories/macros."
        } else {
            ""
        }

        val systemInstruction = """
            You are a nutrition ratio assistant.
            Given a single food item name, return ONE standard baseline conversion unit (typically 1 natural friendly unit such as 1 egg, 1 spoon, 1 slice, 1 cup, or 1 serving) along with its exact metric weight/volume equivalent (g, mg, or ml), calories, protein_g, carbs_g, and fat_g.
            Ensure friendly_amount > 0 and detailed_amount > 0.$chartContextPrompt
        """.trimIndent()

        val input = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", "Food item: $foodName")
            })
        }

        val rawOutput = executeInteraction(
            apiKey = apiKey,
            systemInstruction = systemInstruction,
            input = input,
            schema = GeminiSchemas.singleFoodRatioSchema
        )
        return decodeJson(rawOutput)
    }

    private suspend fun executeInteraction(
        apiKey: String,
        systemInstruction: String,
        input: JsonArray,
        schema: JsonObject
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active Gemini API key configured. Add a key in Settings."
            )
        }

        val modelsToTry = if (modelName == DEFAULT_MODEL) {
            FALLBACK_MODELS
        } else {
            listOf(modelName)
        }

        var lastException: GeminiApiException? = null
        val endpoint = baseUrl.trimEnd('/') + "/v1beta/interactions"

        for (candidateModel in modelsToTry) {
            val requestPayload = buildJsonObject {
                put("model", candidateModel)
                put("store", false)
                put("system_instruction", systemInstruction)
                put("input", input)
                put("generation_config", buildJsonObject {
                    put("temperature", 0.2)
                })
                put("response_format", buildJsonObject {
                    put("type", "text")
                    put("mime_type", "application/json")
                    put("schema", schema)
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-goog-api-key", trimmedKey)
                .addHeader("Content-Type", "application/json")
                .post(requestPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val response = try {
                httpClient.newCall(request).execute()
            } catch (io: IOException) {
                throw GeminiApiException(
                    kind = GeminiErrorKind.NETWORK,
                    message = "Network error contacting Gemini API: ${io.localizedMessage ?: "connection failed"}",
                    cause = io
                )
            }

            response.use { res ->
                val bodyString = res.body.string()
                if (res.isSuccessful) {
                    return@withContext extractOutputText(bodyString)
                }

                val mapped = mapHttpError(res.code, bodyString)
                if (res.code == 503 || res.code == 404) {
                    lastException = mapped
                } else {
                    throw mapped
                }
            }
        }

        throw lastException ?: GeminiApiException(
            kind = GeminiErrorKind.SERVER_ERROR,
            message = "Gemini is temporarily unavailable. Please try again."
        )
    }

    internal fun extractOutputText(rawResponseJson: String): String {
        val parsed = try {
            json.decodeFromString<InteractionResponseDto>(rawResponseJson)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Could not parse Gemini response envelope.",
                cause = e
            )
        }

        if (parsed.status == "failed") {
            val detail = parsed.errors.firstOrNull()?.message ?: "Gemini interaction failed."
            throw GeminiApiException(kind = GeminiErrorKind.SERVER_ERROR, message = detail)
        }

        val fromSteps = parsed.steps
            .asReversed()
            .firstOrNull { it.type == "model_output" }
            ?.content
            ?.filter { it.type == "text" && !it.text.isNullOrBlank() }
            ?.joinToString("") { it.text.orEmpty() }
            ?.trim()
            ?.stripCodeFences()

        val fromOutputs = if (fromSteps.isNullOrBlank()) {
            parsed.outputs
                .filter { (it.type == null || it.type == "text") && !it.text.isNullOrBlank() }
                .joinToString("") { it.text.orEmpty() }
                .trim()
                .stripCodeFences()
        } else {
            null
        }

        val fromAnyStep = if (fromSteps.isNullOrBlank() && fromOutputs.isNullOrBlank()) {
            parsed.steps
                .asReversed()
                .firstNotNullOfOrNull { step ->
                    step.content
                        .filter { !it.text.isNullOrBlank() }
                        .joinToString("") { it.text.orEmpty() }
                        .trim()
                        .stripCodeFences()
                        .takeIf { it.isNotEmpty() }
                }
        } else {
            null
        }

        val text = fromSteps?.takeIf { it.isNotBlank() }
            ?: fromOutputs?.takeIf { it.isNotBlank() }
            ?: fromAnyStep

        if (text.isNullOrBlank()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Gemini returned an empty model output."
            )
        }
        return text
    }

    private inline fun <reified T> decodeJson(payload: String): T {
        return try {
            json.decodeFromString<T>(payload)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Gemini returned unexpected JSON structure.",
                cause = e
            )
        }
    }

    private fun isInvalidApiKeyBody(code: Int, body: String): Boolean {
        if (code != 400) return false
        val upper = body.uppercase()
        return upper.contains("API_KEY_INVALID") ||
            upper.contains("API KEY NOT VALID") ||
            upper.contains("INVALID_ARGUMENT") && upper.contains("KEY")
    }

    private fun mapHttpError(code: Int, body: String): GeminiApiException {
        val kind = when {
            code == 401 || code == 403 || isInvalidApiKeyBody(code, body) -> GeminiErrorKind.UNAUTHORIZED
            code == 429 -> GeminiErrorKind.RATE_LIMITED
            code in 400..499 -> GeminiErrorKind.INVALID_REQUEST
            else -> GeminiErrorKind.SERVER_ERROR
        }
        val snippet = extractErrorMessageSnippet(body)
        val friendlyMessage = when (kind) {
            GeminiErrorKind.UNAUTHORIZED ->
                "API key rejected (HTTP $code). Verify or switch your active key in Settings. $snippet".trim()
            GeminiErrorKind.RATE_LIMITED ->
                "Rate limit / quota reached on active API key (HTTP 429). Wait a moment or switch keys in Settings."
            GeminiErrorKind.INVALID_REQUEST ->
                "Request rejected by Gemini (HTTP $code). $snippet".trim()
            else ->
                if (code == 503) {
                    "Gemini is temporarily busy (HTTP 503). Please retry in a few seconds."
                } else {
                    "Gemini service error (HTTP $code). $snippet".trim()
                }
        }
        return GeminiApiException(kind = kind, httpStatus = code, message = friendlyMessage)
    }

    private fun extractErrorMessageSnippet(body: String): String {
        val obj = runCatching { json.decodeFromString<JsonObject>(body) }.getOrNull() ?: return ""
        val errObj = obj["error"] as? JsonObject
        val msg = runCatching { errObj?.get("message")?.jsonPrimitive?.contentOrNull }.getOrNull()
        return msg?.take(350).orEmpty()
    }

    private fun String.stripCodeFences(): String {
        val trimmed = trim()
        if (!trimmed.startsWith("```")) return trimmed
        val firstNewline = trimmed.indexOf('\n')
        val lastFence = trimmed.lastIndexOf("```")
        return if (firstNewline != -1 && lastFence > firstNewline) {
            trimmed.substring(firstNewline + 1, lastFence).trim()
        } else {
            trimmed
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"
        const val DEFAULT_MODEL = "gemini-4-hydrogen"
        private val FALLBACK_MODELS = listOf(
            "gemini-4-hydrogen",
            "gemini-3.8-flash",
            "gemini-3.7-flash",
            "gemini-3.5-flash"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}