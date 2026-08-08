package com.hermes.dashboard.workspace

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkspacePresentationTest {
    @Test
    fun coordinatorPathsAreReducedToOpaqueLabels() {
        assertEquals("repository", coordinatorLabel("C:/private/repository"))
        assertEquals("worktree", coordinatorLabel("/srv/hermes/worktree/"))
        assertEquals("Not set", coordinatorLabel("  "))
    }
}