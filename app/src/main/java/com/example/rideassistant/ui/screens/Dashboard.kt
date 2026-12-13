package com.example.rideassistant.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.DashboardUi
import com.example.rideassistant.ui.NowPlayingUi
import com.example.rideassistant.ui.components.AnimatedIcon
import com.example.rideassistant.ui.components.BudsModeSelector
import com.example.rideassistant.ui.components.FuelPanel
import com.example.rideassistant.ui.components.GaugeState
import com.example.rideassistant.ui.components.GlassSwitch
import com.example.rideassistant.ui.components.NowPlayingCard
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.components.RideSlider
import com.example.rideassistant.ui.components.SpeedGauge
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed
import kotlinx.coroutines.delay

/** What the dashboard can ask the rest of the app to do. */
class DashboardActions(
    val onToggleRide: () -> Unit,
    val onAdaptive: () -> Unit,
    val onLogRefill: () -> Unit,
    val onToggleAuto: () -> Unit,
    val onEarbudMode: (Int) -> Unit,
    val onNearby: () -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onPlayPause: () -> Unit,
    val onSeek: (Long) -> Unit,
    val onChoosePlayer: () -> Unit,
    val onEnableAccess: () -> Unit,
)

private val earbudModes = listOf("Noise cancel", "Normal", "Transparency")

/** Parts of the home screen the first-run tutorial can point at. */
enum class TutorialSpot { Adaptive, Dial, Clock, Fuel, Refill, Slider, Music, Earbuds, Tabs }

/** Where each [TutorialSpot] is on screen, in root coordinates. Filled by layout, read by the tutorial. */
class TutorialSpots {
    val bounds = androidx.compose.runtime.mutableStateMapOf<TutorialSpot, androidx.compose.ui.geometry.Rect>()
    fun modifier(spot: TutorialSpot): Modifier =
        Modifier.onGloballyPositioned { bounds[spot] = it.boundsInRoot() }
}

private fun TutorialSpots?.at(spot: TutorialSpot): Modifier = this?.modifier(spot) ?: Modifier

/**
 * The Ride tab. When a ride is running and the rider has scrolled away, the list returns to the
 * dial after 3 s without a touch, as the Java dashboard did.
 */
@Composable
fun Dashboard(
    ui: DashboardUi,
    gauge: GaugeState,
    nowPlaying: NowPlayingUi,
    position: () -> Long,
    actions: DashboardActions,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    spots: TutorialSpots? = null,
    bottomSpace: androidx.compose.ui.unit.Dp = 0.dp,
) {
    var touched by remember { mutableStateOf(false) }
    LaunchedEffect(ui.riding, scroll.value, touched) {
        if (!ui.riding || scroll.value == 0 || touched) return@LaunchedEffect
        delay(3000)
        if (!touched) scroll.animateScrollTo(0)
    }
    Column(
        modifier
            .verticalScroll(scroll)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(pass = PointerEventPass.Initial, requireUnconsumed = false)
                    touched = true
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                    } while (event.changes.any { it.pressed })
                    touched = false
                }
            }
            .padding(horizontal = 16.dp)
            .padding(bottom = 12.dp),
    ) {
        Header(ui, actions.onAdaptive, spots.at(TutorialSpot.Adaptive))
        Box(spots.at(TutorialSpot.Dial).fillMaxWidth().height(226.dp).padding(top = 4.dp), contentAlignment = Alignment.Center) {
            SpeedGauge(gauge, Modifier.fillMaxWidth().height(226.dp))
        }
        ClockRow(ui, spots.at(TutorialSpot.Clock))
        FuelPanel(ui.fuel, actions.onLogRefill, spots.at(TutorialSpot.Fuel).padding(top = 8.dp), spots.at(TutorialSpot.Refill))
        RideSlider(ui.riding, actions.onToggleRide, spots.at(TutorialSpot.Slider).padding(top = 10.dp).fillMaxWidth().height(64.dp).testTag("ride_slider"))
        NowPlayingCard(
            nowPlaying, ui.resumeMs, position, actions.onSeek, actions.onPrevious, actions.onNext,
            actions.onPlayPause, actions.onChoosePlayer, actions.onEnableAccess, spots.at(TutorialSpot.Music).padding(top = 10.dp),
        )
        Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(1.dp).background(RideColors.Line))
        Column(spots.at(TutorialSpot.Earbuds)) { Earbuds(ui, actions) }
        if (bottomSpace > 0.dp) Spacer(Modifier.height(bottomSpace))
    }
}

