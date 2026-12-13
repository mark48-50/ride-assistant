package com.example.rideassistant.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.rideassistant.domain.GlassMotion
import com.example.rideassistant.domain.MotionTrail
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed
import kotlinx.coroutines.launch

/**
 * Flat glass drawing. A "pill" is one solid rounded bar. The depth the Java code made with a
 * vertical ramp now comes from stacking solid pills of different colours at slightly different
 * insets, so the shape reads the same without a gradient.
 */
internal class GlassWake {
    private val trail = MotionTrail()

    fun reset() = trail.reset()

    /** Stacked translucent solid pills behind [x]. Returns true while the trail is visible. */
    fun draw(scope: DrawScope, d: Float, x: Float, y: Float, halfWidth: Float, radius: Float, tint: Color): Boolean {
        val length = trail.sample(x, System.nanoTime(), 22f)
        if (Math.abs(length) < 0.7f) return false
        for (sample in 3 downTo 1) {
            val behind = x - length * sample / 3
            scope.pill(d, behind - halfWidth, y - radius, behind + halfWidth, y + radius, tint.copy(alpha = (22 - sample * 5) / 255f))
        }
        return true
    }
}

/** One solid pill, in dp-sized units scaled by [d] (the density). */
internal fun DrawScope.pill(d: Float, left: Float, top: Float, right: Float, bottom: Float, color: Color) {
    val height = (bottom - top) * d
    drawRoundRect(color, Offset(left * d, top * d), Size((right - left) * d, height), CornerRadius(height / 2))
}

internal fun DrawScope.glassTrack(d: Float, width: Float, top: Float, bottom: Float) {
    pill(d, 1f, top + 2, width - 1, bottom + 2, RideColors.TrackShade)
    pill(d, 2f, top, width - 2, bottom, RideColors.TrackMid)
    pill(d, 3.5f, top + 1.5f, width - 3.5f, bottom - 1.5f, RideColors.TrackCore)
}

internal fun DrawScope.glassThumb(d: Float, left: Float, top: Float, right: Float, bottom: Float) {
    pill(d, left, top, right, bottom, RideColors.OffWhite200)
    pill(d, left + 1.2f, top + 1.2f, right - 1.2f, bottom - 1.2f, RideColors.OffWhite300)
}

private val labelFont: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

private fun nativeText(scope: DrawScope, paint: Paint, text: String, x: Float, y: Float) {
    scope.drawIntoCanvas { it.nativeCanvas.drawText(text, x, y - (paint.ascent() + paint.descent()) / 2, paint) }
}

private const val INSET = 31f

