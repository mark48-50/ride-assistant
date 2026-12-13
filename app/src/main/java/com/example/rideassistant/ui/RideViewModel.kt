package com.example.rideassistant.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import android.text.format.DateFormat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.rideassistant.RideApplication
import com.example.rideassistant.bluetooth.T200Controller
import com.example.rideassistant.bluetooth.T200Protocol
import com.example.rideassistant.data.FuelLedger
import com.example.rideassistant.data.FuelReminder
import com.example.rideassistant.data.FuelSettings
import com.example.rideassistant.data.FuelTracking
import com.example.rideassistant.data.LastRideTotals
import com.example.rideassistant.data.RideRepository
import com.example.rideassistant.data.RideRow
import com.example.rideassistant.data.RideUsage
import com.example.rideassistant.data.StoreState
import com.example.rideassistant.domain.DialRange
import com.example.rideassistant.domain.FuelEstimate
import com.example.rideassistant.domain.MileageLearning
import com.example.rideassistant.domain.RideSnapshot
import com.example.rideassistant.service.SpeedService
import com.example.rideassistant.ui.components.GaugeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Holds what the three screens show. It replaces the Java `refreshSpeed` polling: live values
 * arrive as flows, and a half-second loop runs only while the screen is resumed (it is needed
 * for the clock, the duration and the "GPS signal lost" timeout). Disk and Bluetooth work never
 * runs on the main thread.
 */
