package com.example.rideassistant.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.layout.layout
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.service.LocalPlaybackService
import com.example.rideassistant.ui.components.AnimatedIcon
import com.example.rideassistant.ui.components.RefillSheet
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.components.SheetText
import com.example.rideassistant.ui.components.ThemedDialog
import com.example.rideassistant.ui.screens.AccuracyDialog
import com.example.rideassistant.ui.screens.BikeSetupDialog
import com.example.rideassistant.ui.screens.Dashboard
import com.example.rideassistant.ui.screens.DashboardActions
import com.example.rideassistant.ui.screens.DeleteAllDialog
import com.example.rideassistant.ui.screens.LocationDisclosure
import com.example.rideassistant.ui.screens.LowFuelDialog
import com.example.rideassistant.ui.screens.MusicAccessExplanation
import com.example.rideassistant.ui.screens.RideDataScreen
import com.example.rideassistant.ui.screens.SettingsScreen
import com.example.rideassistant.ui.screens.SetupActions
import com.example.rideassistant.ui.screens.SetupDialog
import com.example.rideassistant.ui.screens.StoreProblemDialog
import com.example.rideassistant.ui.screens.TripDetails
import com.example.rideassistant.ui.screens.Tutorial
import com.example.rideassistant.ui.theme.RideBackground
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.RideTheme
import com.example.rideassistant.ui.theme.motionAllowed

private enum class Overlay { None, BikeSetup, Setup, LocationDisclosure, MusicExplain, PlayerPicker, Refill, LowFuel, DeleteAll }

