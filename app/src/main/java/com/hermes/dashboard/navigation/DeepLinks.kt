package com.hermes.dashboard.navigation

object DeepLinks {
    const val DASHBOARD_DESTINATION = "dashboard"
    const val DASHBOARD_ROUTE_PATTERN = "dashboard?projectId={projectId}&taskId={taskId}"
    const val DASHBOARD_URI_PATTERN = "hermes://dashboard"
    const val PROJECT_URI_PATTERN = "hermes://dashboard/projects/{projectId}"
    const val TASK_URI_PATTERN = "hermes://dashboard/tasks/{taskId}"

    fun dashboardUri(): String = DASHBOARD_URI_PATTERN

    fun projectUri(projectId: String): String =
        "hermes://dashboard/projects/${encodePathSegment(projectId)}"

    fun taskUri(taskId: String): String =
        "hermes://dashboard/tasks/${encodePathSegment(taskId)}"

    fun workspaceRoute(projectId: String?, taskId: String?): String = when {
        !taskId.isNullOrBlank() -> "workspace/task/${encodePathSegment(taskId)}"
        !projectId.isNullOrBlank() -> "workspace/project/${encodePathSegment(projectId)}"
        else -> "workspace"
    }

    private fun encodePathSegment(value: String): String {
        val digits = "0123456789ABCDEF"
        return buildString {
            value.encodeToByteArray().forEach { byte ->
                val current = byte.toInt() and 0xff
                if (
                    current in 'a'.code..'z'.code ||
                    current in 'A'.code..'Z'.code ||
                    current in '0'.code..'9'.code ||
                    current == '-'.code ||
                    current == '.'.code ||
                    current == '_'.code ||
                    current == '~'.code
                ) {
                    append(current.toChar())
                } else {
                    append('%')
                    append(digits[current ushr 4])
                    append(digits[current and 0x0f])
                }
            }
        }
    }
}
