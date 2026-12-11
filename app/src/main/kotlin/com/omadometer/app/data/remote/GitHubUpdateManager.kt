package com.omadometer.app.data.remote

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.omadometer.app.BuildConfig
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class GitHubAssetDto(
    val name: String,
    @SerialName("browser_download_url") val browserDownloadUrl: String,
    val size: Long = 0L,
    @SerialName("content_type") val contentType: String? = null
)

@Serializable
data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String,
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto> = emptyList()
)

data class ReleaseNotesItem(
    val tag: String,
    val title: String,
    val publishedDateLabel: String?,
    val notesMarkdown: String
)

data class AvailableUpdateInfo(
    val currentVersionTag: String,
    val latestTag: String,
    val releaseTitle: String,
    val publishedDateLabel: String?,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val releaseHtmlUrl: String,
    val newerReleases: List<ReleaseNotesItem> = emptyList()
)

sealed interface UpdateDialogState {
    data object Hidden : UpdateDialogState
    data object Checking : UpdateDialogState
    data class UpToDate(
        val currentVersionTag: String,
        val pastReleases: List<ReleaseNotesItem> = emptyList()
    ) : UpdateDialogState
    data class UpdateAvailable(val info: AvailableUpdateInfo) : UpdateDialogState
    data class Downloading(val info: AvailableUpdateInfo, val progressPercent: Int?) : UpdateDialogState
    data class PermissionRequired(val info: AvailableUpdateInfo, val apkFilePath: String) : UpdateDialogState
    data class Error(val message: String, val retryInfo: AvailableUpdateInfo? = null) : UpdateDialogState
}

