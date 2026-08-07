package com.hermes.dashboard.data

import com.hermes.dashboard.cron.CronSnapshot
import com.hermes.dashboard.security.SensitiveDataProtector
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import com.hermes.dashboard.workspace.ProjectsResponse
import com.hermes.dashboard.workspace.WorkspaceTask
import java.security.MessageDigest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

data class CachedSnapshot<T>(
    val value: T,
    val cachedAtMillis: Long,
)

enum class SnapshotSource {
    LIVE,
    CACHE,
}

interface SnapshotCache {
    suspend fun readProjects(origin: String): CachedSnapshot<ProjectsResponse>?
    suspend fun writeProjects(origin: String, value: ProjectsResponse, cachedAtMillis: Long)
    suspend fun readTasks(origin: String): CachedSnapshot<List<WorkspaceTask>>?
    suspend fun writeTasks(origin: String, value: List<WorkspaceTask>, cachedAtMillis: Long)
    suspend fun readCron(origin: String): CachedSnapshot<CronSnapshot>?
    suspend fun writeCron(origin: String, value: CronSnapshot, cachedAtMillis: Long)
    suspend fun readSyncthing(origin: String): CachedSnapshot<SyncthingSnapshot>?
    suspend fun writeSyncthing(origin: String, value: SyncthingSnapshot, cachedAtMillis: Long)

    data object None : SnapshotCache {
        override suspend fun readProjects(origin: String) = null
        override suspend fun writeProjects(origin: String, value: ProjectsResponse, cachedAtMillis: Long) = Unit
        override suspend fun readTasks(origin: String) = null
        override suspend fun writeTasks(origin: String, value: List<WorkspaceTask>, cachedAtMillis: Long) = Unit
        override suspend fun readCron(origin: String) = null
        override suspend fun writeCron(origin: String, value: CronSnapshot, cachedAtMillis: Long) = Unit
        override suspend fun readSyncthing(origin: String) = null
        override suspend fun writeSyncthing(origin: String, value: SyncthingSnapshot, cachedAtMillis: Long) = Unit
    }
}

class RoomSnapshotCache(
    database: AppDatabase,
    protector: SensitiveDataProtector,
    json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        encodeDefaults = true
        explicitNulls = false
    },
) : SnapshotCache {
    private val projectDao = database.projectSnapshotDao()
    private val taskDao = database.taskSnapshotDao()
    private val cronDao = database.cronSnapshotDao()
    private val syncthingDao = database.syncthingSnapshotDao()
    private val projectMapper = ProtectedSnapshotMapper(ProjectsResponse.serializer(), protector, json)
    private val taskMapper = ProtectedSnapshotMapper(ListSerializer(WorkspaceTask.serializer()), protector, json)
    private val cronMapper = ProtectedSnapshotMapper(CronSnapshot.serializer(), protector, json)
    private val syncthingMapper = ProtectedSnapshotMapper(SyncthingSnapshot.serializer(), protector, json)

    override suspend fun readProjects(origin: String): CachedSnapshot<ProjectsResponse>? {
        val entity = projectDao.read(originKey(origin)) ?: return null
        return decode(entity.cachedAtMillis) { projectMapper.decode(entity.protectedPayload) }
    }

    override suspend fun writeProjects(origin: String, value: ProjectsResponse, cachedAtMillis: Long) {
        projectDao.write(
            ProjectSnapshotEntity(originKey(origin), projectMapper.encode(value), cachedAtMillis),
        )
    }

    override suspend fun readTasks(origin: String): CachedSnapshot<List<WorkspaceTask>>? {
        val entity = taskDao.read(originKey(origin)) ?: return null
        return decode(entity.cachedAtMillis) { taskMapper.decode(entity.protectedPayload) }
    }

    override suspend fun writeTasks(origin: String, value: List<WorkspaceTask>, cachedAtMillis: Long) {
        taskDao.write(TaskSnapshotEntity(originKey(origin), taskMapper.encode(value), cachedAtMillis))
    }

    override suspend fun readCron(origin: String): CachedSnapshot<CronSnapshot>? {
        val entity = cronDao.read(originKey(origin)) ?: return null
        return decode(entity.cachedAtMillis) { cronMapper.decode(entity.protectedPayload) }
    }

    override suspend fun writeCron(origin: String, value: CronSnapshot, cachedAtMillis: Long) {
        cronDao.write(CronSnapshotEntity(originKey(origin), cronMapper.encode(value), cachedAtMillis))
    }

    override suspend fun readSyncthing(origin: String): CachedSnapshot<SyncthingSnapshot>? {
        val entity = syncthingDao.read(originKey(origin)) ?: return null
        return decode(entity.cachedAtMillis) { syncthingMapper.decode(entity.protectedPayload) }
    }

    override suspend fun writeSyncthing(
        origin: String,
        value: SyncthingSnapshot,
        cachedAtMillis: Long,
    ) {
        syncthingDao.write(
            SyncthingSnapshotEntity(originKey(origin), syncthingMapper.encode(value), cachedAtMillis),
        )
    }

    private fun <T> decode(cachedAtMillis: Long, block: () -> T): CachedSnapshot<T>? =
        runCatching { CachedSnapshot(block(), cachedAtMillis) }.getOrNull()
}

fun originKey(origin: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(origin.trim().removeSuffix("/").lowercase().encodeToByteArray())
    val digits = "0123456789abcdef"
    return buildString(digest.size * 2) {
        digest.forEach { byte ->
            val value = byte.toInt() and 0xff
            append(digits[value ushr 4])
            append(digits[value and 0x0f])
        }
    }
}
