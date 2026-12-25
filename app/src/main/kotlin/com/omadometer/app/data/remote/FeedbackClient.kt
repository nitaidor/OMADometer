package com.omadometer.app.data.remote

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

enum class FeedbackType(val apiValue: String, val displayName: String) {
    BUG("bug", "Bug Report"),
    FEATURE("feature", "Feature Request")
}

data class FeedbackSubmission(
    val type: FeedbackType,
    val title: String,
    val description: String,
    val contact: String? = null,
    val deviceInfo: String? = null,
    val screenshotsBase64: List<String> = emptyList()
)

sealed interface FeedbackResult {
    data object Success : FeedbackResult
    data class RateLimited(val serverMessage: String? = null) : FeedbackResult
    data class Error(val message: String) : FeedbackResult
}

@Serializable
private data class FeedbackErrorDto(
    val error: String? = null,
    val message: String? = null
)

class FeedbackClient(
    private val baseUrl: String = CloudBackendConfig.DEFAULT_BASE_URL,
    private val httpClient: OkHttpClient = GeminiInteractionsClient.defaultHttpClient()
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun submitFeedback(submission: FeedbackSubmission): FeedbackResult = withContext(Dispatchers.IO) {
        if (!CloudBackendConfig.isConfigured(baseUrl)) {
            return@withContext FeedbackResult.Error("Feedback server URL is not configured yet.")
        }

        val payload = buildJsonObject {
            put("type", submission.type.apiValue)
            put("title", submission.title.trim())
            put("description", submission.description.trim())
            val contactTrimmed = submission.contact?.trim().orEmpty()
            if (contactTrimmed.isNotEmpty()) put("contact", contactTrimmed)
            val deviceTrimmed = submission.deviceInfo?.trim().orEmpty()
            if (deviceTrimmed.isNotEmpty()) put("device_info", deviceTrimmed)
            if (submission.screenshotsBase64.isNotEmpty()) {
                put("screenshots", buildJsonArray {
                    submission.screenshotsBase64.take(3).forEach { add(it) }
                })
            }
        }

        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/feedback")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (io: IOException) {
            return@withContext FeedbackResult.Error(friendlyNetworkErrorMessage(io))
        }

        response.use { res ->
            if (res.isSuccessful) {
                return@withContext FeedbackResult.Success
            }
            val bodyString = res.body.string()
            val errorObj = runCatching { json.decodeFromString<FeedbackErrorDto>(bodyString) }.getOrNull()
            val serverMessage = errorObj?.error ?: errorObj?.message
            if (res.code == 429) {
                return@withContext FeedbackResult.RateLimited(
                    serverMessage = serverMessage?.takeIf { it.isNotBlank() }
                )
            }
            return@withContext FeedbackResult.Error(
                serverMessage?.takeIf { it.isNotBlank() }
                    ?: "Could not send report (HTTP ${res.code})."
            )
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
