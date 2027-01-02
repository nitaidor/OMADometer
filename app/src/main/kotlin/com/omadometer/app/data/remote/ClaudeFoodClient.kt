package com.omadometer.app.data.remote

import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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

@Serializable
private data class ClaudeMessagesResponseDto(
    val content: List<ClaudeContentBlockDto> = emptyList()
)

@Serializable
private data class ClaudeContentBlockDto(
    val type: String? = null,
    val name: String? = null,
    val input: JsonElement? = null,
    val text: String? = null
)

class ClaudeFoodClient(
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val modelName: String = DEFAULT_MODEL,
    private val httpClient: OkHttpClient = GeminiInteractionsClient.defaultHttpClient()
) : FoodAiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun validateApiKey(
        apiKey: String,
        provider: AiProvider
    ): ApiKeyCheckResult = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.INVALID,
                message = "API key is empty."
            )
        }

        val endpoint = baseUrl.trimEnd('/') + "/v1/models?limit=1"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-api-key", trimmedKey)
            .addHeader("anthropic-version", ANTHROPIC_VERSION)
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (io: IOException) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.NETWORK_ERROR,
                message = friendlyNetworkErrorMessage(io)
            )
        }

        response.use { res ->
            val bodyString = res.body.string()
            if (res.isSuccessful) {
                return@withContext ApiKeyCheckResult(
                    status = ApiKeyValidationStatus.VALID,
                    message = "Claude key is valid and ready."
                )
            }

            val snippet = extractErrorMessageSnippet(bodyString)
            return@withContext when {
                res.code == 401 || res.code == 403 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Invalid or unauthorized Claude API key (HTTP ${res.code})." }
                    )
                res.code == 429 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.RATE_LIMITED,
                        message = "Claude quota or rate limit reached (HTTP 429)."
                    )
                res.code >= 500 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.NETWORK_ERROR,
                        message = "Claude server error (HTTP ${res.code}) while validating."
                    )
                else ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Claude key rejected (HTTP ${res.code})." }
                    )
            }
        }
    }

    override suspend fun scanMealPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        savedFoodsContext: String?,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): PhotoMealScanDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "image")
                put("source", buildJsonObject {
                    put("type", "base64")
                    put("media_type", mimeType)
                    put("data", jpegBase64)
                })
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.photoScanUser(userNote))
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.photoScanSystem(savedFoodsContext, targetLanguage),
            userContent = content,
            schema = GeminiSchemas.photoScanSchema(targetLanguage)
        )
        return decodeJson(jsonText)
    }

    override suspend fun scanSavedFoodsFromPhoto(
        apiKey: String,
        jpegBase64: String,
        mimeType: String,
        mode: SavedFoodScanMode,
        userNote: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "image")
                put("source", buildJsonObject {
                    put("type", "base64")
                    put("media_type", mimeType)
                    put("data", jpegBase64)
                })
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodScanUser(mode, userNote))
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodScanSystem(mode, targetLanguage),
            userContent = content,
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(jsonText)
    }

    override suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodTextUser(rawFoodsText, mode))
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodTextSystem(mode, targetLanguage),
            userContent = content,
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(jsonText)
    }

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.textBatchUser(rawFoodsText))
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.textBatchSystem(savedFoodsContext, targetLanguage),
            userContent = content,
            schema = GeminiSchemas.textBatchSchema(targetLanguage)
        )
        return decodeJson(jsonText)
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.singleFoodUser(foodName))
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.singleFoodSystem(targetLanguage),
            userContent = content,
            schema = GeminiSchemas.singleFoodRatioSchema(targetLanguage)
        )
        return decodeJson(jsonText)
    }

    override suspend fun translateFoodTerms(
        apiKey: String,
        englishTerms: List<String>,
        targetLanguage: AppLanguage,
        provider: AiProvider
    ): Map<String, String> {
        val cleaned = englishTerms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) {
            return emptyMap()
        }
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.translateFoodTermsUser(cleaned))
            })
        }
        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.translateFoodTermsSystem(targetLanguage),
            userContent = content,
            schema = GeminiSchemas.translateFoodTermsSchema
        )
        val parsed: FoodTermsTranslationDto = decodeJson(jsonText)
        return parsed.translations
            .mapNotNull { entry ->
                val src = entry.source.trim()
                val dst = entry.translated.trim()
                if (src.isNotEmpty() && dst.isNotEmpty()) src to dst else null
            }
            .toMap()
    }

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
    ): AutoTargetsDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put(
                    "text",
                    AiPrompts.autoTargetsUser(
                        sex = sex,
                        ageYears = ageYears,
                        heightCm = heightCm,
                        currentWeightKg = currentWeightKg,
                        desiredWeightKg = desiredWeightKg,
                        activityLevel = activityLevel,
                        userNotes = userNotes
                    )
                )
            })
        }

        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.AUTO_TARGETS_SYSTEM,
            userContent = content,
            schema = GeminiSchemas.autoTargetsSchema
        )
        return decodeJson(jsonText)
    }

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.dailySummaryUser(summaryContextJson))
            })
        }
        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummarySystem(targetLanguage, isImperial),
            userContent = content,
            schema = GeminiSchemas.dailySummarySchema(targetLanguage),
            maxTokens = 4096
        )
        return decodeJson(jsonText)
    }

    override suspend fun askDailySummaryFollowUp(
        apiKey: String,
        summaryContextJson: String,
        summaryJson: String,
        previousFollowUpsJson: String,
        question: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryFollowUpDto {
        val content = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put(
                    "text",
                    AiPrompts.dailySummaryFollowUpUser(
                        summaryContextJson = summaryContextJson,
                        summaryJson = summaryJson,
                        previousFollowUpsJson = previousFollowUpsJson,
                        question = question
                    )
                )
            })
        }
        val jsonText = executeStructuredToolCall(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummaryFollowUpSystem(targetLanguage, isImperial),
            userContent = content,
            schema = GeminiSchemas.dailySummaryFollowUpSchema(targetLanguage),
            maxTokens = 2048
        )
        return decodeJson(jsonText)
    }

    private suspend fun executeStructuredToolCall(
        apiKey: String,
        systemInstruction: String,
        userContent: JsonArray,
        schema: JsonObject,
        maxTokens: Int = 2048
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active Claude API key configured. Add a key in Settings."
            )
        }

        val modelsToTry = if (modelName == DEFAULT_MODEL) FALLBACK_MODELS else listOf(modelName)
        var lastException: GeminiApiException? = null
        val endpoint = baseUrl.trimEnd('/') + "/v1/messages"

        for (candidateModel in modelsToTry) {
            val payload = buildJsonObject {
                put("model", candidateModel)
                put("max_tokens", maxTokens)
                put("temperature", 0.2)
                put("system", systemInstruction)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", userContent)
                    })
                })
                put("tools", buildJsonArray {
                    add(buildJsonObject {
                        put("name", TOOL_NAME)
                        put("description", "Submit the structured JSON nutrition result.")
                        put("input_schema", schema)
                    })
                })
                put("tool_choice", buildJsonObject {
                    put("type", "tool")
                    put("name", TOOL_NAME)
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("x-api-key", trimmedKey)
                .addHeader("anthropic-version", ANTHROPIC_VERSION)
                .addHeader("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            val response = try {
                httpClient.newCall(request).execute()
            } catch (io: IOException) {
                throw GeminiApiException(
                    kind = GeminiErrorKind.NETWORK,
                    message = friendlyNetworkErrorMessage(io),
                    cause = io
                )
            }

            response.use { res ->
                val bodyString = res.body.string()
                if (res.isSuccessful) {
                    return@withContext extractToolJson(bodyString)
                }

                val mapped = mapHttpError(res.code, bodyString)
                if (res.code == 404 || res.code == 503 || res.code == 529) {
                    lastException = mapped
                } else {
                    throw mapped
                }
            }
        }

        throw lastException ?: GeminiApiException(
            kind = GeminiErrorKind.SERVER_ERROR,
            message = "Claude is temporarily unavailable. Please try again."
        )
    }

    private fun extractToolJson(rawBody: String): String {
        val parsed = try {
            json.decodeFromString<ClaudeMessagesResponseDto>(rawBody)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Could not parse Claude response.",
                cause = e
            )
        }

        val toolInput = parsed.content
            .firstOrNull { it.type == "tool_use" && it.input != null }
            ?.input
            ?.toString()
        if (!toolInput.isNullOrBlank()) return toolInput

        val textFallback = parsed.content
            .firstOrNull { it.type == "text" && !it.text.isNullOrBlank() }
            ?.text
            ?.trim()
        if (!textFallback.isNullOrBlank()) return textFallback

        throw GeminiApiException(
            kind = GeminiErrorKind.PARSE_ERROR,
            message = "Claude returned an empty output."
        )
    }

    private inline fun <reified T> decodeJson(payload: String): T {
        return try {
            json.decodeFromString<T>(payload)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Claude returned unexpected JSON structure.",
                cause = e
            )
        }
    }

    private fun mapHttpError(code: Int, body: String): GeminiApiException {
        val kind = when {
            code == 401 || code == 403 -> GeminiErrorKind.UNAUTHORIZED
            code == 429 -> GeminiErrorKind.RATE_LIMITED
            code in 400..499 -> GeminiErrorKind.INVALID_REQUEST
            else -> GeminiErrorKind.SERVER_ERROR
        }
        val snippet = extractErrorMessageSnippet(body)
        val friendlyMessage = when (kind) {
            GeminiErrorKind.UNAUTHORIZED ->
                "Claude API key rejected (HTTP $code). Verify or switch your active key in Settings. $snippet".trim()
            GeminiErrorKind.RATE_LIMITED ->
                "Rate limit / quota reached on active Claude API key (HTTP 429)."
            GeminiErrorKind.INVALID_REQUEST ->
                "Request rejected by Claude (HTTP $code). $snippet".trim()
            else ->
                if (code == 503 || code == 529) {
                    "Claude is temporarily busy (HTTP $code). Please retry in a few seconds."
                } else {
                    "Claude service error (HTTP $code). $snippet".trim()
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

    companion object {
        const val DEFAULT_BASE_URL = "https://api.anthropic.com"
        const val DEFAULT_MODEL = "claude-sonnet-4-5"
        private const val ANTHROPIC_VERSION = "2023-06-01"
        private const val TOOL_NAME = "submit_nutrition_result"
        private val FALLBACK_MODELS = listOf(
            "claude-sonnet-4-5",
            "claude-sonnet-4-20250514",
            "claude-haiku-4-5-20251001",
            "claude-3-5-sonnet-latest",
            "claude-3-5-haiku-latest"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}