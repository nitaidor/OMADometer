package com.omadometer.app.data.remote

import com.omadometer.app.BuildConfig

object CloudBackendConfig {
    // Loaded at build time from CLOUD_BACKEND_URL env var (GitHub Secret) or local.properties.
    // Defaults to empty string if unset so open-source clones build cleanly.
    val DEFAULT_BASE_URL: String = BuildConfig.CLOUD_BACKEND_URL.trim().trimEnd('/')

    fun isConfigured(baseUrl: String = DEFAULT_BASE_URL): Boolean {
        val trimmed = baseUrl.trim()
        return trimmed.isNotEmpty() &&
            (trimmed.startsWith("https://", ignoreCase = true) || trimmed.startsWith("http://", ignoreCase = true)) &&
            !trimmed.contains("YOUR-SUBDOMAIN", ignoreCase = true)
    }
}
