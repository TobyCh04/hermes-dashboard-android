package com.hermes.dashboard.workspace

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceRepositoryTest {
    @Test
    fun initialWorkspaceReadsParseTheExistingContract() = runTest {
        val server = MockWebServer()
        server.enqueue(jsonResponse(PROJECTS_JSON))
        server.enqueue(jsonResponse(MISSIONS_JSON))
        server.enqueue(jsonResponse(TASKS_JSON))
        server.enqueue(jsonResponse(WORKERS_JSON))
        server.start()

        try {
            val repository = RetrofitWorkspaceRepository(origin(server))

            val projects = repository.loadProjects()
            val missions = repository.loadMissions()
            val tasks = repository.loadTasks()
            val workers = repository.loadWorkers()

            assertEquals("Hermes Dashboard", projects.projects.single().name)
            assertEquals(62, projects.projects.single().progress)
            assertEquals("mis_1", projects.projects.single().missionId)
            assertEquals("Workspace reads", missions.single().title)
            assertEquals("review", tasks.single().status)
            assertEquals(listOf("frontend_build"), tasks.single().verificationSummary.failing)
            assertEquals("Coordinator", workers.single().name)
            assertEquals("/api/projects", server.takeRequest().path)
            assertEquals("/api/control-plane/missions", server.takeRequest().path)
            assertEquals("/api/control-plane/tasks", server.takeRequest().path)
            assertEquals("/api/control-plane/workers", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun arbitraryProjectDetailsDoNotRejectTheWholeProjectsResponse() = runTest {
        val server = MockWebServer()
        server.enqueue(jsonResponse(ARBITRARY_PROJECT_DETAILS_JSON))
        server.start()

        try {
            val repository = RetrofitWorkspaceRepository(origin(server))

            val projects = repository.loadProjects()
            val project = projects.projects.single()

            assertEquals("Personal Life Design Skill", project.name)
            assertEquals("Stanford d.school life design", project.details["method"]?.jsonPrimitive?.content)
            assertTrue(project.details.containsKey("principles"))
            assertTrue(project.details.toPlanDetails().isEmpty())
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun http200ProjectsErrorIsDegradedWithAnActionableCompatibilityMessage() = runTest {
        val server = MockWebServer()
        server.enqueue(
            jsonResponse(
                """{
                  "projects": [],
                  "error": "Status file schema is unsupported by this coordinator",
                  "future_field": "ignored without losing error"
                }""".trimIndent(),
            ),
        )
        server.start()

        try {
            val repository = RetrofitWorkspaceRepository(origin(server))

            var failure: DegradedProjectsResponseException? = null
            try {
                repository.loadProjects()
            } catch (error: DegradedProjectsResponseException) {
                failure = error
            }

            val actualFailure = failure ?: error("Expected degraded project data to fail the read")
            assertEquals("Status file schema is unsupported by this coordinator", actualFailure.reason)
            assertEquals(actualFailure.reason, actualFailure.response.error)
            assertTrue(actualFailure.response.projects.isEmpty())
            assertTrue(actualFailure.message.orEmpty().contains("compatible coordinator"))
            assertTrue(actualFailure.message.orEmpty().contains("backend version"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun taskDetailActivityAndOverviewExposeReadOnlyEvidence() = runTest {
        val server = MockWebServer()
        server.enqueue(jsonResponse(TASK_DETAIL_JSON))
        server.enqueue(jsonResponse(ACTIVITY_JSON))
        server.enqueue(jsonResponse(OVERVIEW_JSON))
        server.start()

        try {
            val repository = RetrofitWorkspaceRepository(origin(server))

            val task = repository.loadTask("task_1")
            val activity = repository.loadActivity(limit = 50)
            val overview = repository.loadProjectOverview("mis_1")

            assertEquals("frontend_build", task.verificationSummary.results.single().name)
            assertEquals("passed", task.verificationSummary.results.single().status)
            assertEquals("/api/control-plane/artifacts/art_1/download", task.artifacts.single().downloadUrl)
            assertEquals("task completed", activity.single().eventType)
            assertEquals("Task finished", overview.timeline.single().message)
            assertEquals(1, overview.health.counts.completed)
            assertEquals("/api/control-plane/tasks/task_1", server.takeRequest().path)
            assertEquals("/api/control-plane/activity?limit=50", server.takeRequest().path)
            assertEquals("/api/control-plane/projects/mis_1/overview", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun artifactDownloadResolverAcceptsOnlySameOriginServerUrls() {
        val origin = "https://coordinator.example.ts.net"

        assertEquals(
            "https://coordinator.example.ts.net/api/control-plane/artifacts/art_1/download",
            resolveArtifactDownloadUrl(
                origin = origin,
                downloadUrl = "/api/control-plane/artifacts/art_1/download",
            ),
        )
        assertEquals(
            "https://coordinator.example.ts.net/api/control-plane/artifacts/art_1/download",
            resolveArtifactDownloadUrl(
                origin = origin,
                downloadUrl = "https://coordinator.example.ts.net/api/control-plane/artifacts/art_1/download",
            ),
        )
        assertNull(resolveArtifactDownloadUrl(origin, "https://example.org/artifact"))
        assertNull(resolveArtifactDownloadUrl(origin, "file:///coordinator/artifact"))
        assertNull(resolveArtifactDownloadUrl(origin, null))
    }

    @Test
    fun taskHumanActionDetectionDoesNotTreatCompletedTasksAsPending() {
        val review = WorkspaceTask(id = "review", title = "Review", status = "review")
        val clarification = WorkspaceTask(
            id = "clarify",
            title = "Clarify",
            status = "waiting_for_clarification",
            clarificationQuestion = "Which target?",
        )
        val done = WorkspaceTask(
            id = "done",
            title = "Done",
            status = "done",
            approvalAction = "approved",
        )

        assertTrue(review.needsHumanAction)
        assertTrue(clarification.needsHumanAction)
        assertFalse(done.needsHumanAction)
    }

    private fun origin(server: MockWebServer): String = server.url("/").toString().removeSuffix("/")

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    companion object {
        private val PROJECTS_JSON = """
            {
              "schema_version": 1,
              "updated_at": "2026-08-04T12:00:00Z",
              "projects": [{
                "project_id": "dashboard",
                "name": "Hermes Dashboard",
                "status": "in_progress",
                "progress": 62,
                "phase": "Android",
                "next_step": "Build workspace reads",
                "deadline": "-",
                "category": "infrastructure",
                "mission_id": "mis_1",
                "execution": {"task_count": 5, "active_task_count": 1, "latest_task": null},
                "plan_sync": {"status": "synced", "source": "markdown", "sha256": "abc"},
                "future_field": "ignored"
              }]
            }
        """.trimIndent()

        private val ARBITRARY_PROJECT_DETAILS_JSON = """
            {
              "schema_version": 1,
              "updated_at": "2026-08-08T15:44:27Z",
              "projects": [{
                "project_id": "personal-life-design-skill",
                "name": "Personal Life Design Skill",
                "status": "pending",
                "progress": 0,
                "details": {
                  "method": "Stanford d.school life design",
                  "format": "Socratic follow-up",
                  "principles": ["prototype before committing", "generate alternatives"]
                }
              }]
            }
        """.trimIndent()

        private val MISSIONS_JSON = """
            {"missions":[{
              "id":"mis_1",
              "title":"Workspace reads",
              "description":"Read-only mobile surface",
              "status":"ready",
              "created_at":"2026-08-04T10:00:00Z",
              "updated_at":"2026-08-04T11:00:00Z"
            }]}
        """.trimIndent()

        private val TASKS_JSON = """
            {"tasks":[{
              "id":"task_1",
              "mission_id":"mis_1",
              "title":"Build workspace",
              "description":"Read existing APIs",
              "status":"review",
              "repository":"C:/coordinator/repository",
              "machine":"mini-pc",
              "branch":"feat/mobile",
              "worktree":"C:/coordinator/worktree",
              "dependencies":[],
              "attempt_count":1,
              "max_attempts":2,
              "retry_eligible":false,
              "paused":false,
              "artifacts":[],
              "verification_summary":{"passed":false,"required":["frontend_build"],"missing":[],"failing":["frontend_build"],"pending":[],"results":[]},
              "lease":null,
              "created_at":"2026-08-04T10:00:00Z",
              "updated_at":"2026-08-04T11:00:00Z",
              "completed_at":null
            }]}
        """.trimIndent()

        private val WORKERS_JSON = """
            {"workers":[{
              "id":"worker_1",
              "name":"Coordinator",
              "machine":"mini-pc",
              "adapter":"manual",
              "capabilities":["git","android"],
              "status":"idle",
              "current_task_id":null,
              "registered_at":"2026-08-04T09:00:00Z",
              "last_heartbeat_at":"2026-08-04T12:00:00Z",
              "metadata":{"executing":false}
            }]}
        """.trimIndent()

        private val TASK_DETAIL_JSON = """
            {
              "id":"task_1",
              "mission_id":"mis_1",
              "title":"Build workspace",
              "description":"Read existing APIs",
              "status":"review",
              "repository":"C:/coordinator/repository",
              "machine":"mini-pc",
              "branch":"feat/mobile",
              "worktree":"C:/coordinator/worktree",
              "assigned_worker_id":"worker_1",
              "assigned_worker":{"id":"worker_1","name":"Coordinator","machine":"mini-pc","status":"idle"},
              "dependencies":["task_0"],
              "attempt_count":1,
              "max_attempts":2,
              "retry_eligible":false,
              "paused":false,
              "artifacts":[{
                "id":"art_1",
                "task_id":"task_1",
                "worker_id":"worker_1",
                "kind":"task-summary",
                "uri":"artifact://art_1",
                "sha256":"abc",
                "size_bytes":321,
                "created_at":"2026-08-04T11:00:00Z",
                "download_url":"/api/control-plane/artifacts/art_1/download",
                "metadata":{"role":"task_summary"}
              }],
              "verification_summary":{
                "passed":true,
                "required":["frontend_build"],
                "missing":[],
                "failing":[],
                "pending":[],
                "results":[{
                  "id":"ver_1",
                  "task_id":"task_1",
                  "worker_id":"worker_1",
                  "name":"frontend_build",
                  "status":"passed",
                  "summary":"Gradle build passed",
                  "details":{"command":"gradle assembleDebug","exit_code":0},
                  "created_at":"2026-08-04T11:00:00Z"
                }]
              },
              "lease":null,
              "created_at":"2026-08-04T10:00:00Z",
              "updated_at":"2026-08-04T11:00:00Z",
              "completed_at":null
            }
        """.trimIndent()

        private val ACTIVITY_JSON = """
            {"events":[{
              "id":"evt_1",
              "task_id":"task_1",
              "worker_id":"worker_1",
              "event_type":"task completed",
              "message":"Task finished",
              "data":{"status":"review"},
              "created_at":"2026-08-04T11:00:00Z"
            }]}
        """.trimIndent()

        private val OVERVIEW_JSON = """
            {
              "mission_id":"mis_1",
              "mission":{"id":"mis_1","title":"Workspace reads","status":"ready","created_at":"2026-08-04T10:00:00Z","updated_at":"2026-08-04T11:00:00Z"},
              "health":{"execution_status":"active","total_tasks":1,"last_activity_at":"2026-08-04T11:00:00Z","counts":{"active":0,"blocked":0,"completed":1,"failed":0}},
              "current_worker":null,
              "pending":{"clarification":[],"review":[],"total":0},
              "timeline":[{"id":"evt_1","task_id":"task_1","worker_id":"worker_1","event_type":"task completed","message":"Task finished","data":{"status":"review"},"created_at":"2026-08-04T11:00:00Z","task_title":"Build workspace","task_status":"review","worker_name":"Coordinator"}]
            }
        """.trimIndent()
    }
}
