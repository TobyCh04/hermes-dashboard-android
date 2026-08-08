package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectBoardFilterTest {

    @Test
    fun completeAndCompletedAliasesCountAsFinished() {
        assertTrue(isProjectFinished("completed"))
        assertTrue(isProjectFinished(" complete "))
        assertFalse(isProjectFinished("in_progress"))
        assertFalse(isProjectFinished("paused"))
        assertFalse(isProjectFinished("unknown"))
        assertFalse(isProjectFinished(null))
    }

    @Test
    fun filterSplitsBoardWithoutMutatingSourceData() {
        val projects = listOf(
            ProjectSummary(id = "active", name = "Active", status = "in_progress"),
            ProjectSummary(id = "blocked", name = "Blocked", status = "blocked"),
            ProjectSummary(id = "done", name = "Done", status = "completed"),
        )

        assertEquals(
            listOf("active", "blocked"),
            projects.filteredBy(ProjectBoardFilter.UNFINISHED).map { it.id },
        )
        assertEquals(
            listOf("done"),
            projects.filteredBy(ProjectBoardFilter.FINISHED).map { it.id },
        )
        assertEquals(3, projects.size)
    }
}
