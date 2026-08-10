package com.hermes.dashboard.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class DeepLinksTest {
    @Test
    fun projectDeepLinkTargetsTheEncodedProjectRoute() {
        assertEquals(
            "workspace/project/project%2Fone",
            DeepLinks.workspaceRoute(projectId = "project/one", taskId = null),
        )
        assertEquals(
            "hermes://dashboard/projects/project%2Fone",
            DeepLinks.projectUri("project/one"),
        )
    }

    @Test
    fun taskDeepLinkTargetsTaskDetailAndWinsOverProjectFallback() {
        assertEquals(
            "workspace/task/task%20one",
            DeepLinks.workspaceRoute(projectId = "project_1", taskId = "task one"),
        )
        assertEquals(
            "hermes://dashboard/tasks/task%20one",
            DeepLinks.taskUri("task one"),
        )
    }

    @Test
    fun dashboardDeepLinkTargetsTheWorkspaceFallback() {
        assertEquals("hermes://dashboard", DeepLinks.dashboardUri())
    }
}
