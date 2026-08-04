package com.hermes.dashboard.settings

import com.hermes.dashboard.network.ApiContract
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET

sealed interface EndpointHealth {
    data object Healthy : EndpointHealth

    data class Unavailable(val message: String) : EndpointHealth
}

fun interface EndpointHealthChecker {
    suspend fun check(origin: String): EndpointHealth
}

class RetrofitEndpointHealthChecker(
    private val client: OkHttpClient = defaultClient(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) : EndpointHealthChecker {
    @OptIn(ExperimentalSerializationApi::class)
    override suspend fun check(origin: String): EndpointHealth = withContext(Dispatchers.IO) {
        try {
            val api = Retrofit.Builder()
                .baseUrl("${origin.removeSuffix("/")}/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(DashboardHealthApi::class.java)
            val response = api.projects()

            if (response.isSuccessful) {
                EndpointHealth.Healthy
            } else {
                EndpointHealth.Unavailable("Dashboard returned HTTP ${response.code()}.")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            EndpointHealth.Unavailable(
                "Couldn't reach the dashboard. Check Tailscale and the origin.",
            )
        }
    }

    private interface DashboardHealthApi {
        @GET(ApiContract.Projects.LIST)
        suspend fun projects(): Response<JsonElement>
    }

    companion object {
        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
