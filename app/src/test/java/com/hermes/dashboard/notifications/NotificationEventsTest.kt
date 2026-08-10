package com.hermes.dashboard.notifications

import com.hermes.dashboard.navigation.DeepLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationEventsTest {
    @Test
    fun parserUsesOnlyAllowlistedTypesAndNeverDisplaysPayloadText() {
        val event = HermesNotificationEventParser.parse(
            mapOf(
                "event_id" to "event-1",
                "event_type" to "approval_needed",
                "task_id" to "task/private",
                "title" to "private session title",
                "body" to "credential=secret",
            ),
        )

        assertEquals("event-1", event?.dedupeKey)
        assertEquals(HermesNotificationType.APPROVAL_NEEDED, event?.type)
        assertEquals(DeepLinks.taskUri("task/private"), event?.deepLinkUri)
        assertEquals("Approval needed", event?.safeTitle)
        assertEquals("A Hermes task needs your review.", event?.safeBody)
        assertFalse(event?.safeBody.orEmpty().contains("credential"))
        assertFalse(event?.safeTitle.orEmpty().contains("private"))
    }

    @Test
    fun parserRejectsUnknownOrUnaddressableEvents() {
        assertNull(
            HermesNotificationEventParser.parse(
                mapOf("event_type" to "session_content", "body" to "do not display"),
            ),
        )
        assertNull(
            HermesNotificationEventParser.parse(
                mapOf("event_type" to "task_failed", "task_id" to " "),
            ),
        )
    }

    @Test
    fun eventsRouteToTheProjectOrDashboardWhenNoTaskTargetExists() {
        val projectEvent = HermesNotificationEventParser.parse(
            mapOf("event_type" to "artifact_ready", "project_id" to "project one"),
        )
        val workerEvent = HermesNotificationEventParser.parse(
            mapOf("event_type" to "worker_offline"),
        )

        assertEquals(DeepLinks.projectUri("project one"), projectEvent?.deepLinkUri)
        assertEquals(DeepLinks.dashboardUri(), workerEvent?.deepLinkUri)
    }

    @Test
    fun inMemoryDeduplicatorAcceptsAnEventOnlyOnce() {
        val deduplicator = InMemoryNotificationDeduplicator()

        assertTrue(deduplicator.markIfNew("event-1"))
        assertFalse(deduplicator.markIfNew("event-1"))
        assertTrue(deduplicator.markIfNew("event-2"))
    }
}
