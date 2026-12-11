package com.omadometer.app.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GitHubUpdateManagerTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun semVerComparison_handlesMultiDigitSegments() {
        assertTrue(GitHubUpdateManager.isRemoteNewer("v1.2.3", "1.1.1"))
        assertTrue(GitHubUpdateManager.isRemoteNewer("v1.5.18", "1.5.7"))
        assertTrue(GitHubUpdateManager.isRemoteNewer("v2.0.0", "1.9.99"))

        assertFalse(GitHubUpdateManager.isRemoteNewer("v1.5.7", "1.5.7"))
        assertFalse(GitHubUpdateManager.isRemoteNewer("v1.5.7", "1.5.18"))
        assertFalse(GitHubUpdateManager.isRemoteNewer("1.9.0", "1.0.0")) // missing 'v' prefix not a v* tag
        assertTrue(GitHubUpdateManager.isVersionTag("v1.0.0"))
        assertFalse(GitHubUpdateManager.isVersionTag("release-1"))
    }

    @Test
    fun selectBestNewerRelease_skipsDraftsAndReleasesWithoutApk() {
        val releases = listOf(
            GitHubReleaseDto(
                tagName = "v2.0.0",
                draft = true,
                assets = listOf(GitHubAssetDto("OMADometer-v2.0.0.apk", "https://example.com/2.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.6.0",
                draft = false,
                assets = listOf(GitHubAssetDto("notes.txt", "https://example.com/notes.txt")) // no APK!
            ),
            GitHubReleaseDto(
                tagName = "v1.5.18",
                name = "OMADometer v1.5.18",
                publishedAt = "2026-12-01T12:00:00Z",
                assets = listOf(GitHubAssetDto("OMADometer-v1.5.18.apk", "https://example.com/1518.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.5.7",
                assets = listOf(GitHubAssetDto("OMADometer-v1.5.7.apk", "https://example.com/157.apk"))
            )
        )

        val picked = GitHubUpdateManager.selectBestNewerRelease(releases, currentVersionName = "1.5.7")
        assertNotNull(picked)
        assertEquals("v1.5.18", picked!!.latestTag)
        assertEquals("OMADometer-v1.5.18.apk", picked.apkAssetName)

        val upToDate = GitHubUpdateManager.selectBestNewerRelease(releases, currentVersionName = "1.5.18")
        assertNull(upToDate)
    }

    @Test
    fun fetchBestNewerRelease_parsesGitHubApiResponse() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                [
                  {
                    "tag_name": "v1.2.3",
                    "name": "OMADometer v1.2.3",
                    "draft": false,
                    "published_at": "2026-12-01T10:00:00Z",
                    "html_url": "https://github.com/nitaidor/OMADometer/releases/tag/v1.2.3",
                    "assets": [
                      {
                        "name": "OMADometer-v1.2.3.apk",
                        "browser_download_url": "https://github.com/nitaidor/OMADometer/releases/download/v1.2.3/OMADometer-v1.2.3.apk",
                        "size": 123456
                      }
                    ]
                  }
                ]
                """.trimIndent()
            )
        )

        val manager = GitHubUpdateManager(
            currentVersionProvider = { "1.1.1" },
            releasesApiBaseUrl = server.url("/").toString()
        )
        val result = manager.fetchBestNewerRelease()
        assertNotNull(result)
        assertEquals("v1.1.1", result!!.currentVersionTag)
        assertEquals("v1.2.3", result.latestTag)
    }

    @Test
    fun formatReleaseDisplayTitle_stripsOmadometerAndFormatsBlankFallback() {
        assertEquals(
            "Version 1.4.0 - Latest Patch",
            GitHubUpdateManager.formatReleaseDisplayTitle("OMADometer Version 1.4.0 - Latest Patch", "v1.4.0")
        )
        assertEquals(
            "Version 1.4.0",
            GitHubUpdateManager.formatReleaseDisplayTitle("   ", "v1.4.0")
        )
        assertEquals(
            "Version 1.4.0",
            GitHubUpdateManager.formatReleaseDisplayTitle(null, "v1.4.0")
        )
        assertEquals(
            "Version 1.4.0",
            GitHubUpdateManager.formatReleaseDisplayTitle("OMADometer", "v1.4.0")
        )
    }

    @Test
    fun extractReleaseNotes_slicesFromWhatsNewToDownloadsHeadingOnly() {
        val body = """
            Intro description before notes.
            
            ## What's New in Version 1.4.0
            ### Added and Updated
            - Faster APK downloads from GitHub.
            - Added **Weight & Goal** widget.
            
            ---
            ## Downloads
            - Download `OMADometer-v1.4.0.apk` below.
        """.trimIndent()

        val extracted = GitHubUpdateManager.extractReleaseNotes(body)
        assertTrue(extracted.startsWith("## What's New in Version 1.4.0"))
        assertTrue(extracted.contains("Faster APK downloads from GitHub."))
        assertTrue(extracted.contains("Added **Weight & Goal** widget."))
        assertFalse(extracted.contains("## Downloads"))
        assertFalse(extracted.contains("OMADometer-v1.4.0.apk"))
    }

    @Test
    fun selectBestNewerRelease_includesOnlyMissedNewerReleaseNotesSortedDescending() {
        val releases = listOf(
            GitHubReleaseDto(
                tagName = "v1.2.0",
                name = "OMADometer Version 1.2.0",
                body = "## What's New in Version 1.2.0\n- Old\n## Downloads\napk",
                assets = listOf(GitHubAssetDto("OMADometer-v1.2.0.apk", "https://example.com/120.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.3.0",
                name = "OMADometer Version 1.3.0",
                body = "## What's New in Version 1.3.0\n- Middle\n## Downloads\napk",
                assets = listOf(GitHubAssetDto("OMADometer-v1.3.0.apk", "https://example.com/130.apk"))
            ),
            GitHubReleaseDto(
                tagName = "v1.4.0",
                name = "OMADometer Version 1.4.0",
                body = "## What's New in Version 1.4.0\n- Latest\n## Downloads\napk",
                assets = listOf(GitHubAssetDto("OMADometer-v1.4.0.apk", "https://example.com/140.apk"))
            )
        )

        val picked = GitHubUpdateManager.selectBestNewerRelease(releases, currentVersionName = "1.2.0")
        assertNotNull(picked)
        assertEquals(listOf("v1.4.0", "v1.3.0"), picked!!.newerReleases.map { it.tag })
        assertEquals(listOf("Version 1.4.0", "Version 1.3.0"), picked.newerReleases.map { it.title })
    }

    @Test
    fun checkOnForegroundIfNeeded_retriesTransientFailuresAndRespectsCooldowns() = runTest {
        val releaseJson = """
            [
              {
                "tag_name": "v1.5.0",
                "name": "OMADometer Version 1.5.0",
                "draft": false,
                "assets": [
                  {
                    "name": "OMADometer-v1.5.0.apk",
                    "browser_download_url": "https://example.com/150.apk"
                  }
                ]
              }
            ]
        """.trimIndent()

        // First 2 attempts fail (HTTP 503), 3rd attempt succeeds
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))

        var fakeNowMs = 1_000_000L
        val manager = GitHubUpdateManager(
            currentVersionProvider = { "1.4.0" },
            releasesApiBaseUrl = server.url("/").toString(),
            clockMs = { fakeNowMs },
            retryDelaysMs = listOf(10L, 10L)
        )

        manager.checkOnForegroundIfNeeded()
        // Wait in real time for Dispatchers.IO background attempts to complete
        withContext(Dispatchers.Default) {
            var waitedMs = 0
            while (manager.dialogState.value !is UpdateDialogState.UpdateAvailable && waitedMs < 3000) {
                Thread.sleep(20)
                waitedMs += 20
            }
        }
        assertTrue(manager.dialogState.value is UpdateDialogState.UpdateAvailable)
        assertEquals(3, server.requestCount)

        // Dismissing records dismissedVersionTag; within 12h cooldown, resuming does not re-fetch
        manager.dismissDialog()
        fakeNowMs += 60_000L
        manager.checkOnForegroundIfNeeded()
        withContext(Dispatchers.Default) { Thread.sleep(50) }
        assertEquals(3, server.requestCount)

        // After 12h, resuming fetches again (and if a newer version v1.5.1 is out, shows dialog)
        val newerJson = releaseJson.replace("v1.5.0", "v1.5.1").replace("1.5.0", "1.5.1")
        server.enqueue(MockResponse().setResponseCode(200).setBody(newerJson))
        fakeNowMs += GitHubUpdateManager.AUTO_CHECK_SUCCESS_COOLDOWN_MS + 1_000L
        manager.checkOnForegroundIfNeeded()
        withContext(Dispatchers.Default) {
            var waitedMs = 0
            while (manager.dialogState.value !is UpdateDialogState.UpdateAvailable && waitedMs < 3000) {
                Thread.sleep(20)
                waitedMs += 20
            }
        }
        assertEquals(4, server.requestCount)
        val state = manager.dialogState.value as UpdateDialogState.UpdateAvailable
        assertEquals("v1.5.1", state.info.latestTag)
    }
}