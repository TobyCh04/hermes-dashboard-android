package com.hermes.dashboard.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hermes.dashboard.cron.CronJob
import com.hermes.dashboard.cron.CronSnapshot
import com.hermes.dashboard.security.SensitiveDataProtector
import com.hermes.dashboard.syncthing.SyncthingDevice
import com.hermes.dashboard.syncthing.SyncthingSnapshot
import com.hermes.dashboard.workspace.ProjectSummary
import com.hermes.dashboard.workspace.ProjectsResponse
import com.hermes.dashboard.workspace.WorkspaceTask
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomSnapshotCacheTest {
    private lateinit var database: AppDatabase
    private lateinit var cache: RoomSnapshotCache

    @Before
    fun setUp() {
        val context: Context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        cache = RoomSnapshotCache(database, ReversingProtector)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun allOfflineSnapshotTypesRoundTripWithAgeAndProtectedPayloads() = runBlocking {
        val projects = ProjectsResponse(
            projects = listOf(
                ProjectSummary(
                    id = "project_1",
                    name = "Project",
                    repository = "C:/private/repository",
                    worktree = "C:/private/worktree",
                ),
            ),
        )
        val tasks = listOf(
            WorkspaceTask(
                id = "task_1",
                title = "Task",
                description = "private task instructions",
            ),
        )
        val cron = CronSnapshot(jobs = listOf(CronJob(name = "Daily briefing")))
        val syncthing = SyncthingSnapshot(
            available = true,
            devices = listOf(SyncthingDevice(id = "DEVICE-1", name = "Phone")),
        )

        cache.writeProjects(ORIGIN, projects, 1_000L)
        cache.writeTasks(ORIGIN, tasks, 2_000L)
        cache.writeCron(ORIGIN, cron, 3_000L)
        cache.writeSyncthing(ORIGIN, syncthing, 4_000L)

        assertEquals(CachedSnapshot(projects, 1_000L), cache.readProjects(ORIGIN))
        assertEquals(CachedSnapshot(tasks, 2_000L), cache.readTasks(ORIGIN))
        assertEquals(CachedSnapshot(cron, 3_000L), cache.readCron(ORIGIN))
        assertEquals(CachedSnapshot(syncthing, 4_000L), cache.readSyncthing(ORIGIN))

        val storedPayload = database.projectSnapshotDao().read(originKey(ORIGIN))!!.protectedPayload
        assertFalse(storedPayload.decodeToString().contains("C:/private"))
    }

    private object ReversingProtector : SensitiveDataProtector {
        override fun protect(cleartext: ByteArray): ByteArray =
            byteArrayOf(MARKER) + cleartext.reversedArray()

        override fun unprotect(protectedData: ByteArray): ByteArray {
            require(protectedData.first() == MARKER)
            return protectedData.drop(1).toByteArray().reversedArray()
        }

        private const val MARKER: Byte = 0x5A
    }

    companion object {
        private const val ORIGIN = "https://coordinator.example.ts.net"
    }
}
