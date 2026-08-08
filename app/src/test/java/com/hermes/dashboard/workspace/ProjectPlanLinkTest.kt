package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
            ?.getValue("phase1_delivery")
            ?.steps
            ?.single()

        assertEquals("task-cron-controls", linkedStep?.taskId)
        assertEquals("in_progress", linkedStep?.status)
        assertEquals("Pause, remove, and trigger from the left-swipe action rail.", linkedStep?.notes)
        assertNull(linkedStep?.taskStatus)
        assertNull(linkedStep?.taskTitle)
        assertEquals("a".repeat(64), request.sourceSha256)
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
        val unlinkedStep = request.details?.getValue("phase1")?.steps?.single()

        assertNull(unlinkedStep?.taskId)
        assertEquals("pending", unlinkedStep?.status)
        assertEquals("Keep this note.", unlinkedStep?.notes)
        assertNull(unlinkedStep?.taskStatus)
        assertNull(unlinkedStep?.taskTitle)
    }

    private fun projectWithPlan(details: PlanDetails) = ProjectSummary(
        id = "project-cron",
        name = "Cron controls",
        status = "in_progress",
        progress = 40,
        details = details,
    )
}
