package com.example.rideassistant.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.rideassistant.ui.DashboardUi
import com.example.rideassistant.ui.FuelUi
import com.example.rideassistant.ui.NowPlayingUi
import com.example.rideassistant.ui.TabBar
import com.example.rideassistant.ui.components.GaugeState
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

/** One step: the part of the real home screen it points at, and what to say about it. */
private class Step(val spots: List<TutorialSpot>, val title: String, val body: String)

private val steps = listOf(
    Step(
        listOf(TutorialSpot.Slider),
        "Slide to start a ride",
        "Drag the slider to the right to begin. Ride Assistant starts tracking your speed and distance. " +
            "Drag it back to the left, or slide again, to end the ride.",
    ),
    Step(
        listOf(TutorialSpot.Adaptive, TutorialSpot.Dial, TutorialSpot.Clock),
        "Read the speed dial",
        "The big dial shows your speed. With Adaptive on, it starts at 0–60 and widens to 90 or 120 when you ride faster. " +
            "Tap Adaptive at the top right to keep it fixed at 0–120.",
    ),
    Step(
        listOf(TutorialSpot.Fuel),
        "Watch your petrol",
        "This panel shows the litres left, how far you can still ride and a tank bar. " +
            "The bar turns red when it is time to refill.",
    ),
    Step(
        listOf(TutorialSpot.Refill),
        "Log a refill",
        "After filling up, tap Log refill. Choose Amount (₹) and type what you paid, or choose Litres and type what the pump showed. " +
            "The sheet shows the litres added before you save. Choose Filled to the top when the tank is full: after two such fills Ride Assistant works out your bike's mileage by itself.",
    ),
    Step(
        listOf(TutorialSpot.Music),
        "Music controls",
        "See what is playing and use previous, play or pause and next. Tap Choose player to pick your music app, " +
            "and turn on Music access once so this card can see it.",
    ),
    Step(
        listOf(TutorialSpot.Earbuds),
        "Control your earbuds",
        "With realme Buds T200 connected, the three buttons set Noise cancel, Normal or Transparency. The bright one is active. " +
            "Auto changes the mode as your speed changes; turn Auto off to choose a mode yourself.",
    ),
    Step(
        listOf(TutorialSpot.Tabs),
        "Your rides and settings",
        "Ride Data lists every ride. Tap the eye on a ride to see its route on the map and its fuel use. " +
            "The gear at the top right of Ride Data opens Settings, where you set tank capacity, mileage and price, with a How to use guide.",
    ),
)

private val noActions = DashboardActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {})

private val sampleFuel = FuelUi(
    tank = "7.5 / 12 L", range = "About 310 km left", scaleEnd = "12 L", days = "Enough for about 8 days of riding",
    remainingL = 7.5f, capacityL = 12f, reserveL = 1.5f, rangeKm = 310,
)

private val sampleMusic = NowPlayingUi(
    musicEnabled = true, hasAccess = true, hasController = true, heading = "Now playing", title = "Your song",
    artist = "Your artist", source = "Your music app", canPrevious = true, canNext = true, durationMs = 200_000,
)

/**
 * The first-run walkthrough. It draws the real home screen with sample values, dims everything
 * except the part each step is about, and shows a short explanation beside it. Touches never
 * reach the screen underneath. Reduced motion stops the demos and the pulse.
 */
