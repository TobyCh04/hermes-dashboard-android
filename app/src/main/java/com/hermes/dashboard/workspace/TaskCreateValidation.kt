package com.hermes.dashboard.workspace

internal val REQUIRED_VERIFICATION_OPTIONS = listOf(
    "frontend_build",
    "pytest",
    "py_compile",
    "git diff --check",
)

data class TaskCreateDraft(
    val title: String = "",
    val description: String = "",
    val projectId: String = "",
    val workerId: String = "",
    val modelId: String = "",
    val reasoningLevel: String = "",
    val requiredVerifications: List<String> = listOf("py_compile"),
    val maxAttempts: String = "1",
    val dependencyIds: List<String> = emptyList(),
)

data class TaskCreateValidation(
    val draft: TaskCreateDraft,
    val project: ProjectSummary?,
    val worker: Worker?,
    val verificationNames: List<String>,
    val attempts: Int?,
    val errors: Map<String, String>,
) {
    val isValid: Boolean
        get() = errors.isEmpty()

    fun toRequest(idempotencyKey: String): TaskCreateRequest {
        check(isValid) { "Cannot build a task request from an invalid draft" }
        val selectedProject = checkNotNull(project)
        val selectedWorker = checkNotNull(worker)
        return TaskCreateRequest(
            missionId = selectedProject.missionId,
            targetWorkerId = selectedWorker.id,
            title = draft.title.trim(),
            description = draft.description.trim(),
            repository = selectedProject.repository,
            machine = checkNotNull(selectedWorker.machine),
            branch = selectedProject.branch.ifBlank { null },
            worktree = selectedProject.worktree.ifBlank { null },
            model = draft.modelId.ifBlank { null },
            reasoningLevel = draft.reasoningLevel.ifBlank { null },
            dependencies = draft.dependencyIds.distinct(),
            requiredVerifications = verificationNames,
            maxAttempts = checkNotNull(attempts),
            idempotencyKey = idempotencyKey,
        )
    }
}

fun validateTaskCreateDraft(
    draft: TaskCreateDraft,
    projects: List<ProjectSummary>,
    workers: List<Worker>,
): TaskCreateValidation {
    val errors = linkedMapOf<String, String>()
    if (draft.title.isBlank()) errors["title"] = "Title is required"
    if (draft.description.isBlank()) errors["description"] = "Instructions are required"

    val project = projects.firstOrNull { it.id == draft.projectId }
    if (project == null) {
        errors["project"] = "Choose a current server project"
    } else if (project.repository.isBlank()) {
        errors["project"] = "The selected project has no server-provided repository path"
    }

    val worker = workers.firstOrNull { it.id == draft.workerId }
    if (worker == null) {
        errors["worker"] = "Choose a registered worker"
    } else if (worker.machine.isNullOrBlank()) {
        errors["worker"] = "The selected worker has no machine route"
    }

    val verificationNames = draft.requiredVerifications
        .map(String::trim)
        .filter(String::isNotEmpty)
    if (verificationNames.isEmpty()) {
        errors["requiredVerifications"] = "At least one verification is required"
    } else if (verificationNames.distinct().size != verificationNames.size) {
        errors["requiredVerifications"] = "Verification names must be unique"
    }

    val attempts = draft.maxAttempts.toIntOrNull()
    if (attempts == null || attempts !in 1..20) {
        errors["maxAttempts"] = "Attempts must be between 1 and 20"
    }

    return TaskCreateValidation(
        draft = draft,
        project = project,
        worker = worker,
        verificationNames = verificationNames,
        attempts = attempts,
        errors = errors,
    )
}

internal fun toggleRequiredVerification(current: List<String>, verification: String): List<String> {
    val next = if (verification in current) current - verification else current + verification
    val optionOrder = REQUIRED_VERIFICATION_OPTIONS.withIndex().associate { (index, name) -> name to index }
    return next.distinct().sortedBy { optionOrder[it] ?: Int.MAX_VALUE }
}
