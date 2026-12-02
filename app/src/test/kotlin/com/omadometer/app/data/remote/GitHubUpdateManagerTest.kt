package com.omadometer.app.data.remote

import kotlinx.coroutines.test.runTest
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
}