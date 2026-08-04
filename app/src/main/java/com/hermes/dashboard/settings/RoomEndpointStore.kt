package com.hermes.dashboard.settings

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged

class RoomEndpointStore(
    private val dao: EndpointDao,
) : EndpointStore {
    override val endpoint: Flow<String?> = dao.observeOrigin().distinctUntilChanged()

    override suspend fun save(origin: String) {
        dao.save(EndpointEntity(origin = origin))
    }
}

@Entity(tableName = "endpoint_settings")
data class EndpointEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val origin: String,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Dao
interface EndpointDao {
    @Query("SELECT origin FROM endpoint_settings WHERE id = 1")
    fun observeOrigin(): Flow<String?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(endpoint: EndpointEntity)
}

@Database(
    entities = [EndpointEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class EndpointDatabase : RoomDatabase() {
    abstract fun endpointDao(): EndpointDao
}
