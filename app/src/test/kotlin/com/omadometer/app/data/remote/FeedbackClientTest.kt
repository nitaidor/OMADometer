package com.omadometer.app.data.remote

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FeedbackClientTest {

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
    fun submitFeedback_postsJsonWithScreenshotsAndReturnsSuccess() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))

        val client = FeedbackClient(baseUrl = server.url("/").toString())
        val result = client.submitFeedback(
            FeedbackSubmission(
                type = FeedbackType.BUG,
                title = "Crash on rotate",
                description = "Steps to reproduce...",
                contact = "user@example.com",
                deviceInfo = "OMADometer v1.8.0",
                screenshotsBase64 = listOf("abc123base64")
            )
        )

        assertTrue(result is FeedbackResult.Success)
        val req = server.takeRequest()
        assertEquals("/feedback", req.path)
        val sentBody = req.body.readUtf8()
        assertTrue(sentBody.contains("\"type\":\"bug\""))
        assertTrue(sentBody.contains("\"title\":\"Crash on rotate\""))
        assertTrue(sentBody.contains("abc123base64"))
    }

    @Test
    fun submitFeedback_maps429ServerErrorAndUnconfiguredUrl() = runTest {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"Too many reports"}"""))

        val client = FeedbackClient(baseUrl = server.url("/").toString())
        val rateLimited = client.submitFeedback(
            FeedbackSubmission(
                type = FeedbackType.FEATURE,
                title = "Dark theme tweak",
                description = "Add accent selector"
            )
        )
        assertTrue(rateLimited is FeedbackResult.RateLimited)
        assertEquals("Too many reports", (rateLimited as FeedbackResult.RateLimited).serverMessage)

        server.enqueue(MockResponse().setResponseCode(429).setBody("Too Many Requests"))
        val plain429 = client.submitFeedback(
            FeedbackSubmission(FeedbackType.BUG, "Title", "Desc")
        )
        assertTrue(plain429 is FeedbackResult.RateLimited)

        val unconfigured = FeedbackClient(baseUrl = "").submitFeedback(
            FeedbackSubmission(FeedbackType.BUG, "Title", "Desc")
        )
        assertTrue(unconfigured is FeedbackResult.Error)
        assertTrue((unconfigured as FeedbackResult.Error).message.contains("not configured", ignoreCase = true))
    }
}
