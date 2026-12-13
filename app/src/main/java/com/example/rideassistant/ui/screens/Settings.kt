package com.example.rideassistant.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rideassistant.data.FuelLedger
import com.example.rideassistant.data.FuelSettings
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.components.AnimatedIcon
import com.example.rideassistant.ui.components.Choice
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.components.RideField
import com.example.rideassistant.ui.parseNumber
import com.example.rideassistant.ui.printable
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText

/**
 * Settings: the values that rarely change (tank, steady mileage, price, reminder), then the
 * "How to use" guide, then the tutorial and setup shortcuts. Reached only from the gear on Ride Data.
 */
@Composable
fun SettingsScreen(
    ledger: FuelLedger,
    fuel: FuelSettings,
    learnMileage: Boolean,
    onSave: (capacity: Double, economy: Double, fast: Double, price: Double, reminderKm: Double, level: Double?, learn: Boolean) -> Unit,
    onBack: () -> Unit,
    onReplayTutorial: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val capacityNow = ledger.capacityL ?: 0f
    var capacity by rememberSaveable { mutableStateOf(if (capacityNow > 0) printable(capacityNow) else "") }
    var economy by rememberSaveable { mutableStateOf(printable(fuel.economyKmpl)) }
    var fast by rememberSaveable { mutableStateOf(printable(fuel.fastKmpl)) }
    var price by rememberSaveable { mutableStateOf(printable(fuel.pricePerL)) }
    var reminder by rememberSaveable { mutableStateOf(printable(fuel.reminderKm)) }
    var level by rememberSaveable { mutableStateOf(ledger.remainingL?.takeIf { it >= 0 }?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "") }
    var learn by rememberSaveable { mutableStateOf(learnMileage) }
    var errors by remember { mutableStateOf(mapOf<String, String>()) }
    var saved by remember { mutableStateOf(false) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).testTag("settings_back")
                    .semantics { contentDescription = "Back to Ride Data" }
                    .clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { AnimatedIcon(IconConfig.BACK, RideColors.Ink, Modifier.size(30.dp)) }
            BasicText("Settings", Modifier.padding(start = 4.dp).semantics { heading() }, style = RideText.body(26, bold = true))
        }
        Section("Fuel and mileage")
        BasicText(
            "These rarely change. Ride Assistant uses them for the tank bar, the kilometres remaining and the refill reminder.",
            Modifier.padding(top = 2.dp), style = RideText.body(13, RideColors.Muted),
        )
        RideField("Tank capacity (L)", capacity, { capacity = it; saved = false }, placeholder = "e.g. 12", error = errors["capacity"])
        BasicText("Do you know your bike's mileage?", Modifier.padding(top = 14.dp), style = RideText.body(14, RideColors.SheetMuted))
        Row(
            Modifier.padding(top = 6.dp).fillMaxWidth()
                .background(RideColors.Back, RoundedCornerShape(24.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(24.dp)),
        ) {
            Choice("I know it", !learn, Modifier.weight(1f)) { learn = false; saved = false }
            Choice("Learn it from my fills", learn, Modifier.weight(1f)) { learn = true; saved = false }
        }
        if (learn) {
            BasicText(
                "Ride Assistant measures your mileage when you fill to the top twice. The figures below are its starting guess and update by themselves.",
                Modifier.padding(top = 4.dp), style = RideText.body(13, RideColors.Muted),
            )
        }
        RideField("Steady mileage near 50 km/h (km/L)", economy, { economy = it; saved = false }, placeholder = "62.5", error = errors["economy"])
        RideField("Steady mileage at 70 km/h (km/L)", fast, { fast = it; saved = false }, placeholder = "55", error = errors["fast"])
        RideField("Petrol price (₹/L)", price, { price = it; saved = false }, placeholder = "111", error = errors["price"])
        RideField("Remind me at (km left)", reminder, { reminder = it; saved = false }, placeholder = "30", error = errors["reminder"])
        RideField("Fuel in tank now (L), optional", level, { level = it; saved = false }, placeholder = "Leave empty to keep the estimate", error = errors["level"])
        RideButton("Save settings", Modifier.padding(top = 14.dp).testTag("settings_save"), primary = true) {
            val found = mutableMapOf<String, String>()
            val tank = parseNumber(capacity)
            val eco = parseNumber(economy)
            val quick = parseNumber(fast)
            val litrePrice = parseNumber(price)
            val alert = parseNumber(reminder)
            if (!(tank > 0 && tank <= Float.MAX_VALUE)) found["capacity"] = "Enter a positive capacity"
            if (!(eco > 0 && eco <= 300)) found["economy"] = "Enter valid km/L"
            if (!(quick > 0 && quick <= 300)) found["fast"] = "Enter valid km/L"
            if (!(litrePrice > 0 && litrePrice <= Float.MAX_VALUE)) found["price"] = "Enter a valid price"
            if (!(alert > 0 && alert <= Int.MAX_VALUE)) found["reminder"] = "Enter a positive range"
            var levelValue: Double? = null
            if (level.isNotBlank()) {
                val value = parseNumber(level)
                if (!(value >= 0 && value <= tank)) found["level"] = "Enter fuel between 0 and tank capacity"
                else levelValue = value
            } else if ((ledger.remainingL ?: -1f) > tank) {
                found["level"] = "Update the fuel level to fit the tank"
            }
            errors = found
            if (found.isEmpty()) { onSave(tank, eco, quick, litrePrice, alert, levelValue, learn); saved = true }
        }
        if (saved) BasicText("Saved", Modifier.padding(top = 6.dp), style = RideText.body(14, RideColors.Mint, bold = true))

        Section("How to use")
        Guide(
            "Tank capacity",
            "Enter how many litres your fuel tank holds. It is in your owner's manual and many bikes hold 10 to 15 litres. " +
                "The tank bar and the \"km remaining\" figure need it.",
        )
        Guide(
            "Steady mileage near 50 km/h",
            "Fill the tank, then ride about 50 km/h on a flat road. Note the kilometres on your trip meter, refill to the same " +
                "level, and divide the distance by the litres you added. Type that km/L here. The default is 62.5.",
        )
        Guide(
            "Steady mileage at 70 km/h",
            "Do the same at a steady 70 km/h. Ride Assistant blends the two figures with your real speed, so a faster ride " +
                "uses more petrol in the estimate. The default is 55.",
        )
        Guide(
            "Don't know your mileage?",
            "Choose \"Learn it from my fills\". Fill the tank to the top and log it with \"Filled to the top\" (or set the fuel level " +
                "to the tank size above). Slide to start every ride. At your next fill to the top, log it the same way and Ride Assistant " +
                "divides the distance by the litres to find your real mileage, then updates both figures. It needs at least 30 km between the two fills.",
        )
        Guide(
            "Log a refill by amount (₹)",
            "On the Ride tab, tap Log refill and choose Amount. Type the rupees you paid and the petrol price per litre. " +
                "Litres added is the amount divided by the price, and the sheet shows it before you save.",
        )
        Guide(
            "Log a refill by litres",
            "Choose Litres instead and type the litres the pump showed. The price is only used to estimate the cost of later rides.",
        )
        Guide(
            "Fuel in the tank and the reminder",
            "If Ride Assistant does not know your fuel level, enter it once, or fill to the top and log that refill with \"Filled to the top\". " +
                "\"Remind me at\" is how many kilometres of petrol are left when you want the nudge.",
        )
        Section("Help")
        RideButton("Show the welcome tutorial again", Modifier.padding(top = 8.dp)) { onReplayTutorial() }
        RideButton("Permissions and setup", Modifier.padding(top = 8.dp)) { onOpenSetup() }
        Box(Modifier.height(28.dp))
    }
}

@Composable
private fun Section(title: String) {
    Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(1.dp).background(RideColors.Line))
    BasicText(title, Modifier.padding(top = 12.dp).semantics { heading() }, style = RideText.body(20, bold = true))
}

@Composable
private fun Guide(title: String, text: String) {
    Column(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .background(RideColors.Panel, RoundedCornerShape(12.dp))
            .border(1.dp, RideColors.Line, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        BasicText(title, style = RideText.body(15, RideColors.Mint, bold = true))
        BasicText(text, Modifier.padding(top = 4.dp), style = RideText.body(14, RideColors.Ink))
    }
}
