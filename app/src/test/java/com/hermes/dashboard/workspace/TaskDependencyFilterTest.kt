package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskDependencyFilterTest {
    @Test
    fun dependencyCandidatesExcludeTheCurrentTaskAndEveryTerminalStatus() {
        val tasks = listOf(
            task("current", "ready"),
            task("ready", "ready"),
            task("running", "in_progress"),
            task("review", "review"),
            task("done", "done"),
            task("completed", "completed"),
            task("failed", "failed"),
            task("cancelled", "cancelled"),
            task("deleted", "deleted"),
        )

        assertEquals(
            listOf("ready", "running", "review"),
            tasks.unfinishedDependencyCandidates("current").map(WorkspaceTask::id),
        )
    }

    @Test
    fun unfinishedPredicateTreatsUnknownNonTerminalStatesAsSelectable() {
        assertTrue(task("queued", "queued").isUnfinished())
        assertTrue(task("waiting", "waiting_for_approval").isUnfinished())
    }

    private fun task(id: String, status: String) = WorkspaceTask(
        id = id,
        title = id,
        status = status,
    )
}
