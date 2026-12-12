package com.example.rideassistant.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.rideassistant.domain.RoutePoint
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * The real SQLCipher database with a real Keystore-wrapped key. Uses its own database name,
 * key file and Keystore alias, so it cannot touch the app's own data.
 */
@RunWith(AndroidJUnit4::class)
class EncryptedStoreTest {
    private lateinit var context: Context
    private lateinit var tag: String
    private lateinit var dbName: String
    private lateinit var keyFile: File
    private val stores = mutableListOf<RideStore>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tag = UUID.randomUUID().toString().take(8)
        dbName = "enc-test-$tag.db"
        keyFile = File(context.cacheDir, "enc-test-$tag.key")
    }

    @After
    fun tearDown() {
        stores.forEach { it.close() }
        listOf("", "-wal", "-shm", "-journal").forEach { context.getDatabasePath(dbName + it).delete() }
        keyFile.delete(); File(keyFile.path + ".tmp").delete()
        context.deleteSharedPreferences("enc_test_prefs_$tag")
    }

    private fun wrapper() = TinkKeyWrapper(context, "enc_test_keyset_$tag", "enc_test_prefs_$tag", "android-keystore://enc_test_master_$tag")

    private fun newStore(file: File = keyFile): RideStore =
        RideStore(context, DatabaseKeyStore(file, wrapper()), dbName).also { stores += it }

    private fun ready(store: RideStore) = store.open() as StoreState.Ready

    private val marker = "MARKER-ROUTE-12.97160-77.59460"

    private fun sampleRide() = NewRide(
        1_700_000_000_000, 1_700_000_900_000, 900_000, 7.5, 30.0, 61.0, 0.14, 111f,
        List(60) { RoutePoint(it * 1000L, 1_297_160L + it * 9, 7_759_460L + it * 7, 300) },
    )

    private fun dbBytes() = context.getDatabasePath(dbName).readBytes()

    @Test
    fun rideSurvivesCloseAndReopenWithTheSameKey() = runBlocking {
        val store = newStore()
        ready(store).repository.finalizeRide(sampleRide())
        store.close()
        val rides = ready(newStore()).repository.rideList()
        assertEquals(1, rides.size)
        assertEquals(7.5, rides[0].distanceKm, 0.0)
        assertEquals(sampleRide().route, RouteCodec.decode(rides[0].route))
    }

    @Test
    fun theDatabaseFileIsNotReadablePlaintext() = runBlocking {
        val store = newStore()
        val repo = ready(store).repository
        repo.finalizeRide(sampleRide())
        repo.correctTankLevel(4.0, 1)
        val live = dbBytes()                                  // before close: pages may still be in the WAL
        store.close()
        val closed = dbBytes()
        for (bytes in listOf(live, closed)) {
            val text = String(bytes, Charsets.ISO_8859_1)
            assertFalse("SQLite header visible", text.startsWith("SQLite format 3"))
            for (word in listOf("SQLite", "CREATE TABLE", "rides", "ride_checkpoint", "fuel_ledger", "startWallMs", "1297160")) {
                assertFalse("'$word' found in the file", text.contains(word))
            }
            assertTrue("file looks structured, not random", bytes.take(4096).distinct().size > 200)
        }
        // The write-ahead log is part of the store too.
        val wal = context.getDatabasePath("$dbName-wal")
        if (wal.exists() && wal.length() > 0) {
            val text = String(wal.readBytes(), Charsets.ISO_8859_1)
            assertFalse(text.contains("rides") || text.contains("1297160"))
        }
    }

    @Test
    fun plainSQLiteCannotOpenIt() = runBlocking {
        val store = newStore()
        ready(store).repository.finalizeRide(sampleRide())
        store.close()
        try {
            SQLiteDatabase.openDatabase(context.getDatabasePath(dbName).path, null, SQLiteDatabase.OPEN_READONLY).use {
                it.rawQuery("SELECT name FROM sqlite_master", null).use { c -> c.moveToFirst() }
            }
            fail("opened without the key")
        } catch (_: SQLiteException) { }
    }

    @Test
    fun theKeyFileHoldsOnlyAWrappedKey() = runBlocking {
        ready(newStore())
        val bytes = keyFile.readBytes()
        assertTrue(bytes.size > 32)                            // nonce + ciphertext + tag, never the bare 32 bytes
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("SQLite"))
    }

    @Test
    fun aDatabaseWithoutItsKeyFileIsReportedNotWiped() = runBlocking {
        val store = newStore()
        ready(store).repository.finalizeRide(sampleRide())
        store.close()
        val before = dbBytes()
        assertTrue(keyFile.delete())
        val state = newStore().open()
        assertTrue(state is StoreState.Failed)
        assertArrayEquals(before, dbBytes())
        assertFalse("a new key was minted", keyFile.exists())
    }

    @Test
    fun aWrongKeyIsReportedNotWiped() = runBlocking {
        val store = newStore()
        ready(store).repository.finalizeRide(sampleRide())
        store.close()
        val before = dbBytes()
        // A second, different valid key file for the same database.
        val other = File(context.cacheDir, "enc-test-$tag-other.key")
        try {
            val state = newStore(other).open()
            assertTrue(state is StoreState.Failed)
            assertArrayEquals(before, dbBytes())
            assertEquals(1, ready(newStore()).repository.rideList().size)   // the real key still works
        } finally { other.delete() }
    }

    @Test
    fun aDamagedKeyFileIsReportedAndOnlyAnExplicitResetClearsIt() = runBlocking {
        val store = newStore()
        ready(store).repository.finalizeRide(sampleRide())
        store.close()
        val damaged = keyFile.readBytes().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0x55).toByte() }
        keyFile.writeBytes(damaged)
        val failing = newStore()
        assertTrue(failing.open() is StoreState.Failed)
        assertArrayEquals(damaged, keyFile.readBytes())         // untouched by open()
        assertTrue(context.getDatabasePath(dbName).exists())
        assertTrue(failing.resetEncryptedStore())
        assertFalse(keyFile.exists()); assertFalse(context.getDatabasePath(dbName).exists())
        val fresh = ready(newStore())
        assertEquals(0, fresh.repository.rideList().size)
    }
}