/** A tank level this close to the capacity counts as full. */
private const val FULL_TOLERANCE_L = 0.05

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class RideViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as RideApplication).container
    private val session = container.session
    private val settings = container.settings
    private val bluetooth = container.bluetooth
    private val audio = app.getSystemService(AudioManager::class.java)

    val gauge = GaugeState(DialRange.LOW)
    val nowPlaying = NowPlayingController(app, container.music, session, viewModelScope) { container.selectedMusicPackage }

    private val _ui = MutableStateFlow(DashboardUi())
    val ui: StateFlow<DashboardUi> = _ui.asStateFlow()

    private val _setup = MutableStateFlow(SetupUi())
    val setup: StateFlow<SetupUi> = _setup.asStateFlow()

    private val _accuracy = MutableStateFlow<AccuracyWarning?>(null)
    val accuracy: StateFlow<AccuracyWarning?> = _accuracy.asStateFlow()

    private val _message = MutableStateFlow("")
    private val _storeProblem = MutableStateFlow<String?>(null)

    /** Non-null when the encrypted ride store could not be opened. Nothing was deleted. */
    val storeProblem: StateFlow<String?> = _storeProblem.asStateFlow()

    private val events = Channel<UiEvent>(Channel.BUFFERED)
    val uiEvents = events.receiveAsFlow()

    private val repo = MutableStateFlow<RideRepository?>(null)

    val rides: StateFlow<List<RideItem>> = repo.filterNotNull().flatMapLatest { it.rideRows }
        .map { rows -> rows.mapIndexed { i, row -> row.toItem(i + 1, i == rows.lastIndex) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val fuelSettings: StateFlow<FuelSettings> = settings.fuelSettings.stateIn(viewModelScope, SharingStarted.Eagerly, FuelSettings())
    val ledger: StateFlow<FuelLedger> = repo.filterNotNull().flatMapLatest { it.ledger }
        .stateIn(viewModelScope, SharingStarted.Eagerly, FuelLedger())
    val tutorialSeen: StateFlow<Boolean?> = settings.tutorialSeen.map<Boolean, Boolean?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val setupSeen: StateFlow<Boolean?> = settings.setupSeen.map<Boolean, Boolean?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val bikeSetupSeen: StateFlow<Boolean?> = settings.bikeSetupSeen.map<Boolean, Boolean?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val learnMileage: StateFlow<Boolean> = settings.learnMileage.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val rideDataOpen: StateFlow<Boolean?> = settings.rideDataOpen.map<Boolean, Boolean?> { it }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun setRideDataOpen(open: Boolean) { viewModelScope.launch { settings.setRideDataOpen(open) } }

    private var settledKm = 0.0
    private var settledLitres = 0.0
    private var adaptive = true
    private var lastRide: LastRideTotals? = null
    private var showFinished = false
    private var ridesBeforeEnd = -1
    private var seenEarbuds = ""
    private var lastIconSpeed = -1
    private var durationMinute = -1L
    private var lastClock = ""
    private var cueSpeed = 0
    private var cueClock = 0
    private var cueDuration = 0
    private var cueEarbuds = 0
    private var cueLive = 0
    private var wasRiding = false
    private var fuelCue = 0
    private var lastFuelSignature = ""
    private var usage: List<RideUsage> = emptyList()
    private var usageKey: Triple<Int, LocalDate, ZoneId>? = null
    private var dailyKm = 0.0
    private var switching = false
    private var ticker: Job? = null
    private var lowFuelOffered = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            when (val state = container.store.open()) {
                is StoreState.Ready -> {
                    repo.value = state.repository
                    // Finish a ride that was cut off, so its totals and the tank are right.
                    recoverInterrupted(state.repository)
                }
                is StoreState.Failed -> _storeProblem.value = state.reason
            }
        }
        viewModelScope.launch { settings.adaptiveDial.collect { adaptive = it; applyRange(); recompute() } }
        viewModelScope.launch { settings.lastRide.collect { lastRide = it; recompute() } }
        viewModelScope.launch { repo.filterNotNull().flatMapLatest { it.checkpoint }.collect {
            settledKm = it?.settledKm ?: 0.0
            settledLitres = it?.settledLitres ?: 0.0
        } }
        viewModelScope.launch { rides.collect { list ->
            usage = list.map { RideUsage(it.startMs, it.endMs, it.distanceKm) }
            // A ride that was ended from this screen opens its details once it is saved.
            if (ridesBeforeEnd >= 0 && list.size > ridesBeforeEnd && !session.running) {
                ridesBeforeEnd = -1
                showFinished = true
                events.trySend(UiEvent.OpenTrip(list.last()))
            }
            recompute()
        } }
        viewModelScope.launch { ledger.collect { checkLowFuel(); recompute() } }
        viewModelScope.launch { fuelSettings.collect { recompute() } }
        viewModelScope.launch { session.snapshot.collect { onSnapshot(it); recompute() } }
        viewModelScope.launch { session.armedFlow.collect { armed ->
            if (!armed && wasRiding) {
                // The ride ended, whoever ended it.
                gauge.setSpeed(0f, -1)
            }
            wasRiding = armed
            applyRange()
            recompute()
        } }
        viewModelScope.launch { _message.collect { recompute() } }
        viewModelScope.launch { session.status.collect { recompute() } }
        viewModelScope.launch { session.budsMode.collect { recompute() } }
        viewModelScope.launch { session.manualOverride.collect { recompute() } }
        viewModelScope.launch { session.resumeUntilMs.collect { recompute() } }
    }

    // ---- lifecycle ------------------------------------------------------------------------

    fun onStart() {
        lowFuelOffered = false
        viewModelScope.launch(Dispatchers.Default) { checkLowFuel() }
    }

    fun onStop() {
        showFinished = false
        ridesBeforeEnd = -1
    }

    /** Called while the dashboard is resumed. Starts the half-second loop and the media follow. */
    fun onResume() {
        bluetooth.acquire()
        nowPlaying.start()
        refreshSetup()
        ticker?.cancel()
        ticker = viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                withContext(Dispatchers.Main) { nowPlaying.refreshLocalSession() }
                recompute()
                delay(500)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            repo.value?.let { FuelReminder(getApplication(), it).check(fuelSettings.value) }
        }
    }

    fun onPause() {
        ticker?.cancel()
        ticker = null
        nowPlaying.stop()
        bluetooth.release()
    }

    private suspend fun recoverInterrupted(repository: RideRepository) {
        val recovered = repository.recoverInterruptedRide(session.running, SystemClock.elapsedRealtime(), System.currentTimeMillis())
        if (recovered != null) {
            settings.setLastRide(
                LastRideTotals(recovered.durationMs, recovered.distanceKm.toFloat(), recovered.averageKmh.toFloat(), recovered.topKmh.toFloat()),
            )
            showFinished = true
            _message.value = "Recovered the last saved ride."
        }
    }

    // ---- the ride --------------------------------------------------------------------------

    private fun onSnapshot(snapshot: RideSnapshot?) {
        if (snapshot == null) {
            gauge.setSpeed(0f, -1)
        } else {
            gauge.setSpeed(snapshot.speedKmh.toFloat(), snapshot.lastFixMs)
        }
        applyRange()
    }

    private fun applyRange() {
        val snapshot = session.snapshot.value
        gauge.setRange(
            if (!adaptive) DialRange.HIGH else if (!session.running) DialRange.LOW else snapshot?.dialMax ?: DialRange.LOW,
        )
    }

    fun setAdaptive(value: Boolean) {
        viewModelScope.launch { settings.setAdaptiveDial(value) }
    }

    /** The slider was committed. */
    fun toggleRide() {
        if (session.running) endRide() else startRide()
    }

    private fun endRide() {
        ridesBeforeEnd = rides.value.size
        getApplication<Application>().stopService(Intent(getApplication(), SpeedService::class.java))
        _message.value = ""
    }

    private fun startRide() {
        refreshSetup()
        val state = _setup.value
        if (!state.locationOn || !state.wifiOn) {
            val missing = if (!state.locationOn && !state.wifiOn) "Location and Wi-Fi" else if (!state.locationOn) "Location" else "Wi-Fi"
            _accuracy.value = AccuracyWarning(missing, state.locationOn, state.wifiOn)
            return
        }
        if (!state.locationAllowed) {
            // The disclosure screen explains what is collected before the system prompt.
            _message.value = "Allow precise location to start a ride."
            events.trySend(UiEvent.RequestLocation)
            return
        }
        showFinished = false
        ridesBeforeEnd = -1
        _message.value = ""
        ContextCompat.startForegroundService(getApplication(), Intent(getApplication(), SpeedService::class.java))
        gauge.setRange(if (adaptive) DialRange.LOW else DialRange.HIGH)
        gauge.sweep()
        viewModelScope.launch {
            if (needsNotificationPrompt()) events.trySend(UiEvent.RequestNotifications)
        }
    }

    fun dismissAccuracy() { _accuracy.value = null }

    fun locationDisclosureNeeded(): Boolean = !_setup.value.locationAllowed

    private suspend fun needsNotificationPrompt(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val granted = getApplication<Application>().checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return !granted && !settingsPrompted()
    }

    private suspend fun settingsPrompted(): Boolean = settings.fuelNotificationPrompted.first()

    fun notificationsPrompted() {
        viewModelScope.launch { settings.setFuelNotificationPrompted(true) }
    }

    // ---- earbuds ---------------------------------------------------------------------------

    fun setEarbudMode(mode: Int) {
        if (switching) return
        val app = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= 31 && app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            events.trySend(UiEvent.RequestNearby)
            _message.value = "Allow Nearby devices to change modes."
            return
        }
        if (!bluetooth.isT200Connected()) return
        session.setManualOverride(true)
        session.setStatus("")
        switching = true
        _message.value = "Switching to ${modeName(mode)}…"
        viewModelScope.launch(Dispatchers.IO) {
            val still = { session.manualOverride.value }
            val result = try {
                val transport = bluetooth.transport()
                if (transport == null) "Connect your realme Buds T200 first."
                else T200Controller().setMode(transport, mode, still)
            } catch (_: SecurityException) {
                "Allow Nearby devices in Ride Assistant first."
            }
            switching = false
            if (session.manualOverride.value) {
                if (result == T200Protocol.ACKNOWLEDGED) session.setBudsMode(mode)
                _message.value = if (result == T200Protocol.ACKNOWLEDGED) "" else result
            }
        }
    }

    fun toggleAuto() {
        if (!bluetooth.isT200Connected()) return
        val enable = _ui.value.autoOn.not()
        session.setManualOverride(!enable)
        session.setStatus("")
        _message.value = ""
    }

    fun nearbyAnswered() {
        bluetooth.reopen()
        refreshSetup()
    }

    // ---- fuel ------------------------------------------------------------------------------

    fun logRefill(byAmount: Boolean, quantity: Double, price: Double, alertKm: Double, startingFuel: Double, fullTank: Boolean) {
        val litres = FuelEstimate.refillLitres(byAmount, quantity, price)
        viewModelScope.launch(Dispatchers.IO) {
            val repository = repo.value ?: return@launch
            val before = repository.logRefill(litres, startingFuel, System.currentTimeMillis())
            var next = fuelSettings.value.copy(pricePerL = price.toFloat(), reminderKm = alertKm.toFloat())
            val learning = settings.learnMileage.first()
            val chained = settings.lastFillFull.first()
            if (fullTank && learning) {
                if (!chained) {
                    events.trySend(UiEvent.Mileage(
                        "Full tank saved",
                        "This fill is your starting point. Ride as usual and slide to start every ride. " +
                            "At your next fill to the top, switch on \"Filled to the top\" again and Ride Assistant works out your mileage.",
                    ))
                } else {
                    when (val result = MileageLearning.fromFullTanks(next.economyKmpl, next.fastKmpl, before.km, before.estimatedLitres, litres.toFloat())) {
                        is MileageLearning.Result.Success -> {
                            val l = result.learned
                            next = next.copy(economyKmpl = l.economy, fastKmpl = l.fast)
                            events.trySend(UiEvent.Mileage(
                                "Mileage learned",
                                String.format(java.util.Locale.getDefault(), "Your bike did about %.1f km/L over %.0f km. ", l.kmpl, l.km) +
                                    "Ride Assistant now uses this for the tank bar and the kilometres left. You can adjust it in Settings.",
                            ))
                        }
                        is MileageLearning.Result.Refused -> events.trySend(UiEvent.Mileage(
                            if (result.reason == MileageLearning.Refusal.TooLittleRiding) "Not enough riding yet" else "That did not add up",
                            if (result.reason == MileageLearning.Refusal.TooLittleRiding) {
                                String.format(java.util.Locale.getDefault(), "Ride Assistant tracked only %.0f km since your last fill. It needs at least %.0f km. ", result.km, MileageLearning.MIN_KM) +
                                    "Your mileage is unchanged; this fill is the new starting point."
                            } else {
                                "The distance and the litres do not match a normal bike. Slide to start every ride and fill to the top both times. Your mileage is unchanged."
                            },
                        ))
                    }
                }
            }
            if (fullTank) repository.currentLedger().capacityL?.let { repository.correctTankLevel(it.toDouble(), System.currentTimeMillis()) }
            settings.setLastFillFull(fullTank)
            settings.setFuelSettings(next)
            FuelReminder(getApplication(), repository).check(next)
            if (repository.currentLedger().remainingL != null && needsNotificationPrompt()) events.trySend(UiEvent.RequestNotifications)
        }
    }

    fun saveTank(capacity: Double, economy: Double, fast: Double, price: Double, reminderKm: Double, level: Double?, learn: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val repository = repo.value ?: return@launch
            repository.setTankCapacity(capacity.toFloat())
            settings.setFuelSettings(FuelSettings(economy.toFloat(), fast.toFloat(), price.toFloat(), reminderKm.toFloat()))
            settings.setLearnMileage(learn)
            if (level != null && level.toFloat() != repository.currentLedger().remainingL) {
                repository.correctTankLevel(level, System.currentTimeMillis())
                settings.setLastFillFull(level >= capacity - FULL_TOLERANCE_L)
            }
            FuelReminder(getApplication(), repository).check(fuelSettings.value)
        }
    }

    /**
     * The one-time bike questions. [mileage] null means the rider does not know it, so refills
     * to the top will teach the app. A level that fills the tank is the starting point for that.
     */
    fun saveBike(capacity: Double, level: Double?, mileage: Double?) {
        viewModelScope.launch(Dispatchers.IO) {
            val repository = repo.value ?: return@launch
            repository.setTankCapacity(capacity.toFloat())
            val current = fuelSettings.value
            if (mileage != null) {
                settings.setFuelSettings(current.copy(economyKmpl = mileage.toFloat(), fastKmpl = MileageLearning.fastFor(mileage.toFloat())))
            }
            settings.setLearnMileage(mileage == null)
            if (level != null) {
                repository.correctTankLevel(level, System.currentTimeMillis())
                settings.setLastFillFull(level >= capacity - FULL_TOLERANCE_L)
            }
            settings.setBikeSetupSeen(true)
            FuelReminder(getApplication(), repository).check(fuelSettings.value)
        }
    }

    fun setBikeSetupSeen() { viewModelScope.launch { settings.setBikeSetupSeen(true) } }

    fun deleteAllRideData() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.value?.deleteAllRideData()
            settings.clearLastRide()
            _message.value = "Ride data deleted."
        }
    }

    /** Offer the encrypted store reset after a failed open. The rider must ask for it. */
    fun resetStore() {
        viewModelScope.launch(Dispatchers.IO) {
            if (container.store.resetEncryptedStore()) {
                when (val state = container.store.open()) {
                    is StoreState.Ready -> { repo.value = state.repository; _storeProblem.value = null }
                    is StoreState.Failed -> _storeProblem.value = state.reason
                }
            }
        }
    }

    fun setTutorialSeen() { viewModelScope.launch { settings.setTutorialSeen(true) } }
    fun setSetupSeen() { viewModelScope.launch { settings.setSetupSeen(true) } }

    fun selectPlayer(packageName: String?) {
        viewModelScope.launch {
            settings.setSelectedMusicPackage(packageName)
            // The container keeps the latest choice in step from the same flow.
            delay(50)
            nowPlaying.selectedChanged()
        }
    }

    fun playerOptions(): Map<String, String> = container.music.options()
    fun launchIntentFor(packageName: String): Intent? = container.music.launchIntent(packageName)
    fun selectedPackage(): String = container.selectedMusicPackage

    suspend fun routeOf(id: Long) = withContext(Dispatchers.IO) { repo.value?.routeOf(id) ?: emptyList() }

    // ---- low fuel --------------------------------------------------------------------------

    private fun checkLowFuel() {
        if (lowFuelOffered) return
        if ((ledger.value.remainingL ?: -1f) >= 0 && FuelTracking.needsRefill(ledger.value, fuelSettings.value)) {
            lowFuelOffered = true
            events.trySend(UiEvent.ShowLowFuel)
        }
    }

    // ---- setup -----------------------------------------------------------------------------

    fun refreshSetup() {
        val app = getApplication<Application>()
        val locations = app.getSystemService(LocationManager::class.java)
        val wifi = app.applicationContext.getSystemService(WifiManager::class.java)
        _setup.value = SetupUi(
            locationAllowed = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED,
            nearbyAllowed = Build.VERSION.SDK_INT < 31 ||
                app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED,
            notificationsAllowed = app.getSystemService(NotificationManager::class.java).areNotificationsEnabled(),
            musicAccess = MusicAccess.granted(app),
            locationOn = locations != null && locations.isProviderEnabled(LocationManager.GPS_PROVIDER),
            wifiOn = wifi != null && wifi.isWifiEnabled,
        )
    }

    // ---- the dashboard ---------------------------------------------------------------------

    /** Port of one pass of `MainActivity.refreshSpeed`. */
    private fun recompute() {
        val app = getApplication<Application>()
        val now = SystemClock.elapsedRealtime()
        val snapshot = session.snapshot.value
        val riding = session.running
        val started = snapshot?.armedAtMs ?: 0L
        val hasReading = riding && snapshot != null
        val fix = snapshot?.lastFixMs ?: -1L
        val fresh = hasReading && now - fix <= 3000
        val liveSpeed = snapshot?.takeIf { hasReading }?.speedKmh ?: 0.0
        val shownSpeed = Math.round(liveSpeed).toInt()
        if (lastIconSpeed >= 0 && hasReading && shownSpeed != lastIconSpeed) cueSpeed++
        lastIconSpeed = shownSpeed

        val clock = DateFormat.format(
            if (DateFormat.is24HourFormat(app)) "HH:mm" else "h:mm a", System.currentTimeMillis() + 10 * 60_000L,
        ).toString()
        if (clock != lastClock) {
            if (lastClock.isNotEmpty()) cueClock++
            lastClock = clock
        }

        val earbudsPresent = bluetooth.hasHeadphoneOutput()
        nowPlaying.setMusicEnabled(earbudsPresent)
        val connected = earbudsPresent && bluetooth.isT200Connected()
        val manual = session.manualOverride.value
        val device = if (earbudsPresent) bluetooth.connectedAudioName() else ""
        if (device != seenEarbuds) {
            seenEarbuds = device
            cueEarbuds++
        }

        val movingSince = snapshot?.movingSinceMs ?: 0L
        val waitingToMove = riding && movingSince == 0L
        val status = if (riding && !fresh) (if (hasReading) "GPS signal lost" else "Waiting for GPS")
        else if (waitingToMove) "Waiting to move"
        else if (showFinished && !riding) "Last ride" else ""
        val showStats = riding || showFinished
        val last = lastRide
        val top = if (riding) snapshot?.topKmh?.toFloat() ?: 0f else if (showFinished) last?.topKmh ?: 0f else 0f
        val average = if (riding) snapshot?.averageKmh?.toFloat() ?: 0f else if (showFinished) last?.averageKmh ?: 0f else 0f
        val distance = if (riding) snapshot?.distanceKm?.toFloat() ?: 0f else if (showFinished) last?.distanceKm ?: 0f else 0f
        val duration = if (riding) (if (waitingToMove) 0L else now - movingSince) else if (showFinished) last?.durationMs ?: 0L else 0L
        if (durationMinute >= 0 && riding && duration / 60000 != durationMinute) cueDuration++
        durationMinute = duration / 60000
        if (riding && !wasRidingForCue) cueLive++
        wasRidingForCue = riding

        val confirmedMode = if (connected) session.budsMode.value else 0
        val remaining = (snapshot?.budsSwitchAtMs ?: 0L) - now
        var pending = -1
        var pulse = ""
        var budsText = if (device.isEmpty()) "No earbuds connected" else if (connected) device else "$device · Noise modes unavailable"
        val pendingMode = snapshot?.budsPendingMode
        if (connected && !manual && fresh && remaining > 0 && pendingMode != null) {
            val next = pendingMode
            pending = modePosition(next)
            val arrow = if (modePosition(next) < modePosition(confirmedMode)) "←" else "→"
            pulse = "$arrow  ${modeName(next)} in ${(remaining + 999) / 1000} s"
        } else {
            val error = session.status.value
            if (connected && riding && error.isNotEmpty()) budsText += "\n$error"
        }
        val maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = if (maxVolume > 0) Math.round(100f * audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVolume) else 0
        val needsNearby = Build.VERSION.SDK_INT >= 31 &&
            app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED && earbudsPresent
        val resume = session.resumeUntilMs.value
        val fuel = fuelUi(snapshot, riding)

        _ui.value = DashboardUi(
            riding = riding, rideStatus = status, clock = clock,
            summaryTitle = if (!riding && showFinished) "Last ride" else "Current ride",
            distance = metric(if (showStats) distance else 0f, "km", 2),
            duration = formatDuration(duration),
            average = metric(if (showStats) average else 0f, "km/h"),
            top = metric(if (showStats) top else 0f, "km/h"),
            adaptive = adaptive, earbudsPresent = earbudsPresent, budsConnected = connected,
            autoOn = connected && !manual, budsText = budsText, earbudsColorOn = earbudsPresent,
            confirmedIndex = modePosition(confirmedMode), pendingIndex = pending, pulseText = pulse,
            needsNearby = needsNearby, volume = "Media volume: $percent%", message = _message.value,
            resumeMs = if (riding && resume > 0) resume - now else 0L, fuel = fuel,
            cueSpeed = cueSpeed, cueClock = cueClock, cueDuration = cueDuration, cueEarbuds = cueEarbuds, cueLive = cueLive,
        )
    }

    private var wasRidingForCue = false

    private fun fuelUi(snapshot: RideSnapshot?, riding: Boolean): FuelUi {
        val settingsNow = fuelSettings.value
        var current = ledger.value
        if (riding && snapshot != null && snapshot.moving && (current.remainingL ?: -1f) >= 0) {
            current = FuelTracking.recordSegment(
                current, Math.max(0.0, snapshot.distanceKm - settledKm), Math.max(0.0, snapshot.fuelLitres - settledLitres),
            )
        }
        val fuel = current.remainingL ?: -1f
        val capacity = current.capacityL ?: 0f
        val mileage = FuelTracking.projectedMileage(current, settingsNow)
        val km = FuelEstimate.remainingRange(fuel.toDouble(), mileage)
        val low = FuelTracking.needsRefill(current, settingsNow)
        val tank = if (fuel < 0) "Fuel unknown"
        else if (capacity > 0) String.format(java.util.Locale.getDefault(), "%.1f / %s L", fuel, printable(capacity))
        else String.format(java.util.Locale.getDefault(), "Est. %.1f L", fuel)
        val remaining = "${Math.floor(km).toInt()} km remaining"
        val range = if (low) "Refill soon\n$remaining"
        else if (capacity <= 0) (if (fuel < 0) "Set tank capacity" else remaining)
        else if (fuel < 0) "Set fuel level" else remaining
        val signature = "$tank|$range|$low"
        if (signature != lastFuelSignature) {
            if (lastFuelSignature.isNotEmpty() && fuel >= 0) fuelCue++
            lastFuelSignature = signature
        }
        return FuelUi(
            tank = tank, range = range, low = low,
            scaleEnd = if (capacity > 0) "${printable(capacity)} L" else "Capacity unknown",
            days = daysText(fuel, mileage),
            remainingL = fuel, capacityL = capacity,
            reserveL = (settingsNow.reminderKm / mileage).toFloat().coerceAtMost(capacity),
            rangeKm = Math.floor(km).toInt(), cue = fuelCue,
        )
    }

    private fun daysText(remainingLitres: Float, mileage: Double): String {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val key = Triple(usage.size, today, zone)
        if (key != usageKey) {
            dailyKm = FuelTracking.averageDailyKm(usage, today, zone)
            usageKey = key
        }
        if (dailyKm <= 0) return "Distance after your first completed ride"
        if (remainingLitres < 0) return String.format(java.util.Locale.getDefault(), "Last riding day %.1f km", dailyKm)
        val estimate = FuelEstimate.daysRemaining(remainingLitres.toDouble(), mileage, dailyKm)
        val label = if (estimate == 0.0) "Est. 0 days" else if (estimate < 1) "Est. under 1 day" else {
            val rounded = Math.round(estimate * 10) / 10.0
            String.format(java.util.Locale.getDefault(), "Est. %.1f %s", rounded, if (rounded == 1.0) "day" else "days")
        }
        return String.format(java.util.Locale.getDefault(), "%s · Last riding day %.1f km", label, dailyKm)
    }

    private fun RideRow.toItem(number: Int, latest: Boolean) =
        RideItem(id, number, startWallMs, endWallMs, durationMs, distanceKm, averageKmh, topKmh, fuelLitres, fuelCost, latest)
}
