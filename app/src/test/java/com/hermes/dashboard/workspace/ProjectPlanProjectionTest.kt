package com.hermes.dashboard.workspace

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectPlanProjectionTest {
    @Test
    fun mergeUpdatesOnlyJoinedTaskFieldsForMatchingSteps() {
        val localStep = PlanStep(
            id = 1,
            name = "Keep local name",
            status = "pending",
            notes = "Keep local notes",
            taskId = "task_local",
            taskStatus = "queued",
            taskTitle = "Old task title",
            taskMissing = false,
        )
        val untouchedStep = PlanStep(id = 2, name = "Untouched")
        val local = mapOf(
            "phase1" to PlanPhase(
                status = "in_progress",
                steps = listOf(localStep, untouchedStep),
            ),
        )
        val incoming = mapOf(
            "phase1" to PlanPhase(
                status = "done",
                steps = listOf(
                    PlanStep(
                        id = 1,
                        name = "Remote name must not win",
                        status = "done",
                        notes = "Remote notes must not win",
                        taskId = "task_remote",
                        taskStatus = "review",
                        taskTitle = "Fresh task title",
                        taskMissing = true,
                    ),
                    PlanStep(id = 3, name = "Remote-only step"),
                ),
            ),
        )

        val merged = local.mergeTaskProjectionsFrom(incoming)
        val mergedPhase = merged.getValue("phase1")
        val mergedStep = mergedPhase.steps.first()

        assertEquals("in_progress", mergedPhase.status)
        assertEquals("Keep local name", mergedStep.name)
        assertEquals("pending", mergedStep.status)
        assertEquals("Keep local notes", mergedStep.notes)
        assertEquals("task_local", mergedStep.taskId)
        assertEquals("review", mergedStep.taskStatus)
        assertEquals("Fresh task title", mergedStep.taskTitle)
        assertTrue(mergedStep.taskMissing)
        assertEquals(untouchedStep, mergedPhase.steps[1])
        assertFalse(mergedPhase.steps.any { it.id == 3 })
    }

    @Test
    fun planMetadataRoundTripKeepsOpaqueStatusObjectsAndEmptyPhases() {
        val rawDetails = buildJsonObject {
            putJsonObject("service_health") {
                put("status", "healthy")
                put("owner", "operations")
            }
            putJsonObject("method") {
                put("status", "draft")
                put("steps", JsonArray(emptyList()))
                put("owner", "Toby")
            }
        }
        val emptyPhase = PlanPhase()

        val merged = rawDetails.withPlanDetails(mapOf("phase_empty" to emptyPhase))

        assertEquals(rawDetails["service_health"], merged["service_health"])
        assertEquals(rawDetails["method"], merged["method"])
        assertEquals(emptyPhase, merged.toPlanDetails()["phase_empty"])
    }
}
