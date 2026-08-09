package com.hermes.dashboard.workspace

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TaskSummaryContentLoaderTest {
    private lateinit var server: MockWebServer
    private lateinit var redirectTarget: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        redirectTarget = MockWebServer()
        server.start()
        redirectTarget.start()
    }

    @After
    fun tearDown() {
        redirectTarget.shutdown()
        server.shutdown()
    }

    @Test
    fun injectedClientsAreClampedToTheSummarySafetyTimeouts() {
        val unbounded = OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.MINUTES)
            .readTimeout(2, TimeUnit.MINUTES)
            .callTimeout(2, TimeUnit.MINUTES)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val bounded = boundedTaskSummaryClient(unbounded)

        assertEquals(8_000, bounded.connectTimeoutMillis)
        assertEquals(20_000, bounded.readTimeoutMillis)
        assertEquals(30_000, bounded.callTimeoutMillis)
        assertFalse(bounded.followRedirects)
        assertFalse(bounded.followSslRedirects)
    }

    @Test
    fun summaryLoaderFetchesTheArtifactTextFromTheConfiguredDashboardOrigin() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/markdown; charset=utf-8")
                .setBody("## What's done\nThe approved work is ready."),
        )
        val origin = server.url("/").toString().removeSuffix("/")
        val artifact = Artifact(
            id = "summary-1",
            kind = "markdown",
            downloadUrl = "/api/control-plane/artifacts/summary-1/download",
        )

        val content = HttpTaskSummaryContentLoader(OkHttpClient()).load(origin, artifact)

        assertEquals("## What's done\nThe approved work is ready.", content)
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/api/control-plane/artifacts/summary-1/download", request.path)
        assertTrue(request.getHeader("Cache-Control").orEmpty().contains("no-cache"))
    }

    @Test
    fun summaryLoaderRejectsRedirectsBeforeTheyCanLeaveTheConfiguredOrigin() = runTest {
        redirectTarget.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("This response must never be read."),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .setHeader("Location", redirectTarget.url("/outside").toString()),
        )
        val origin = server.url("/").toString().removeSuffix("/")
        val artifact = Artifact(
            id = "summary-redirect",
            kind = "markdown",
            downloadUrl = "/api/control-plane/artifacts/summary-redirect/download",
        )

        val result = runCatching {
            HttpTaskSummaryContentLoader(OkHttpClient()).load(origin, artifact)
        }

        assertTrue(result.exceptionOrNull() is java.io.IOException)
        assertEquals("HTTP 302", result.exceptionOrNull()?.message)
        assertEquals(1, server.requestCount)
        assertEquals(0, redirectTarget.requestCount)
    }

    @Test
    fun summaryLoaderRejectsBodiesWhoseDeclaredSizeExceedsTheLimit() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("x".repeat(TASK_SUMMARY_MAX_BYTES + 1)),
        )
        val artifact = summaryArtifact(server)

        val result = runCatching {
            HttpTaskSummaryContentLoader(OkHttpClient()).load(serverOrigin(server), artifact)
        }

        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("Task summary exceeds the 512 KiB limit", result.exceptionOrNull()?.message)
    }

    @Test
    fun summaryLoaderAlsoCapsChunkedBodiesWithoutAContentLength() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setChunkedBody("x".repeat(TASK_SUMMARY_MAX_BYTES + 1), 8_192),
        )
        val artifact = summaryArtifact(server)

        val result = runCatching {
            HttpTaskSummaryContentLoader(OkHttpClient()).load(serverOrigin(server), artifact)
        }

        assertTrue(result.exceptionOrNull() is IOException)
        assertEquals("Task summary exceeds the 512 KiB limit", result.exceptionOrNull()?.message)
    }

    @Test
    fun cancellingTheLoaderCancelsAnInFlightHttpCall() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody("late response")
                .throttleBody(1, 1, TimeUnit.SECONDS),
        )
        val artifact = summaryArtifact(server)
        val loader = HttpTaskSummaryContentLoader(
            OkHttpClient.Builder().callTimeout(60, TimeUnit.SECONDS).build(),
        )

        val load = async(Dispatchers.IO) { loader.load(serverOrigin(server), artifact) }
        assertTrue(server.takeRequest(5, TimeUnit.SECONDS) != null)
        load.cancel()

        withTimeout(2_000) { load.join() }
        assertTrue(load.isCancelled)
    }

    private fun summaryArtifact(server: MockWebServer) = Artifact(
        id = "bounded-summary",
        kind = "markdown",
        downloadUrl = server.url("/summary").toString(),
    )

    private fun serverOrigin(server: MockWebServer): String =
        server.url("/").toString().removeSuffix("/")
}
