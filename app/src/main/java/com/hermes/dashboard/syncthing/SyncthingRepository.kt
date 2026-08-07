package com.hermes.dashboard.syncthing

import com.hermes.dashboard.network.ApiContract
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.GET

interface SyncthingRepository {
    suspend fun load(): SyncthingSnapshot
}

fun interface SyncthingRepositoryFactory {
    fun create(origin: String): SyncthingRepository
}

class RetrofitSyncthingRepository @OptIn(ExperimentalSerializationApi::class) constructor(
    origin: String,
    client: OkHttpClient = defaultSyncthingClient(),
    json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    },
) : SyncthingRepository {
    private val api = Retrofit.Builder()
        .baseUrl("${origin.removeSuffix("/")}/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(SyncthingApi::class.java)

    override suspend fun load(): SyncthingSnapshot = withContext(Dispatchers.IO) { api.syncthing() }

    private interface SyncthingApi {
        @GET(ApiContract.Monitoring.SYNCTHING)
        suspend fun syncthing(): SyncthingSnapshot
    }
}

private fun defaultSyncthingClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()