/** Slide right to start a ride, slide left to end it. */
@Composable
fun RideSlider(riding: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var progress by remember { mutableFloatStateOf(if (riding) 1f else 0f) }
    var frame by remember { mutableLongStateOf(0L) }
    val wake = remember { GlassWake() }
    val spring = remember { Animatable(0f) }
    val label = if (riding) "Slide left to end" else "Slide right to start"
    val toggle by rememberUpdatedState(onToggle)
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = labelFont
            textAlign = Paint.Align.CENTER
            textSize = 16f
            strokeCap = Paint.Cap.ROUND
        }
    }

    suspend fun settle() {
        val start = progress
        val target = if (riding) 1f else 0f
        if (start == target || !motionAllowed()) {
            if (start != target) wake.reset()
            progress = target
            return
        }
        spring.snapTo(0f)
        spring.animateTo(1f, tween(270, easing = LinearEasing)) {
            progress = start + (target - start) * GlassMotion.settle(value)
        }
        progress = target
    }

    LaunchedEffect(riding) { settle() }

    var widthPx = 0
    Canvas(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Switch
                stateDescription = if (riding) "Riding" else "Stopped"
                onClick(label = if (riding) "End ride" else "Start ride") { toggle(); true }
            }
            .onKeyEvent { event ->
                val activate = event.key == Key.Enter || event.key == Key.Spacebar || event.key == Key.NumPadEnter ||
                    (riding && event.key == Key.DirectionLeft) || (!riding && event.key == Key.DirectionRight)
                if (activate && event.type == KeyEventType.KeyUp) { toggle(); true } else activate
            }
            .focusable()
            .pointerInput(riding) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val span = Math.max(1f, widthPx / density - 2 * INSET)
                    if (Math.abs(down.position.x - (INSET + span * progress) * density) > 35 * density) return@awaitEachGesture
                    val begin = progress
                    val x0 = down.position.x
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    var committed = false
                    if (slop != null) {
                        var fired = false
                        horizontalDrag(slop.id) { change ->
                            progress = (begin + (change.position.x - x0) / (span * density)).coerceIn(0f, 1f)
                            val reached = if (riding) progress <= 0.14f else progress >= 0.86f
                            if (reached && !fired) { fired = true; haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick) }
                            if (!reached) fired = false
                            change.consume()
                        }
                        committed = if (riding) progress <= 0.14f else progress >= 0.86f
                    }
                    if (committed) {
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                        toggle()
                    }
                    scope.launch { settle() }
                }
            },
    ) {
        frame // read so a wake redraw is scheduled below
        widthPx = size.width.toInt()
        val d = density
        val width = size.width / d
        val y = size.height / d / 2
        val span = Math.max(1f, width - 2 * INSET)
        val clamped = progress.coerceIn(0f, 1f)
        val x = INSET + span * progress.coerceIn(-0.017f, 1.017f)
        val travel = if (riding) 1 - clamped else clamped
        val puck = 21 + Math.sin(Math.PI * clamped).toFloat() * 5.8f
        val ending = riding && travel > .55f
        val light = if (ending) RideColors.SliderEnd else RideColors.SliderStart
        val tint = if (ending) RideColors.SheetCoral else RideColors.GlassWake
        glassTrack(d, width, y - 24, y + 24)
        pill(d, 3.5f, y - 22.5f, width - 3.5f, y + 22.5f, if (ending) RideColors.SliderTrackEnd else RideColors.SliderTrackStart)
        val trailAlpha = Math.min(215, Math.round(650 * travel)) / 255f
        val clipLeft = if (riding) (x - 4) * d else 0f
        val clipRight = if (riding) size.width else (x + 4) * d
        clipRect(clipLeft, (y - 24) * d, clipRight, (y + 24) * d) {
            pill(d, 3.5f, y - 22.5f, width - 3.5f, y + 22.5f, light.copy(alpha = trailAlpha))
        }
        paint.color = RideColors.OffWhite200.toArgb()
        paint.alpha = Math.round(255 * (1 - travel))
        paint.textSize = 16f * d
        nativeText(this, paint, label, size.width / 2, y * d)
        if (motionAllowed() && wake.draw(this, d, x, y, puck, puck, tint)) frame++
        pill(d, x - puck, y - puck, x + puck, y + puck, RideColors.OffWhite200)
        pill(d, x - puck + 1.5f, y - puck + 1.5f, x + puck - 1.5f, y + puck + 0f - 1.5f, light)
        val chevron = if (ending) RideColors.OffWhite100 else RideColors.OnMint
        val dir = if (riding) -1f else 1f
        val stroke = Stroke(width = 2.5f * d, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(chevron, Offset((x - dir * 3) * d, (y - 6) * d), Offset((x + dir * 3) * d, y * d), stroke.width, stroke.cap)
        drawLine(chevron, Offset((x + dir * 3) * d, y * d), Offset((x - dir * 3) * d, (y + 6) * d), stroke.width, stroke.cap)
    }
}

/** Two-label glass switch. [on] puts the thumb on the left, as the Java switch did. */
@Composable
fun GlassSwitch(
    on: Boolean,
    onLabel: String,
    offLabel: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var position by remember { mutableFloatStateOf(if (on) 0f else 1f) }
    var stretch by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableLongStateOf(0L) }
    val wake = remember { GlassWake() }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = labelFont
            textAlign = Paint.Align.CENTER
            color = RideColors.OffWhite200.toArgb()
        }
    }
    val progress = remember { Animatable(0f) }
    var first by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(on) {
        val destination = if (on) 0f else 1f
        if (first.not() || !motionAllowed()) {
            first = true
            wake.reset()
            position = destination
            stretch = 0f
            return@LaunchedEffect
        }
        val start = position
        val distance = destination - start
        val initialStretch = stretch
        progress.snapTo(0f)
        progress.animateTo(1f, tween(230, easing = LinearEasing)) {
            val time = value
            position = start + distance * GlassMotion.settle(time)
            val motion = Math.abs(distance) * (Math.abs(Math.sin((11 * time).toDouble())) * Math.exp((-4 * time).toDouble())).toFloat()
            val remaining = 1 - time
            stretch = Math.max(motion, initialStretch * remaining * remaining * remaining)
        }
        position = destination
        stretch = 0f
    }
    Canvas(
        modifier
            .width(98.dp)
            .height(48.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .semantics(mergeDescendants = true) {
                contentDescription = "$description, ${if (on) onLabel else offLabel}"
                role = Role.Switch
                stateDescription = if (on) onLabel else offLabel
            }
            .then(if (enabled) Modifier.clickable(role = Role.Switch, onClick = onClick) else Modifier),
    ) {
        frame
        val d = density
        val w = size.width / d
        val h = size.height / d
        val top = (h - 37) / 2
        val bottom = top + 37
        glassTrack(d, w, top, bottom)
        val x = 21 + (w - 42) * position
        val centerY = h / 2
        paint.textSize = 12f * d
        clipRect(0f, top * d, x * d, bottom * d) { nativeText(this, paint, offLabel, 42 * d, centerY * d) }
        clipRect(x * d, top * d, size.width, bottom * d) { nativeText(this, paint, onLabel, (w - 42) * d, centerY * d) }
        val edge = 14 + stretch * 10
        val radius = 14 - stretch * 2.5f
        if (motionAllowed() && wake.draw(this, d, x, centerY, edge, radius, RideColors.GlassWake)) frame++
        glassThumb(d, x - edge, centerY - radius, x + edge, centerY + radius)
        drawOval(
            RideColors.GlassDot,
            Offset((x - 3.2f - stretch) * d, (centerY - 3.2f) * d),
            Size((6.4f + 2 * stretch) * d, 6.4f * d),
        )
    }
}

