package com.hermes.dashboard.workspace

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

@Serializable
data class ProjectsResponse(
    val projects: List<ProjectSummary> = emptyList(),
    @SerialName("schema_version") val schemaVersion: Int? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val error: String? = null,
) {
    /** A 200 response with this field is reachable data in a degraded state. */
    val degradedReason: String?
        get() = error?.trim()?.takeIf(String::isNotEmpty)
}

@Serializable
data class PlanPhase(
    val status: String = "pending",
    val steps: List<PlanStep> = emptyList(),
)

typealias PlanDetails = Map<String, PlanPhase>

@Serializable
data class PlanStep(
    val id: Int,
    val name: String = "",
    val status: String = "pending",
    val notes: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("task_status") val taskStatus: String? = null,
    @SerialName("task_title") val taskTitle: String? = null,
    @SerialName("task_missing") val taskMissing: Boolean = false,
)

private val projectDetailsJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    explicitNulls = false
}

/**
 * The coordinator's `details` field is extensible project metadata. Only entries
 * with the plan-phase shape belong in the Android plan editor; other entries must
 * remain opaque instead of making the whole projects response undecodable. A
 * `status` field by itself is not enough because unrelated metadata can also have
 * status. A plan entry must use the coordinator's numbered phase namespace and
 * contain both persisted phase fields. Phase-level extension fields are merged back
 * unchanged when Android saves the fields it understands.
 */
private val projectPlanPhaseKey = Regex("^phase[-_]?\\d+(?:[-_].*)?$", RegexOption.IGNORE_CASE)

private fun isProjectPlanPhaseKey(key: String): Boolean =
    projectPlanPhaseKey.matches(key) || key == CRON_CONTROLS_PHASE_KEY

private fun JsonElement.asPlanPhaseOrNull(key: String): PlanPhase? {
    val objectValue = this as? JsonObject ?: return null
    val hasStatus = objectValue["status"] is JsonPrimitive
    val hasSteps = objectValue["steps"] is JsonArray
    if (!isProjectPlanPhaseKey(key) || !hasStatus || !hasSteps) return null
    return runCatching {
        projectDetailsJson.decodeFromJsonElement<PlanPhase>(objectValue)
    }.getOrNull()
}

internal fun JsonObject.toPlanDetails(): PlanDetails =
    entries.mapNotNull { (key, value) ->
        value.asPlanPhaseOrNull(key)?.let { key to it }
    }.toMap()

internal fun PlanDetails.toJsonObject(): JsonObject = JsonObject(
    mapValues { (_, phase) ->
        JsonObject(
            mapOf(
                "status" to JsonPrimitive(phase.status),
                "steps" to JsonArray(
                    phase.steps.map { step -> projectDetailsJson.encodeToJsonElement(step) },
                ),
            ),
        )
    },
)

/**
 * Replace only recognized plan-phase entries while retaining arbitrary metadata.
 * This prevents a plan save from deleting fields such as `method`, `format`, or
 * `principles` that the Android plan editor does not understand.
 */
internal fun JsonObject.withPlanDetails(planDetails: PlanDetails): JsonObject {
    val recognized = entries
        .filter { (key, value) -> value.asPlanPhaseOrNull(key) != null }
        .associate { it.key to it.value }
    val preserved = entries
        .filterNot { it.key in recognized }
        .associate { it.key to it.value }
        .toMutableMap()
    planDetails.toJsonObject().forEach { (key, normalizedPhase) ->
        val originalPhase = recognized[key] as? JsonObject
        preserved[key] = if (originalPhase == null) {
            normalizedPhase
        } else {
            JsonObject(originalPhase + (normalizedPhase as JsonObject))
        }
    }
    return JsonObject(preserved)
}