@Composable
fun Tutorial(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index]
    val spots = remember { TutorialSpots() }
    val scroll = rememberScrollState()
    val gauge = remember { GaugeState() }
    val animate = motionAllowed()
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var cardHeight by remember { mutableIntStateOf(0) }

    // Demo values: the real widgets move through their states while a step is showing.
    var riding by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(1) }
    LaunchedEffect(index, animate) {
        riding = false
        mode = 1
        gauge.setSpeed(0f, -1)
        if (!animate) return@LaunchedEffect
        when (step.spots.first()) {
            TutorialSpot.Slider -> while (true) { delay(1600); riding = true; delay(2600); riding = false }
            TutorialSpot.Adaptive -> {
                val route = listOf(0f, 24f, 42f, 56f, 30f, 12f)
                while (true) for (v in route) { gauge.setSpeed(v, SystemClock.elapsedRealtime()); delay(1100) }
            }
            TutorialSpot.Earbuds -> while (true) { delay(1700); mode = 2; delay(1700); mode = 0; delay(1700); mode = 1 }
            else -> Unit
        }
    }
    val sample = remember(riding, mode) {
        DashboardUi(
            riding = riding, rideStatus = if (riding) "Riding" else "",
            clock = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date()),
            adaptive = true, budsConnected = true, earbudsColorOn = true, autoOn = true,
            budsText = "realme Buds T200", confirmedIndex = mode, volume = "Media volume: 35%", fuel = sampleFuel,
        )
    }

    // The highlighted region, in this overlay's own coordinates, with a little breathing room. It is
    // read live, so while the screen scrolls the ring stays glued to the part it points at.
    val target: Rect? = step.spots.mapNotNull { spots.bounds[it] }.takeIf { it.isNotEmpty() && area.width > 0 }?.let { parts ->
        val pad = with(density) { 8.dp.toPx() }
        val edge = with(density) { 3.dp.toPx() }
        Rect(
            maxOf(edge, parts.minOf { it.left } - origin.x - pad),
            maxOf(edge, parts.minOf { it.top } - origin.y - pad),
            minOf(area.width - edge, parts.maxOf { it.right } - origin.x + pad),
            minOf(area.height - edge, parts.maxOf { it.bottom } - origin.y + pad),
        )
    }

    // The card sits at the bottom, except on the last step whose target is the tab bar.
    val cardOnTop = step.spots.first() == TutorialSpot.Tabs

    // Each step first dims the whole screen, scrolls the real screen just far enough that the part is
    // clear of the card, and only then lets the ring in. Nothing travels across the screen, so the ring
    // can never cut a widget in half while it moves.
    val latestTarget by androidx.compose.runtime.rememberUpdatedState(target)
    val latestCard by androidx.compose.runtime.rememberUpdatedState(cardHeight)
    val ready = target != null && cardHeight > 0
    var revealed by remember { mutableStateOf(false) }
    LaunchedEffect(index, ready) {
        revealed = false
        if (!ready) return@LaunchedEffect
        val slide = tween<Float>(if (animate) 340 else 0, easing = FastOutSlowInEasing)
        if (cardOnTop) {
            if (scroll.value != 0) scroll.animateScrollTo(0, slide)
        } else {
            repeat(3) {
                val spot = latestTarget ?: return@LaunchedEffect
                val margin = with(density) { 20.dp.toPx() }
                val pad = with(density) { 8.dp.toPx() }
                val limit = area.height - latestCard - with(density) { 12.dp.toPx() } - margin
                val top = spot.top + pad
                val bottom = spot.bottom - pad
                val delta = when {
                    bottom > limit -> minOf(bottom - limit, top - margin)
                    top < margin -> top - margin
                    else -> 0f
                }
                val want = (scroll.value + delta).toInt().coerceIn(0, scroll.maxValue)
                if (Math.abs(delta) < 4f || want == scroll.value) return@repeat
                scroll.animateScrollTo(want, slide)
                delay(60)
            }
        }
        delay(if (animate) 80 else 0)
        revealed = true
    }
    val lit by animateFloatAsState(if (revealed) 1f else 0f, tween(if (animate) 260 else 0, easing = FastOutSlowInEasing), label = "lit")

    val pulse = if (animate) {
        rememberInfiniteTransition(label = "tutorial").animateFloat(
            .45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ring",
        ).value
    } else 1f

    BackHandler { if (index > 0) index-- else onFinish() }

    Box(
        modifier
            .fillMaxSize()
            .background(RideColors.Back)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout))
            .onGloballyPositioned { origin = it.positionInRoot(); area = it.size }
            .testTag("tutorial"),
    ) {
        // The real home screen with sample values. Hidden from accessibility; the card carries the words.
        Column(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            Box(Modifier.weight(1f)) {
                Dashboard(sample, gauge, sampleMusic, { 64_000L }, noActions, scroll = scroll, spots = spots, bottomSpace = 330.dp)
            }
            TabBar(false, spots.modifier(TutorialSpot.Tabs)) {}
        }
        // Dim everything except the highlighted part, and ring it.
        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
                },
        ) {
            drawRect(RideColors.TutorialScrim)
            val spot = target
            if (spot != null && lit > 0f) {
                // The opening eases in from slightly larger, like a lens closing on the part.
                val shown = spot.inflate((1f - lit) * 18.dp.toPx())
                val corner = CornerRadius(16.dp.toPx())
                drawRoundRect(Color.Black.copy(alpha = lit), shown.topLeft, Size(shown.width, shown.height), corner, blendMode = BlendMode.DstOut)
                drawRoundRect(RideColors.Mint.copy(alpha = pulse * lit), shown.topLeft, Size(shown.width, shown.height), corner, style = Stroke(2.5.dp.toPx()))
            }
        }
        // The explanation.
        Column(
            Modifier
                .align(if (cardOnTop) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(12.dp)
                .fillMaxWidth()
                .onGloballyPositioned { cardHeight = it.size.height }
                .background(RideColors.SheetPanel, RoundedCornerShape(18.dp))
                .border(1.dp, RideColors.Mint, RoundedCornerShape(18.dp))
                .padding(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Step ${index + 1} of ${steps.size}", Modifier.weight(1f), style = RideText.body(13, RideColors.Muted))
                Box(Modifier.width(96.dp)) { RideButton("Skip", Modifier, onClick = onFinish) }
            }
            BasicText(step.title, Modifier.padding(top = 6.dp).semantics { heading() }, style = RideText.body(22, bold = true))
            BasicText(step.body, Modifier.padding(top = 6.dp), style = RideText.body(15, RideColors.Ink))
            Row(Modifier.padding(top = 12.dp).align(Alignment.CenterHorizontally), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in steps.indices) {
                    Box(Modifier.size(if (i == index) 10.dp else 8.dp).background(if (i == index) RideColors.Mint else RideColors.Line, CircleShape))
                }
            }
            Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { RideButton("Back", enabled = index > 0) { index-- } }
                Box(Modifier.weight(1f)) {
                    RideButton(if (index == steps.lastIndex) "Get started" else "Next", Modifier.testTag("tutorial_next"), primary = true) {
                        if (index == steps.lastIndex) onFinish() else index++
                    }
                }
            }
        }
    }
}
