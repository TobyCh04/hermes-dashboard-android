package com.hermes.dashboard.notifications

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.hermes.dashboard.BuildConfig
import com.hermes.dashboard.HermesDashboardApplication

/**
 * Receives data-only Hermes events and turns them into safe, deep-linking local
 * notifications. FCM transport is optional: foreground refresh and existing
 * WeChat/Discord notifications remain the fallback when push is not enrolled.
 */
class HermesMessagingService : FirebaseMessagingService() {
    private val publisher by lazy { HermesNotificationPublisher(this) }

    override fun onMessageReceived(message: RemoteMessage) {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        val event = HermesNotificationEventParser.parse(message.data) ?: return
        publisher.publish(event)
    }

    override fun onNewToken(token: String) {
        if (!BuildConfig.FIREBASE_CONFIGURED) return
        // This is device enrollment state, not an application authentication token.
        (application as? HermesDashboardApplication)
            ?.notificationEnrollment
            ?.onNewToken(token)
            ?: NotificationEnrollmentStore(this).saveToken(token)
    }
}
