package com.example.rideassistant.ui.components

import android.graphics.Paint
import android.graphics.Path
import android.graphics.Picture
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.animation.AccelerateDecelerateInterpolator
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.rideassistant.domain.DialRange
import com.example.rideassistant.domain.GaugeMotionModel
import com.example.rideassistant.domain.MotionTrail
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.motionAllowed
import kotlinx.coroutines.channels.Channel

private const val START = 145f
private const val SWEEP = 250f
private const val MORPH_MS = 460L

private val CYAN = RideColors.Cyan.toArgb()
private val AMBER = RideColors.Amber.toArgb()
private val CORAL = RideColors.Coral.toArgb()
private val INK = RideColors.OffWhite100.toArgb()
private val ECO = RideColors.EcoGreen.toArgb()

/**
 * The gauge's whole state. Per-frame values live in plain fields; the single [frame] counter is
 * the only snapshot state, and only the draw phase reads it, so a frame redraws the Canvas and
 * never recomposes anything.
 */
@Stable
class GaugeState(range: Int = DialRange.LOW) {
    private val model = GaugeMotionModel()
    private val needleTrail = MotionTrail()
    private val scaleTrail = MotionTrail()
    private val wakeups = Channel<Unit>(Channel.CONFLATED)

    internal val frame = mutableLongStateOf(0L)

    /** The dial's maximum. Reading it in composition re-records the face; it changes rarely. */
    var max by mutableStateOf(range)
        private set

    /** The announced reading, "Speedometer, N kilometers per hour". */
    var description by mutableStateOf("Speedometer, 0 kilometers per hour")
        private set

    internal var needleScale = range.toFloat()
    private var morphFrom = range.toFloat()
    private var morphStart = -1L
    internal var trailActive = false

    internal val displayed: Float get() = model.displayed
    internal val displayedDigits: Float get() = model.displayedDigits
    internal val morphing: Boolean get() = morphStart >= 0
    internal fun scaleTrail(position: Float, nanos: Long) = scaleTrail.sample(position, nanos, 4f)
    internal fun needleTrail(position: Float, nanos: Long) = needleTrail.sample(position, nanos, 11f)

    private val needsFrames: Boolean get() = model.tracking || model.sweeping || morphing || trailActive

    /** A new reading. A negative [fixTimeMs] means there is no ride or no fix. */
    fun setSpeed(value: Float, fixTimeMs: Long) {
        val now = SystemClock.elapsedRealtime()
        if (fixTimeMs < 0) {
            val hadReading = model.speed != 0f || model.displayed != 0f
            model.setSpeed(0f, -1, now, motionAllowed())
            if (hadReading && !model.sweeping) {
                needleTrail.reset()
                description = "Speedometer, 0 kilometers per hour"
                frame.longValue++
            }
            return
        }
        model.setSpeed(value, fixTimeMs, now, motionAllowed())
        description = "Speedometer, ${Math.round(model.speed)} kilometers per hour"
        if (!motionAllowed()) frame.longValue++
        wake()
    }

    fun setRange(next: Int) {
        if (next == max) return
        max = next
        if (!motionAllowed()) {
            needleScale = next.toFloat()
            frame.longValue++
            return
        }
        morphFrom = needleScale
        morphStart = SystemClock.elapsedRealtime()
        wake()
    }

    fun sweep() {
        needleTrail.reset()
        model.sweep(max.toFloat(), SystemClock.elapsedRealtime(), motionAllowed())
        frame.longValue++
        wake()
    }

    internal fun wake() {
        wakeups.trySend(Unit)
    }

    /** Runs while the composable is in the tree. Sleeps, with no frame callbacks, when idle. */
    internal suspend fun run(awaitFrame: suspend (() -> Unit) -> Unit) {
        for (ignored in wakeups) {
            while (needsFrames) {
                awaitFrame {
                    val now = SystemClock.elapsedRealtime()
                    advanceMorph(now)
                    model.frame(now, motionAllowed())
                    frame.longValue++
                }
            }
        }
    }

    private fun advanceMorph(now: Long) {
        if (morphStart < 0) return
        val t = ((now - morphStart) / MORPH_MS.toFloat()).coerceIn(0f, 1f)
        needleScale = morphFrom + (max - morphFrom) * EASE.getInterpolation(t)
        if (t >= 1f) {
            morphStart = -1
            needleScale = max.toFloat()
        }
    }

    internal fun reset() {
        needleTrail.reset()
        scaleTrail.reset()
    }

    private companion object {
        val EASE = AccelerateDecelerateInterpolator()
    }
}

/** Everything the draw code reuses, so a frame allocates nothing. */
private class GaugePaints {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val arc = RectF(28f, 28f, 272f, 272f)
    val innerArc = RectF(48f, 48f, 252f, 252f)
    val digits: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    val mono: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val bezel = Path()
    val housing = Picture()
    val face = Picture()
    val digitBuffer = CharArray(4)

    init {
        drawHousing(housing.beginRecording(300, 300))
        housing.endRecording()
    }

    fun record(max: Int) {
        drawFace(face.beginRecording(300, 300), max.toFloat(), max.toFloat())
        face.endRecording()
    }

