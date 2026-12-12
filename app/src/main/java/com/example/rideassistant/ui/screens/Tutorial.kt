package com.example.rideassistant.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.rideassistant.ui.components.RideButton
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed

private class Step(val title: String, val body: String, val scene: DrawScope.(Float) -> Unit)

private val steps = listOf(
    Step(
        "Slide to start a ride",
        "On the Ride tab, drag the slider to the right. Ride Assistant starts tracking your speed and distance. " +
            "Drag it back to the left, or slide again, to end the ride.",
        { t ->
            val w = size.width; val h = size.height
            val trackW = w * .7f; val x0 = (w - trackW) / 2; val cy = h / 2
            drawRoundRect(RideColors.TrackShade, Offset(x0, cy - 22.dp.toPx()), Size(trackW, 44.dp.toPx()), CornerRadius(22.dp.toPx()))
            val travel = ease(t)
            val tx = x0 + 22.dp.toPx() + (trackW - 44.dp.toPx()) * travel
            drawCircle(RideColors.OffWhite200, 18.dp.toPx(), Offset(tx, cy))
            drawCircle(RideColors.OffWhite300, 11.dp.toPx(), Offset(tx, cy))
            drawRoundRect(RideColors.Mint, Offset(x0, cy - 3.dp.toPx()), Size((tx - x0).coerceAtLeast(0f), 6.dp.toPx()), CornerRadius(3.dp.toPx()), alpha = .8f)
        },
    ),
    Step(
        "Read the speed dial",
        "The big dial shows your speed. With Adaptive on, the dial starts at 0–60 and widens to 90 or 120 when you ride faster. " +
            "Tap Adaptive at the top to keep it fixed at 0–120.",
        { t ->
            val c = Offset(size.width / 2, size.height * .62f)
            val r = size.height * .5f
            drawArc(RideColors.DialTrack, 150f, 240f, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), style = Stroke(10.dp.toPx()))
            val sweep = 240f * ease(t)
            drawArc(RideColors.Cyan, 150f, sweep, false, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r), alpha = .7f, style = Stroke(10.dp.toPx()))
            val a = Math.toRadians((150 + sweep).toDouble())
            drawLine(RideColors.OffWhite100, c, Offset(c.x + (r * .85f * Math.cos(a)).toFloat(), c.y + (r * .85f * Math.sin(a)).toFloat()), 4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            drawCircle(RideColors.OffWhite200, 9.dp.toPx(), c)
        },
    ),
    Step(
        "Watch your petrol",
        "The petrol panel shows the litres left, the kilometres you can still ride and a tank bar. " +
            "The red mark is your reminder level. When the bar turns red, it is time to refill.",
        { t ->
            val w = size.width; val h = size.height
            val barW = w * .78f; val x0 = (w - barW) / 2; val cy = h / 2
            val cells = 12; val gap = 3.dp.toPx(); val cw = (barW - gap * (cells - 1)) / cells
            val level = 1f - .8f * ease(t)
            for (i in 0 until cells) {
                val x = x0 + i * (cw + gap)
                drawRoundRect(RideColors.TankCell, Offset(x, cy - 16.dp.toPx()), Size(cw, 32.dp.toPx()), CornerRadius(3.dp.toPx()))
                if (i < cells * level) drawRoundRect(if (level < .3f) RideColors.SheetCoral else RideColors.Cyan, Offset(x, cy - 16.dp.toPx()), Size(cw, 32.dp.toPx()), CornerRadius(3.dp.toPx()))
            }
            drawRoundRect(RideColors.SheetCoral, Offset(x0 + barW * .2f, cy + 4.dp.toPx()), Size(2.dp.toPx(), 12.dp.toPx()), CornerRadius(1.dp.toPx()))
        },
    ),
    Step(
        "Log a refill",
        "After filling up, tap Log refill. Choose Amount (₹) and type what you paid, or choose Litres and type what the pump showed. " +
            "The sheet shows the litres added before you save.",
        { t ->
            val w = size.width; val h = size.height
            val choiceW = w * .62f; val x0 = (w - choiceW) / 2; val cy = h * .4f
            val which = if (t < .5f) 0 else 1
            for (i in 0..1) {
                val on = i == which
                drawRoundRect(if (on) RideColors.ChoiceOn else RideColors.Back, Offset(x0 + i * choiceW / 2, cy - 20.dp.toPx()), Size(choiceW / 2, 40.dp.toPx()), CornerRadius(20.dp.toPx()))
                drawRoundRect(if (on) RideColors.Cyan else RideColors.Line, Offset(x0 + i * choiceW / 2, cy - 20.dp.toPx()), Size(choiceW / 2, 40.dp.toPx()), CornerRadius(20.dp.toPx()), style = Stroke(1.dp.toPx()))
            }
            val fieldW = choiceW * (.35f + .5f * ((t * 2) % 1f))
            drawRoundRect(RideColors.TankCell, Offset(x0, cy + 36.dp.toPx()), Size(choiceW, 36.dp.toPx()), CornerRadius(8.dp.toPx()))
            drawRoundRect(RideColors.Mint, Offset(x0 + 8.dp.toPx(), cy + 52.dp.toPx()), Size(fieldW - 16.dp.toPx(), 4.dp.toPx()), CornerRadius(2.dp.toPx()))
        },
    ),
    Step(
        "Control your earbuds",
        "With realme Buds T200 connected, Ride Assistant switches between Noise Cancellation, Normal and Transparency as your speed changes. " +
            "Turn Auto off to choose a mode yourself.",
        { t ->
            val w = size.width; val h = size.height
            val segW = w * .78f; val x0 = (w - segW) / 2; val cy = h / 2
            drawRoundRect(RideColors.TankCell, Offset(x0, cy - 24.dp.toPx()), Size(segW, 48.dp.toPx()), CornerRadius(24.dp.toPx()))
            val slot = segW / 3
            val pos = ease(if (t < .5f) t * 2 else 2 - t * 2) * 2f
            drawRoundRect(RideColors.Mint, Offset(x0 + 4.dp.toPx() + pos * slot, cy - 20.dp.toPx()), Size(slot - 8.dp.toPx(), 40.dp.toPx()), CornerRadius(20.dp.toPx()), alpha = .85f)
        },
    ),
    Step(
        "Your rides and settings",
        "Open Ride Data to see every ride, and tap the eye to see its route and fuel. The gear at the top right opens Settings, " +
            "where you set tank capacity, mileage and price, with a How to use guide.",
        { t ->
            val c = Offset(size.width / 2, size.height / 2)
            val pulse = 1f + .12f * Math.sin(t * 2 * Math.PI).toFloat()
            drawCircle(RideColors.TankCell, 34.dp.toPx() * pulse, c)
            for (i in 0 until 8) {
                val a = Math.toRadians(i * 45.0)
                drawCircle(RideColors.OffWhite200, 6.dp.toPx(), Offset(c.x + (26.dp.toPx() * pulse * Math.cos(a)).toFloat(), c.y + (26.dp.toPx() * pulse * Math.sin(a)).toFloat()))
            }
            drawCircle(RideColors.Back, 12.dp.toPx(), c)
        },
    ),
)

