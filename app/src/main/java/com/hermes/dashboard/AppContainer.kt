package com.hermes.dashboard

import android.content.Context
import androidx.room.Room
import com.hermes.dashboard.connectivity.AndroidConnectivityMonitor
import com.hermes.dashboard.connectivity.ConnectivityMonitor
import com.hermes.dashboard.cron.CronRepositoryFactory
import com.hermes.dashboard.cron.RetrofitCronRepository
import com.hermes.dashboard.data.AppDatabase
import com.hermes.dashboard.data.RoomSnapshotCache
import com.hermes.dashboard.data.SnapshotCache
import com.hermes.dashboard.security.AndroidKeystoreSensitiveDataProtector
import com.hermes.dashboard.settings.EndpointHealthChecker
import com.hermes.dashboard.settings.EndpointStore
import com.hermes.dashboard.settings.RetrofitEndpointHealthChecker
import com.hermes.dashboard.settings.RoomEndpointStore
import com.hermes.dashboard.syncthing.RetrofitSyncthingRepository
import com.hermes.dashboard.syncthing.SyncthingRepositoryFactory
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
    val snapshotCache: SnapshotCache
    val connectivityMonitor: ConnectivityMonitor
    val mutationConnectivity: MutationConnectivity
    val taskMutationRepositoryFactory: TaskMutationRepositoryFactory
}

class DefaultAppContainer(context: Context) : AppContainer {
    private val database: AppDatabase = Room.databaseBuilder(
        context.applicationContext,
        AppDatabase::class.java,
        "hermes-dashboard.db",
    )
        .addMigrations(AppDatabase.MIGRATION_1_2)
        .build()

    private val sensitiveDataProtector = AndroidKeystoreSensitiveDataProtector()

    override val endpointStore: EndpointStore = RoomEndpointStore(
        database.endpointDao(),
        sensitiveDataProtector,
    )
    override val endpointHealthChecker: EndpointHealthChecker = RetrofitEndpointHealthChecker()
    override val snapshotCache: SnapshotCache = RoomSnapshotCache(
        database,
        sensitiveDataProtector,
    )
    override val connectivityMonitor: ConnectivityMonitor = AndroidConnectivityMonitor(context)
    override val mutationConnectivity: MutationConnectivity = connectivityMonitor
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