@Serializable
data class ProjectSummary(
    @SerialName("project_id") val id: String,
    val name: String,
    val status: String = "unknown",
    val progress: Int = 0,
    val phase: String? = null,
    @SerialName("next_step") val nextStep: String? = null,
    val deadline: String? = null,
    val category: String? = null,
    val repository: String = "",
    @SerialName("default_branch") val branch: String = "",
    @SerialName("default_worktree") val worktree: String = "",
    @SerialName("mission_id") val missionId: String? = null,
    val execution: ProjectExecution = ProjectExecution(),
    @SerialName("plan_sync") val planSync: PlanSync? = null,
    val details: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class ProjectExecution(
    @SerialName("task_count") val taskCount: Int = 0,
    @SerialName("active_task_count") val activeTaskCount: Int = 0,
    @SerialName("latest_task") val latestTask: JsonElement? = null,
)

@Serializable
data class PlanSync(
    val status: String? = null,
    val source: String? = null,
    val sha256: String? = null,
    @SerialName("modified_at") val modifiedAt: String? = null,
)

@Serializable
data class Mission(
    val id: String,
    val title: String,
    val description: String? = null,
    val status: String = "unknown",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class AssignedWorker(
    val id: String,
    val name: String,
    val machine: String? = null,
    val status: String = "unknown",
)

@Serializable
data class TaskLease(
    val id: String,
    @SerialName("worker_id") val workerId: String,
    @SerialName("acquired_at") val acquiredAt: String? = null,
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class Artifact(
    val id: String,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("worker_id") val workerId: String? = null,
    val kind: String = "artifact",
    val uri: String? = null,
    val sha256: String? = null,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("download_url") val downloadUrl: String? = null,
    val metadata: JsonObject = JsonObject(emptyMap()),
) {
    val isDownloadable: Boolean
        get() = !downloadUrl.isNullOrBlank()
}

@Serializable
data class VerificationResult(
    val id: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("worker_id") val workerId: String? = null,
    val name: String,
    val status: String = "pending",
    val summary: String? = null,
    val details: JsonObject = JsonObject(emptyMap()),
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class VerificationSummary(
    val passed: Boolean = false,
    val required: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val failing: List<String> = emptyList(),
    val pending: List<String> = emptyList(),
    val results: List<VerificationResult> = emptyList(),
)

@Serializable
data class ActivityEvent(
    val id: String,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("worker_id") val workerId: String? = null,
    @SerialName("event_type") val eventType: String = "activity",
    val message: String? = null,
    val data: JsonObject = JsonObject(emptyMap()),
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("task_title") val taskTitle: String? = null,
    @SerialName("task_status") val taskStatus: String? = null,
    @SerialName("worker_name") val workerName: String? = null,
)

@Serializable
data class WorkspaceTask(
    val id: String,
    @SerialName("mission_id") val missionId: String? = null,
    val title: String,
    val description: String? = null,
    val status: String = "unknown",
    val revision: String = "",
    val repository: String? = null,
    val machine: String? = null,
    val branch: String? = null,
    val worktree: String? = null,
    val model: String? = null,
    @SerialName("reasoning_level") val reasoningLevel: String? = null,
    @SerialName("target_worker_id") val targetWorkerId: String? = null,
    @SerialName("assigned_worker_id") val assignedWorkerId: String? = null,
    @SerialName("assigned_worker") val assignedWorker: AssignedWorker? = null,
    val dependencies: List<String> = emptyList(),
    @SerialName("attempt_count") val attemptCount: Int = 0,
    @SerialName("max_attempts") val maxAttempts: Int = 0,
    @SerialName("retry_eligible") val retryEligible: Boolean = false,
    val paused: Boolean = false,
    val artifacts: List<Artifact> = emptyList(),
    @SerialName("latest_activity") val latestActivity: ActivityEvent? = null,
    @SerialName("verification_summary") val verificationSummary: VerificationSummary = VerificationSummary(),
    val lease: TaskLease? = null,
    @SerialName("approval_action") val approvalAction: String? = null,
    @SerialName("clarification_question") val clarificationQuestion: String? = null,
    @SerialName("clarification_answer") val clarificationAnswer: String? = null,
    val error: JsonElement? = null,
    val result: JsonElement? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    @SerialName("idempotent_replay") val idempotentReplay: Boolean = false,
) {
    val needsHumanAction: Boolean
        get() = status in HUMAN_ACTION_STATUSES || (
            !clarificationQuestion.isNullOrBlank() &&
                clarificationAnswer.isNullOrBlank() &&
                status !in TERMINAL_STATUSES
            )

    companion object {
        private val HUMAN_ACTION_STATUSES = setOf(
            "review",
            "waiting_for_approval",
            "waiting_for_clarification",
        )
        private val TERMINAL_STATUSES = setOf("done", "failed", "cancelled")
    }
}

@Serializable
data class Worker(
    val id: String,
    val name: String,
    val machine: String? = null,
    val adapter: String? = null,
    val capabilities: List<String> = emptyList(),
    val status: String = "unknown",
    @SerialName("current_task_id") val currentTaskId: String? = null,
    @SerialName("registered_at") val registeredAt: String? = null,
    @SerialName("last_heartbeat_at") val lastHeartbeatAt: String? = null,
    val metadata: JsonObject = JsonObject(emptyMap()),
)

@Serializable
data class ActivityResponse(val events: List<ActivityEvent> = emptyList())

@Serializable
data class MissionResponse(val missions: List<Mission> = emptyList())

@Serializable
data class TaskResponse(val tasks: List<WorkspaceTask> = emptyList())

@Serializable
data class WorkerResponse(val workers: List<Worker> = emptyList())

@Serializable
data class ProjectOverview(
    @SerialName("mission_id") val missionId: String,
    val mission: Mission? = null,
    val health: ProjectHealth = ProjectHealth(),
    @SerialName("current_worker") val currentWorker: CurrentWorker? = null,
    val pending: PendingOverview = PendingOverview(),
    val timeline: List<ActivityEvent> = emptyList(),
)

@Serializable
data class ProjectHealth(
    @SerialName("execution_status") val executionStatus: String = "unknown",
    @SerialName("total_tasks") val totalTasks: Int = 0,
    @SerialName("last_activity_at") val lastActivityAt: String? = null,
    val counts: ProjectHealthCounts = ProjectHealthCounts(),
)

@Serializable
data class ProjectHealthCounts(
    val active: Int = 0,
    val blocked: Int = 0,
    val completed: Int = 0,
    val failed: Int = 0,
)

@Serializable
data class CurrentWorker(
    val id: String,
    val name: String,
    val machine: String? = null,
    val status: String = "unknown",
    val health: String? = null,
    @SerialName("last_heartbeat_at") val lastHeartbeatAt: String? = null,
    @SerialName("current_task_id") val currentTaskId: String? = null,
    @SerialName("task_id") val taskId: String? = null,
    @SerialName("task_title") val taskTitle: String? = null,
    @SerialName("worker_source") val workerSource: String? = null,
)

@Serializable
data class PendingOverview(
    val clarification: List<JsonObject> = emptyList(),
    val review: List<JsonObject> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class TaskCreateRequest(
    @SerialName("mission_id") val missionId: String? = null,
    @SerialName("target_worker_id") val targetWorkerId: String? = null,
    val title: String,
    val description: String,
    val repository: String,
    val machine: String,
    val branch: String? = null,
    val worktree: String? = null,
    val model: String? = null,
    @SerialName("reasoning_level") val reasoningLevel: String? = null,
    val dependencies: List<String> = emptyList(),
    @SerialName("required_capabilities") val requiredCapabilities: List<String> = emptyList(),
    @SerialName("required_verifications") val requiredVerifications: List<String> = emptyList(),
    @SerialName("max_attempts") val maxAttempts: Int = 1,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskPauseRequest(
    val paused: Boolean,
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskDependenciesRequest(
    val dependencies: List<String>,
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskClarificationAnswerRequest(
    val answer: String,
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskRetryRequest(
    val note: String = "",
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskDecisionRequest(
    val action: String,
    val note: String = "",
    val rerun: Boolean = false,
    @SerialName("force_approve") val forceApprove: Boolean = false,
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskDeleteRequest(
    @SerialName("expected_revision") val expectedRevision: String,
    @SerialName("idempotency_key") val idempotencyKey: String,
)

@Serializable
data class TaskDeleteResponse(
    val deleted: Boolean,
    val task: WorkspaceTask,
    @SerialName("idempotent_replay") val idempotentReplay: Boolean = false,
)

@Serializable
data class ProjectPlanResponse(
    val project: ProjectSummary,
    val markdown: String? = null,
    val path: String? = null,
    @SerialName("relative_path") val relativePath: String? = null,
    val sync: PlanSync = PlanSync(),
)

@Serializable
data class ProjectPlanUpdateRequest(
    val name: String? = null,
    val phase: String? = null,
    val status: String? = null,
    @SerialName("next_step") val nextStep: String? = null,
    val progress: Int? = null,
    val deadline: String? = null,
    val category: String? = null,
    val details: JsonObject? = null,
    @SerialName("_source_sha256") val sourceSha256: String,
    @SerialName("_idempotency_key") val idempotencyKey: String,
)

@Serializable
data class ProjectPlanUpdateResponse(
    val ok: Boolean,
    val project: ProjectSummary,
    @SerialName("_source_sha256") val sourceSha256: String,
    @SerialName("idempotent_replay") val idempotentReplay: Boolean = false,
)

fun ProjectPlanResponse.linkTaskToStep(
    phaseKey: String,
    stepId: Int,
    task: WorkspaceTask,
): ProjectPlanUpdateRequest {
    requireTaskCreationStep(phaseKey, stepId)
    return updateTaskLink(
        phaseKey = phaseKey,
        stepId = stepId,
        taskId = task.id,
        stepStatus = task.status.toPlanStepStatus(),
    )
}

internal fun ProjectPlanResponse.requireTaskCreationStep(phaseKey: String, stepId: Int): PlanStep {
    val phase = project.details.toPlanDetails()[phaseKey]
        ?: error("Plan phase not found: $phaseKey")
    val step = phase.steps.firstOrNull { it.id == stepId }
        ?: error("Plan step not found: $phaseKey/$stepId")
    check(step.taskId.isNullOrBlank()) {
        "Plan step is already linked to task ${step.taskId}"
    }
    check(!step.status.isTerminalPlanStepStatus()) {
        "Completed plan steps cannot create new tasks"
    }
    return step
}

internal fun String.isTerminalPlanStepStatus(): Boolean =
    trim().lowercase() in setOf("completed", "complete", "done")

/** Mirrors the coordinator's task-to-plan projection so a saved link does not
 * immediately change status again on the next refresh. */
internal fun String.toPlanStepStatus(): String = when (trim().lowercase()) {
    "ready", "blocked" -> "pending"
    "in_progress", "waiting_for_clarification", "waiting_for_approval", "review" -> "in_progress"
    "done" -> "completed"
    "failed", "cancelled", "canceled" -> "blocked"
    else -> "pending"
}

fun ProjectPlanResponse.unlinkTaskFromStep(
    phaseKey: String,
    stepId: Int,
): ProjectPlanUpdateRequest = updateTaskLink(
    phaseKey = phaseKey,
    stepId = stepId,
    taskId = null,
    stepStatus = "pending",
)

private fun ProjectPlanResponse.updateTaskLink(
    phaseKey: String,
    stepId: Int,
    taskId: String?,
    stepStatus: String,
): ProjectPlanUpdateRequest {
    val projectPlanDetails = project.details.toPlanDetails()
    val phase = projectPlanDetails[phaseKey] ?: error("Plan phase not found: $phaseKey")
    check(phase.steps.any { it.id == stepId }) { "Plan step not found: $phaseKey/$stepId" }
    val updatedPlanDetails = projectPlanDetails.mapValues { (key, currentPhase) ->
        if (key != phaseKey) {
            currentPhase.toPersisted()
        } else {
            currentPhase.copy(
                steps = currentPhase.steps.map { step ->
                    if (step.id != stepId) {
                        step.toPersisted()
                    } else {
                        step.copy(
                            status = stepStatus,
                            taskId = taskId,
                            taskStatus = null,
                            taskTitle = null,
                            taskMissing = false,
                        ).toPersisted()
                    }
                },
            ).toPersisted()
        }
    }
    return ProjectPlanUpdateRequest(
        name = project.name,
        status = project.status,
        progress = project.progress,
        phase = project.phase,
        nextStep = project.nextStep,
        deadline = project.deadline,
        category = project.category,
        details = project.details.withPlanDetails(updatedPlanDetails),
        sourceSha256 = requireNotNull(sync.sha256) { "Plan revision is missing" },
        idempotencyKey = newIdempotencyKey("project-plan-link"),
    )
}

fun PlanDetails.toPersisted(): PlanDetails = mapValues { (_, phase) -> phase.toPersisted() }

/**
 * Applies coordinator-joined task fields to a local draft without replacing any
 * persisted plan content. Phase keys and step IDs are the stable join boundary.
 */
internal fun PlanDetails.mergeTaskProjectionsFrom(incoming: PlanDetails): PlanDetails =
    mapValues { (phaseKey, localPhase) ->
        val incomingSteps = incoming[phaseKey]?.steps.orEmpty().associateBy(PlanStep::id)
        localPhase.copy(
            steps = localPhase.steps.map { localStep ->
                val incomingStep = incomingSteps[localStep.id] ?: return@map localStep
                localStep.copy(
                    taskStatus = incomingStep.taskStatus,
                    taskTitle = incomingStep.taskTitle,
                    taskMissing = incomingStep.taskMissing,
                )
            },
        )
    }

fun PlanPhase.toPersisted(): PlanPhase = copy(steps = steps.map(PlanStep::toPersisted))

fun PlanStep.toPersisted(): PlanStep = copy(
    taskStatus = null,
    taskTitle = null,
    taskMissing = false,
)

@Serializable
data class ArtifactUploadResponse(
    val artifact: Artifact,
    val task: WorkspaceTask,
    @SerialName("idempotent_replay") val idempotentReplay: Boolean = false,
)

internal fun coordinatorLabel(value: String?): String {
    if (value.isNullOrBlank()) return "Not set"
    return value.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
}
