package com.hermes.dashboard.settings

import kotlinx.coroutines.flow.Flow

interface EndpointStore {
    val endpoint: Flow<String?>

    suspend fun save(origin: String)
}
