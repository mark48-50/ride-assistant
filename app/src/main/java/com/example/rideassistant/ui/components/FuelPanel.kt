package com.example.rideassistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rideassistant.domain.FuelEstimate
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.FuelUi
import com.example.rideassistant.ui.parseNumber
import com.example.rideassistant.ui.printable
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.currentLocale
import com.example.rideassistant.ui.theme.RideText
import java.util.Locale

/** The petrol panel on the dashboard. Reading, "Log refill", days left, and the segmented tank bar. */
@Composable
fun FuelPanel(fuel: FuelUi, onLogRefill: () -> Unit, modifier: Modifier = Modifier, refillModifier: Modifier = Modifier) {
    val warn = fuel.low
    Column(
        modifier
            .fillMaxWidth()
            .background(RideColors.Panel, RoundedCornerShape(12.dp))
            .border(1.dp, RideColors.Line, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 12.dp, top = 9.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                AnimatedIcon(IconConfig.FUEL, if (warn) RideColors.SheetCoral else RideColors.Ink, Modifier.width(30.dp).height(34.dp), cue = fuel.cue)
                Box(Modifier.padding(start = 7.dp, end = 8.dp).width(1.dp).height(32.dp).background(RideColors.Line))
                Column(Modifier.weight(1f)) {
                    BasicText(fuel.tank, style = RideText.numeric(23))
                    BasicText(fuel.range, style = RideText.body(14, if (warn) RideColors.SheetCoral else RideColors.Ink, bold = true))
                }
            }
            Box(
                refillModifier
                    .heightIn(min = 48.dp)
                    .background(RideColors.Back, RoundedCornerShape(8.dp))
                    .border(1.dp, RideColors.Cyan, RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onLogRefill)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText("Log refill", style = RideText.body(13, RideColors.Ink, bold = true))
            }
        }
        BasicText(fuel.days, Modifier.padding(top = 5.dp), style = RideText.body(13, RideColors.SheetMuted))
        TankBar(fuel, Modifier.padding(top = 8.dp).fillMaxWidth().height(26.dp))
        Row(Modifier.padding(top = 3.dp).fillMaxWidth()) {
            BasicText("0 L", Modifier.weight(1f), style = RideText.body(12, RideColors.SheetMuted))
            BasicText(fuel.scaleEnd, style = RideText.body(12, RideColors.SheetMuted))
        }
    }
}

/** Segmented petrol bar with the reserve notch. Port of the Java `TankBar`. */
@Composable
fun TankBar(fuel: FuelUi, modifier: Modifier = Modifier) {
    Canvas(modifier.clearAndSetSemantics { }) {
        val density = this.density
        val radius = CornerRadius(3 * density)
        val capacity = fuel.capacityL
        if (capacity <= 0 || size.width <= 0) {
            drawRoundRect(RideColors.TankCell, size = size, cornerRadius = radius)
            return@Canvas
        }
        // Group litres only when single cells would be too small to tell apart.
        val visibleCells = Math.max(1, (size.width / (7 * density)).toInt())
        val litresPerCell = Math.max(1.0, Math.ceil(capacity.toDouble() / visibleCells))
        val count = Math.ceil(capacity / litresPerCell).toInt()
        val gap = 2 * density
        val pixelsPerLitre = (size.width - (count - 1) * gap) / capacity
        val warning = fuel.reserveL
        var notch = 0f
        for (i in 0 until count) {
            val from = i * litresPerCell
            val to = Math.min(from + litresPerCell, capacity.toDouble())
            val left = (from * pixelsPerLitre + i * gap).toFloat()
            val right = (to * pixelsPerLitre + i * gap).toFloat()
            drawRoundRect(RideColors.TankCell, Offset(left, 0f), Size(right - left, size.height), radius)
            if (fuel.remainingL > from) {
                val filled = (left + (Math.min(fuel.remainingL.toDouble(), to) - from) * pixelsPerLitre).toFloat()
                clipRect(left, 0f, filled, size.height) {
                    drawRoundRect(if (fuel.low) RideColors.SheetCoral else RideColors.Cyan, Offset(left, 0f), Size(right - left, size.height), radius)
                }
            }
            if (warning > from && warning <= to) notch = (left + (warning - from) * pixelsPerLitre).toFloat()
        }
        if (fuel.remainingL >= 0 && warning > 0) {
            notch = Math.min(size.width - density, Math.max(density, notch))
            drawRoundRect(
                RideColors.SheetCoral, Offset(notch - density, size.height * .70f),
                Size(2 * density, size.height * .30f), CornerRadius(density),
            )
        }
    }
}

