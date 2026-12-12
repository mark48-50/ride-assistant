package com.example.rideassistant.data

import android.content.Context
import androidx.room.Room
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/** Wraps the database key with an AES-256-GCM key that never leaves the Android Keystore. */
class TinkKeyWrapper(
    context: Context,
    private val keysetName: String = KEYSET_NAME,
    private val prefsName: String = PREFS_NAME,
    private val masterKeyUri: String = MASTER_KEY_URI,
) : KeyWrapper {
    private val appContext = context.applicationContext

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(appContext, keysetName, prefsName)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(masterKeyUri)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    override fun wrap(plain: ByteArray, associatedData: ByteArray): ByteArray = aead.encrypt(plain, associatedData)
    override fun unwrap(wrapped: ByteArray, associatedData: ByteArray): ByteArray = aead.decrypt(wrapped, associatedData)

    companion object {
        const val KEYSET_NAME = "ride_db_keyset"
        const val PREFS_NAME = "ride_db_keyset_prefs"
        const val MASTER_KEY_URI = "android-keystore://ride_assistant_db_master"
    }
}

sealed interface StoreState {
    class Ready(val database: RideDatabase, val repository: RideRepository) : StoreState

    /** The encrypted store cannot be opened. Nothing has been deleted. Offer an explicit reset. */
    class Failed(val reason: String, val cause: Throwable?) : StoreState
}

/**
 * Opens the encrypted ride database. Call [open] off the main thread: it touches the Keystore
 * and the disk.
 *
 * The database is SQLCipher with a random key wrapped by the Android Keystore. If the key is
 * missing, damaged or locked, or the database will not open with it, [open] returns
 * [StoreState.Failed] and never wipes anything. Only [resetEncryptedStore] deletes data, and
 * only when the caller asks.
 */
class RideStore(
    private val context: Context,
    private val keyStore: DatabaseKeyStore,
    private val databaseName: String = RideDatabase.FILE_NAME,
) {
    private var ready: StoreState.Ready? = null

    @Synchronized
    fun open(): StoreState {
        ready?.let { return it }
        val dbFile = context.getDatabasePath(databaseName)
        // A database with no key can only be erased, never read. Do not mint a new key for it.
        if (dbFile.exists() && !keyStore.exists()) {
            return StoreState.Failed("The ride database exists but its key is missing.", null)
        }
        val key = when (val outcome = keyStore.loadOrCreate()) {
            is KeyOutcome.Ready -> outcome.key
            is KeyOutcome.Unreadable -> return StoreState.Failed(outcome.reason, outcome.cause)
        }
        var database: RideDatabase? = null
        return try {
            System.loadLibrary("sqlcipher")
            // The factory wipes the array it is given once the database is open, so pass a copy.
            val factory = SupportOpenHelperFactory(key.copyOf())
            database = Room.databaseBuilder(context.applicationContext, RideDatabase::class.java, databaseName)
                .openHelperFactory(factory)
                .build()
            database.openHelper.writableDatabase // opens now so a wrong key fails here
            StoreState.Ready(database, RideRepository(database)).also { ready = it }
        } catch (e: Throwable) {
            try { database?.close() } catch (_: Throwable) { /* already failing, report the first error */ }
            StoreState.Failed("The ride database could not be opened.", e)
        } finally {
            key.fill(0)
        }
    }

    /** Close the database. The next [open] reopens it. */
    @Synchronized
    fun close() {
        ready?.database?.close()
        ready = null
    }

    /**
     * Delete the encrypted database and its key so the app can start clean. This loses every
     * saved ride. It is the only deletion path and must be triggered by the rider.
     */
    @Synchronized
    fun resetEncryptedStore(): Boolean {
        close()
        val dbFile = context.getDatabasePath(databaseName)
        val parent: File? = dbFile.parentFile
        val gone = listOf("", "-wal", "-shm", "-journal").all { suffix ->
            val f = File(parent, dbFile.name + suffix)
            !f.exists() || f.delete()
        }
        return keyStore.delete() && gone
    }
}