class GitHubUpdateManager(
    private val context: Context? = null,
    private val repoOwner: String = DEFAULT_REPO_OWNER,
    private val repoName: String = DEFAULT_REPO_NAME,
    private val currentVersionProvider: () -> String = { BuildConfig.VERSION_NAME },
    private val releasesApiBaseUrl: String = DEFAULT_API_BASE_URL,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val retryDelaysMs: List<Long> = listOf(2_000L, 5_000L)
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val autoCheckInProgress = AtomicBoolean(false)
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var lastSuccessfulAutoCheckMs: Long = 0L

    @Volatile
    private var lastFailedAutoCheckMs: Long = 0L

    @Volatile
    private var dismissedVersionTag: String? = null

    @Volatile
    private var activeAutoCheckJob: Job? = null

    @Volatile
    private var activeCheckJob: Job? = null

    @Volatile
    private var activeDownloadJob: Job? = null

    @Volatile
    private var activeDownloadCall: Call? = null

    private val _dialogState = MutableStateFlow<UpdateDialogState>(UpdateDialogState.Hidden)
    val dialogState: StateFlow<UpdateDialogState> = _dialogState.asStateFlow()

    val currentVersionDisplay: String
        get() = formatVersionTag(currentVersionProvider())

    fun checkOnColdStartIfNeeded() {
        checkOnForegroundIfNeeded()
    }

    fun checkOnForegroundIfNeeded() {
        if (_dialogState.value !is UpdateDialogState.Hidden) return

        val now = clockMs()
        if (lastSuccessfulAutoCheckMs > 0L && (now - lastSuccessfulAutoCheckMs) < AUTO_CHECK_SUCCESS_COOLDOWN_MS) {
            return
        }
        if (lastFailedAutoCheckMs > 0L && (now - lastFailedAutoCheckMs) < AUTO_CHECK_FAILURE_COOLDOWN_MS) {
            return
        }
        if (!autoCheckInProgress.compareAndSet(false, true)) return

        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val maxAttempts = 1 + retryDelaysMs.size
                for (attempt in 0 until maxAttempts) {
                    if (!isActive || _dialogState.value !is UpdateDialogState.Hidden) return@launch
                    try {
                        val result = fetchBestNewerRelease()
                        lastSuccessfulAutoCheckMs = clockMs()
                        lastFailedAutoCheckMs = 0L
                        if (result != null &&
                            _dialogState.value is UpdateDialogState.Hidden &&
                            dismissedVersionTag != result.latestTag
                        ) {
                            _dialogState.value = UpdateDialogState.UpdateAvailable(result)
                        }
                        return@launch
                    } catch (c: CancellationException) {
                        throw c
                    } catch (_: Throwable) {
                        if (attempt < retryDelaysMs.size) {
                            delay(retryDelaysMs[attempt])
                        } else {
                            lastFailedAutoCheckMs = clockMs()
                        }
                    }
                }
            } finally {
                autoCheckInProgress.set(false)
            }
        }
        activeAutoCheckJob = job
        job.start()
    }

    fun checkForUpdatesManual() {
        val current = _dialogState.value
        if (current is UpdateDialogState.Checking || current is UpdateDialogState.Downloading) return

        activeAutoCheckJob?.cancel()
        activeAutoCheckJob = null
        activeCheckJob?.cancel()
        _dialogState.value = UpdateDialogState.Checking

        val job = scope.launch(start = CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            try {
                val checkResult = fetchReleaseCheckResult()
                if (!isActive || activeCheckJob !== myJob) return@launch

                lastSuccessfulAutoCheckMs = clockMs()
                lastFailedAutoCheckMs = 0L
                if (checkResult.update != null) {
                    _dialogState.value = UpdateDialogState.UpdateAvailable(checkResult.update)
                } else {
                    _dialogState.value = UpdateDialogState.UpToDate(
                        currentVersionTag = currentVersionDisplay,
                        pastReleases = checkResult.pastReleases
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: IOException) {
                if (activeCheckJob === myJob) {
                    _dialogState.value = UpdateDialogState.Error(
                        message = e.message ?: "No connection"
                    )
                }
            } catch (e: Exception) {
                if (activeCheckJob === myJob) {
                    _dialogState.value = UpdateDialogState.Error(
                        message = e.localizedMessage ?: "No connection"
                    )
                }
            }
        }
        activeCheckJob = job
        job.start()
    }

    fun startDownloadAndInstall(info: AvailableUpdateInfo) {
        val appContext = context?.applicationContext ?: return

        activeDownloadCall?.cancel()
        activeDownloadCall = null
        activeDownloadJob?.cancel()

        _dialogState.value = UpdateDialogState.Downloading(info, progressPercent = 0)

        val job = scope.launch(start = CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            try {
                val apkFile = downloadApkToCache(appContext, info) { pct ->
                    if (activeDownloadJob === myJob && _dialogState.value is UpdateDialogState.Downloading) {
                        _dialogState.value = UpdateDialogState.Downloading(info, pct)
                    }
                }
                if (!isActive || activeDownloadJob !== myJob) return@launch

                if (canInstallPackages(appContext)) {
                    _dialogState.value = UpdateDialogState.Hidden
                    withContext(Dispatchers.Main) {
                        launchApkInstaller(appContext, apkFile)
                    }
                } else {
                    _dialogState.value = UpdateDialogState.PermissionRequired(
                        info = info,
                        apkFilePath = apkFile.absolutePath
                    )
                }
            } catch (c: CancellationException) {
                throw c
            } catch (e: IOException) {
                if (activeDownloadJob === myJob) {
                    _dialogState.value = UpdateDialogState.Error(
                        message = e.message ?: "No connection",
                        retryInfo = info
                    )
                }
            } catch (e: Exception) {
                if (activeDownloadJob === myJob) {
                    _dialogState.value = UpdateDialogState.Error(
                        message = e.localizedMessage ?: "Failed to download APK update.",
                        retryInfo = info
                    )
                }
            }
        }
        activeDownloadJob = job
        job.start()
    }

    fun onResumeFromPermissionSettings() {
        val state = _dialogState.value as? UpdateDialogState.PermissionRequired ?: return
        val appContext = context?.applicationContext ?: return
        if (canInstallPackages(appContext)) {
            val file = File(state.apkFilePath)
            if (file.exists()) {
                _dialogState.value = UpdateDialogState.Hidden
                launchApkInstaller(appContext, file)
            } else {
                startDownloadAndInstall(state.info)
            }
        }
    }

    fun openInstallUnknownAppsSettings(uiContext: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${uiContext.packageName}")
            )
            runCatching { uiContext.startActivity(intent) }
        }
    }

    fun dismissDialog() {
        val current = _dialogState.value
        if (current is UpdateDialogState.UpdateAvailable) {
            dismissedVersionTag = current.info.latestTag
        }
        activeAutoCheckJob?.cancel()
        activeAutoCheckJob = null
        activeCheckJob?.cancel()
        activeCheckJob = null
        activeDownloadCall?.cancel()
        activeDownloadCall = null
        activeDownloadJob?.cancel()
        activeDownloadJob = null
        _dialogState.value = UpdateDialogState.Hidden
    }

    internal data class ReleaseCheckResult(
        val update: AvailableUpdateInfo?,
        val pastReleases: List<ReleaseNotesItem>
    )

    internal suspend fun fetchBestNewerRelease(): AvailableUpdateInfo? {
        return fetchReleaseCheckResult().update
    }

    internal suspend fun fetchReleaseCheckResult(): ReleaseCheckResult = withContext(Dispatchers.IO) {
        val url = "${releasesApiBaseUrl.trimEnd('/')}/repos/$repoOwner/$repoName/releases?per_page=100"
        val request = Request.Builder()
            .url(url)
            .addHeader("Accept", "application/vnd.github+json")
            .addHeader("User-Agent", "OMADometer-Android")
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (io: IOException) {
            throw IOException("No connection", io)
        }

        response.use { res ->
            if (!res.isSuccessful) {
                throw IOException("GitHub returned HTTP ${res.code} while checking releases.")
            }
            val body = res.body.string()
            val releases = json.decodeFromString<List<GitHubReleaseDto>>(body)
            val currentVersion = currentVersionProvider()
            val update = selectBestNewerRelease(
                releases = releases,
                currentVersionName = currentVersion,
                repoOwner = repoOwner,
                repoName = repoName
            )
            val pastReleases = buildReleaseNotesItems(releases)
            return@withContext ReleaseCheckResult(update = update, pastReleases = pastReleases)
        }
    }

    private suspend fun downloadApkToCache(
        appContext: Context,
        info: AvailableUpdateInfo,
        onProgress: (Int?) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { old ->
            runCatching { old.delete() }
        }

        val safeFileName = info.apkAssetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val partFile = File(updatesDir, "$safeFileName.part")
        val targetFile = File(updatesDir, safeFileName)

        val request = Request.Builder()
            .url(info.apkDownloadUrl)
            .addHeader("Accept", "application/octet-stream")
            .addHeader("User-Agent", "OMADometer-Android")
            .get()
            .build()

        val call = httpClient.newCall(request)
        activeDownloadCall = call

        val response = try {
            call.execute()
        } catch (io: IOException) {
            if (call.isCanceled() || !currentCoroutineContext().isActive) {
                throw CancellationException("Download cancelled", io)
            }
            throw IOException("No connection", io)
        }

        try {
            response.use { res ->
                if (!res.isSuccessful) {
                    throw IOException("Download failed (HTTP ${res.code}).")
                }
                val body = res.body
                val totalBytes = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var downloaded = 0L
                        var lastReportedPct = -1
                        while (true) {
                            if (!currentCoroutineContext().isActive || call.isCanceled()) {
                                throw CancellationException("Download cancelled")
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                }
                            } else if (lastReportedPct == -1) {
                                lastReportedPct = 0
                                onProgress(null)
                            }
                        }
                        output.flush()
                    }
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            targetFile
        } catch (t: Throwable) {
            runCatching { partFile.delete() }
            if (t is IOException && (call.isCanceled() || !currentCoroutineContext().isActive)) {
                throw CancellationException("Download cancelled", t)
            }
            if (t is IOException && t.message == null) {
                throw IOException("No connection", t)
            }
            throw t
        } finally {
            if (activeDownloadCall === call) {
                activeDownloadCall = null
            }
        }
    }

    private fun canInstallPackages(appContext: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun launchApkInstaller(appContext: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        appContext.startActivity(intent)
    }

    companion object {
        const val DEFAULT_REPO_OWNER = "nitaidor"
        const val DEFAULT_REPO_NAME = "OMADometer"
        const val DEFAULT_API_BASE_URL = "https://api.github.com"
        const val REPO_HTML_URL = "https://github.com/nitaidor/OMADometer"
        const val AUTO_CHECK_SUCCESS_COOLDOWN_MS = 12L * 60L * 60L * 1000L
        const val AUTO_CHECK_FAILURE_COOLDOWN_MS = 60_000L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun formatVersionTag(raw: String): String {
            val trimmed = raw.trim()
            return if (trimmed.startsWith("v", ignoreCase = true)) {
                "v${trimmed.drop(1)}"
            } else {
                "v$trimmed"
            }
        }

        fun isVersionTag(tag: String): Boolean {
            val trimmed = tag.trim()
            return trimmed.startsWith("v", ignoreCase = true) && parseSemVerParts(trimmed) != null
        }

        fun parseSemVerParts(raw: String): List<Int>? {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
                .trim()
            if (cleaned.isEmpty()) return null
            val segments = cleaned.split('.')
            val parsed = segments.map { part ->
                part.toIntOrNull()?.takeIf { it >= 0 } ?: return null
            }
            return parsed.takeIf { it.isNotEmpty() }
        }

        fun compareVersionParts(a: List<Int>, b: List<Int>): Int {
            val maxLen = maxOf(a.size, b.size)
            for (i in 0 until maxLen) {
                val va = a.getOrElse(i) { 0 }
                val vb = b.getOrElse(i) { 0 }
                if (va != vb) return va.compareTo(vb)
            }
            return 0
        }

        fun isRemoteNewer(remoteTag: String, currentVersionName: String): Boolean {
            if (!isVersionTag(remoteTag)) return false
            val remoteParts = parseSemVerParts(remoteTag) ?: return false
            val currentParts = parseSemVerParts(currentVersionName) ?: return false
            return compareVersionParts(remoteParts, currentParts) > 0
        }

        private val WHATS_NEW_HEADING_REGEX = Regex("(?im)^##\\s*What's New in Version.*$")
        private val DOWNLOADS_HEADING_REGEX = Regex("(?im)^##\\s*Downloads\\b.*$")

        fun formatReleaseDisplayTitle(rawName: String?, tagName: String): String {
            val cleaned = rawName
                ?.trim()
                ?.let { name ->
                    if (name.startsWith("OMADometer", ignoreCase = true)) {
                        name.drop("OMADometer".length)
                            .trimStart(' ', '-', '\u2013', '\u2014', ':')
                            .trim()
                    } else {
                        name
                    }
                }
            if (!cleaned.isNullOrBlank()) return cleaned

            val versionNumber = tagName.trim().removePrefix("v").removePrefix("V")
            return "Version $versionNumber"
        }

        fun extractReleaseNotes(body: String?): String {
            if (body.isNullOrBlank()) return "No release notes available."
            val normalized = body.replace("\r\n", "\n")

            val startMatch = WHATS_NEW_HEADING_REGEX.find(normalized)
            var section = if (startMatch != null) {
                normalized.substring(startMatch.range.first)
            } else {
                normalized
            }

            val endMatch = DOWNLOADS_HEADING_REGEX.find(section)
            if (endMatch != null) {
                section = section.substring(0, endMatch.range.first)
            }

            var trimmed = section.trim()
            while (trimmed.endsWith("---")) {
                trimmed = trimmed.removeSuffix("---").trimEnd()
            }
            return trimmed.ifBlank { "No release notes available." }
        }

        private fun formatPublishedDate(publishedAt: String?): String? {
            return publishedAt?.let { iso ->
                runCatching {
                    val date = Instant.parse(iso).atZone(ZoneId.systemDefault()).toLocalDate()
                    date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
                }.getOrNull()
            }
        }

        fun buildReleaseNotesItems(releases: List<GitHubReleaseDto>): List<ReleaseNotesItem> {
            return releases.mapNotNull { release ->
                if (release.draft) return@mapNotNull null
                val parts = parseSemVerParts(release.tagName)
                if (!isVersionTag(release.tagName) || parts == null) return@mapNotNull null
                val item = ReleaseNotesItem(
                    tag = formatVersionTag(release.tagName),
                    title = formatReleaseDisplayTitle(release.name, release.tagName),
                    publishedDateLabel = formatPublishedDate(release.publishedAt),
                    notesMarkdown = extractReleaseNotes(release.body)
                )
                parts to item
            }
                .sortedWith { a, b -> compareVersionParts(b.first, a.first) }
                .map { it.second }
        }

        fun selectBestNewerRelease(
            releases: List<GitHubReleaseDto>,
            currentVersionName: String,
            repoOwner: String = DEFAULT_REPO_OWNER,
            repoName: String = DEFAULT_REPO_NAME
        ): AvailableUpdateInfo? {
            val candidates = releases.mapNotNull { release ->
                if (release.draft) return@mapNotNull null
                if (!isVersionTag(release.tagName)) return@mapNotNull null
                val parts = parseSemVerParts(release.tagName) ?: return@mapNotNull null
                val apkAsset = release.assets.firstOrNull { asset ->
                    asset.name.endsWith(".apk", ignoreCase = true) &&
                        asset.browserDownloadUrl.isNotBlank()
                } ?: return@mapNotNull null
                Triple(release, parts, apkAsset)
            }

            val best = candidates.maxWithOrNull { a, b ->
                compareVersionParts(a.second, b.second)
            } ?: return null

            val (release, _, apkAsset) = best
            if (!isRemoteNewer(release.tagName, currentVersionName)) return null

            val formattedDate = formatPublishedDate(release.publishedAt)
            val newerReleases = buildReleaseNotesItems(releases).filter { item ->
                isRemoteNewer(item.tag, currentVersionName)
            }

            return AvailableUpdateInfo(
                currentVersionTag = formatVersionTag(currentVersionName),
                latestTag = formatVersionTag(release.tagName),
                releaseTitle = formatReleaseDisplayTitle(release.name, release.tagName),
                publishedDateLabel = formattedDate,
                apkAssetName = apkAsset.name,
                apkDownloadUrl = apkAsset.browserDownloadUrl,
                releaseHtmlUrl = release.htmlUrl
                    ?: "https://github.com/$repoOwner/$repoName/releases/tag/${release.tagName}",
                newerReleases = newerReleases
            )
        }
    }
}