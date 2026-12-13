package com.example.rideassistant.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.example.rideassistant.ui.components.BudsModeSelector
import com.example.rideassistant.ui.components.GaugeState
import com.example.rideassistant.ui.components.GlassSwitch
import com.example.rideassistant.ui.components.RideSlider
import com.example.rideassistant.ui.components.SpeedGauge
import com.example.rideassistant.ui.components.glassThumb
import com.example.rideassistant.ui.components.glassTrack
import com.example.rideassistant.ui.theme.RideColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.math.abs

/**
 * Phase 5, no gradients: samples interior points of the slider track and thumb, the switch, the
 * gauge bezel and the needle hub, and asserts each region is one colour within 2 per channel.
 * A second check scans rows of the whole controls for any smooth ramp, which a fake gradient
 * (stacked translucent layers, noise-free ramps) would produce.
 */
class FlatColorTest {
    @get:Rule val rule = createComposeRule()

    private fun argb(color: Color) = color.toArgb()

    private fun assertFlat(name: String, image: ImageBitmap, points: List<Pair<Float, Float>>, expected: Color) {
        val map = image.toPixelMap()
        val want = argb(expected)
        for ((fx, fy) in points) {
            val x = (fx * (image.width - 1)).toInt()
            val y = (fy * (image.height - 1)).toInt()
            val got = map[x, y].toArgb()
            for (shift in intArrayOf(16, 8, 0)) {
                val d = abs(((got shr shift) and 255) - ((want shr shift) and 255))
                assertTrue("$name at ($x,$y) is ${Integer.toHexString(got)}, want ${Integer.toHexString(want)}", d <= 2)
            }
        }
    }

    /** A smooth ramp: a run of at least 12 pixels, each within 3 per channel of the last, drifting 6 or more overall. */
    private fun findRamp(image: ImageBitmap, row: Int): String? {
        val map = image.toPixelMap()
        var start = 0
        var changes = 0
        for (x in 1 until image.width) {
            val a = map[x - 1, row].toArgb()
            val b = map[x, row].toArgb()
            val step = intArrayOf(16, 8, 0).maxOf { abs(((a shr it) and 255) - ((b shr it) and 255)) }
            if (step in 1..3) changes++ else if (step > 3 || step == 0 && changes == 0) { start = x; changes = 0 }
            if (changes >= 6 && x - start >= 12) {
                val first = map[start, row].toArgb()
                val drift = intArrayOf(16, 8, 0).maxOf { abs(((first shr it) and 255) - ((b shr it) and 255)) }
                if (drift >= 6) return "ramp near x=$start..$x on row $row"
            }
        }
        return null
    }

    private fun assertNoRamp(name: String, image: ImageBitmap) {
        for (fraction in listOf(.2f, .35f, .5f, .65f, .8f)) {
            val row = (fraction * (image.height - 1)).toInt()
            assertEquals("$name: ${findRamp(image, row)}", null, findRamp(image, row))
        }
    }

    @Test fun sliderTrackAndThumbAreSolid() {
        rule.setContent {
            val d = LocalDensity.current.density
            Box(Modifier.requiredSize(360.dp, 80.dp).background(RideColors.Back).testTag("slider")) {
                Canvas(Modifier.requiredSize(360.dp, 80.dp)) {
                    glassTrack(d, 360f, 20f, 60f)
                    glassThumb(d, 150f, 10f, 210f, 70f)
                }
            }
        }
        val image = rule.onNodeWithTag("slider").captureToImage()
        // Track core: a row of points between the track ends, clear of the thumb.
        val track = (0 until 20).map { i -> (30f + 5.5f * i) / 360f to (if (i % 2 == 0) 36f else 44f) / 80f }.filter { (x, _) -> x < 140f / 360f }
        assertFlat("track core", image, track, RideColors.TrackCore)
        val thumb = (0 until 20).map { i -> (170f + 5f * (i % 5)) / 360f to (32f + 4f * (i / 5)) / 80f }
        assertFlat("thumb face", image, thumb, RideColors.OffWhite300)
    }

    /** Negative control: the ramp detector must flag a real gradient, or a pass above means nothing. */
    @Test fun detectorFindsARealGradient() {
        rule.setContent {
            Box(Modifier.requiredSize(360.dp, 64.dp).testTag("real").background(
                androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color(0xFF23AD97), Color(0xFF9A524A))),
            ))
        }
        val image = rule.onNodeWithTag("real").captureToImage()
        assertTrue("the detector missed a real gradient", findRamp(image, image.height / 2) != null)
    }

    @Test fun controlsHaveNoRamp() {
        rule.setContent {
            Box(Modifier.background(RideColors.Back)) {
                androidx.compose.foundation.layout.Column {
                    Box(Modifier.requiredSize(360.dp, 64.dp).testTag("slide")) { RideSlider(false, {}, Modifier.requiredSize(360.dp, 64.dp)) }
                    Box(Modifier.requiredSize(98.dp, 48.dp).testTag("switch")) {
                        GlassSwitch(true, "Auto on", "Auto off", "Auto", true, {}, Modifier.requiredSize(98.dp, 48.dp))
                    }
                    Box(Modifier.requiredSize(360.dp, 50.dp).testTag("modes")) {
                        BudsModeSelector(listOf("ANC", "Normal", "Transparency"), 1, -1, 0f, true, {}, Modifier.requiredSize(360.dp, 50.dp))
                    }
                }
            }
        }
        rule.waitForIdle()
        assertNoRamp("slider", rule.onNodeWithTag("slide").captureToImage())
        assertNoRamp("switch", rule.onNodeWithTag("switch").captureToImage())
        assertNoRamp("modes", rule.onNodeWithTag("modes").captureToImage())
    }

    @Test fun gaugeBezelAndHubAreSolid() {
        val state = GaugeState()
        rule.setContent {
            Box(Modifier.requiredSize(300.dp).background(RideColors.Back).testTag("gauge")) {
                SpeedGauge(state, Modifier.requiredSize(300.dp))
            }
        }
        rule.waitForIdle()
        val image = rule.onNodeWithTag("gauge").captureToImage()
        // Hub: the inner 60 percent of the 12-unit disc at the centre of the 300-unit design.
        val hub = (0 until 20).map { i ->
            val angle = Math.toRadians(i * 18.0)
            val r = if (i % 2 == 0) 3.5 else 6.0
            ((150 + r * Math.cos(angle)).toFloat() / 300f) to ((150 + r * Math.sin(angle)).toFloat() / 300f)
        }
        assertFlat("needle hub", image, hub, RideColors.OffWhite200)
        // Bezel: between the face rim and the housing edge, on the four axes and clear of the screws.
        val bezel = ArrayList<Pair<Float, Float>>()
        for (axis in 0 until 4) for (offset in intArrayOf(-20, -10, 0, 10, 20)) {
            val angle = Math.toRadians(axis * 90.0 + offset)
            val r = BEZEL_RADIUS
            bezel += ((150 + r * Math.cos(angle)).toFloat() / 300f) to ((150 + r * Math.sin(angle)).toFloat() / 300f)
        }
        assertFlat("bezel", image, bezel, RideColors.Bezel)
        assertNoRamp("gauge", image)
    }

    private companion object {
        /** Radius in the 300-unit design between the face ring (134) and the housing edge (about 146 on the axes). */
        const val BEZEL_RADIUS = 140.0
    }
}
