package com.hermes.dashboard.workspace

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
class TaskMutationRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var online: MutableStateFlow<Boolean>
    private lateinit var repository: TaskMutationRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        online = MutableStateFlow(true)
        repository = TaskMutationRepository(
            origin = server.url("/").toString(),
            connectivity = object : MutationConnectivity {
                override val isOnline = online
            },
        )
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun createTaskOmitsNullBranchAndWorktreeButKeepsWorkerModelChoices() = runTest {
        server.enqueue(MockResponse().setBody(taskJson()))

        repository.createTask(
            TaskCreateRequest(
                title = "Catalog-backed task",
                description = "Verify the exact mobile request body",
                repository = "C:/repo",
                machine = "mini",
                branch = null,
                worktree = null,
                targetWorkerId = "worker-mini",
                model = "openai-codex::gpt-5.6-sol",
                reasoningLevel = "max",
                idempotencyKey = "android-create-shape-1",
            ),
        )

        val request = server.takeRequest()
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("POST", request.method)
        assertEquals("/api/control-plane/tasks", request.path)
        assertFalse("branch" in body)
        assertFalse("worktree" in body)
        assertEquals("worker-mini", body.getValue("target_worker_id").jsonPrimitive.content)
        assertEquals("openai-codex::gpt-5.6-sol", body.getValue("model").jsonPrimitive.content)
        assertEquals("max", body.getValue("reasoning_level").jsonPrimitive.content)
    }

    @Test
    fun offlineMutationIsRejectedBeforeAnyRequestLeavesTheDevice() = runTest {
        online.value = false

        var offlineError: OfflineMutationException? = null
        try {
            repository.pauseTask(
                taskId = "task-1",
                request = TaskPauseRequest(
                    paused = true,
                    expectedRevision = REVISION_A,
                    idempotencyKey = "android-pause-1",
                ),
            )
        } catch (error: OfflineMutationException) {
            offlineError = error
        }

        assertTrue(offlineError != null)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun repeatedSubmissionUsesTheExactSameIdempotencyKeyAndPayload() = runTest {
        server.enqueue(MockResponse().setBody(taskJson(idempotentReplay = false)))
        server.enqueue(MockResponse().setBody(taskJson(idempotentReplay = true)))
        val request = TaskPauseRequest(
            paused = true,
            expectedRevision = REVISION_A,
            idempotencyKey = "android-pause-1",
        )

        val first = repository.pauseTask("task-1", request)
        val replay = repository.pauseTask("task-1", request)

        assertFalse(first.idempotentReplay)
        assertTrue(replay.idempotentReplay)
        val firstRequest = server.takeRequest()
        val secondRequest = server.takeRequest()
        val firstBody = firstRequest.body.readUtf8()
        val secondBody = secondRequest.body.readUtf8()
        assertEquals("PATCH", firstRequest.method)
        assertEquals("/api/control-plane/tasks/task-1/pause", firstRequest.path)
        assertEquals(firstBody, secondBody)
        assertEquals(
            setOf("paused", "expected_revision", "idempotency_key"),
            Json.parseToJsonElement(secondBody).jsonObject.keys,
        )
    }

    @Test
    fun staleRevisionConflictCarriesCurrentTaskForConflictRendering() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody(
                    """{
                      "detail": {
                        "code": "stale_task_revision",
                        "message": "Task changed since it was loaded; review the current state before retrying",
                        "expected_revision": "$REVISION_A",
                        "current_revision": "$REVISION_B",
                        "current_task": ${taskJson(revision = REVISION_B, status = "review")}
                      }
                    }""".trimIndent(),
                ),
        )

        var conflict: MutationConflictException? = null
        try {
            repository.decideTask(
                "task-1",
                TaskDecisionRequest(
                    action = "approve",
                    note = "Reviewed on Android",
                    expectedRevision = REVISION_A,
                    idempotencyKey = "android-approve-1",
                ),
            )
        } catch (error: MutationConflictException) {
            conflict = error
        }

        val actualConflict = conflict ?: error("Expected a stale revision conflict")
        assertEquals("stale_task_revision", actualConflict.code)
        assertEquals(REVISION_A, actualConflict.expectedRevision)
        assertEquals(REVISION_B, actualConflict.currentRevision)
        assertEquals("review", actualConflict.currentTask?.status)
        assertEquals(listOf("py_compile"), actualConflict.currentTask?.verificationSummary?.failing)
        assertTrue(actualConflict.displayMessage.contains("review"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun staleProjectConflictCarriesTheAuthoritativeReloadPayload() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody(
                    """{
                      "detail": {
                        "code": "stale_project_revision",
                        "message": "Plan Markdown changed on disk; reload before saving",
                        "expected_sha256": "$REVISION_A",
                        "current_sha256": "$REVISION_B",
                        "current_project": {
                          "project_id": "project_1",
                          "name": "Server plan",
                          "status": "in_progress",
                          "progress": 64,
                          "details": {}
                        }
                      }
                    }""".trimIndent(),
                ),
        )

        var conflict: MutationConflictException? = null
        try {
            repository.updateProjectPlan(
                projectId = "project_1",
                request = ProjectPlanUpdateRequest(
                    name = "Stale Android draft",
                    sourceSha256 = REVISION_A,
                    idempotencyKey = "android-plan-save-1",
                ),
            )
        } catch (error: MutationConflictException) {
            conflict = error
        }

        val actualConflict = conflict ?: error("Expected a stale plan conflict")
        assertEquals("stale_project_revision", actualConflict.code)
        assertEquals(REVISION_A, actualConflict.expectedSha256)
        assertEquals(REVISION_B, actualConflict.currentSha256)
        assertEquals("Server plan", actualConflict.currentProject?.name)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun verificationGateConflictPreservesNamedFailuresAndPendingChecks() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody(
                    """{
                      "detail": {
                        "code": "verification_gate_failed",
                        "message": "Required verification gates have not passed",
                        "passed": false,
                        "required": ["frontend_build", "android_unit"],
                        "missing": [],
                        "failing": ["frontend_build"],
                        "pending": ["android_unit"],
                        "results": []
                      }
                    }""".trimIndent(),
                ),
        )

        var conflict: MutationConflictException? = null
        try {
            repository.decideTask(
                "task-1",
                TaskDecisionRequest(
                    action = "approve",
                    expectedRevision = REVISION_A,
                    idempotencyKey = "android-gate-approval-1",
                ),
            )
        } catch (error: MutationConflictException) {
            conflict = error
        }

        val actualConflict = conflict ?: error("Expected a verification gate conflict")
        assertEquals("verification_gate_failed", actualConflict.code)
        assertEquals(listOf("frontend_build"), actualConflict.verificationSummary?.failing)
        assertEquals(listOf("android_unit"), actualConflict.verificationSummary?.pending)
        assertTrue(actualConflict.displayMessage.contains("frontend_build"))
    }

    @Test
    fun idempotencyKeyReuseConflictPreservesTheOperationName() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody(
                    """{
                      "detail": {
                        "code": "idempotency_key_reused",
                        "message": "Idempotency key was already used with a different payload",
                        "operation": "task:create"
                      }
                    }""".trimIndent(),
                ),
        )

        var conflict: MutationConflictException? = null
        try {
            repository.createTask(
                TaskCreateRequest(
                    title = "Idempotency conflict",
                    description = "Detect a changed payload",
                    repository = "C:/repo",
                    machine = "mini",
                    idempotencyKey = "android-create-reused-1",
                ),
            )
        } catch (error: MutationConflictException) {
            conflict = error
        }

        val actualConflict = conflict ?: error("Expected an idempotency conflict")
        assertEquals("idempotency_key_reused", actualConflict.code)
        assertEquals("task:create", actualConflict.operation)
    }

    @Test
    fun dependencyReplacementUsesPatchAndSendsTheExactRevisionPayload() = runTest {
        server.enqueue(MockResponse().setBody(taskJson()))
        repository.updateDependencies(
            taskId = "task-1",
            request = TaskDependenciesRequest(
                dependencies = listOf("task-2", "task-3"),
                expectedRevision = REVISION_A,
                idempotencyKey = "android-dependencies-1",
            ),
        )

        val request = server.takeRequest()
        assertEquals("PATCH", request.method)
        assertEquals("/api/control-plane/tasks/task-1/dependencies", request.path)
        assertEquals(
            setOf("dependencies", "expected_revision", "idempotency_key"),
            Json.parseToJsonElement(request.body.readUtf8()).jsonObject.keys,
        )
    }

    @Test
    fun stringErrorDetailRemainsAReadableMutationHttpException() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(409)
                .setBody("""{"detail":"Task is already done"}"""),
        )

        var failure: MutationHttpException? = null
        try {
            repository.pauseTask(
                "task-1",
                TaskPauseRequest(
                    paused = true,
                    expectedRevision = REVISION_A,
                    idempotencyKey = "android-string-detail-1",
                ),
            )
        } catch (error: MutationHttpException) {
            failure = error
        }

        val actualFailure = failure ?: error("Expected a string-detail mutation failure")
        assertEquals(409, actualFailure.statusCode)
        assertEquals("Task is already done", actualFailure.message)
    }

    @Test
    fun structuredValidationErrorsRemainMutationHttpExceptions() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(422)
                .setBody(
                    """{"detail":[{"loc":["body","title"],"msg":"Field required","type":"missing"}]}""",
                ),
        )

        var failure: MutationHttpException? = null
        try {
            repository.createTask(
                TaskCreateRequest(
                    title = "Validation test",
                    description = "Validation test",
                    repository = "C:/repo",
                    machine = "mini",
                    idempotencyKey = "android-create-validation-1",
                ),
            )
        } catch (error: MutationHttpException) {
            failure = error
        }

        val actualFailure = failure ?: error("Expected a structured validation failure")
        assertEquals(422, actualFailure.statusCode)
        assertEquals("Field required", actualFailure.message)
    }

    private fun taskJson(
        revision: String = REVISION_B,
        status: String = "blocked",
        idempotentReplay: Boolean = false,
    ) = """{
      "id": "task-1",
      "title": "Safe Android mutation",
      "description": "Use exact replay semantics",
      "status": "$status",
      "repository": "C:/repo",
      "machine": "mini",
      "revision": "$revision",
      "idempotent_replay": $idempotentReplay,
      "verification_summary": {
        "required": ["py_compile"],
        "latest": {},
        "missing": [],
        "failing": ["py_compile"],
        "pending": [],
        "passed": false
      }
    }""".trimIndent()

    companion object {
        private val REVISION_A = "a".repeat(64)
        private val REVISION_B = "b".repeat(64)
    }
}
