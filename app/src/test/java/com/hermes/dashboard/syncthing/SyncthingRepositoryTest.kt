package com.hermes.dashboard.syncthing

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncthingRepositoryTest {
    @Test
    fun unavailableDaemonResponseKeepsTheServerMessage() = runTest {
        val server = MockWebServer()
        server.enqueue(jsonResponse("""{"available":false,"message":"Syncthing API refused the connection"}"""))
        server.start()

        try {
            val snapshot = RetrofitSyncthingRepository(origin(server)).load()

            assertEquals(false, snapshot.available)
            assertEquals("Syncthing API refused the connection", snapshot.availabilityError)
            assertTrue(snapshot.devices.isEmpty())
            assertTrue(snapshot.folders.isEmpty())
            assertEquals("/api/syncthing", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun disconnectedDevicesAndFolderErrorsSurvivePartialResponses() = runTest {
        val server = MockWebServer()
        server.enqueue(
            jsonResponse(
                """
                {
                  "available": true,
                  "last_sync_at": "2026-08-07T10:00:00Z",
                  "devices": [
                    {"device_id":"PHONE-1","name":"Phone","connected":false},
                    {"device_id":"TABLET-1","name":"K Pad","connected":true,"rate":2048}
                  ],
                  "folders": [
                    {
                      "id":"workspace",
                      "label":"Workspace",
                      "state":"syncing",
                      "global_files":100,
                      "need_files":25,
                      "need_bytes":4096,
                      "error":"access denied"
                    },
                    {"id":"notes","state":"idle"}
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.start()

        try {
            val snapshot = RetrofitSyncthingRepository(origin(server)).load()

            assertEquals(false, snapshot.devices[0].connected)
            assertEquals(true, snapshot.devices[1].connected)
            assertEquals(0.75f, snapshot.folders[0].progressFraction ?: -1f, 0.001f)
            assertEquals("access denied", snapshot.folders[0].errorSummary)
            assertEquals("notes", snapshot.folders[1].displayName)
            assertEquals("2026-08-07T10:00:00Z", snapshot.lastSyncAt)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun omittedAvailabilityAndConnectivityRemainUnknown() = runTest {
        val server = MockWebServer()
        server.enqueue(
            jsonResponse(
                """{"devices":[{"device_id":"UNKNOWN"}],"folders":[{"id":"partial","label":"Partial folder"}]}""",
            ),
        )
        server.start()

        try {
            val snapshot = RetrofitSyncthingRepository(origin(server)).load()

            assertEquals(null, snapshot.available)
            assertEquals(null, snapshot.devices.single().connected)
            val folder = snapshot.folders.single()
            assertEquals("Partial folder", folder.displayName)
            assertEquals(null, folder.progressFraction)
        } finally {
            server.shutdown()
        }
    }

    private fun origin(server: MockWebServer): String = server.url("/").toString().removeSuffix("/")

    private fun jsonResponse(body: String): MockResponse = MockResponse()
        .setResponseCode(200)
        .setHeader("Content-Type", "application/json")
        .setBody(body)
}
