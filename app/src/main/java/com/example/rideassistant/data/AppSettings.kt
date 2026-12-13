package com.example.rideassistant.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** The totals the dashboard shows after a ride ends, kept until the next ride starts. */
data class LastRideTotals(
    val durationMs: Long,
    val distanceKm: Float,
    val averageKmh: Float,
    val topKmh: Float,
)

/**
 * Rider preferences in a DataStore, with the same defaults the SharedPreferences had.
 * Nothing here is ride data. The tank itself lives in the database ([FuelLedger]).
 */
class AppSettings(private val store: DataStore<Preferences>) {
    val adaptiveDial: Flow<Boolean> = store.data.map { it[ADAPTIVE_DIAL] ?: true }
    val rideDataOpen: Flow<Boolean> = store.data.map { it[RIDE_DATA_OPEN] ?: false }
    val setupSeen: Flow<Boolean> = store.data.map { it[SETUP_SEEN] ?: false }
    val tutorialSeen: Flow<Boolean> = store.data.map { it[TUTORIAL_SEEN] ?: false }
    val fuelNotificationPrompted: Flow<Boolean> = store.data.map { it[FUEL_NOTIFICATION_PROMPTED] ?: false }

    /** The one-time "set up your bike" questions have been answered or skipped. */
    val bikeSetupSeen: Flow<Boolean> = store.data.map { it[BIKE_SETUP_SEEN] ?: false }

    /** The rider does not know the bike's mileage, so full-tank refills teach the app. */
    val learnMileage: Flow<Boolean> = store.data.map { it[LEARN_MILEAGE] ?: false }

    /** The current tank baseline was a fill to the top, so the next fill to the top can be measured. */
    val lastFillFull: Flow<Boolean> = store.data.map { it[LAST_FILL_FULL] ?: false }

    /** The package of the chosen music player, or null for "follow the active player". */
    val selectedMusicPackage: Flow<String?> = store.data.map { it[SELECTED_MUSIC_PACKAGE] }

    val fuelSettings: Flow<FuelSettings> = store.data.map { p ->
        FuelSettings(
            economyKmpl = p[ECONOMY] ?: FuelSettings().economyKmpl,
            fastKmpl = p[FAST] ?: FuelSettings().fastKmpl,
            pricePerL = p[PRICE] ?: FuelSettings().pricePerL,
            reminderKm = p[REMINDER] ?: FuelSettings().reminderKm,
        )
    }

    val lastRide: Flow<LastRideTotals?> = store.data.map { p ->
        val duration = p[LAST_DURATION] ?: return@map null
        LastRideTotals(duration, p[LAST_DISTANCE] ?: 0f, p[LAST_AVERAGE] ?: 0f, p[LAST_TOP] ?: 0f)
    }

    suspend fun setAdaptiveDial(value: Boolean) = store.edit { it[ADAPTIVE_DIAL] = value }
    suspend fun setRideDataOpen(value: Boolean) = store.edit { it[RIDE_DATA_OPEN] = value }
    suspend fun setSetupSeen(value: Boolean) = store.edit { it[SETUP_SEEN] = value }
    suspend fun setTutorialSeen(value: Boolean) = store.edit { it[TUTORIAL_SEEN] = value }
    suspend fun setFuelNotificationPrompted(value: Boolean) = store.edit { it[FUEL_NOTIFICATION_PROMPTED] = value }
    suspend fun setBikeSetupSeen(value: Boolean) = store.edit { it[BIKE_SETUP_SEEN] = value }
    suspend fun setLearnMileage(value: Boolean) = store.edit { it[LEARN_MILEAGE] = value }
    suspend fun setLastFillFull(value: Boolean) = store.edit { it[LAST_FILL_FULL] = value }

    suspend fun setSelectedMusicPackage(value: String?) = store.edit {
        if (value == null) it.remove(SELECTED_MUSIC_PACKAGE) else it[SELECTED_MUSIC_PACKAGE] = value
    }

    suspend fun setFuelSettings(value: FuelSettings) = store.edit {
        it[ECONOMY] = value.economyKmpl
        it[FAST] = value.fastKmpl
        it[PRICE] = value.pricePerL
        it[REMINDER] = value.reminderKm
    }

    suspend fun setLastRide(value: LastRideTotals) = store.edit {
        it[LAST_DURATION] = value.durationMs
        it[LAST_DISTANCE] = value.distanceKm
        it[LAST_AVERAGE] = value.averageKmh
        it[LAST_TOP] = value.topKmh
    }

    suspend fun clearLastRide() = store.edit {
        it.remove(LAST_DURATION); it.remove(LAST_DISTANCE); it.remove(LAST_AVERAGE); it.remove(LAST_TOP)
    }

    private companion object {
        val ADAPTIVE_DIAL = booleanPreferencesKey("adaptive_dial")
        val RIDE_DATA_OPEN = booleanPreferencesKey("ride_data_open")
        val SETUP_SEEN = booleanPreferencesKey("setup_seen")
        val BIKE_SETUP_SEEN = booleanPreferencesKey("bike_setup_seen")
        val LEARN_MILEAGE = booleanPreferencesKey("learn_mileage")
        val LAST_FILL_FULL = booleanPreferencesKey("last_fill_full")
        val TUTORIAL_SEEN = booleanPreferencesKey("tutorial_seen")
        val FUEL_NOTIFICATION_PROMPTED = booleanPreferencesKey("fuel_notification_prompted")
        val SELECTED_MUSIC_PACKAGE = stringPreferencesKey("selected_music_package")
        val ECONOMY = floatPreferencesKey("bike_economy_kmpl")
        val FAST = floatPreferencesKey("bike_fast_kmpl")
        val PRICE = floatPreferencesKey("fuel_price_per_l")
        val REMINDER = floatPreferencesKey("fuel_reminder_km")
        val LAST_DURATION = longPreferencesKey("last_duration")
        val LAST_DISTANCE = floatPreferencesKey("last_distance")
        val LAST_AVERAGE = floatPreferencesKey("last_average")
        val LAST_TOP = floatPreferencesKey("last_top")
    }
}
