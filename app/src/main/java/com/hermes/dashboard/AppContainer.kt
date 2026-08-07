package com.hermes.dashboard

import android.content.Context
import androidx.room.Room
import com.hermes.dashboard.cron.CronRepositoryFactory
import com.hermes.dashboard.cron.RetrofitCronRepository
import com.hermes.dashboard.settings.EndpointDatabase
import com.hermes.dashboard.settings.EndpointHealthChecker
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.settings.RetrofitEndpointHealthChecker
import com.hermes.dashboard.settings.RoomEndpointStore
import com.hermes.dashboard.syncthing.RetrofitSyncthingRepository
import com.hermes.dashboard.syncthing.SyncthingRepositoryFactory
import com.hermes.dashboard.workspace.AndroidMutationConnectivity
import com.hermes.dashboard.workspace.MutationConnectivity
import com.hermes.dashboard.workspace.RetrofitWorkspaceRepository
import com.hermes.dashboard.workspace.TaskMutationRepository
import com.hermes.dashboard.workspace.TaskMutationRepositoryFactory
import com.hermes.dashboard.workspace.WorkspaceRepositoryFactory

interface AppContainer {
    val endpointStore: EndpointStore
    val endpointHealthChecker: EndpointHealthChecker
    val workspaceRepositoryFactory: WorkspaceRepositoryFactory
    val cronRepositoryFactory: CronRepositoryFactory
    val syncthingRepositoryFactory: SyncthingRepositoryFactory
    val mutationConnectivity: MutationConnectivity
    val taskMutationRepositoryFactory: TaskMutationRepositoryFactory
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val database: EndpointDatabase = Room.databaseBuilder(
        context.applicationContext,
        EndpointDatabase::class.java,
        "hermes-dashboard.db",
    ).build()

    override val endpointStore: EndpointStore = RoomEndpointStore(database.endpointDao())
    override val endpointHealthChecker: EndpointHealthChecker = RetrofitEndpointHealthChecker()
    override val mutationConnectivity: MutationConnectivity = AndroidMutationConnectivity(context)
    override val workspaceRepositoryFactory: WorkspaceRepositoryFactory =
        WorkspaceRepositoryFactory(::RetrofitWorkspaceRepository)
    override val cronRepositoryFactory: CronRepositoryFactory =
        CronRepositoryFactory { origin -> RetrofitCronRepository(origin) }
    override val syncthingRepositoryFactory: SyncthingRepositoryFactory =
        SyncthingRepositoryFactory { origin -> RetrofitSyncthingRepository(origin) }
    override val taskMutationRepositoryFactory: TaskMutationRepositoryFactory =
        TaskMutationRepositoryFactory { origin ->
            TaskMutationRepository(origin, mutationConnectivity)
        }
}