/** The whole app: two tabs, Trip details and Settings on top, and the dialogs. */
@Composable
fun RideApp(vm: RideViewModel = viewModel()) {
    val context = LocalContext.current
    val ui by vm.ui.collectAsState()
    val rides by vm.rides.collectAsState()
    val nowPlaying by vm.nowPlaying.ui.collectAsState()
    val setup by vm.setup.collectAsState()
    val accuracy by vm.accuracy.collectAsState()
    val storeProblem by vm.storeProblem.collectAsState()
    val ledger by vm.ledger.collectAsState()
    val fuelSettings by vm.fuelSettings.collectAsState()
    val tutorialSeen by vm.tutorialSeen.collectAsState()
    val setupSeen by vm.setupSeen.collectAsState()
    val bikeSetupSeen by vm.bikeSetupSeen.collectAsState()
    val learnMileage by vm.learnMileage.collectAsState()
    var mileageNote by remember { mutableStateOf<UiEvent.Mileage?>(null) }
    val persistedTab by vm.rideDataOpen.collectAsState()

    var tabData by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val onRideData = tabData ?: persistedTab ?: false
    var tripId by rememberSaveable { mutableStateOf<Long?>(null) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var replayTutorial by rememberSaveable { mutableStateOf(false) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.None) }
    var pendingRideStart by remember { mutableStateOf(false) }
    val trip = tripId?.let { id -> rides.firstOrNull { it.id == id } }
    val is24 = DateFormat.is24HourFormat(context)

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        vm.refreshSetup()
        if (pendingRideStart && result[Manifest.permission.ACCESS_FINE_LOCATION] == true) vm.toggleRide()
        pendingRideStart = false
    }
    val nearbyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.nearbyAnswered() }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.notificationsPrompted()
        vm.refreshSetup()
    }
    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.selectPlayer(context.packageName)
            context.startForegroundService(
                Intent(context, LocalPlaybackService::class.java).setAction(LocalPlaybackService.LOAD)
                    .setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
        }
    }

    LifecycleStartEffect(Unit) { vm.onStart(); onStopOrDispose { vm.onStop() } }
    LifecycleResumeEffect(Unit) { vm.onResume(); onPauseOrDispose { vm.onPause() } }

    LaunchedEffect(Unit) {
        vm.uiEvents.collect { event ->
            when (event) {
                is UiEvent.OpenTrip -> { tripId = event.item.id; settingsOpen = false; tabData = true; vm.setRideDataOpen(true) }
                UiEvent.RequestLocation -> { pendingRideStart = true; overlay = Overlay.LocationDisclosure }
                UiEvent.RequestNearby -> if (Build.VERSION.SDK_INT >= 31) nearbyLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                UiEvent.RequestNotifications -> if (Build.VERSION.SDK_INT >= 33) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                UiEvent.PickAudioFile -> audioLauncher.launch(arrayOf("audio/*"))
                UiEvent.ShowLowFuel -> if (overlay == Overlay.None) overlay = Overlay.LowFuel
                is UiEvent.Mileage -> mileageNote = event
            }
        }
    }
    // The first run: tutorial, then the bike questions, then the permission sheet.
    LaunchedEffect(tutorialSeen, bikeSetupSeen, setupSeen) {
        if (tutorialSeen == true && bikeSetupSeen == false) overlay = Overlay.BikeSetup
        else if (tutorialSeen == true && bikeSetupSeen == true && setupSeen == false) { vm.setSetupSeen(); overlay = Overlay.Setup }
    }

    BackHandler(trip != null || tripId != null) { tripId = null }
    BackHandler(settingsOpen && trip == null) { settingsOpen = false }
    BackHandler(onRideData && !settingsOpen && tripId == null) { tabData = false; vm.setRideDataOpen(false) }

    val setupActions = SetupActions(
        requestNotifications = { if (Build.VERSION.SDK_INT >= 33) notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        openMusicAccess = { overlay = Overlay.MusicExplain },
        openAppSettings = { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) },
        requestLocation = { pendingRideStart = false; overlay = Overlay.LocationDisclosure },
        openLocationSettings = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
        openWifiSettings = { openWifi(context) },
        requestNearby = { if (Build.VERSION.SDK_INT >= 31) nearbyLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
    )

    RideTheme {
        RideBackground {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout))) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) {
                        if (onRideData) RideDataScreen(ui, rides, is24, { tripId = it.id }, { settingsOpen = true }, { overlay = Overlay.DeleteAll })
                        else Dashboard(
                            ui, vm.gauge, nowPlaying, vm.nowPlaying::positionMs,
                            DashboardActions(
                                onToggleRide = vm::toggleRide,
                                onAdaptive = { vm.setAdaptive(!ui.adaptive) },
                                onLogRefill = { overlay = Overlay.Refill },
                                onToggleAuto = vm::toggleAuto,
                                onEarbudMode = vm::setEarbudMode,
                                onNearby = { if (Build.VERSION.SDK_INT >= 31) nearbyLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) },
                                onPrevious = vm.nowPlaying::previous,
                                onNext = vm.nowPlaying::next,
                                onPlayPause = { if (vm.nowPlaying.togglePlayback()) overlay = Overlay.PlayerPicker },
                                onSeek = vm.nowPlaying::seekTo,
                                onChoosePlayer = { overlay = Overlay.PlayerPicker },
                                onEnableAccess = { overlay = Overlay.MusicExplain },
                            ),
                        )
                    }
                    TabBar(onRideData) { data -> tabData = data; vm.setRideDataOpen(data) }
                }
                // Pages that push over the tabs. They slide with a layout offset, not a graphics layer,
                // because a WebView inside a layer (as AnimatedContent makes) stops painting.
                SlideOver(settingsOpen) {
                    SettingsScreen(
                        ledger, fuelSettings, learnMileage, vm::saveTank, { settingsOpen = false },
                        { replayTutorial = true }, { overlay = Overlay.Setup },
                    )
                }
                var heldTrip by remember { mutableStateOf(trip) }
                if (trip != null) heldTrip = trip
                SlideOver(trip != null) {
                    heldTrip?.let { TripDetails(it, is24, vm::routeOf, { tripId = null }) }
                }
            }
            if (tutorialSeen == false || replayTutorial) {
                Tutorial(onFinish = { replayTutorial = false; vm.setTutorialSeen() })
            }
        }

        when (overlay) {
            Overlay.None -> Unit
            Overlay.BikeSetup -> BikeSetupDialog(
                ledger.capacityL ?: 0f,
                onSave = { capacity, level, mileage -> vm.saveBike(capacity, level, mileage); overlay = Overlay.None },
                onSkip = { vm.setBikeSetupSeen(); overlay = Overlay.None },
            )
            Overlay.Setup -> SetupDialog(setup, setupActions) { overlay = Overlay.None; vm.refreshSetup() }
            Overlay.LocationDisclosure -> LocationDisclosure(
                onContinue = {
                    overlay = Overlay.None
                    locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                },
                onDismiss = { overlay = Overlay.None; pendingRideStart = false },
            )
            Overlay.MusicExplain -> MusicAccessExplanation(
                onContinue = { overlay = Overlay.None; context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                onDismiss = { overlay = Overlay.None },
            )
            Overlay.PlayerPicker -> PlayerPicker(vm, { overlay = Overlay.None }, { overlay = Overlay.None; audioLauncher.launch(arrayOf("audio/*")) })
            Overlay.Refill -> RefillSheet(
                fuelSettings.pricePerL, fuelSettings.reminderKm, ledger.remainingL == null || (ledger.remainingL ?: -1f) < 0,
                learnMileage, { overlay = Overlay.None }, vm::logRefill,
            )
            Overlay.LowFuel -> LowFuelDialog(ui.fuel.rangeKm, { overlay = Overlay.Refill }, { overlay = Overlay.None })
            Overlay.DeleteAll -> DeleteAllDialog({ vm.deleteAllRideData() }, { overlay = Overlay.None })
        }
        mileageNote?.let { note ->
            ThemedDialog(note.title, { mileageNote = null }) {
                SheetText(note.body, size = 15)
                RideButton("OK", Modifier.padding(top = 6.dp), primary = true) { mileageNote = null }
            }
        }
        accuracy?.let { warning ->
            AccuracyDialog(
                warning,
                onOpenSettings = {
                    vm.dismissAccuracy()
                    if (!warning.gpsOn) context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) else openWifi(context)
                },
                onDismiss = vm::dismissAccuracy,
            )
        }
        if (storeProblem != null) StoreProblemDialog(vm::resetStore, {})
    }
}

