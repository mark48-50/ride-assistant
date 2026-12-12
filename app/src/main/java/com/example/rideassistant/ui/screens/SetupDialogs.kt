package com.example.rideassistant.ui.screens

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rideassistant.ui.AccuracyWarning
import com.example.rideassistant.ui.SetupUi
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.components.SheetText
import com.example.rideassistant.ui.components.ThemedDialog
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText

/** Actions the setup sheet and the disclosures can trigger. The activity owns the system calls. */
class SetupActions(
    val requestNotifications: () -> Unit,
    val openMusicAccess: () -> Unit,
    val openAppSettings: () -> Unit,
    val requestLocation: () -> Unit,
    val openLocationSettings: () -> Unit,
    val openWifiSettings: () -> Unit,
    val requestNearby: () -> Unit,
)

/** The "Set up Ride Assistant" sheet. Each row reads "...enabled" once the phone has granted it. */
@Composable
fun SetupDialog(setup: SetupUi, actions: SetupActions, onDone: () -> Unit) {
    ThemedDialog("Set up Ride Assistant", onDone) {
        SheetText("An active ride keeps tracking in the background. Allow notifications for ride controls, and enable music access to control other players.")
        RideButton(if (setup.notificationsAllowed) "Notifications enabled" else "Allow notifications", enabled = !setup.notificationsAllowed, onClick = actions.requestNotifications)
        RideButton(if (setup.musicAccess) "Music access enabled" else "Enable music access", enabled = !setup.musicAccess, onClick = actions.openMusicAccess)
        RideButton("Background and app settings", onClick = actions.openAppSettings)
        SheetText("Ride tracking needs precise location with Location and Wi-Fi turned on.", Modifier.padding(top = 6.dp))
        RideButton(if (setup.locationAllowed) "Precise location enabled" else "Allow precise location", enabled = !setup.locationAllowed, onClick = actions.requestLocation)
        RideButton(if (setup.locationOn) "Location is on" else "Turn on Location", enabled = !setup.locationOn, onClick = actions.openLocationSettings)
        RideButton(if (setup.wifiOn) "Wi-Fi is on" else "Turn on Wi-Fi", enabled = !setup.wifiOn, onClick = actions.openWifiSettings)
        RideButton(if (setup.nearbyAllowed) "Nearby devices enabled" else "Allow nearby devices", enabled = !setup.nearbyAllowed, onClick = actions.requestNearby)
        RideButton("Done", primary = true, onClick = onDone)
    }
}

/** Shown before the first precise-location request, so the rider knows what is collected and why. */
@Composable
fun LocationDisclosure(onContinue: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Use your location to track rides", onDismiss) {
        SheetText("Ride Assistant uses your phone's precise location while a ride is running to measure speed, distance and your GPS route.", size = 15)
        SheetText("The location is used only while you are riding. Rides and routes are stored on this phone, encrypted, and are never sent anywhere by the app.", size = 15)
        SheetText("You can end tracking at any time with the slider or the notification.", size = 15)
        RideButton("Continue", Modifier.padding(top = 6.dp), primary = true) { onContinue() }
        RideButton("Not now") { onDismiss() }
    }
}

/** Shown before sending the rider to the system screen that grants notification access. */
@Composable
fun MusicAccessExplanation(onContinue: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Allow music access", onDismiss) {
        SheetText("To show what is playing and let you pause, skip and resume, Ride Assistant needs the system's notification access.", size = 15)
        SheetText("It reads only the title, artist and playback state of your media player. It does not read your other notifications, and nothing is sent anywhere.", size = 15)
        SheetText("Android will open its settings screen. Turn on Ride Assistant there, then come back.", size = 15)
        RideButton("Open settings", Modifier.padding(top = 6.dp), primary = true) { onContinue() }
        RideButton("Not now") { onDismiss() }
    }
}

/** Slide-to-start was refused because Location or Wi-Fi is off. */
@Composable
fun AccuracyDialog(warning: AccuracyWarning, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Enable ${warning.missing}", onDismiss, alert = true) {
        BasicText(
            "Turn on ${warning.missing} for ride tracking, then slide to start.",
            style = RideText.body(15, RideColors.SheetMuted),
        )
        RideButton("Open settings", primary = true) { onOpenSettings() }
        RideButton("Cancel") { onDismiss() }
    }
}

/** The refill reminder. A solid coral outline that pulses in opacity stands in for the glow. */
@Composable
fun LowFuelDialog(rangeKm: Int, onLogRefill: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Refill petrol soon", onDismiss, alert = true) {
        BasicText("$rangeKm km remaining", style = RideText.body(18, RideColors.SheetCoral, bold = true))
        RideButton("Log refill", primary = true) { onLogRefill() }
        RideButton("Later") { onDismiss() }
    }
}

/** The encrypted ride store would not open. Nothing was deleted; resetting is the rider's choice. */
@Composable
fun StoreProblemDialog(onReset: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Ride data could not be opened", onDismiss, alert = true) {
        SheetText("Your saved rides are protected and could not be unlocked on this phone. Nothing has been deleted.", size = 15)
        SheetText("You can try again later, or reset the protected store. Resetting removes the saved rides on this phone.", size = 15)
        RideButton("Try again later", primary = true) { onDismiss() }
        RideButton("Reset ride store") { onReset() }
    }
}

