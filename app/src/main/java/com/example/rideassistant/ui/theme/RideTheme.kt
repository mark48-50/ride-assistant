package com.example.rideassistant.ui.theme

import android.animation.ValueAnimator
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Text styles the screens share, keyed by the sizes the Java layouts used. */
@Immutable
object RideText {
    fun body(size: Int, color: Color = RideColors.Ink, bold: Boolean = false): TextStyle = TextStyle(
        color = color,
        fontSize = size.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = FontFamily.SansSerif,
    )

    fun numeric(size: Int, color: Color = RideColors.Ink): TextStyle = TextStyle(
        color = color,
        fontSize = size.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.SansSerif,
        fontFeatureSettings = "tnum",
    )
}

/** True unless the system animator scale is off, which is the app's reduced-motion setting. */
fun motionAllowed(): Boolean = ValueAnimator.areAnimatorsEnabled()

/** Flat rounded surface with a solid hairline, the Compose form of the Java `surface()` helper. */
fun Modifier.surface(fill: Color, stroke: Color, radius: Dp, strokeWidth: Dp = 1.dp): Modifier {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radius)
    return this.background(fill, shape).border(strokeWidth, stroke, shape)
}

val NoSp: TextUnit = TextUnit.Unspecified

@Composable
fun RideTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(content = content)
}

/** The app background fills the window and sits behind the system bars. */
@Composable
fun RideBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().background(RideColors.Back)) { content() }
}

@Composable
fun RideLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = RideText.body(14),
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(text, modifier, style = style, maxLines = maxLines)
}
