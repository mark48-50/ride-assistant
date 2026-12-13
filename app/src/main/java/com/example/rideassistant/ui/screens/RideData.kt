package com.example.rideassistant.ui.screens

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.rideassistant.R
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.DashboardUi
import com.example.rideassistant.ui.RideItem
import com.example.rideassistant.ui.components.AnimatedIcon
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.components.ThemedDialog
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.currentLocale
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Decelerate = CubicBezierEasing(0f, 0f, 0.2f, 1f)

/** Finds the ride that was added while the list was on screen, so only it fades in. */
private class NewRideTracker {
    private var baseline: Long? = null
    private var fresh = -1L
    fun update(newest: Long): Long {
        if (newest == -1L) return fresh
        val seen = baseline
        if (seen == null) baseline = newest
        else if (newest != seen) { fresh = newest; baseline = newest }
        return fresh
    }
}

/**
 * Ride Data: this ride's totals, then the numbered history, newest first.
 * The gear at the top right is the only way into Settings.
 */
@Composable
fun RideDataScreen(
    ui: DashboardUi,
    rides: List<RideItem>,
    is24Hour: Boolean,
    onOpenTrip: (RideItem) -> Unit,
    onOpenSettings: () -> Unit,
    onDeleteAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tracker = remember { NewRideTracker() }
    val animateId = tracker.update(rides.lastOrNull()?.id ?: -1L)
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Ride Assistant", Modifier.weight(1f), style = RideText.body(26, bold = true))
            }
            Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(1.dp).background(RideColors.Line))
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Ride Data", Modifier.weight(1f).semantics { heading() }, style = RideText.body(25, bold = true))
                Box(
                    Modifier
                        .size(48.dp)
                        .testTag("settings_gear")
                        .semantics { contentDescription = "Settings" }
                        .clickable(role = Role.Button, onClick = onOpenSettings),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(R.drawable.icon_settings), contentDescription = null, Modifier.size(26.dp))
                }
            }
            Summary(ui)
            Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(RideColors.Line))
            BasicText("Ride history", Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() }, style = RideText.body(20, bold = true))
            if (rides.isEmpty()) {
                BasicText("No rides yet", Modifier.padding(vertical = 14.dp), style = RideText.body(15, RideColors.Muted))
            }
        }
        items(rides.asReversed(), key = { it.id }) { ride ->
            RideRow(ride, is24Hour, ride.id == animateId, onOpenTrip)
        }
        if (rides.isNotEmpty()) {
            item {
                Box(Modifier.padding(top = 16.dp, bottom = 24.dp).fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onDeleteAll), contentAlignment = Alignment.Center) {
                    BasicText("Delete all ride data", style = RideText.body(14, RideColors.SheetCoral, bold = true))
                }
            }
        }
    }
}

@Composable
private fun Summary(ui: DashboardUi) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedIcon(IconConfig.ROUTE_START, RideColors.Mint, Modifier.size(24.dp), cue = ui.cueLive)
        BasicText(ui.summaryTitle, Modifier.padding(start = 8.dp), style = RideText.body(18, bold = true))
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.06f)) {
            BasicText("Distance", style = RideText.body(12, RideColors.Muted))
            BasicText(ui.distance, style = RideText.numeric(32, RideColors.Mint))
        }
        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(92.dp).background(RideColors.Line))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Stat("Duration", ui.duration)
            Stat("Average speed", ui.average)
            Stat("Top speed", ui.top)
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        BasicText(label, style = RideText.body(11, RideColors.Muted))
        BasicText(value, style = RideText.numeric(22))
    }
}

@Composable
private fun RideRow(ride: RideItem, is24Hour: Boolean, animate: Boolean, onOpen: (RideItem) -> Unit) {
    val progress = remember { Animatable(if (animate && motionAllowed()) 0f else 1f) }
    LaunchedEffect(Unit) { if (progress.value < 1f) progress.animateTo(1f, tween(220, easing = Decelerate)) }
    val date = Date(ride.startMs)
    val day = SimpleDateFormat("d MMM\nyyyy", currentLocale()).format(date)
    val time = SimpleDateFormat(if (is24Hour) "HH:mm" else "h:mm a", currentLocale()).format(date)
    Row(
        Modifier
            .fillMaxWidth()
            .height(65.dp)
            .graphicsLayer { alpha = progress.value; translationY = (1f - progress.value) * 9.dp.toPx() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(day, Modifier.width(60.dp), style = RideText.body(12, RideColors.Muted))
        Canvas(Modifier.width(22.dp).fillMaxSize()) {
            drawLine(RideColors.Line, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 2.dp.toPx())
            drawCircle(if (ride.latest) RideColors.Mint else RideColors.Muted, 4.dp.toPx(), Offset(size.width / 2, size.height / 2))
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            BasicText("Ride ${ride.number} · $time", style = RideText.body(15, RideColors.Muted))
            BasicText(String.format(currentLocale(), "%.2f km", ride.distanceKm), style = RideText.body(18, bold = true))
        }
        Box(
            Modifier
                .size(48.dp)
                .semantics { contentDescription = "View ride ${ride.number} details" }
                .clickable(role = Role.Button) { onOpen(ride) },
            contentAlignment = Alignment.Center,
        ) {
            AnimatedIcon(IconConfig.RIDE_DETAILS, RideColors.Mint, Modifier.size(32.dp))
        }
    }
}

/** Confirmation before the ride store is emptied. Owner-approved addition. */
@Composable
fun DeleteAllDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ThemedDialog("Delete all ride data?", onDismiss) {
        BasicText(
            "This removes every saved ride, your route points and the fuel log from this phone. It cannot be undone.",
            style = RideText.body(15, RideColors.SheetMuted),
        )
        RideButton("Delete all ride data", Modifier.padding(top = 8.dp), primary = true) { onConfirm(); onDismiss() }
        RideButton("Keep my rides") { onDismiss() }
    }
}

