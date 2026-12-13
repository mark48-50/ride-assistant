package com.example.rideassistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.rideassistant.ui.components.Choice
import com.example.rideassistant.ui.components.RideField
import com.example.rideassistant.ui.parseNumber
import com.example.rideassistant.ui.printable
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

/**
 * The one-time questions asked right after the tutorial: tank size, petrol in the tank now and the
 * bike's mileage. A rider who does not know the mileage picks "Not sure" and the app learns it from
 * refills to the top. Everything can be changed later in Settings.
 */
@Composable
fun BikeSetupDialog(
    capacityL: Float,
    onSave: (capacity: Double, level: Double?, mileage: Double?) -> Unit,
    onSkip: () -> Unit,
) {
    var tank by rememberSaveable { mutableStateOf(if (capacityL > 0) printable(capacityL) else "") }
    var now by rememberSaveable { mutableStateOf("") }
    var knowsMileage by rememberSaveable { mutableStateOf(true) }
    var mileage by rememberSaveable { mutableStateOf("") }
    var errors by remember { mutableStateOf(mapOf<String, String>()) }
    ThemedDialog("Set up your bike", onSkip) {
        SheetText("A few quick questions so the tank bar and the kilometres left are right from your first ride. You can change them any time in Settings.", size = 15)
        RideField("1. How much petrol does the tank hold? (L)", tank, { tank = it; errors = errors - "tank" }, placeholder = "e.g. 12", error = errors["tank"])
        SheetText("It is in your owner's manual. Many bikes hold 10 to 15 litres.", size = 13)
        RideField("2. How much petrol is in the tank now? (L)", now, { now = it; errors = errors - "now" }, placeholder = "Optional", error = errors["now"])
        RideButton("The tank is full right now", Modifier.padding(top = 6.dp)) {
            if (parseNumber(tank) > 0) { now = tank; errors = errors - "now" } else errors = errors + ("tank" to "Enter the tank size first")
        }
        BasicText("3. What mileage does your bike give?", Modifier.padding(top = 10.dp), style = RideText.body(14, RideColors.SheetMuted))
        Row(
            Modifier.padding(top = 6.dp).fillMaxWidth()
                .background(RideColors.Back, RoundedCornerShape(24.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(24.dp)),
        ) {
            Choice("I know it", knowsMileage, Modifier.weight(1f)) { knowsMileage = true }
            Choice("Not sure", !knowsMileage, Modifier.weight(1f)) { knowsMileage = false }
        }
        if (knowsMileage) {
            RideField("Mileage (km/L)", mileage, { mileage = it; errors = errors - "mileage" }, placeholder = "e.g. 50", error = errors["mileage"])
            SheetText("Most bikes give 40 to 60 km/L. A figure from a recent tank is best.", size = 13)
        } else {
            SheetText(
                "No problem, Ride Assistant can work it out. If the tank is full now, tap the button above: that is your starting point. " +
                    "Otherwise fill to the top soon and log it with \"Filled to the top\". Slide to start every ride. " +
                    "At your next fill to the top, choose \"Filled to the top\" again and it learns your mileage by itself.",
                size = 14,
            )
        }
        RideButton("Save and continue", Modifier.padding(top = 8.dp), primary = true) {
            val found = mutableMapOf<String, String>()
            val capacity = parseNumber(tank)
            if (!(capacity > 0 && capacity <= Float.MAX_VALUE)) found["tank"] = "Enter the tank size in litres"
            var level: Double? = null
            if (now.isNotBlank()) {
                val value = parseNumber(now)
                if (!(value >= 0 && value <= capacity)) found["now"] = "Enter between 0 and the tank size" else level = value
            }
            var kmpl: Double? = null
            if (knowsMileage) {
                val value = parseNumber(mileage)
                if (!(value > 0 && value <= 300)) found["mileage"] = "Enter km/L, or choose Not sure" else kmpl = value
            }
            errors = found
            if (found.isEmpty()) onSave(capacity, level, kmpl)
        }
        RideButton("Skip for now") { onSkip() }
    }
}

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

