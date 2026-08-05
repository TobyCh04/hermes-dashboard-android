package com.hermes.dashboard

import android.content.Context
import androidx.room.Room
import com.hermes.dashboard.settings.EndpointDatabase
import com.hermes.dashboard.settings.EndpointHealthChecker
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.settings.RetrofitEndpointHealthChecker
import com.hermes.dashboard.settings.RoomEndpointStore
import com.hermes.dashboard.workspace.RetrofitWorkspaceRepository
import com.hermes.dashboard.workspace.WorkspaceRepositoryFactory

interface AppContainer {
    val endpointStore: EndpointStore
    val endpointHealthChecker: EndpointHealthChecker
    val workspaceRepositoryFactory: WorkspaceRepositoryFactory
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val database: EndpointDatabase = Room.databaseBuilder(
        context.applicationContext,
        EndpointDatabase::class.java,
        "hermes-dashboard.db",
    ).build()

    override val endpointStore: EndpointStore = RoomEndpointStore(database.endpointDao())
    override val endpointHealthChecker: EndpointHealthChecker = RetrofitEndpointHealthChecker()
    override val workspaceRepositoryFactory: WorkspaceRepositoryFactory =
        WorkspaceRepositoryFactory(::RetrofitWorkspaceRepository)
}
