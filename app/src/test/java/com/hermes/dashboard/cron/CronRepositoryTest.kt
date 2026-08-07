package com.hermes.dashboard.cron

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CronRepositoryTest {
    @Test
    fun emptyJobListParsesAndUsesCronRoute() = runTest {
        val server = MockWebServer()
        server.enqueue(jsonResponse("""{"source":"hermes","jobs":[]}"""))
        server.start()

        try {
            val snapshot = RetrofitCronRepository(origin(server)).load()

            assertTrue(snapshot.jobs.isEmpty())
            assertEquals("hermes", snapshot.source)
            assertEquals("/api/cron", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun partialJobsAcceptStringSchedulesAndExposeEnabledAndOutcomeSummaries() = runTest {
        val server = MockWebServer()
        server.enqueue(
            jsonResponse(
                """
                {
                  "jobs": [
                    {
                      "name": "Backup",
                      "schedule": "Every 5 minutes",
                      "enabled": false,
                      "status": "inactive",
                      "last_result": {"summary": "Skipped while disabled"}
                    },
                    {
                      "name": "Briefing",
                      "schedule": {"kind": "cron", "expr": "30 6 * * *"},
                      "status": "failed",
                      "last_status": "error",
                      "last_error": "Provider timed out"
                    }
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.start()

        try {
            val jobs = RetrofitCronRepository(origin(server)).load().jobs

            assertEquals("Every 5 minutes", jobs[0].schedule?.label)
            assertFalse(jobs[0].enabledState ?: true)
            assertEquals("Skipped while disabled", jobs[0].resultSummary)
            assertEquals("30 6 * * *", jobs[1].schedule?.label)
            assertTrue(jobs[1].outcomeIsError)
            assertEquals("Provider timed out", jobs[1].errorSummary)
        } finally {
            server.shutdown()
        }
    }

    private fun origin(server: MockWebServer): String = server.url("/").toString().removeSuffix("/")

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
