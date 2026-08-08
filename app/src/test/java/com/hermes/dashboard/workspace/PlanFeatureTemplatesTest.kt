package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanFeatureTemplatesTest {
    @Test
    fun cronControlsTemplateAddsThreeDetailedTaskReadySteps() {
        val details = mapOf(
            "phase1" to PlanPhase(
                status = "in_progress",
                steps = listOf(PlanStep(id = 7, name = "Existing work")),
            ),
        )

        val updated = details.withCronControlsFeature()
        val phase = updated.getValue(CRON_CONTROLS_PHASE_KEY)

        assertEquals(3, phase.steps.size)
        assertEquals(listOf(8, 9, 10), phase.steps.map(PlanStep::id))
        assertTrue(phase.steps.all { !it.notes.isNullOrBlank() })
        assertTrue(updated.hasCompleteCronControlsFeature())
    }

    @Test
    fun cronControlsTemplateIsIdempotentAndDoesNotOverwriteEditedNotes() {
        val first = emptyMap<String, PlanPhase>().withCronControlsFeature()
        val editedNote = "My deployment-specific pause instructions."
        val edited = first.toMutableMap().apply {
            put(
                CRON_CONTROLS_PHASE_KEY,
                getValue(CRON_CONTROLS_PHASE_KEY).copy(
                    steps = getValue(CRON_CONTROLS_PHASE_KEY).steps.mapIndexed { index, step ->
                        if (index == 0) step.copy(notes = editedNote) else step
                    },
                ),
            )
        }

        val second = edited.withCronControlsFeature()

        assertEquals(edited, second)
        assertEquals(editedNote, second.getValue(CRON_CONTROLS_PHASE_KEY).steps.first().notes)
        assertNotNull(second.getValue(CRON_CONTROLS_PHASE_KEY).steps.first().notes)
    }
}