    private fun x(angle: Double, radius: Float) = 150f + Math.cos(angle).toFloat() * radius
    private fun y(angle: Double, radius: Float) = 150f + Math.sin(angle).toFloat() * radius

    fun ray(canvas: android.graphics.Canvas, angle: Double, inner: Float, outer: Float) {
        canvas.drawLine(x(angle, inner), y(angle, inner), x(angle, outer), y(angle, outer), paint)
    }

    private fun text(canvas: android.graphics.Canvas, value: String, x: Float, y: Float, size: Float, color: Int) {
        paint.typeface = mono
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = size
        paint.color = color
        canvas.drawText(value, x, y, paint)
    }

    private fun drawHousing(canvas: android.graphics.Canvas) {
        bezel.moveTo(118f, 5f)
        bezel.quadTo(150f, 1f, 182f, 5f)
        bezel.lineTo(234f, 20f)
        bezel.quadTo(255f, 24f, 265f, 45f)
        bezel.lineTo(288f, 101f)
        bezel.quadTo(303f, 150f, 288f, 199f)
        bezel.lineTo(265f, 255f)
        bezel.quadTo(255f, 276f, 234f, 280f)
        bezel.lineTo(182f, 295f)
        bezel.quadTo(150f, 299f, 118f, 295f)
        bezel.lineTo(66f, 280f)
        bezel.quadTo(45f, 276f, 35f, 255f)
        bezel.lineTo(12f, 199f)
        bezel.quadTo(-3f, 150f, 12f, 101f)
        bezel.lineTo(35f, 45f)
        bezel.quadTo(45f, 24f, 66f, 20f)
        bezel.close()
        paint.style = Paint.Style.FILL
        paint.color = RideColors.Bezel.toArgb() // solid: this was a three-stop ramp
        canvas.drawPath(bezel, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = RideColors.BezelOutline.toArgb()
        canvas.drawPath(bezel, paint)
        paint.strokeWidth = 1.15f
        paint.color = RideColors.BezelRing.toArgb()
        canvas.drawCircle(150f, 150f, 134f, paint)
        paint.style = Paint.Style.FILL
        paint.color = RideColors.GaugeFace.toArgb()
        canvas.drawCircle(150f, 150f, 131f, paint)
        for (cx in floatArrayOf(47f, 253f)) {
            for (cy in floatArrayOf(42f, 258f)) {
                paint.color = RideColors.ScrewBase.toArgb()
                canvas.drawCircle(cx, cy, 6f, paint)
                paint.color = RideColors.ScrewHead.toArgb()
                canvas.drawCircle(cx, cy - .6f, 3.8f, paint)
                paint.color = RideColors.ScrewSlot.toArgb()
                paint.strokeWidth = 1.4f
                canvas.drawLine(cx - 2.3f, cy + 1, cx + 2.2f, cy - 2.3f, paint)
            }
        }
    }

    fun drawFace(canvas: android.graphics.Canvas, scale: Float, trailingScale: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 9f
        paint.color = RideColors.DialTrack.toArgb()
        canvas.drawArc(innerArc, START, SWEEP, false, paint)
        paint.strokeWidth = 7f
        paint.color = CYAN
        canvas.drawArc(arc, START, SWEEP, false, paint)
        val orange = orangeStart(scale)
        val red = redStart(scale)
        val wide = Math.min(1f, (scale - DialRange.LOW) / (DialRange.MID - DialRange.LOW))
        if (wide > 0) {
            paint.strokeWidth = 3f
            paint.color = withOpacity(ECO, wide)
            canvas.drawArc(innerArc, angle(30f, scale), SWEEP * 20 / scale, false, paint)
            paint.strokeWidth = 7f
        }
        paint.color = AMBER
        canvas.drawArc(arc, angle(orange, scale), SWEEP * (red - orange) / scale, false, paint)
        paint.color = CORAL
        canvas.drawArc(arc, angle(red, scale), SWEEP * (scale - red) / scale, false, paint)
        paint.style = Paint.Style.FILL
        val high = Math.max(0f, (scale - DialRange.MID) / (DialRange.HIGH - DialRange.MID))
        var mark = 0
        while (mark <= scale) {
            val labelOpacity = if (mark % 20 == 0) 1f else if (mark % 10 == 0) 1 - high else 0f
            var edge = if (mark <= DialRange.LOW) 1f else Math.min(1f, (scale - mark) / 8)
            if (scale == DialRange.MID.toFloat() || scale == DialRange.HIGH.toFloat()) edge = 1f
            val degrees = angle(mark.toFloat(), scale)
            val radians = Math.toRadians(degrees.toDouble())
            val tickColor = if (mark >= red) CORAL else if (mark >= orange) AMBER
            else if (labelOpacity > 0) CYAN else RideColors.TickDim.toArgb()
            paint.strokeWidth = 1 + 1.5f * labelOpacity
            val trailing = angle(mark.toFloat(), trailingScale)
            if (Math.abs(degrees - trailing) > 0.65f) {
                paint.color = withOpacity(tickColor, 0.13f * edge)
                ray(canvas, Math.toRadians((degrees + (trailing - degrees) * 0.55f).toDouble()), 113 - 9 * labelOpacity, 121f)
            }
            paint.color = withOpacity(tickColor, edge)
            ray(canvas, radians, 113 - 9 * labelOpacity, 121f)
            if (labelOpacity * edge > 0) {
                text(canvas, mark.toString(), x(radians, 91f), y(radians, 91f) + 4, 13f, withOpacity(INK, labelOpacity * edge))
            }
            mark += 5
        }
        text(canvas, "km/h", 150f, 244f, 15f, CYAN)
        if (wide > 0) text(canvas, "ECO 30–50", 150f, 266f, 11f, withOpacity(ECO, wide))
    }

    companion object {
        fun orangeStart(scale: Float) =
            if (scale <= DialRange.MID) 30 + (scale - DialRange.LOW) * 25 / 30 else 55 + (scale - DialRange.MID) * 20 / 30

        fun redStart(scale: Float) =
            if (scale <= DialRange.MID) 45 + (scale - DialRange.LOW) * 25 / 30 else 70 + (scale - DialRange.MID) * 25 / 30

        fun angle(value: Float, scale: Float) = START + SWEEP * value / scale
        fun withOpacity(color: Int, opacity: Float) = (color and 0x00ffffff) or (Math.round(opacity * 255) shl 24)
    }
}

/** The speedometer. See [GaugeState] for how it stays out of recomposition. */
@Composable
fun SpeedGauge(state: GaugeState, modifier: Modifier = Modifier) {
    val paints = remember { GaugePaints() }
    // The face is re-recorded only when the range changes, not on a frame.
    remember(state.max) { paints.record(state.max); state.max }
    LaunchedEffect(state) {
        state.run { block -> androidx.compose.runtime.withFrameNanos { block() } }
    }
    androidx.compose.runtime.DisposableEffect(state) { onDispose { state.reset() } }
    Canvas(modifier.semantics { contentDescription = state.description }) {
        state.frame.longValue // the draw phase is the only reader of the frame counter
        drawIntoCanvas { composeCanvas ->
            val canvas = composeCanvas.nativeCanvas
            val p = paints.paint
            val side = Math.min(size.width, size.height)
            canvas.save()
            canvas.translate((size.width - side) / 2, (size.height - side) / 2)
            canvas.scale(side / 300, side / 300)
            canvas.drawPicture(paints.housing)
            val now = System.nanoTime()
            val animate = motionAllowed()
            val scale = state.needleScale
            val red = GaugePaints.redStart(scale)
            if (state.morphing) {
                val wake = if (animate) state.scaleTrail(scale, now) else 0f
                paints.drawFace(canvas, scale, scale - wake)
            } else {
                canvas.drawPicture(paints.face)
            }
            p.style = Paint.Style.FILL
            val orange = GaugePaints.orangeStart(scale)
            val shown = state.displayed
            val needleColor = if (shown >= red) CORAL else if (shown >= orange) AMBER else CYAN
            p.strokeWidth = 3f
            val degrees = START + SWEEP * Math.min(1f, shown / scale)
            val radians = Math.toRadians(degrees.toDouble())
            val trail = if (animate) state.needleTrail(degrees, now) else 0f
            if (shown > 0) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.5f
                p.color = GaugePaints.withOpacity(needleColor, 0.7f)
                canvas.drawArc(paints.innerArc, START, SWEEP * Math.min(1f, shown / scale), false, p)
                p.style = Paint.Style.FILL
            }
            val moving = Math.abs(trail) > 0.32f
            if (moving) {
                for (sample in 4 downTo 1) {
                    p.color = GaugePaints.withOpacity(needleColor, 0.23f - sample * 0.04f)
                    p.strokeWidth = 2.8f - sample * 0.24f
                    paints.ray(canvas, Math.toRadians((degrees - trail * sample / 4).toDouble()), 14f, 116f)
                }
            }
            p.color = INK
            p.strokeWidth = 3f
            paints.ray(canvas, radians, 0f, 118f)
            // The needle hub: a solid off-white disc with a hairline edge (was a steel ramp).
            p.style = Paint.Style.FILL
            p.color = RideColors.OffWhite200.toArgb()
            canvas.drawCircle(150f, 150f, 12f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.2f
            p.color = RideColors.OffWhite400.toArgb()
            canvas.drawCircle(150f, 150f, 12f, p)
            p.style = Paint.Style.FILL
            p.typeface = paints.digits
            p.textAlign = Paint.Align.CENTER
            p.textSize = 56f
            p.color = INK
            val digits = paints.digitBuffer
            var value = Math.round(state.displayedDigits)
            var length = 0
            if (value == 0) digits[length++] = '0'
            while (value > 0 && length < 4) { digits[length++] = '0' + value % 10; value /= 10 }
            digits.reverse(0, length)
            canvas.drawText(digits, 0, length, 150f, 218f, p)
            canvas.restore()
            state.trailActive = moving
        }
    }
}

private fun CharArray.reverse(from: Int, to: Int) {
    var i = from
    var j = to - 1
    while (i < j) { val t = this[i]; this[i] = this[j]; this[j] = t; i++; j-- }
}
