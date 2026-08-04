package com.hermes.dashboard.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointOriginTest {
    @Test
    fun magicDnsHostnameIsBootstrappedToHttps() {
        assertEquals(
            "https://coordinator.example.ts.net",
            EndpointOrigin.normalize("coordinator.example.ts.net").getOrThrow(),
        )
    }

    @Test
    fun directTailnetHttpOriginKeepsItsPortAndDropsTrailingSlash() {
        assertEquals(
            "http://coordinator.example.ts.net:8099",
            EndpointOrigin.normalize(" http://coordinator.example.ts.net:8099/ ").getOrThrow(),
        )
    }

    @Test
    fun endpointWithCredentialsIsRejected() {
        val result = EndpointOrigin.normalize("https://user:secret@coordinator.example.ts.net")

        assertTrue(result.isFailure)
        assertEquals("Credentials are not allowed in the dashboard origin.", result.exceptionOrNull()?.message)
    }

    @Test
    fun endpointWithApiPathIsRejected() {
        val result = EndpointOrigin.normalize("https://coordinator.example.ts.net/api/projects")

        assertTrue(result.isFailure)
        assertEquals("Enter the origin only, without a path, query, or fragment.", result.exceptionOrNull()?.message)
    }
}
