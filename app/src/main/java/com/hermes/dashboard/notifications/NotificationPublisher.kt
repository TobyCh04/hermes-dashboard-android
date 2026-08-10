package com.hermes.dashboard.notifications

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.hermes.dashboard.MainActivity
import com.hermes.dashboard.R
import java.security.MessageDigest

class HermesNotificationPublisher(
    context: Context,
    private val deduplicator: NotificationEventDeduplicator =
        SharedPreferencesNotificationDeduplicator(context),
) {
    private val applicationContext = context.applicationContext
    private val notificationManager = NotificationManagerCompat.from(applicationContext)

    /**
     * Returns false when the user has disabled notifications, permission is not
     * granted, or this event was already delivered. Payload-provided text is not
     * used; only the allowlisted event type selects notification copy.
     */
    @SuppressLint("MissingPermission")
    fun publish(event: HermesNotificationEvent): Boolean {
        NotificationChannels.create(applicationContext)
        if (!canPostNotifications() || !deduplicator.markIfNew(event.dedupeKey)) return false

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(event.deepLinkUri)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            event.dedupeKey.notificationRequestCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(applicationContext, event.channelId)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(event.safeTitle)
            .setContentText(event.safeBody)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.safeBody))
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setPriority(
                if (event.type == HermesNotificationType.ARTIFACT_READY) {
                    NotificationCompat.PRIORITY_DEFAULT
                } else {
                    NotificationCompat.PRIORITY_HIGH
                },
            )
            .build()
        try {
            notificationManager.notify(event.dedupeKey.notificationRequestCode(), notification)
        } catch (_: SecurityException) {
            return false
        }
        return true
    }

    private fun canPostNotifications(): Boolean =
        NotificationManagerCompat.from(applicationContext).areNotificationsEnabled() &&
            (android.os.Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED)
}

class SharedPreferencesNotificationDeduplicator(
    context: Context,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) : NotificationEventDeduplicator {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )
    private val lock = Any()

    init {
        require(maxEntries > 0) { "maxEntries must be positive" }
    }

    override fun markIfNew(dedupeKey: String): Boolean = synchronized(lock) {
        val hashedKey = dedupeKey.sha256()
        val delivered = preferences.getStringSet(DELIVERED_KEYS, emptySet())
            .orEmpty()
            .toMutableSet()
        if (!delivered.add(hashedKey)) return@synchronized false
        while (delivered.size > maxEntries) delivered.remove(delivered.first())
        preferences.edit().putStringSet(DELIVERED_KEYS, delivered).apply()
        true
    }

    private companion object {
        const val PREFERENCES_NAME = "hermes_notification_delivery"
        const val DELIVERED_KEYS = "delivered_event_hashes"
        const val DEFAULT_MAX_ENTRIES = 128
    }
}

private fun String.notificationRequestCode(): Int {
    val value = hashCode() and Int.MAX_VALUE
    return if (value == 0) 1 else value
}

private fun String.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(encodeToByteArray())
    return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
}
