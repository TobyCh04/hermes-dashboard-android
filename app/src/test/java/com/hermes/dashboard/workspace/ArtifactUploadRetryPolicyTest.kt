package com.hermes.dashboard.workspace

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class ArtifactUploadRetryPolicyTest {
    @Test
    fun retriesOnlyReplaySafeTransportOrServerFailures() {
        assertEquals(ArtifactUploadDisposition.RETRY, ArtifactUploadRetryPolicy.classify(IOException("reset")))
        assertEquals(ArtifactUploadDisposition.RETRY, ArtifactUploadRetryPolicy.classify(MutationHttpException(503, "unavailable")))
        assertEquals(ArtifactUploadDisposition.FAIL, ArtifactUploadRetryPolicy.classify(MutationHttpException(422, "bad type")))
        assertEquals(ArtifactUploadDisposition.FAIL, ArtifactUploadRetryPolicy.classify(MutationConflictException("stale_task_revision", "stale", null, null)))
        assertEquals(ArtifactUploadDisposition.FAIL, ArtifactUploadRetryPolicy.classify(OfflineMutationException()))
    }

    @Test
    fun queuedUploadCarriesTheOriginItWasCreatedAgainst() {
        val input = ArtifactUploadWorker.artifactUploadInputData(
            taskId = "task-1",
            expectedRevision = "a".repeat(64),
            uri = "content://files/evidence.txt",
            kind = "evidence",
            idempotencyKey = "android-upload-1",
            endpointOrigin = "https://coordinator-a.example",
        )

        assertEquals("https://coordinator-a.example", ArtifactUploadWorker.endpointOrigin(input))
    }
}
