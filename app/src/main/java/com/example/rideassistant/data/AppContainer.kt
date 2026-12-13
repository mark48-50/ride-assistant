package com.example.rideassistant.data

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

private val Context.settingsDataStore by preferencesDataStore(name = "settings")

/**
 * Hooks for tests to swap the GPS source, the surroundings and the actions the service performs.
 * Always null in a normal run. Debug and benchmark builds set it from instrumentation only.
 */
class ServiceOverrides(
    val locationSource: ((armedAtMs: Long) -> com.example.rideassistant.service.LocationSource)? = null,
    val probe: com.example.rideassistant.service.EnvironmentProbe? = null,
    val actions: com.example.rideassistant.service.RideActions? = null,
    val onEffect: ((com.example.rideassistant.domain.Effect, fixElapsedMs: Long) -> Unit)? = null,
)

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

    /** Set only by instrumentation. See [ServiceOverrides]. */
    @Volatile
    var overrides: ServiceOverrides? = null

    val bluetooth: com.example.rideassistant.bluetooth.BluetoothAudio by lazy {
        com.example.rideassistant.bluetooth.BluetoothAudio(appContext)
    }

    /** Latest selected music package, kept current from settings. Empty means any player. */
    @Volatile
    var selectedMusicPackage: String = ""
        private set

    init {
        ioScope.launch { settings.selectedMusicPackage.collect { selectedMusicPackage = it ?: "" } }
    }

    val music: com.example.rideassistant.media.MusicPlayer by lazy {
        com.example.rideassistant.media.MusicPlayer(appContext) { selectedMusicPackage }
    }

    val store: RideStore by lazy {
        val keyFile = File(appContext.noBackupFilesDir, KEY_FILE_NAME)
        RideStore(appContext, DatabaseKeyStore(keyFile, TinkKeyWrapper(appContext)))
    }

    private companion object {
        const val KEY_FILE_NAME = "ride_db_key.bin"
    }
}
