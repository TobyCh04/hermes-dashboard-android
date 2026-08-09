package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskCreateValidationTest {
    @Test
    fun blankOrUnroutableDraftReportsEveryRequiredField() {
        val result = validateTaskCreateDraft(
            draft = TaskCreateDraft(
                title = " ",
                description = "",
                projectId = "missing-project",
                workerId = "missing-worker",
                requiredVerifications = listOf("py_compile", "py_compile"),
                maxAttempts = "0",
            ),
            projects = emptyList(),
            workers = emptyList(),
        )

        assertFalse(result.isValid)
        assertEquals(
            setOf("title", "description", "project", "worker", "requiredVerifications", "maxAttempts"),
            result.errors.keys,
        )
    }

    @Test
    fun validDraftBuildsPayloadOnlyFromServerProvidedProjectAndWorkerPaths() {
        val project = ProjectSummary(
            id = "project-1",
            name = "Android client",
            status = "active",
            repository = "C:/server/repo",
            branch = "feat/mobile",
            worktree = "C:/server/worktree",
            missionId = "mission-1",
        )
        val worker = Worker(
            id = "worker-1",
            name = "Mini PC",
            machine = "mini",
            status = "idle",
        )
        val draft = TaskCreateDraft(
            title = "  Add evidence flow  ",
            description = "  Preserve human review  ",
            projectId = project.id,
            workerId = worker.id,
            modelId = "openai-codex::gpt-5.6-sol",
            reasoningLevel = "max",
            requiredVerifications = listOf("py_compile", "android_unit_tests"),
            maxAttempts = "3",
        )

        val result = validateTaskCreateDraft(draft, listOf(project), listOf(worker))
        val request = result.toRequest("android-create-1")

        assertTrue(result.isValid)
        assertEquals("C:/server/repo", request.repository)
        assertEquals("C:/server/worktree", request.worktree)
        assertEquals("feat/mobile", request.branch)
        assertEquals("mini", request.machine)
        assertEquals("mission-1", request.missionId)
        assertEquals("openai-codex::gpt-5.6-sol", request.model)
        assertEquals("max", request.reasoningLevel)
        assertEquals(listOf("py_compile", "android_unit_tests"), request.requiredVerifications)
        assertEquals("android-create-1", request.idempotencyKey)
    }

    @Test
    fun verificationSelectionSupportsMultipleCatalogChoicesInDisplayOrder() {
        assertEquals(listOf("py_compile"), TaskCreateDraft().requiredVerifications)

        val selected = toggleRequiredVerification(listOf("py_compile"), "frontend_build")
        assertEquals(listOf("frontend_build", "py_compile"), selected)
        assertEquals(listOf("frontend_build"), toggleRequiredVerification(selected, "py_compile"))
    }
}
