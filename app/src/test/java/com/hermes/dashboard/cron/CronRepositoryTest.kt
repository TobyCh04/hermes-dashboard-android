package com.hermes.dashboard.cron

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CronRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: CronRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        repository = RetrofitCronRepository(origin(server))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun emptyJobListParsesAndUsesCronRoute() = runTest {
        server.enqueue(jsonResponse("""{"source":"hermes","jobs":[]}"""))

        val snapshot = repository.load()

        assertTrue(snapshot.jobs.isEmpty())
        assertEquals("hermes", snapshot.source)
        assertEquals("/api/cron", server.takeRequest().path)
    }

    @Test
    fun partialJobsAcceptStringSchedulesAndExposeEnabledAndOutcomeSummaries() = runTest {
        server.enqueue(
            jsonResponse(
                """
                {
                  "jobs": [
                    {
                      "id": "job-backup",
                      "name": "Backup",
                      "schedule": "Every 5 minutes",
                      "enabled": false,
                      "status": "inactive",
                      "last_result": {"summary": "Skipped while disabled"}
                    },
                    {
                      "id": "job-briefing",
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

        val jobs = repository.load().jobs

        assertEquals("job-backup", jobs[0].id)
        assertEquals("Every 5 minutes", jobs[0].schedule?.label)
        assertFalse(jobs[0].enabledState ?: true)
        assertEquals("Skipped while disabled", jobs[0].resultSummary)
        assertEquals("30 6 * * *", jobs[1].schedule?.label)
        assertTrue(jobs[1].outcomeIsError)
        assertEquals("Provider timed out", jobs[1].errorSummary)
    }

    @Test
    fun pauseTriggerAndRemoveUseTheExplicitCronMutationRoutes() = runTest {
        server.enqueue(jsonResponse("""{"id":"job-1","name":"Briefing","enabled":false,"status":"paused"}"""))
        server.enqueue(jsonResponse("""{"id":"job-1","name":"Briefing","enabled":true,"status":"scheduled"}"""))
        server.enqueue(jsonResponse("""{"deleted":true,"id":"job-1"}"""))

        val paused = repository.setPaused("job-1", paused = true)
        val triggered = repository.trigger("job-1")
        val removed = repository.remove("job-1")

        assertFalse(paused.enabledState ?: true)
        assertTrue(triggered.enabledState ?: false)
        assertTrue(removed.deleted)

        val pauseRequest = server.takeRequest()
        assertEquals("POST", pauseRequest.method)
        assertEquals("/api/cron/job-1/pause", pauseRequest.path)
        val triggerRequest = server.takeRequest()
        assertEquals("POST", triggerRequest.method)
        assertEquals("/api/cron/job-1/trigger", triggerRequest.path)
        val removeRequest = server.takeRequest()
        assertEquals("DELETE", removeRequest.method)
        assertEquals("/api/cron/job-1", removeRequest.path)
    }

    private fun origin(server: MockWebServer): String = server.url("/").toString().removeSuffix("/")

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
