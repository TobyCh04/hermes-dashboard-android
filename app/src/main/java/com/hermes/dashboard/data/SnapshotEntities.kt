package com.hermes.dashboard.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "project_snapshots")
data class ProjectSnapshotEntity(
    @PrimaryKey @ColumnInfo(name = "origin_key") val originKey: String,
    @ColumnInfo(name = "protected_payload", typeAffinity = ColumnInfo.BLOB)
    val protectedPayload: ByteArray,
    @ColumnInfo(name = "cached_at_millis") val cachedAtMillis: Long,
)

@Entity(tableName = "task_snapshots")
data class TaskSnapshotEntity(
    @PrimaryKey @ColumnInfo(name = "origin_key") val originKey: String,
    @ColumnInfo(name = "protected_payload", typeAffinity = ColumnInfo.BLOB)
    val protectedPayload: ByteArray,
    @ColumnInfo(name = "cached_at_millis") val cachedAtMillis: Long,
)

@Entity(tableName = "cron_snapshots")
data class CronSnapshotEntity(
    @PrimaryKey @ColumnInfo(name = "origin_key") val originKey: String,
    @ColumnInfo(name = "protected_payload", typeAffinity = ColumnInfo.BLOB)
    val protectedPayload: ByteArray,
    @ColumnInfo(name = "cached_at_millis") val cachedAtMillis: Long,
)

@Entity(tableName = "syncthing_snapshots")
data class SyncthingSnapshotEntity(
    @PrimaryKey @ColumnInfo(name = "origin_key") val originKey: String,
    @ColumnInfo(name = "protected_payload", typeAffinity = ColumnInfo.BLOB)
    val protectedPayload: ByteArray,
    @ColumnInfo(name = "cached_at_millis") val cachedAtMillis: Long,
)

@Dao
interface ProjectSnapshotDao {
    @Query("SELECT * FROM project_snapshots WHERE origin_key = :originKey")
    suspend fun read(originKey: String): ProjectSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(snapshot: ProjectSnapshotEntity)
}

@Dao
interface TaskSnapshotDao {
    @Query("SELECT * FROM task_snapshots WHERE origin_key = :originKey")
    suspend fun read(originKey: String): TaskSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(snapshot: TaskSnapshotEntity)
}

@Dao
interface CronSnapshotDao {
    @Query("SELECT * FROM cron_snapshots WHERE origin_key = :originKey")
    suspend fun read(originKey: String): CronSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(snapshot: CronSnapshotEntity)
}

@Dao
interface SyncthingSnapshotDao {
    @Query("SELECT * FROM syncthing_snapshots WHERE origin_key = :originKey")
    suspend fun read(originKey: String): SyncthingSnapshotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(snapshot: SyncthingSnapshotEntity)
}
