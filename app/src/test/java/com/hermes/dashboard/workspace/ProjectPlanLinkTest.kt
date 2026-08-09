package com.hermes.dashboard.workspace

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class ProjectPlanLinkTest {
    @Test
    fun linkingATaskPersistsOnlyTheDurableTaskLinkAndUsesStepNotesAsTaskContext() {
        val response = ProjectPlanResponse(
            project = projectWithPlan(
                details = mapOf(
                    "phase1_delivery" to PlanPhase(
                        status = "in_progress",
                        steps = listOf(
                            PlanStep(
                                id = 2,
                                name = "Wire cron controls",
                                status = "pending",
                                notes = "Pause, remove, and trigger from the left-swipe action rail.",
                            ),
                        ),
                    ),
                ),
            ),
            sync = PlanSync(sha256 = "a".repeat(64)),
        )
        val task = WorkspaceTask(
            id = "task-cron-controls",
            title = "Wire cron controls",
            description = "Pause, remove, and trigger from the left-swipe action rail.",
            status = "ready",
        )

        val request = response.linkTaskToStep("phase1_delivery", 2, task)
        val linkedStep = request.details
            ?.toPlanDetails()
            ?.getValue("phase1_delivery")
            ?.steps
            ?.single()

        assertEquals("task-cron-controls", linkedStep?.taskId)
        assertEquals("pending", linkedStep?.status)
        assertEquals("Pause, remove, and trigger from the left-swipe action rail.", linkedStep?.notes)
        assertNull(linkedStep?.taskStatus)
        assertNull(linkedStep?.taskTitle)
        assertEquals("a".repeat(64), request.sourceSha256)
    }

    @Test
    fun linkedStepStatusMatchesTheCoordinatorTaskProjection() {
        val expectedStatuses = mapOf(
            "ready" to "pending",
            "blocked" to "pending",
            "in_progress" to "in_progress",
            "waiting_for_clarification" to "in_progress",
            "done" to "completed",
            "failed" to "blocked",
        )

        expectedStatuses.forEach { (taskStatus, expectedStepStatus) ->
            val response = ProjectPlanResponse(
                project = projectWithPlan(
                    details = mapOf(
                        "phase1" to PlanPhase(steps = listOf(PlanStep(id = 1))),
                    ),
                ),
                sync = PlanSync(sha256 = "d".repeat(64)),
            )

            val request = response.linkTaskToStep(
                "phase1",
                1,
                WorkspaceTask(id = "task-$taskStatus", title = taskStatus, status = taskStatus),
            )

            assertEquals(
                "task status $taskStatus",
                expectedStepStatus,
                request.details?.toPlanDetails()?.getValue("phase1")?.steps?.single()?.status,
            )
        }
    }

    @Test
    fun taskCreationCannotReplaceAnExistingPlanStepLink() {
        val response = ProjectPlanResponse(
            project = projectWithPlan(
                details = mapOf(
                    "phase1" to PlanPhase(
                        steps = listOf(PlanStep(id = 1, taskId = "task-existing")),
                    ),
                ),
            ),
            sync = PlanSync(sha256 = "e".repeat(64)),
        )

        val error = assertThrows(IllegalStateException::class.java) {
            response.requireTaskCreationStep("phase1", 1)
        }

        assertEquals("Plan step is already linked to task task-existing", error.message)
    }

    @Test
    fun unlinkingATaskLeavesTheStepEditableWithoutLiveProjectionFields() {
        val response = ProjectPlanResponse(
            project = projectWithPlan(
                details = mapOf(
                    "phase1" to PlanPhase(
                        status = "in_progress",
                        steps = listOf(
                            PlanStep(
                                id = 1,
                                name = "Existing task",
                                status = "in_progress",
                                notes = "Keep this note.",
                                taskId = "task-1",
                                taskStatus = "review",
                                taskTitle = "Existing task",
                            ),
                        ),
                    ),
                ),
            ),
            sync = PlanSync(sha256 = "b".repeat(64)),
        )

        val request = response.unlinkTaskFromStep("phase1", 1)
        val unlinkedStep = request.details
            ?.toPlanDetails()
            ?.getValue("phase1")
            ?.steps
            ?.single()

        assertNull(unlinkedStep?.taskId)
        assertEquals("pending", unlinkedStep?.status)
        assertEquals("Keep this note.", unlinkedStep?.notes)
        assertNull(unlinkedStep?.taskStatus)
        assertNull(unlinkedStep?.taskTitle)
    }

    @Test
    fun linkingPreservesOpaqueProjectDetailsMetadata() {
        val planProject = projectWithPlan(
            details = mapOf(
                "phase1" to PlanPhase(
                    status = "in_progress",
                    steps = listOf(PlanStep(id = 1, name = "Existing step")),
                ),
            ),
        )
        val project = planProject.copy(
            details = JsonObject(
                buildMap {
                    putAll(planProject.details)
                    put("method", JsonPrimitive("prototype before committing"))
                },
            ),
        )
        val response = ProjectPlanResponse(
            project = project,
            sync = PlanSync(sha256 = "c".repeat(64)),
        )
        val task = WorkspaceTask(id = "task-1", title = "Existing step", status = "ready")

        val request = response.linkTaskToStep("phase1", 1, task)

        assertEquals(
            "prototype before committing",
            request.details?.get("method")?.jsonPrimitive?.content,
        )
        assertEquals("task-1", request.details?.toPlanDetails()?.getValue("phase1")?.steps?.single()?.taskId)
    }

    private fun projectWithPlan(details: PlanDetails) = ProjectSummary(
        id = "project-cron",
        name = "Cron controls",
        status = "in_progress",
        progress = 40,
        details = details.toJsonObject(),
    )
}
