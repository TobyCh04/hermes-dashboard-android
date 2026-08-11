package com.hermes.dashboard.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hermes.dashboard.security.SensitiveDataProtector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationEnrollmentStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun clearEnrollment() {
        context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun fcmTokenIsProtectedInPreferencesAndCanBeCleared() {
        val store = NotificationEnrollmentStore(context, ReversingProtector())

        val installationId = store.readOrCreateDeviceId()
        assertFalse(installationId.isBlank())
        assertEquals(installationId, store.readOrCreateDeviceId())

        store.saveToken("fcm-token-private")

        val encoded = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getString(TOKEN_KEY, null)
        assertFalse(encoded.orEmpty().contains("fcm-token-private"))
        assertEquals("fcm-token-private", store.readToken())

        store.clear()
        assertNull(store.readToken())
        assertFalse(installationId == store.readOrCreateDeviceId())
    }

    private class ReversingProtector : SensitiveDataProtector {
        override fun protect(cleartext: ByteArray): ByteArray = cleartext.reversedArray()
        override fun unprotect(protectedData: ByteArray): ByteArray = protectedData.reversedArray()
    }

    private companion object {
        const val PREFERENCES_NAME = "hermes_notification_enrollment"
        const val TOKEN_KEY = "protected_fcm_token"
    }
}
