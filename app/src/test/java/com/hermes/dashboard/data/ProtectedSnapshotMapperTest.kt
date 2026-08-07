package com.hermes.dashboard.data

import com.hermes.dashboard.security.SensitiveDataProtector
import com.hermes.dashboard.workspace.ProjectSummary
import com.hermes.dashboard.workspace.ProjectsResponse
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ProtectedSnapshotMapperTest {
    private val mapper = ProtectedSnapshotMapper(
        serializer = ProjectsResponse.serializer(),
        protector = ReversingProtector,
        json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        },
    )

    @Test
    fun protectedPayloadDoesNotExposePrivateCoordinatorMetadataAndRoundTrips() {
        val snapshot = ProjectsResponse(
            projects = listOf(
                ProjectSummary(
                    id = "project_1",
                    name = "Private project",
                    repository = "C:/private/repository",
                    worktree = "C:/private/worktree",
                ),
            ),
            updatedAt = "2026-08-07T12:00:00Z",
        )

        val protectedPayload = mapper.encode(snapshot)

        assertFalse(protectedPayload.decodeToString().contains("C:/private"))
        assertEquals(snapshot, mapper.decode(protectedPayload))
    }

    private object ReversingProtector : SensitiveDataProtector {
        override fun protect(cleartext: ByteArray): ByteArray =
            byteArrayOf(MARKER) + cleartext.reversedArray()

        override fun unprotect(protectedData: ByteArray): ByteArray {
            require(protectedData.first() == MARKER)
            return protectedData.drop(1).toByteArray().reversedArray()
        }

        private const val MARKER: Byte = 0x5A
    }
}