/**
 * Three segments with a sliding glass thumb behind the selected one. [selected] and [pending]
 * are segment indexes, or -1 for none. [pulse] is 0 to 1 and drives the pending outline.
 */
@Composable
fun BudsModeSelector(
    labels: List<String>,
    selected: Int,
    pending: Int,
    pulse: Float,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String = "Earbud mode",
) {
    val density = LocalDensity.current.density
    var position by remember { mutableFloatStateOf(selected.toFloat()) }
    var stretch by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableLongStateOf(0L) }
    val wake = remember { GlassWake() }
    val progress = remember { Animatable(0f) }
    var previous by remember { mutableFloatStateOf(selected.toFloat()) }
    LaunchedEffect(selected) {
        val old = previous
        previous = selected.toFloat()
        if (selected < 0 || old < 0 || !motionAllowed()) {
            wake.reset()
            position = selected.toFloat()
            stretch = 0f
            return@LaunchedEffect
        }
        val start = position
        val initial = stretch
        progress.snapTo(0f)
        progress.animateTo(1f, tween(520, easing = LinearEasing)) {
            val time = value
            position = start + (selected - start) * GlassMotion.settle(time)
            val motion = (Math.abs(Math.sin((11 * time).toDouble())) * Math.exp((-4 * time).toDouble())).toFloat()
            stretch = Math.max(motion, initial * (1 - time))
        }
        position = selected.toFloat()
        stretch = 0f
    }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Box(modifier.fillMaxWidth().height(50.dp).alpha(if (enabled) 1f else 0.35f)) {
        Canvas(Modifier.fillMaxSize().semantics { this.contentDescription = contentDescription }) {
            frame
            val d = density
            val width = size.width / d
            val centerY = size.height / (2 * d)
            val segment = width / labels.size
            glassTrack(d, width, centerY - 22, centerY + 22)
            // Every segment is drawn as its own outlined button so the three choices read as buttons;
            // the selected one is then covered by the solid off-white thumb.
            for (i in labels.indices) {
                if (i == selected) continue
                val left = (segment * i + 5) * d
                val top = (centerY - 18) * d
                val buttonSize = Size((segment - 10) * d, 36 * d)
                drawRoundRect(RideColors.Panel, Offset(left, top), buttonSize, CornerRadius(18 * d))
                drawRoundRect(RideColors.Mint.copy(alpha = if (i == pending) 0f else .55f), Offset(left, top), buttonSize, CornerRadius(18 * d), Stroke(1.2f * d))
            }
            if (selected >= 0) {
                val x = segment * (position + 0.5f)
                val edge = Math.min(segment / 2 - 4 + 9 * stretch, Math.min(x, width - x) - 4)
                val radius = 18 - stretch * 2.5f
                if (motionAllowed() && wake.draw(this, d, x, centerY, edge, radius, RideColors.GlassWake)) frame++
                glassThumb(d, x - edge, centerY - radius, x + edge, centerY + radius)
            }
            if (pending >= 0) {
                drawRoundRect(
                    RideColors.Cyan.copy(alpha = (80 + Math.round(175 * pulse)) / 255f),
                    Offset((segment * pending + 4) * d, (centerY - 18) * d),
                    Size((segment - 8) * d, 36 * d),
                    CornerRadius(18 * d),
                    Stroke(1.5f * d),
                )
            }
        }
        Row(Modifier.fillMaxSize()) {
            labels.forEachIndexed { index, text ->
                val active = index == selected
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(if (enabled) Modifier.clickable(role = Role.RadioButton) { onSelect(index) } else Modifier)
                        .semantics { stateDescription = if (active) "Selected" else "" },
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text,
                        // Dark text on the off-white thumb; light text on the dark buttons.
                        style = RideText.body(14, if (active) RideColors.OnMint else if (index == pending) RideColors.Mint else RideColors.Ink, bold = true),
                    )
                }
            }
        }
    }
}
