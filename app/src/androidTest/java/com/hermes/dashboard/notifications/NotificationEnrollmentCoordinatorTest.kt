package com.hermes.dashboard.notifications

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hermes.dashboard.settings.EndpointStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationEnrollmentCoordinatorTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
    }

    @Test
    fun savedOriginAndFreshTokenProduceOneEnrollmentRequest() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val endpointStore = FakeEndpointStore()
        val enrollmentStore = NotificationEnrollmentStore(context, ReversingProtector)
        enrollmentStore.clear()
        val repository = RecordingRepository()
        val coordinator = NotificationEnrollmentCoordinator(
            context = context,
            endpointStore = endpointStore,
            enrollmentStore = enrollmentStore,
            repositoryFactory = { origin ->
                repository.origin = origin
                repository
            },
            tokenProvider = { "fcm-token-from-provider" },
            scope = scope,
            firebaseConfigured = true,
        )

        coordinator.start()
        endpointStore.save("https://coordinator.example")

        withTimeout(5_000) {
            while (repository.request == null) delay(25)
        }

        val request = repository.request
        assertNotNull(request)
        assertEquals("https://coordinator.example", repository.origin)
        assertEquals("fcm-token-from-provider", request?.token)
        assertEquals("fcm-token-from-provider", enrollmentStore.readToken())
        assertTrue(request?.device_id?.isNotBlank() == true)
    }

    private class FakeEndpointStore : EndpointStore {
        private val state = MutableStateFlow<String?>(null)
        override val endpoint = state

        override suspend fun save(origin: String) {
            state.value = origin
        }
    }

    private class RecordingRepository : NotificationEnrollmentRepository {
        @Volatile
        var origin: String? = null

        @Volatile
        var request: NotificationDeviceRegistrationRequest? = null

        override suspend fun register(request: NotificationDeviceRegistrationRequest) {
            this.request = request
        }
    }

    private object ReversingProtector : com.hermes.dashboard.security.SensitiveDataProtector {
        override fun protect(cleartext: ByteArray): ByteArray = cleartext.reversedArray()

        override fun unprotect(protectedData: ByteArray): ByteArray = protectedData.reversedArray()
    }
}
