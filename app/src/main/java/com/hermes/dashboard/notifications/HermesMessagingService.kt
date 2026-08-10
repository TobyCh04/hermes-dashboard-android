package com.hermes.dashboard.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Receives data-only Hermes events and turns them into safe, deep-linking local
 * notifications. FCM transport is optional: foreground refresh and existing
 * WeChat/Discord notifications remain the fallback when push is not enrolled.
 */
class HermesMessagingService : FirebaseMessagingService() {
    private val publisher by lazy { HermesNotificationPublisher(this) }
    private val enrollmentStore by lazy { NotificationEnrollmentStore(this) }

    override fun onMessageReceived(message: RemoteMessage) {
        val event = HermesNotificationEventParser.parse(message.data) ?: return
        publisher.publish(event)
    }

    override fun onNewToken(token: String) {
        // This is device enrollment state, not an application authentication token.
        enrollmentStore.saveToken(token)
    }
}
