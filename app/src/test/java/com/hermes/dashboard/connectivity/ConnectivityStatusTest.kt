package com.hermes.dashboard.connectivity

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectivityStatusTest {
    @Test
    fun reachablePrivateNetworksDoNotRequireGlobalInternetValidation() {
        assertTrue(
            connectivityStatus(
                hasDefaultNetwork = true,
                hasInternetCapability = true,
                isValidated = false,
                isMetered = false,
            ).canWrite,
        )
        assertFalse(
            connectivityStatus(
                hasDefaultNetwork = false,
                hasInternetCapability = false,
                isValidated = false,
                isMetered = false,
            ).canWrite,
        )
        assertTrue(
            connectivityStatus(
                hasDefaultNetwork = true,
                hasInternetCapability = true,
                isValidated = true,
                isMetered = true,
            ).canWrite,
        )
    }
}
