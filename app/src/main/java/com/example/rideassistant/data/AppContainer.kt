package com.example.rideassistant.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/**
 * Hand-written dependency container, created once by the Application. No injection framework.
 * Everything is lazy so process start does no disk or Keystore work.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /** Background scope for disk work. Never the main thread. */
    val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: AppSettings by lazy { AppSettings(appContext.settingsDataStore) }

    /** The live ride. Shared by the service that writes it and the screens that read it. */
    val session: RideSessionRepository by lazy { RideSessionRepository() }

    val store: RideStore by lazy {
        val keyFile = File(appContext.noBackupFilesDir, KEY_FILE_NAME)
        RideStore(appContext, DatabaseKeyStore(keyFile, TinkKeyWrapper(appContext)))
    }

    private companion object {
        const val KEY_FILE_NAME = "ride_db_key.bin"
    }
}
