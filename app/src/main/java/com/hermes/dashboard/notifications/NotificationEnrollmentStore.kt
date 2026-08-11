package com.hermes.dashboard.notifications

import android.content.Context
import android.util.Base64
import androidx.core.content.edit
import com.hermes.dashboard.security.AndroidKeystoreSensitiveDataProtector
import com.hermes.dashboard.security.SensitiveDataProtector
import java.util.UUID

/**
 * Local notification enrollment stores the opaque installation ID and protected
 * FCM token. Neither value is an application authentication credential.
 */
class NotificationEnrollmentStore(
    context: Context,
    private val protector: SensitiveDataProtector = AndroidKeystoreSensitiveDataProtector(
        keyAlias = "hermes-dashboard-notification-enrollment-key-v1",
    ),
) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun saveToken(token: String) {
        val normalized = token.trim()
        require(normalized.isNotEmpty()) { "Notification token cannot be blank" }
        require(normalized.length <= MAX_TOKEN_LENGTH) { "Notification token is too long" }
        val protectedToken = protector.protect(normalized.encodeToByteArray())
        preferences.edit {
            putString(TOKEN_KEY, Base64.encodeToString(protectedToken, Base64.NO_WRAP))
        }
    }

    @Synchronized
    fun readOrCreateDeviceId(): String {
        preferences.getString(DEVICE_ID_KEY, null)
            ?.trim()
            ?.takeIf(String::isNotEmpty)
            ?.let { return it }
        val generated = UUID.randomUUID().toString()
        preferences.edit {
            putString(DEVICE_ID_KEY, generated)
        }
        return generated
    }

    fun readToken(): String? {
        val encoded = preferences.getString(TOKEN_KEY, null) ?: return null
        return runCatching {
            protector.unprotect(Base64.decode(encoded, Base64.DEFAULT)).decodeToString()
        }.getOrNull()?.trim()?.takeIf(String::isNotEmpty)
    }

    fun clear() {
        preferences.edit {
            remove(TOKEN_KEY)
            remove(DEVICE_ID_KEY)
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "hermes_notification_enrollment"
        const val TOKEN_KEY = "protected_fcm_token"
        const val DEVICE_ID_KEY = "installation_id"
        const val MAX_TOKEN_LENGTH = 4_096
    }
}