private fun openWifi(context: android.content.Context) {
    val action = if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS
    try { context.startActivity(Intent(action)) } catch (_: android.content.ActivityNotFoundException) {
        context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
    }
}

@Composable
private fun PlayerPicker(vm: RideViewModel, onDismiss: () -> Unit, onPickFile: () -> Unit) {
    val context = LocalContext.current
    val options = remember { vm.playerOptions() }
    ThemedDialog("Music player", onDismiss) {
        SheetText("Play an audio file or open a music player.", size = 15)
        RideButton("Follow active player") { vm.selectPlayer(null); onDismiss() }
        RideButton("Play audio file") { onPickFile() }
        for ((pkg, label) in options) {
            RideButton(label) {
                vm.selectPlayer(pkg)
                vm.launchIntentFor(pkg)?.let { context.startActivity(it) }
                onDismiss()
            }
        }
    }
}

@Composable
internal fun TabBar(rideData: Boolean, rideDataTab: Modifier = Modifier, onSelect: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).background(RideColors.Panel)) {
        Tab("Ride", !rideData, Modifier.weight(1f)) { onSelect(false) }
        Tab("Ride Data", rideData, Modifier.weight(1f).then(rideDataTab)) { onSelect(true) }
    }
}

@Composable
private fun Tab(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (selected) RideColors.Mint else RideColors.Muted
    Box(
        modifier
            .fillMaxSize()
            .testTag("tab_$label")
            .semantics { this.selected = selected; role = Role.Tab; contentDescription = label }
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedIcon(
                if (label == "Ride") IconConfig.SPEEDOMETER else IconConfig.RIDE_DATA, tint, Modifier.size(24.dp),
                cue = if (selected) 1 else 0,
            )
            BasicText(label, style = RideText.body(12, tint, bold = selected))
        }
        if (selected) {
            Box(Modifier.align(Alignment.BottomCenter).width(72.dp).height(2.dp).background(RideColors.Mint))
        }
    }
}


private val SlideEase = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/** A page that slides in from the right over the tabs. Only layout placement changes per frame. */
@Composable
private fun SlideOver(visible: Boolean, content: @Composable () -> Unit) {
    val progress = remember { androidx.compose.animation.core.Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible) {
        progress.animateTo(if (visible) 1f else 0f, tween(if (motionAllowed()) 320 else 0, easing = SlideEase))
    }
    if (visible || progress.value > 0f) {
        Box(
            Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, placeable.height) {
                        placeable.place(((1f - progress.value) * placeable.width).toInt(), 0)
                    }
                }
                .background(RideColors.Back),
        ) { content() }
    }
}
