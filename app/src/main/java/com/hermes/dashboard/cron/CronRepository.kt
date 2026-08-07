package com.hermes.dashboard.cron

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

interface CronRepository {
    suspend fun load(): CronSnapshot
}

fun interface CronRepositoryFactory {
    fun create(origin: String): CronRepository
}

class RetrofitCronRepository @OptIn(ExperimentalSerializationApi::class) constructor(
    origin: String,
    client: OkHttpClient = defaultCronClient(),
    json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    },
) : CronRepository {
    private val api = Retrofit.Builder()
        .baseUrl("${origin.removeSuffix("/")}/")
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(CronApi::class.java)

    override suspend fun load(): CronSnapshot = withContext(Dispatchers.IO) { api.cron() }

    private interface CronApi {
        @GET(ApiContract.Monitoring.CRON)
        suspend fun cron(): CronSnapshot
    }
}

private fun defaultCronClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()
