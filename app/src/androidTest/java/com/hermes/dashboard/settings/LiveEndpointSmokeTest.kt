package com.hermes.dashboard.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveEndpointSmokeTest {
    @Test
    fun runtimeConfiguredOriginReachesDashboardApi() = runBlocking {
        val suppliedOrigin = InstrumentationRegistry.getArguments().getString(ENDPOINT_ORIGIN_ARGUMENT)
        assumeTrue(
            "Pass -e $ENDPOINT_ORIGIN_ARGUMENT=<Tailnet origin> to run the live smoke test.",
            !suppliedOrigin.isNullOrBlank(),
        )

        val normalizedOrigin = EndpointOrigin.normalize(requireNotNull(suppliedOrigin)).getOrThrow()

        assertEquals(
            EndpointHealth.Healthy,
            RetrofitEndpointHealthChecker().check(normalizedOrigin),
        )
    }

    companion object {
        private const val ENDPOINT_ORIGIN_ARGUMENT = "endpointOrigin"
    }
}
