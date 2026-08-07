package com.hermes.dashboard.settings

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hermes.dashboard.security.SensitiveDataProtector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomEndpointStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val protector = ReversingProtector()
    private var database: EndpointDatabase? = null

    @Before
    fun clearDatabase() {
        context.deleteDatabase(DATABASE_NAME)
    }

    @After
    fun closeDatabase() {
        database?.close()
        context.deleteDatabase(DATABASE_NAME)
    }

    @Test
    fun savedOriginSurvivesDatabaseReopen() = runBlocking {
        database = openDatabase()
        val firstDao = requireNotNull(database).endpointDao()
        RoomEndpointStore(firstDao, protector).save(TEST_ORIGIN)
        val stored = firstDao.observeEndpoint().first()
        assertEquals("", stored?.origin)
        assertFalse(String(requireNotNull(stored?.protectedOrigin)).contains("coordinator"))
        requireNotNull(database).close()

        database = openDatabase()
        val restored = RoomEndpointStore(requireNotNull(database).endpointDao(), protector).endpoint.first()

        assertEquals(TEST_ORIGIN, restored)
    }

    private fun openDatabase(): EndpointDatabase = Room.databaseBuilder(
        context,
        EndpointDatabase::class.java,
        DATABASE_NAME,
    ).build()

    companion object {
        private const val DATABASE_NAME = "endpoint-store-test.db"
        private const val TEST_ORIGIN = "https://coordinator.example.ts.net"
    }
}

private class ReversingProtector : SensitiveDataProtector {
    override fun protect(cleartext: ByteArray): ByteArray = cleartext.reversedArray()
    override fun unprotect(protectedData: ByteArray): ByteArray = protectedData.reversedArray()
}