private fun ease(t: Float): Float = t * t * (3 - 2 * t)

/**
 * The first-run walkthrough: six steps, each with a short looping animation. Reduced motion
 * shows the final frame of each loop instead.
 */
@Composable
fun Tutorial(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val step = steps[index]
    val progress = if (motionAllowed()) {
        rememberInfiniteTransition(label = "tutorial").animateFloat(
            0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "frame",
        ).value
    } else 1f
    Column(
        modifier.fillMaxSize().background(RideColors.Back).padding(20.dp).testTag("tutorial"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BasicText("Step ${index + 1} of ${steps.size}", Modifier.weight(1f), style = RideText.body(13, RideColors.Muted))
            Box(Modifier.width(120.dp)) { RideButton("Skip", Modifier, onClick = onFinish) }
        }
        Canvas(Modifier.padding(top = 24.dp).fillMaxWidth().height(220.dp).clearAndSetSemantics { }) { step.scene(this, progress) }
        BasicText(step.title, Modifier.padding(top = 24.dp).semantics { heading() }, style = RideText.body(26, bold = true).copy(textAlign = TextAlign.Center))
        BasicText(step.body, Modifier.padding(top = 12.dp), style = RideText.body(16, RideColors.Ink).copy(textAlign = TextAlign.Center))
        Box(Modifier.weight(1f))
        Row(Modifier.padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (i in steps.indices) {
                Box(Modifier.size(if (i == index) 10.dp else 8.dp).background(if (i == index) RideColors.Mint else RideColors.Line, androidx.compose.foundation.shape.CircleShape))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) { RideButton("Back", enabled = index > 0) { index-- } }
            Box(Modifier.weight(1f)) {
                RideButton(if (index == steps.lastIndex) "Get started" else "Next", Modifier.testTag("tutorial_next"), primary = true) {
                    if (index == steps.lastIndex) onFinish() else index++
                }
            }
        }
    }
}
