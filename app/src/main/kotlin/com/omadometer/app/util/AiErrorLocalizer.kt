package com.omadometer.app.util

import android.content.Context
import com.omadometer.app.BuildConfig
import com.omadometer.app.R
import com.omadometer.app.data.remote.GeminiApiException
import com.omadometer.app.data.remote.GeminiErrorKind
import com.omadometer.app.domain.model.ApiKeyValidationStatus

object AiErrorLocalizer {
    private val httpCodeRegex = Regex("""HTTP\s+(\d{3})""", RegexOption.IGNORE_CASE)

    fun localizeStatus(
        context: Context,
        status: ApiKeyValidationStatus,
        rawMessage: String?,
        isAccount: Boolean = false
    ): String {
        val cleaned = rawMessage
            ?.replace(Regex("""\s*Please pass a valid API key\.?""", RegexOption.IGNORE_CASE), "")
            ?.trim()
            .orEmpty()

        return when (status) {
            ApiKeyValidationStatus.UNCHECKED -> context.getString(R.string.key_status_unchecked)
            ApiKeyValidationStatus.CHECKING -> context.getString(
                when {
                    isAccount && BuildConfig.IS_PLAY_DISTRIBUTION -> R.string.play_sub_verifying
                    isAccount -> R.string.vm_verifying_account
                    else -> R.string.key_status_checking
                }
            )
            ApiKeyValidationStatus.VALID -> context.getString(R.string.key_status_valid)
            ApiKeyValidationStatus.INVALID -> {
                if (isAccount) {
                    context.getString(
                        if (BuildConfig.IS_PLAY_DISTRIBUTION) {
                            R.string.play_sub_error_inactive
                        } else {
                            R.string.vm_invalid_credentials
                        }
                    )
                } else {
                    context.getString(R.string.key_status_invalid)
                }
            }
            ApiKeyValidationStatus.RATE_LIMITED -> {
                if (isAccount) {
                    context.getString(R.string.vm_daily_fair_use_reached)
                } else {
                    context.getString(R.string.key_status_rate_limited)
                }
            }
            ApiKeyValidationStatus.NETWORK_ERROR -> {
                localizeNetworkOrServerMessage(context, cleaned)
                    ?: context.getString(R.string.error_no_internet)
            }
        }
    }

    fun localizeNetworkOrServerMessage(
        context: Context,
        rawMessage: String?
    ): String? {
        val msg = rawMessage?.trim().orEmpty()
        if (msg.isEmpty()) return null

        val lower = msg.lowercase()
        if (lower.contains("no internet") ||
            lower.contains("unable to resolve host") ||
            lower.contains("failed to connect") ||
            lower.contains("no address associated") ||
            lower.contains("connection timed out") ||
            lower.contains("network is unreachable") ||
            lower.contains("connection reset") ||
            lower.contains("software caused connection abort") ||
            lower.contains("unknownhostexception") ||
            lower.contains("connectexception") ||
            lower.contains("sockettimeoutexception")
        ) {
            return context.getString(R.string.error_no_internet)
        }

        val httpMatch = httpCodeRegex.find(msg)
        if (httpMatch != null) {
            val code = httpMatch.groupValues[1].toIntOrNull()
            if (code != null && code >= 500 || lower.contains("server error")) {
                if (code != null) {
                    return context.getString(R.string.error_server_http, code)
                }
            }
        }

        return msg
    }

    fun localizeException(
        context: Context,
        error: GeminiApiException,
        isBuiltInMode: Boolean
    ): String {
        return when (error.kind) {
            GeminiErrorKind.MISSING_API_KEY ->
                context.getString(R.string.meal_error_no_ai_retry)
            GeminiErrorKind.UNAUTHORIZED ->
                context.getString(
                    when {
                        isBuiltInMode && BuildConfig.IS_PLAY_DISTRIBUTION -> R.string.play_sub_error_inactive
                        isBuiltInMode -> R.string.ai_error_account_rejected
                        else -> R.string.ai_error_key_rejected
                    }
                )
            GeminiErrorKind.RATE_LIMITED ->
                context.getString(
                    if (isBuiltInMode) R.string.vm_daily_fair_use_reached else R.string.key_status_rate_limited
                )
            GeminiErrorKind.NETWORK ->
                context.getString(R.string.error_no_internet)
            GeminiErrorKind.SERVER_ERROR -> {
                val code = error.httpStatus
                if (code != null) {
                    context.getString(R.string.error_server_http, code)
                } else {
                    context.getString(R.string.ai_error_server_generic)
                }
            }
            GeminiErrorKind.INVALID_REQUEST,
            GeminiErrorKind.PARSE_ERROR ->
                localizeNetworkOrServerMessage(context, error.message)
                    ?.takeUnless { it == error.message && error.message.contains("HTTP", ignoreCase = true) }
                    ?: context.getString(R.string.ai_error_request_failed)
        }
    }
}
