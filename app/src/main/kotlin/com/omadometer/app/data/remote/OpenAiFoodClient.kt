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
private data class OpenAiChatResponseDto(
    val choices: List<OpenAiChoiceDto> = emptyList()
)

@Serializable
private data class OpenAiChoiceDto(
    val message: OpenAiMessageDto? = null
)

@Serializable
private data class OpenAiMessageDto(
    val content: String? = null,
    val refusal: String? = null
)

class OpenAiFoodClient(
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

        val endpoint = baseUrl.trimEnd('/') + "/v1/models"
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $trimmedKey")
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
                    message = "ChatGPT key is valid and ready."
                )
            }

            val snippet = extractErrorMessageSnippet(bodyString)
            return@withContext when {
                res.code == 401 || res.code == 403 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "Invalid or unauthorized OpenAI API key (HTTP ${res.code})." }
                    )
                res.code == 429 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.RATE_LIMITED,
                        message = "OpenAI quota or rate limit reached (HTTP 429)."
                    )
                res.code >= 500 ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.NETWORK_ERROR,
                        message = "OpenAI server error (HTTP ${res.code}) while validating."
                    )
                else ->
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.INVALID,
                        message = snippet.ifEmpty { "OpenAI key rejected (HTTP ${res.code})." }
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
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "image_url")
                put("image_url", buildJsonObject {
                    put("url", "data:$mimeType;base64,$jpegBase64")
                })
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.photoScanUser(userNote))
            })
        }

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.photoScanSystem(savedFoodsContext, targetLanguage),
            userContent = userContent,
            schemaName = "photo_meal_scan",
            schema = GeminiSchemas.photoScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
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
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "image_url")
                put("image_url", buildJsonObject {
                    put("url", "data:$mimeType;base64,$jpegBase64")
                })
            })
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodScanUser(mode, userNote))
            })
        }

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodScanSystem(mode, targetLanguage),
            userContent = userContent,
            schemaName = "saved_food_scan",
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.savedFoodTextUser(rawFoodsText, mode))
            })
        }

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.savedFoodTextSystem(mode, targetLanguage),
            userContent = userContent,
            schemaName = "saved_food_text",
            schema = GeminiSchemas.savedFoodScanSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto {
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.textBatchUser(rawFoodsText))
            })
        }

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.textBatchSystem(savedFoodsContext, targetLanguage),
            userContent = userContent,
            schemaName = "text_batch_meal",
            schema = GeminiSchemas.textBatchSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto {
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.singleFoodUser(foodName))
            })
        }

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.singleFoodSystem(targetLanguage),
            userContent = userContent,
            schemaName = "single_food_ratio",
            schema = GeminiSchemas.singleFoodRatioSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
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
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.translateFoodTermsUser(cleaned))
            })
        }
        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.translateFoodTermsSystem(targetLanguage),
            userContent = userContent,
            schemaName = "translate_food_terms",
            schema = GeminiSchemas.translateFoodTermsSchema
        )
        val parsed: FoodTermsTranslationDto = decodeJson(rawOutput)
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
        val userContent = buildJsonArray {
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

        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.AUTO_TARGETS_SYSTEM,
            userContent = userContent,
            schemaName = "auto_nutrition_targets",
            schema = GeminiSchemas.autoTargetsSchema
        )
        return decodeJson(rawOutput)
    }

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto {
        val userContent = buildJsonArray {
            add(buildJsonObject {
                put("type", "text")
                put("text", AiPrompts.dailySummaryUser(summaryContextJson))
            })
        }
        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummarySystem(targetLanguage, isImperial),
            userContent = userContent,
            schemaName = "daily_summary",
            schema = GeminiSchemas.dailySummarySchema(targetLanguage)
        )
        return decodeJson(rawOutput)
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
        val userContent = buildJsonArray {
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
        val rawOutput = executeChatCompletion(
            apiKey = apiKey,
            systemInstruction = AiPrompts.dailySummaryFollowUpSystem(targetLanguage, isImperial),
            userContent = userContent,
            schemaName = "daily_summary_followup",
            schema = GeminiSchemas.dailySummaryFollowUpSchema(targetLanguage)
        )
        return decodeJson(rawOutput)
    }

    private suspend fun executeChatCompletion(
        apiKey: String,
        systemInstruction: String,
        userContent: JsonArray,
        schemaName: String,
        schema: JsonObject
    ): String = withContext(Dispatchers.IO) {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isEmpty()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "No active ChatGPT API key configured. Add a key in Settings."
            )
        }

        val strictSchema = GeminiSchemas.stripConstraintsForOpenAi(schema)
        val modelsToTry = if (modelName == DEFAULT_MODEL) FALLBACK_MODELS else listOf(modelName)
        var lastException: GeminiApiException? = null
        val endpoint = baseUrl.trimEnd('/') + "/v1/chat/completions"

        for (candidateModel in modelsToTry) {
            val payload = buildJsonObject {
                put("model", candidateModel)
                put("temperature", 0.2)
                put("messages", buildJsonArray {
                    add(buildJsonObject {
                        put("role", "system")
                        put("content", systemInstruction)
                    })
                    add(buildJsonObject {
                        put("role", "user")
                        put("content", userContent)
                    })
                })
                put("response_format", buildJsonObject {
                    put("type", "json_schema")
                    put("json_schema", buildJsonObject {
                        put("name", schemaName)
                        put("strict", true)
                        put("schema", strictSchema)
                    })
                })
            }

            val request = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer $trimmedKey")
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
                    return@withContext extractOutputContent(bodyString)
                }

                val mapped = mapHttpError(res.code, bodyString)
                if (res.code == 404 || res.code == 503) {
                    lastException = mapped
                } else {
                    throw mapped
                }
            }
        }

        throw lastException ?: GeminiApiException(
            kind = GeminiErrorKind.SERVER_ERROR,
            message = "OpenAI is temporarily unavailable. Please try again."
        )
    }

    private fun extractOutputContent(rawBody: String): String {
        val parsed = try {
            json.decodeFromString<OpenAiChatResponseDto>(rawBody)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "Could not parse OpenAI response.",
                cause = e
            )
        }

        val message = parsed.choices.firstOrNull()?.message
        if (!message?.refusal.isNullOrBlank()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.INVALID_REQUEST,
                message = "OpenAI refused the request: ${message?.refusal}"
            )
        }

        val content = message?.content?.trim()
        if (content.isNullOrBlank()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "OpenAI returned an empty output."
            )
        }
        return content
    }

    private inline fun <reified T> decodeJson(payload: String): T {
        return try {
            json.decodeFromString<T>(payload)
        } catch (e: Exception) {
            throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = "OpenAI returned unexpected JSON structure.",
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
                "ChatGPT API key rejected (HTTP $code). Verify or switch your active key in Settings. $snippet".trim()
            GeminiErrorKind.RATE_LIMITED ->
                "Rate limit / quota reached on active ChatGPT API key (HTTP 429)."
            GeminiErrorKind.INVALID_REQUEST ->
                "Request rejected by OpenAI (HTTP $code). $snippet".trim()
            else ->
                if (code == 503) {
                    "OpenAI is temporarily busy (HTTP 503). Please retry in a few seconds."
                } else {
                    "OpenAI service error (HTTP $code). $snippet".trim()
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
        const val DEFAULT_BASE_URL = "https://api.openai.com"
        const val DEFAULT_MODEL = "gpt-4.1-mini"
        private val FALLBACK_MODELS = listOf(
            "gpt-4.1-mini",
            "gpt-4o-mini",
            "gpt-4.1",
            "gpt-4o"
        )
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}