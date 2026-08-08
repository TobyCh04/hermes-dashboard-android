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
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

interface CronRepository {
    suspend fun load(): CronSnapshot
    suspend fun setPaused(jobId: String, paused: Boolean): CronJob =
        error("Cron mutations are not implemented by this repository")
    suspend fun trigger(jobId: String): CronJob =
        error("Cron mutations are not implemented by this repository")
    suspend fun remove(jobId: String): CronDeleteResponse =
        error("Cron mutations are not implemented by this repository")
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

    override suspend fun setPaused(jobId: String, paused: Boolean): CronJob = withContext(Dispatchers.IO) {
        if (paused) api.pause(jobId) else api.resume(jobId)
    }

    override suspend fun trigger(jobId: String): CronJob = withContext(Dispatchers.IO) {
        api.trigger(jobId)
    }

    override suspend fun remove(jobId: String): CronDeleteResponse = withContext(Dispatchers.IO) {
        api.remove(jobId)
    }

    private interface CronApi {
        @GET(ApiContract.Monitoring.CRON)
        suspend fun cron(): CronSnapshot

        @POST(ApiContract.Monitoring.CRON_PAUSE)
        suspend fun pause(@Path("job_id") jobId: String): CronJob

        @POST(ApiContract.Monitoring.CRON_RESUME)
        suspend fun resume(@Path("job_id") jobId: String): CronJob

        @POST(ApiContract.Monitoring.CRON_TRIGGER)
        suspend fun trigger(@Path("job_id") jobId: String): CronJob

        @DELETE(ApiContract.Monitoring.CRON_REMOVE)
        suspend fun remove(@Path("job_id") jobId: String): CronDeleteResponse
    }
}

private fun defaultCronClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS)
    .callTimeout(30, TimeUnit.SECONDS)
    .build()