/** The "Log refill" sheet: amount in rupees or litres, price, reminder, and an optional starting level. */
@Composable
fun RefillSheet(
    price: Float,
    reminderKm: Float,
    askStartingFuel: Boolean,
    learning: Boolean,
    onDismiss: () -> Unit,
    onSave: (byAmount: Boolean, quantity: Double, price: Double, alertKm: Double, startingFuel: Double, fullTank: Boolean) -> Unit,
) {
    var fullTank by rememberSaveable { mutableStateOf(false) }
    var byAmount by rememberSaveable { mutableStateOf(true) }
    var amountDraft by rememberSaveable { mutableStateOf("") }
    var litresDraft by rememberSaveable { mutableStateOf("") }
    var priceText by rememberSaveable { mutableStateOf(printable(price)) }
    var startText by rememberSaveable { mutableStateOf("") }
    var alertText by rememberSaveable { mutableStateOf(printable(reminderKm)) }
    var alertError by remember { mutableStateOf<String?>(null) }
    var startError by remember { mutableStateOf<String?>(null) }
    val quantity = if (byAmount) amountDraft else litresDraft
    val perLitre = parseNumber(priceText)
    val fuel = FuelEstimate.refillLitres(byAmount, parseNumber(quantity), perLitre)
    val valid = fuel.isFinite() && fuel > 0 && fuel <= Float.MAX_VALUE && perLitre > 0 && perLitre <= Float.MAX_VALUE
    BottomDialog("Log refill", onDismiss) {
        Row(
            Modifier.padding(top = 12.dp).fillMaxWidth()
                .background(RideColors.Back, RoundedCornerShape(24.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(24.dp)),
        ) {
            Choice("Amount", byAmount, Modifier.weight(1f)) { byAmount = true }
            Choice("Litres", !byAmount, Modifier.weight(1f)) { byAmount = false }
        }
        RideField(
            if (byAmount) "Amount paid (₹)" else "Litres added", quantity,
            { if (byAmount) amountDraft = it else litresDraft = it }, placeholder = "0.00",
        )
        RideField("Petrol price (₹/L)", priceText, { priceText = it }, placeholder = "111")
        if (askStartingFuel) {
            RideField("Fuel in tank before refill (L)", startText, { startText = it; startError = null }, placeholder = "Optional · enter 0 if empty", error = startError)
        }
        BasicText("Did you fill the tank to the top?", Modifier.padding(top = 14.dp), style = RideText.body(14, RideColors.SheetMuted))
        Row(
            Modifier.padding(top = 6.dp).fillMaxWidth()
                .background(RideColors.Back, RoundedCornerShape(24.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(24.dp)),
        ) {
            Choice("Not full", !fullTank, Modifier.weight(1f)) { fullTank = false }
            Choice("Filled to the top", fullTank, Modifier.weight(1f)) { fullTank = true }
        }
        BasicText(
            if (learning) "Fill to the top and choose this each time. Two in a row let Ride Assistant work out your bike's mileage by itself."
            else "Choose this if you filled to the top. It also sets the tank bar to full.",
            Modifier.padding(top = 4.dp), style = RideText.body(12, RideColors.SheetMuted),
        )
        RideField("Remind me at (km left)", alertText, { alertText = it; alertError = null }, placeholder = "30", error = alertError)
        Row(Modifier.padding(top = 12.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Fuel added", Modifier.weight(1f), style = RideText.body(16, RideColors.SheetMuted))
            BasicText(if (valid) String.format(currentLocale(), "%.2f L", fuel) else "— L", style = RideText.body(21, bold = true))
        }
        RideButton("Save refill", Modifier.padding(top = 14.dp), primary = true, enabled = valid) {
            val alert = parseNumber(alertText)
            if (!(alert > 0 && alert <= Int.MAX_VALUE)) { alertError = "Enter a positive range"; return@RideButton }
            var existing = -1.0
            if (askStartingFuel && startText.isNotEmpty()) {
                existing = parseNumber(startText)
                if (!(existing >= 0 && existing + fuel <= Float.MAX_VALUE)) { startError = "Enter a valid fuel level"; return@RideButton }
            }
            onSave(byAmount, parseNumber(quantity), perLitre, alert, existing, fullTank)
            onDismiss()
        }
    }
}

@Composable
internal fun Choice(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .background(if (selected) RideColors.ChoiceOn else RideColors.Back, RoundedCornerShape(24.dp))
            .border(1.dp, if (selected) RideColors.Cyan else RideColors.Line, RoundedCornerShape(24.dp))
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = RideText.body(13, if (selected) RideColors.Cyan else RideColors.Ink, bold = true), overflow = TextOverflow.Ellipsis)
    }
}
