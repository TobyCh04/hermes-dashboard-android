package com.hermes.dashboard.notifications

import com.hermes.dashboard.navigation.DeepLinks

/**
 * Notification events are intentionally a closed set. The coordinator may send
 * additional metadata in an FCM data message, but the Android client never puts
 * that metadata on the lock screen.
 */
enum class HermesNotificationType(
    val channelId: String,
    val safeTitle: String,
    val safeBody: String,
) {
    APPROVAL_NEEDED(
        channelId = NotificationChannels.ACTION_REQUIRED_CHANNEL_ID,
        safeTitle = "Approval needed",
        safeBody = "A Hermes task needs your review.",
    ),
    CLARIFICATION_REQUESTED(
        channelId = NotificationChannels.ACTION_REQUIRED_CHANNEL_ID,
        safeTitle = "Clarification requested",
        safeBody = "A Hermes task needs your answer.",
    ),
    TASK_FAILED(
        channelId = NotificationChannels.ACTION_REQUIRED_CHANNEL_ID,
        safeTitle = "Task failed",
        safeBody = "A Hermes task failed and needs review.",
    ),
    WORKER_OFFLINE(
        channelId = NotificationChannels.ACTION_REQUIRED_CHANNEL_ID,
        safeTitle = "Worker offline",
        safeBody = "A Hermes worker went offline.",
    ),
    ARTIFACT_READY(
        channelId = NotificationChannels.ARTIFACT_READY_CHANNEL_ID,
        safeTitle = "Artifact ready",
        safeBody = "A Hermes artifact is ready to review.",
    ),
}

data class HermesNotificationEvent(
    val dedupeKey: String,
    val type: HermesNotificationType,
    val projectId: String? = null,
    val taskId: String? = null,
) {
    val safeTitle: String
        get() = type.safeTitle

    val safeBody: String
        get() = type.safeBody

    val channelId: String
        get() = type.channelId

    val deepLinkUri: String
        get() = when {
            !taskId.isNullOrBlank() -> DeepLinks.taskUri(taskId)
            !projectId.isNullOrBlank() -> DeepLinks.projectUri(projectId)
            else -> DeepLinks.dashboardUri()
        }
}

object HermesNotificationEventParser {
    fun parse(data: Map<String, String>): HermesNotificationEvent? {
        val type = parseType(
            data["event_type"] ?: data["notification_type"] ?: data["type"] ?: return null,
        ) ?: return null
        val taskId = (data["task_id"] ?: data["taskId"])
            ?.trim()
            ?.takeIf(String::isNotEmpty)
        val projectId = (data["project_id"] ?: data["projectId"])
            ?.trim()
            ?.takeIf(String::isNotEmpty)
        if (type.requiresTarget && taskId == null && projectId == null) return null

        val explicitId = data["event_id"]?.trim()?.takeIf(String::isNotEmpty)
            ?: data["message_id"]?.trim()?.takeIf(String::isNotEmpty)
        val target = taskId ?: projectId ?: "dashboard"
        return HermesNotificationEvent(
            dedupeKey = explicitId ?: "${type.name.lowercase()}:$target",
            type = type,
            projectId = projectId,
            taskId = taskId,
        )
    }

    private fun parseType(raw: String): HermesNotificationType? = when (raw.trim().lowercase()) {
        "approval_needed", "approval-needed", "approval" -> HermesNotificationType.APPROVAL_NEEDED
        "clarification_requested", "clarification-requested", "clarification" ->
            HermesNotificationType.CLARIFICATION_REQUESTED
        "task_failed", "task-failed", "failure" -> HermesNotificationType.TASK_FAILED
        "worker_offline", "worker-offline", "worker_unavailable" ->
            HermesNotificationType.WORKER_OFFLINE
        "artifact_ready", "artifact-ready" -> HermesNotificationType.ARTIFACT_READY
        else -> null
    }

    private val HermesNotificationType.requiresTarget: Boolean
        get() = this != HermesNotificationType.WORKER_OFFLINE
}

interface NotificationEventDeduplicator {
    fun markIfNew(dedupeKey: String): Boolean
}

class InMemoryNotificationDeduplicator(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : NotificationEventDeduplicator {
    private val lock = Any()
    private val delivered = LinkedHashSet<String>()

    override fun markIfNew(dedupeKey: String): Boolean = synchronized(lock) {
        if (!delivered.add(dedupeKey)) return@synchronized false
        while (delivered.size > maxEntries) delivered.remove(delivered.first())
        true
    }

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 128
    }
}
