package com.hermes.dashboard.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.hermes.dashboard.settings.EndpointDao
import com.hermes.dashboard.settings.EndpointEntity

@Database(
    entities = [
        EndpointEntity::class,
        ProjectSnapshotEntity::class,
        TaskSnapshotEntity::class,
        CronSnapshotEntity::class,
        SyncthingSnapshotEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
    abstract fun projectSnapshotDao(): ProjectSnapshotDao
    abstract fun taskSnapshotDao(): TaskSnapshotDao
    abstract fun cronSnapshotDao(): CronSnapshotDao
    abstract fun syncthingSnapshotDao(): SyncthingSnapshotDao

    companion object {
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE endpoint_settings ADD COLUMN protected_origin BLOB DEFAULT NULL",
                )
                database.execSQL(snapshotTableSql("project_snapshots"))
                database.execSQL(snapshotTableSql("task_snapshots"))
                database.execSQL(snapshotTableSql("cron_snapshots"))
                database.execSQL(snapshotTableSql("syncthing_snapshots"))
            }
        }

        private fun snapshotTableSql(table: String): String =
            """CREATE TABLE IF NOT EXISTS `$table` (
                `origin_key` TEXT NOT NULL,
                `protected_payload` BLOB NOT NULL,
                `cached_at_millis` INTEGER NOT NULL,
                PRIMARY KEY(`origin_key`)
            )""".trimIndent()
    }
}
