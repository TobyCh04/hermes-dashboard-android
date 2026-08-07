package com.hermes.dashboard.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

object NotificationChannels {
    const val ACTION_REQUIRED_CHANNEL_ID = "hermes_action_required"
    const val ARTIFACT_READY_CHANNEL_ID = "hermes_artifact_ready"

    fun create(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    ACTION_REQUIRED_CHANNEL_ID,
                    "Hermes attention",
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = "Approval, clarification, task failure, and worker offline alerts"
                    setShowBadge(true)
                },
                NotificationChannel(
                    ARTIFACT_READY_CHANNEL_ID,
                    "Hermes artifacts",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Artifact-ready alerts"
                    setShowBadge(true)
                },
            ),
        )
    }
}