@Composable
private fun Header(ui: DashboardUi, onAdaptive: () -> Unit, adaptiveSpot: Modifier) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText("Ride Assistant", Modifier.weight(1f), style = RideText.body(27, bold = true))
        val label = if (ui.adaptive) "Adaptive" else "0–120"
        Row(
            adaptiveSpot
                .heightIn(min = 48.dp)
                .semantics { contentDescription = if (ui.adaptive) "Adaptive dial on" else "Fixed dial, 0 to 120" }
                .clickable(role = Role.Switch, onClick = onAdaptive)
                .padding(start = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedIcon(IconConfig.ADAPTIVE, if (ui.adaptive) RideColors.Mint else RideColors.Muted, Modifier.size(36.dp), stateOn = ui.adaptive)
            BasicText(label, Modifier.padding(start = 2.dp), style = RideText.body(12, if (ui.adaptive) RideColors.Mint else RideColors.Muted, bold = true))
        }
    }
}

@Composable
private fun ClockRow(ui: DashboardUi, spot: Modifier = Modifier) {
    Row(spot.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedIcon(IconConfig.CLOCK, RideColors.Mint, Modifier.size(22.dp), cue = ui.cueClock)
        BasicText(ui.clock, Modifier.padding(start = 6.dp), style = RideText.numeric(15))
        BasicText(
            ui.rideStatus, Modifier.weight(1f).padding(start = 8.dp),
            style = RideText.body(11, RideColors.Muted).copy(textAlign = TextAlign.End),
        )
    }
}

@Composable
private fun Earbuds(ui: DashboardUi, actions: DashboardActions) {
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        AnimatedIcon(IconConfig.EARBUDS, if (ui.earbudsColorOn) RideColors.Mint else RideColors.Muted, Modifier.size(34.dp), cue = ui.cueEarbuds)
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            BasicText(ui.budsText, style = RideText.body(15, bold = true))
            BasicText(ui.volume, style = RideText.body(11, RideColors.Muted))
        }
        GlassSwitch(
            on = ui.autoOn, onLabel = "Auto on", offLabel = "Auto off",
            description = "Automatic earbud mode switching", enabled = ui.budsConnected,
            onClick = actions.onToggleAuto, modifier = Modifier.width(98.dp).height(48.dp),
        )
    }
    if (ui.pulseText.isNotEmpty()) {
        BasicText(ui.pulseText, Modifier.padding(top = 6.dp), style = RideText.body(13, RideColors.Mint, bold = true))
    }
    val pulse = if (ui.pendingIndex >= 0 && motionAllowed()) {
        rememberInfiniteTransition(label = "pending").animateFloat(
            0f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pendingPulse",
        ).value
    } else 0f
    BudsModeSelector(
        labels = earbudModes, selected = ui.confirmedIndex.coerceAtLeast(0), pending = ui.pendingIndex, pulse = pulse,
        enabled = ui.budsConnected, onSelect = actions.onEarbudMode,
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(50.dp),
    )
    if (ui.needsNearby) {
        RideButton("Allow Nearby devices", Modifier.padding(top = 8.dp)) { actions.onNearby() }
    }
    if (ui.message.isNotEmpty()) {
        BasicText(ui.message, Modifier.padding(top = 8.dp), style = RideText.body(14, RideColors.SheetMuted))
    }
    Spacer(Modifier.height(8.dp))
}
