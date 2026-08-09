package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanStepChoiceTest {

    @Test
    fun phaseLabelsMirrorWebDialog() {
        assertEquals("Launch Readiness", planPhaseLabel("phase2_launch_readiness"))
        assertEquals("Discovery", planPhaseLabel("phase1_discovery"))
        assertEquals("Phase-Cron-Controls", planPhaseLabel("phase-cron-controls"))
        assertEquals("Build Worker Adapter", planPhaseLabel("Build worker adapter"))
        assertEquals("phase1", planPhaseLabel("phase1"))
    }

    @Test
    fun choiceKeyPairsPhaseAndStep() {
        val choice = PlanStepChoice(
            phaseKey = "phase1_discovery",
            step = PlanStep(id = 7, name = "Scan devices"),
        )
        assertEquals("phase1_discovery|7", choice.key)
        assertEquals("Discovery — Scan devices", choice.label)
    }

    @Test
    fun terminalAliasesAreNotEligibleForNewTasks() {
        listOf("done", "complete", "completed", " DONE ").forEach { status ->
            assertTrue("Expected $status to be terminal", status.isTerminalPlanStepStatus())
        }
        listOf("pending", "in_progress", "blocked").forEach { status ->
            assertFalse("Expected $status to remain actionable", status.isTerminalPlanStepStatus())
        }
    }

    @Test
    fun linkedStepsAreFlagged() {
        val unlinked = PlanStepChoice("p", PlanStep(id = 1, name = "a"))
        val linked = PlanStepChoice("p", PlanStep(id = 2, name = "b", taskId = "task_9"))
        assertFalse(unlinked.isLinked)
        assertTrue(linked.isLinked)
    }
}
