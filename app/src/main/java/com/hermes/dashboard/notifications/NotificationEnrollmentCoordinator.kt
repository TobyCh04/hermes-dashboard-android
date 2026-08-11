package com.hermes.dashboard.notifications

import android.content.Context
import android.os.Build
import com.google.firebase.messaging.FirebaseMessaging
import com.hermes.dashboard.BuildConfig
import com.hermes.dashboard.network.ApiContract
import com.hermes.dashboard.settings.EndpointStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import kotlin.coroutines.resume

@Serializable
data class NotificationDeviceRegistrationRequest(
    val device_id: String,
    val token: String,
    val platform: String = "android",
    val app_id: String = "com.hermes.dashboard",
    val app_version: String = BuildConfig.VERSION_NAME,
    val device_label: String = "",
)

private val notificationJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
}

interface NotificationEnrollmentRepository {
    suspend fun register(request: NotificationDeviceRegistrationRequest)
}

class RetrofitNotificationEnrollmentRepository(
    origin: String,
    client: OkHttpClient = OkHttpClient.Builder().build(),
) : NotificationEnrollmentRepository {
    private val api = Retrofit.Builder()
        .baseUrl("${origin.removeSuffix("/")}/")
        .client(client)
        .addConverterFactory(notificationJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(NotificationEnrollmentApi::class.java)

    override suspend fun register(request: NotificationDeviceRegistrationRequest) {
        val response = api.register(request)
        if (!response.isSuccessful) throw HttpException(response)
    }

    private interface NotificationEnrollmentApi {
        @POST(ApiContract.ControlPlane.NOTIFICATION_DEVICES)
        suspend fun register(
            @Body request: NotificationDeviceRegistrationRequest,
        ): Response<JsonObject>
    }
}

/**
 * Registers this app installation with the currently saved coordinator origin.
 *
 * The coordinator is intentionally best-effort: missing Firebase configuration,
 * offline transport, and a temporarily unavailable server must not prevent the
 * dashboard UI from starting. A later app start, endpoint refresh, or FCM token
 * rotation retries enrollment.
 */
class NotificationEnrollmentCoordinator(
    context: Context,
    private val endpointStore: EndpointStore,
    private val enrollmentStore: NotificationEnrollmentStore = NotificationEnrollmentStore(context),
    private val repositoryFactory: (String) -> NotificationEnrollmentRepository =
        ::RetrofitNotificationEnrollmentRepository,
    private val tokenProvider: suspend () -> String? = ::loadFirebaseToken,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val appVersion: String = BuildConfig.VERSION_NAME,
    private val deviceLabel: String = defaultDeviceLabel(),
    private val firebaseConfigured: Boolean = BuildConfig.FIREBASE_CONFIGURED,
) {
    private val registrationMutex = Mutex()
    @Volatile
    private var started = false
    @Volatile
    private var currentOrigin: String? = null
    private var lastSuccessfulRegistration: String? = null

    fun start() {
        if (!firebaseConfigured) return
        if (started) return
        started = true
        scope.launch {
            endpointStore.endpoint
                .distinctUntilChanged()
                .collectLatest { origin ->
                    currentOrigin = origin?.trim()?.takeIf(String::isNotEmpty)
                    syncCurrentOrigin(currentOrigin)
                }
        }
    }

    /** Retry enrollment without changing the endpoint or notification UI state. */
    fun refresh() {
        if (!firebaseConfigured) return
        start()
        scope.launch {
            val origin = endpointStore.endpoint.first()?.trim()?.takeIf(String::isNotEmpty)
            currentOrigin = origin
            syncCurrentOrigin(origin)
        }
    }

    fun onNewToken(token: String) {
        if (!firebaseConfigured) return
        val normalized = token.trim().takeIf(String::isNotEmpty) ?: return
        runCatching { enrollmentStore.saveToken(normalized) }
            .onFailure { return }
        start()
        scope.launch {
            val origin = currentOrigin
                ?: endpointStore.endpoint.first()?.trim()?.takeIf(String::isNotEmpty)
            currentOrigin = origin
            syncCurrentOrigin(origin)
        }
    }

    private suspend fun syncCurrentOrigin(origin: String?) {
        if (!firebaseConfigured) return
        if (origin == null) return
        val token = enrollmentStore.readToken()
            ?: try {
                tokenProvider()?.trim()?.takeIf(String::isNotEmpty)?.also(enrollmentStore::saveToken)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            ?: return
        try {
            register(origin, token)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Enrollment is retried by the next refresh, endpoint change, or token rotation.
        }
    }

    private suspend fun register(origin: String, token: String) {
        registrationMutex.withLock {
            val key = "$origin\u0000$token"
            if (lastSuccessfulRegistration == key) return
            // The endpoint is a trust-domain identity. Do not let a response from
            // an old origin update enrollment state after the user switches origins.
            val current = endpointStore.endpoint.first()?.trim()?.takeIf(String::isNotEmpty)
            if (current != origin) return
            repositoryFactory(origin).register(
                NotificationDeviceRegistrationRequest(
                    device_id = enrollmentStore.readOrCreateDeviceId(),
                    token = token,
                    app_version = appVersion,
                    device_label = deviceLabel,
                ),
            )
            lastSuccessfulRegistration = key
        }
    }

    private companion object {
        suspend fun loadFirebaseToken(): String? {
            if (!BuildConfig.FIREBASE_CONFIGURED) return null
            return suspendCancellableCoroutine { continuation ->
                try {
                    FirebaseMessaging.getInstance().token
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                continuation.resume(task.result?.trim()?.takeIf(String::isNotEmpty))
                            } else {
                                continuation.resume(null)
                            }
                        }
                } catch (_: Exception) {
                    continuation.resume(null)
                }
            }
        }

        fun defaultDeviceLabel(): String = listOf(Build.MANUFACTURER, Build.MODEL)
            .map(String::trim)
            .filter(String::isNotEmpty)
            .distinct()
            .joinToString(" ")
            .take(200)
    }
}
