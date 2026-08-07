package com.hermes.dashboard.notifications

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationChannelsTest {
    @Test
    fun createsActionAndArtifactChannelsIdempotently() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.deleteNotificationChannel(NotificationChannels.ACTION_REQUIRED_CHANNEL_ID)
        manager.deleteNotificationChannel(NotificationChannels.ARTIFACT_READY_CHANNEL_ID)

        NotificationChannels.create(context)
        NotificationChannels.create(context)

        val action = manager.getNotificationChannel(NotificationChannels.ACTION_REQUIRED_CHANNEL_ID)
        val artifacts = manager.getNotificationChannel(NotificationChannels.ARTIFACT_READY_CHANNEL_ID)

        assertNotNull(action)
        assertNotNull(artifacts)
        assertEquals(NotificationManager.IMPORTANCE_HIGH, action.importance)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, artifacts.importance)
        assertEquals(
            "Approval, clarification, task failure, and worker offline alerts",
            action.description,
        )
        assertEquals("Artifact-ready alerts", artifacts.description)
    }
}
