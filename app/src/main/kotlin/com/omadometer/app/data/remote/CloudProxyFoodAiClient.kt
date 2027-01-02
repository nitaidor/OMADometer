package com.omadometer.app.data.remote

import com.omadometer.app.BuildConfig
import com.omadometer.app.domain.model.ActivityLevel
import com.omadometer.app.domain.model.AiProvider
import com.omadometer.app.domain.model.ApiKeyValidationStatus
import com.omadometer.app.domain.model.AppLanguage
import com.omadometer.app.domain.model.BiologicalSex
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

@Serializable
data class CloudQuotaDto(
    val used: Int = 0,
    val limit: Int = 30
)

@Serializable
private data class CloudVerifyResponseDto(
    val valid: Boolean = false,
    val message: String? = null,
    val quota: CloudQuotaDto? = null
)

@Serializable
private data class CloudTaskEnvelopeDto(
    val data: JsonElement? = null,
    val quota: CloudQuotaDto? = null,
    val error: String? = null
)

@Serializable
private data class CloudErrorDto(
    val error: String? = null,
    val message: String? = null,
    val quota: CloudQuotaDto? = null
)

class CloudProxyFoodAiClient(
    private val baseUrl: String = CloudBackendConfig.DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = GeminiInteractionsClient.defaultHttpClient(),
    private val onQuotaUpdated: (used: Int, limit: Int) -> Unit = { _, _ -> }
) : FoodAiClient {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun validateApiKey(
        apiKey: String,
        provider: AiProvider
    ): ApiKeyCheckResult = withContext(Dispatchers.IO) {
        if (!CloudBackendConfig.isConfigured(baseUrl)) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.INVALID,
                message = "OMADometer AI server URL is not configured yet."
            )
        }
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) {
            return@withContext ApiKeyCheckResult(
                status = ApiKeyValidationStatus.INVALID,
                message = "Username and password cannot be empty."
            )
        }

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/ai/verify")
            .addHeader("Authorization", buildAuthHeader(trimmed))
            .addHeader("Content-Type", "application/json")
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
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
            val errorObj = runCatching { json.decodeFromString<CloudErrorDto>(bodyString) }.getOrNull()
            errorObj?.quota?.let { q -> onQuotaUpdated(q.used, q.limit) }

            return@withContext when {
                res.isSuccessful -> {
                    val parsed = runCatching { json.decodeFromString<CloudVerifyResponseDto>(bodyString) }.getOrNull()
                    parsed?.quota?.let { q -> onQuotaUpdated(q.used, q.limit) }
                    if (parsed?.valid == true) {
                        ApiKeyCheckResult(
                            status = ApiKeyValidationStatus.VALID,
                            message = parsed.message ?: "Account verified."
                        )
                    } else {
                        ApiKeyCheckResult(
                            status = ApiKeyValidationStatus.INVALID,
                            message = parsed?.message ?: "Account verification failed."
                        )
                    }
                }
                res.code == 401 || res.code == 403 -> ApiKeyCheckResult(
                    status = ApiKeyValidationStatus.INVALID,
                    message = errorObj?.error ?: "Invalid username or password."
                )
                res.code == 429 -> ApiKeyCheckResult(
                    status = ApiKeyValidationStatus.RATE_LIMITED,
                    message = errorObj?.error ?: "Daily fair-use limit reached."
                )
                else -> {
                    val serverMsg = (errorObj?.error ?: errorObj?.message)?.trim()?.takeIf { it.isNotEmpty() }
                    val formatted = if (serverMsg != null) {
                        "OMADometer AI server error (HTTP ${res.code}): $serverMsg"
                    } else {
                        "OMADometer AI server error (HTTP ${res.code})."
                    }
                    ApiKeyCheckResult(
                        status = ApiKeyValidationStatus.NETWORK_ERROR,
                        message = formatted
                    )
                }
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
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("jpeg_base64", jpegBase64)
            put("mime_type", mimeType)
            if (!savedFoodsContext.isNullOrBlank()) put("saved_foods_context", savedFoodsContext)
            if (!userNote.isNullOrBlank()) put("user_note", userNote.trim())
            if (effectiveLang != AppLanguage.EN) put("language", effectiveLang.code)
        }
        return executeTask("/ai/scan-photo", apiKey, payload)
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
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("jpeg_base64", jpegBase64)
            put("mime_type", mimeType)
            put("mode", mode.wireValue)
            if (!userNote.isNullOrBlank()) put("user_note", userNote.trim())
            if (effectiveLang != AppLanguage.EN) put("language", effectiveLang.code)
        }
        return executeTask("/ai/saved-food-scan", apiKey, payload)
    }

    override suspend fun scanSavedFoodsFromText(
        apiKey: String,
        rawFoodsText: String,
        mode: SavedFoodScanMode,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): SavedFoodScanDto {
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("raw_foods_text", rawFoodsText)
            put("mode", mode.wireValue)
            if (effectiveLang != AppLanguage.EN) put("language", effectiveLang.code)
        }
        return executeTask("/ai/saved-food-text", apiKey, payload)
    }

    override suspend fun analyzeTextMealList(
        apiKey: String,
        rawFoodsText: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): TextBatchMealDto {
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("raw_foods_text", rawFoodsText)
            if (!savedFoodsContext.isNullOrBlank()) put("saved_foods_context", savedFoodsContext)
            if (effectiveLang != AppLanguage.EN) put("language", effectiveLang.code)
        }
        return executeTask("/ai/text-batch", apiKey, payload)
    }

    override suspend fun fetchSingleFoodRatio(
        apiKey: String,
        foodName: String,
        savedFoodsContext: String?,
        provider: AiProvider,
        targetLanguage: AppLanguage
    ): AiFoodRatioDto {
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("food_name", foodName)
            if (!savedFoodsContext.isNullOrBlank()) put("saved_foods_context", savedFoodsContext)
            if (effectiveLang != AppLanguage.EN) put("language", effectiveLang.code)
        }
        return executeTask("/ai/single-food", apiKey, payload)
    }

    override suspend fun translateFoodTerms(
        apiKey: String,
        englishTerms: List<String>,
        targetLanguage: AppLanguage,
        provider: AiProvider
    ): Map<String, String> {
        val cleaned = englishTerms.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val effectiveLang = targetLanguage.resolveEffective()
        if (cleaned.isEmpty()) {
            return emptyMap()
        }
        val payload = buildJsonObject {
            put("language", effectiveLang.code)
            put("terms", buildJsonArray { cleaned.forEach { add(JsonPrimitive(it)) } })
        }
        val dto: FoodTermsTranslationDto = executeTask("/ai/translate", apiKey, payload)
        return dto.translations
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
        val payload = buildJsonObject {
            put("sex", sex.name)
            put("age_years", ageYears)
            put("height_cm", heightCm)
            put("current_weight_kg", currentWeightKg)
            put("activity_level", activityLevel.wireName)
            if (desiredWeightKg != null) put("desired_weight_kg", desiredWeightKg)
            val cleanedNotes = userNotes?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanedNotes != null) put("user_notes", cleanedNotes)
        }
        return executeTask("/ai/auto-targets", apiKey, payload)
    }

    override suspend fun generateDailySummary(
        apiKey: String,
        summaryContextJson: String,
        targetLanguage: AppLanguage,
        isImperial: Boolean,
        provider: AiProvider
    ): DailySummaryDto {
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("summary_context_json", summaryContextJson)
            put("language", effectiveLang.code)
            put("units", if (isImperial) "imperial" else "metric")
        }
        return executeTask("/ai/daily-summary", apiKey, payload)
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
        val effectiveLang = targetLanguage.resolveEffective()
        val payload = buildJsonObject {
            put("summary_context_json", summaryContextJson)
            put("summary_json", summaryJson)
            put("previous_followups_json", previousFollowUpsJson)
            put("question", question)
            put("language", effectiveLang.code)
            put("units", if (isImperial) "imperial" else "metric")
        }
        return executeTask("/ai/daily-summary-followup", apiKey, payload)
    }

    private suspend inline fun <reified T> executeTask(
        path: String,
        encodedCredentials: String,
        payload: JsonObject
    ): T = withContext(Dispatchers.IO) {
        if (!CloudBackendConfig.isConfigured(baseUrl)) {
            throw GeminiApiException(
                kind = GeminiErrorKind.SERVER_ERROR,
                message = "OMADometer AI server URL is not configured yet."
            )
        }
        val trimmedCreds = encodedCredentials.trim()
        if (trimmedCreds.isEmpty()) {
            throw GeminiApiException(
                kind = GeminiErrorKind.MISSING_API_KEY,
                message = "OMADometer AI credentials are missing. Sign in under Settings."
            )
        }

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}$path")
            .addHeader("Authorization", buildAuthHeader(trimmedCreds))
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
            if (!res.isSuccessful) {
                val errorObj = runCatching { json.decodeFromString<CloudErrorDto>(bodyString) }.getOrNull()
                errorObj?.quota?.let { q -> onQuotaUpdated(q.used, q.limit) }
                throw mapHttpError(res.code, errorObj?.error ?: errorObj?.message)
            }

            val envelope = try {
                json.decodeFromString<CloudTaskEnvelopeDto>(bodyString)
            } catch (e: Exception) {
                throw GeminiApiException(
                    kind = GeminiErrorKind.PARSE_ERROR,
                    message = "Could not parse OMADometer AI server response.",
                    cause = e
                )
            }

            envelope.quota?.let { q -> onQuotaUpdated(q.used, q.limit) }

            val dataElement = envelope.data ?: throw GeminiApiException(
                kind = GeminiErrorKind.PARSE_ERROR,
                message = envelope.error ?: "OMADometer AI server returned empty data."
            )

            return@withContext try {
                json.decodeFromJsonElement<T>(dataElement)
            } catch (e: Exception) {
                throw GeminiApiException(
                    kind = GeminiErrorKind.PARSE_ERROR,
                    message = "OMADometer AI JSON did not match expected fields.",
                    cause = e
                )
            }
        }
    }

    private fun mapHttpError(code: Int, serverMessage: String?): GeminiApiException {
        val msg = serverMessage?.trim()?.takeIf { it.isNotEmpty() }
        return when (code) {
            401, 403 -> GeminiApiException(
                kind = GeminiErrorKind.UNAUTHORIZED,
                httpStatus = code,
                message = msg ?: if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                    "Active OMADometer AI subscription required."
                } else {
                    "Invalid OMADometer AI username or password."
                }
            )
            429 -> GeminiApiException(
                kind = GeminiErrorKind.RATE_LIMITED,
                httpStatus = code,
                message = msg ?: "Daily fair-use limit reached. Please try again tomorrow."
            )
            400, 413, 422 -> GeminiApiException(
                kind = GeminiErrorKind.INVALID_REQUEST,
                httpStatus = code,
                message = msg ?: "Invalid request ($code)."
            )
            404 -> GeminiApiException(
                kind = GeminiErrorKind.SERVER_ERROR,
                httpStatus = code,
                message = if (msg != null) {
                    "OMADometer AI server error (HTTP $code): $msg"
                } else {
                    "OMADometer AI server endpoint is not available yet (HTTP 404). Please update the server worker."
                }
            )
            else -> GeminiApiException(
                kind = GeminiErrorKind.SERVER_ERROR,
                httpStatus = code,
                message = if (msg != null) {
                    "OMADometer AI server error (HTTP $code): $msg"
                } else {
                    "OMADometer AI server error (HTTP $code)."
                }
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val PLAY_TOKEN_PREFIX = "play:"

        fun encodeCredentials(username: String, password: String): String {
            val raw = "${username.trim()}:$password"
            return Base64.getEncoder().encodeToString(raw.toByteArray(StandardCharsets.UTF_8))
        }

        fun encodePlayPurchaseToken(purchaseToken: String): String =
            "$PLAY_TOKEN_PREFIX${purchaseToken.trim()}"

        // Isolated auth-header builder supports both GitHub Basic credentials and Play purchaseToken.
        fun buildAuthHeader(encodedCredentials: String): String =
            if (encodedCredentials.startsWith(PLAY_TOKEN_PREFIX)) {
                "Play ${encodedCredentials.removePrefix(PLAY_TOKEN_PREFIX).trim()}"
            } else {
                "Basic $encodedCredentials"
            }
    }
}
