package com.hermes.dashboard.settings

import androidx.room.Dao
import androidx.room.ColumnInfo
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import com.hermes.dashboard.security.SensitiveDataProtector
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class RoomEndpointStore(
    private val dao: EndpointDao,
    private val protector: SensitiveDataProtector,
) : EndpointStore {
    override val endpoint: Flow<String?> = dao.observeEndpoint()
        .map { entity ->
            entity ?: return@map null
            entity.protectedOrigin?.let { encrypted ->
                return@map runCatching {
                    String(protector.unprotect(encrypted), Charsets.UTF_8)
                }.getOrNull()
            }

            entity.origin.takeIf(String::isNotBlank)?.also { legacyOrigin ->
                dao.save(
                    EndpointEntity(
                        origin = "",
                        protectedOrigin = protector.protect(legacyOrigin.toByteArray(Charsets.UTF_8)),
                    ),
                )
            }
        }
        .distinctUntilChanged()

    override suspend fun save(origin: String) {
        dao.save(
            EndpointEntity(
                origin = "",
                protectedOrigin = protector.protect(origin.toByteArray(Charsets.UTF_8)),
            ),
        )
    }
}

@Entity(tableName = "endpoint_settings")
data class EndpointEntity(
    @PrimaryKey val id: Int = SINGLETON_ID,
    val origin: String,
    @ColumnInfo(name = "protected_origin", defaultValue = "NULL")
    val protectedOrigin: ByteArray? = null,
) {
    companion object {
        const val SINGLETON_ID = 1
    }
}

@Dao
interface EndpointDao {
    @Query("SELECT * FROM endpoint_settings WHERE id = 1")
    fun observeEndpoint(): Flow<EndpointEntity?>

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
