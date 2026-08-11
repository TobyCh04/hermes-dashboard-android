package com.hermes.dashboard.network

/**
 * Route names and field-level preconditions frozen by dashboard task T11.8.
 *
 * The Android client supplies a user-configured Tailnet origin at runtime. This
 * file deliberately contains no hostname, IP address, credential, filesystem
 * path, transport implementation, or duplicate state model.
 *
 * The executable response and conflict contract remains in the sibling server
 * repository's tests/test_mobile_api_contract.py. Retrofit interfaces and DTOs
 * live beside each Android feature rather than making this constants file a
 * second API implementation.
 */
object ApiContract {
    const val CONTRACT_REVISION = "t11.8"

    object Projects {
        const val LIST = "/api/projects"
        const val PLAN = "/api/projects/{project_id}/plan"
    }

    object ControlPlane {
        private const val ROOT = "/api/control-plane"

        const val MISSIONS = "$ROOT/missions"
        const val TASKS = "$ROOT/tasks"
        const val TASK_DETAIL = "$ROOT/tasks/{task_id}"
        const val TASK_DELETE = TASK_DETAIL
        const val ACTIVITY = "$ROOT/activity"
        const val PROJECT_OVERVIEW = "$ROOT/projects/{mission_id}/overview"
        const val WORKERS = "$ROOT/workers"
        const val NOTIFICATION_STATUS = "$ROOT/notifications/status"
        const val NOTIFICATION_DEVICES = "$ROOT/notifications/devices"
        const val NOTIFICATION_DEVICE = "$NOTIFICATION_DEVICES/{device_id}"
        const val DEPENDENCIES = "$ROOT/tasks/{task_id}/dependencies"
        const val PAUSE = "$ROOT/tasks/{task_id}/pause"
        const val CLARIFICATION_ANSWER = "$ROOT/tasks/{task_id}/clarification/answer"
        const val RETRY = "$ROOT/tasks/{task_id}/retry"
        const val DECISION = "$ROOT/tasks/{task_id}/decision"
        const val HUMAN_ARTIFACT_UPLOAD = "$ROOT/tasks/{task_id}/artifacts/human-upload"
        const val ARTIFACT_DOWNLOAD = "$ROOT/artifacts/{artifact_id}/download"
    }

    object Monitoring {
        const val CRON = "/api/cron"
        const val CRON_PAUSE = "$CRON/{job_id}/pause"
        const val CRON_RESUME = "$CRON/{job_id}/resume"
        const val CRON_TRIGGER = "$CRON/{job_id}/trigger"
        const val CRON_REMOVE = "$CRON/{job_id}"
        const val SYNCTHING = "/api/syncthing"
    }

    /** Existing parallel reads for a cold Workspace screen; no aggregate route. */
    val INITIAL_WORKSPACE_READS = setOf(
        Projects.LIST,
        ControlPlane.MISSIONS,
        ControlPlane.TASKS,
        ControlPlane.WORKERS,
    )
}
