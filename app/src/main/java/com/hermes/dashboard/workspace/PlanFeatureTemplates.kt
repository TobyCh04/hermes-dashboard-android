package com.hermes.dashboard.workspace

/** Stable phase key used by the optional cron-controls plan feature template. */
const val CRON_CONTROLS_PHASE_KEY = "phase-cron-controls"

private data class PlanFeatureStepTemplate(
    val name: String,
    val notes: String,
)

private val CRON_CONTROLS_STEP_TEMPLATES = listOf(
    PlanFeatureStepTemplate(
        name = "Reveal cron pause and resume actions on left swipe",
        notes = "Add a hidden action rail to each cron-job card. Keep pause/resume controls out of the resting card layout and reveal them only after a left horizontal drag. Use the stable cron job ID, call the coordinator pause/resume endpoint, disable the rail while the request is in flight, refresh the cron snapshot after success, and show a visible error without editing jobs.json locally.",
    ),
    PlanFeatureStepTemplate(
        name = "Add confirmed cron job removal action",
        notes = "Add Remove to the same left-swipe action rail, never to the resting card. Require an explicit confirmation because deletion is destructive, call DELETE /api/cron/{job_id}, disable duplicate submissions, refresh the cron list after success, and leave the user on the monitoring screen if the job disappears.",
    ),
    PlanFeatureStepTemplate(
        name = "Add manual cron trigger button",
        notes = "Add a Run now button to the left-swipe cron action rail. It must remain hidden until the card is dragged left, target the selected stable job ID through POST /api/cron/{job_id}/trigger, show in-flight and error states, and refresh the returned job/snapshot so the next run and last-run status are current.",
    ),
)

/**
 * Adds the three cron-control implementation steps without overwriting user-edited
 * steps. Calling this repeatedly is idempotent, which keeps the editor safe to use
 * after a failed save or a plan reload.
 */
fun PlanDetails.withCronControlsFeature(): PlanDetails {
    val currentPhase = this[CRON_CONTROLS_PHASE_KEY]
    val existingNames = currentPhase?.steps.orEmpty().map { it.name }.toSet()
    val missingTemplates = CRON_CONTROLS_STEP_TEMPLATES.filter { it.name !in existingNames }
    if (missingTemplates.isEmpty()) return this

    var nextId = values
        .flatMap { it.steps }
        .maxOfOrNull { it.id }
        ?.plus(1)
        ?: 1
    val additions = missingTemplates.map { template ->
        PlanStep(
            id = nextId++,
            name = template.name,
            status = "pending",
            notes = template.notes,
        )
    }
    val phase = (currentPhase ?: PlanPhase(status = "pending")).copy(
        steps = currentPhase?.steps.orEmpty() + additions,
    )
    return toMutableMap().apply { put(CRON_CONTROLS_PHASE_KEY, phase) }
}

fun PlanDetails.hasCompleteCronControlsFeature(): Boolean {
    val names = this[CRON_CONTROLS_PHASE_KEY]?.steps.orEmpty().map { it.name }.toSet()
    return CRON_CONTROLS_STEP_TEMPLATES.all { it.name in names }
}
