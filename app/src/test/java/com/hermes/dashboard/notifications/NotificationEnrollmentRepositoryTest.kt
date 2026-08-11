package com.hermes.dashboard.notifications

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class NotificationEnrollmentRepositoryTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun registrationUsesTheCoordinatorRouteAndStablePayloadKeys() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("{\"registered\":true}"),
        )

        RetrofitNotificationEnrollmentRepository(server.url("/").toString()).register(
            NotificationDeviceRegistrationRequest(
                device_id = "installation-1",
                token = "fcm-token",
                app_version = "1.2.3",
                device_label = "test device",
            ),
        )

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/api/control-plane/notifications/devices", request.path)
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals("installation-1", body["device_id"]?.toString()?.trim('"'))
        assertEquals("fcm-token", body["token"]?.toString()?.trim('"'))
        assertEquals("android", body["platform"]?.toString()?.trim('"'))
        assertEquals("com.hermes.dashboard", body["app_id"]?.toString()?.trim('"'))
        assertEquals("1.2.3", body["app_version"]?.toString()?.trim('"'))
    }
}
