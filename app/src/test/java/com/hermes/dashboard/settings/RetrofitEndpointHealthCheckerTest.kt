package com.hermes.dashboard.settings

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrofitEndpointHealthCheckerTest {
    @Test
    fun successfulProjectsResponseIsHealthy() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"projects\":[]}"),
        )
        server.start()

        try {
            val origin = server.url("/").toString().removeSuffix("/")
            val result = RetrofitEndpointHealthChecker().check(origin)

            assertEquals(EndpointHealth.Healthy, result)
            assertEquals("/api/projects", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun httpFailureIsUnavailableWithStatusCode() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(503))
        server.start()

        try {
            val origin = server.url("/").toString().removeSuffix("/")
            val result = RetrofitEndpointHealthChecker().check(origin)

            assertEquals(EndpointHealth.Unavailable("Dashboard returned HTTP 503."), result)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun transportFailureIsReportedWithoutThrowing() = runTest {
        val server = MockWebServer()
        server.start()
        val origin = server.url("/").toString().removeSuffix("/")
        server.shutdown()

        val result = RetrofitEndpointHealthChecker().check(origin)

        assertTrue(result is EndpointHealth.Unavailable)
        assertEquals(
            "Couldn't reach the dashboard. Check Tailscale and the origin.",
            (result as EndpointHealth.Unavailable).message,
        )
    }
}
