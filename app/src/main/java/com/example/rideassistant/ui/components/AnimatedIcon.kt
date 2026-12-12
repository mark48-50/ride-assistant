package com.example.rideassistant.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.CornerRadius
import com.airbnb.lottie.LottieProperty
import com.airbnb.lottie.SimpleColorFilter
import com.airbnb.lottie.RenderMode
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import com.airbnb.lottie.compose.rememberLottieDynamicProperties
import com.airbnb.lottie.compose.rememberLottieDynamicProperty
import com.example.rideassistant.R
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.motionAllowed

private val EaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

/**
 * A Lottie icon from the unchanged `assets/useanimations` set, tinted through the colour tokens.
 *
 * - [cue] plays the clip once each time it changes (the Java `cue()`), unless motion is off.
 * - [stateOn] makes it a two-state icon that rests on one end of the clip, as `showState` did.
 * - [busy] loops a looping icon, as the GPS route icon does while a route loads.
 * Icons without a Lottie file (speedometer, fuel) are the native vectors and fade on a cue.
 */
@Composable
fun AnimatedIcon(
    config: IconConfig,
    tint: Color,
    modifier: Modifier = Modifier,
    cue: Int = 0,
    stateOn: Boolean? = null,
    busy: Boolean = false,
) {
    val id = config.assetId
    if (id == null) {
        NativeIcon(config, tint, cue, modifier)
        return
    }
    val composition by rememberLottieComposition(LottieCompositionSpec.Asset("useanimations/$id.json"))
    val rest = restProgress(config, stateOn)
    val progress = remember(id) { Animatable(rest) }
    // The first cue is the state at composition time, never a replay.
    val seen = remember(id) { intArrayOf(cue) }
    LaunchedEffect(stateOn) {
        val end = restProgress(config, stateOn)
        if (config.durationMs == 0 || !motionAllowed() || composition == null) progress.snapTo(end)
        else progress.animateTo(end, tween(config.durationMs, easing = EaseOut))
    }
    LaunchedEffect(cue, composition) {
        if (composition == null || cue == seen[0]) return@LaunchedEffect
        seen[0] = cue
        if (!motionAllowed() || stateOn != null || busy || config.durationMs == 0) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(config.durationMs, easing = LinearEasing))
        progress.snapTo(rest)
    }
    LaunchedEffect(busy, composition) {
        if (composition == null || !config.canLoop) return@LaunchedEffect
        if (busy && motionAllowed()) {
            while (true) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(config.durationMs, easing = LinearEasing))
            }
        } else {
            progress.snapTo(rest)
        }
    }
    val dynamic = rememberLottieDynamicProperties(
        rememberLottieDynamicProperty(LottieProperty.COLOR_FILTER, SimpleColorFilter(tint.toArgb()), "**"),
    )
    LottieAnimation(
        composition = composition,
        progress = { progress.value },
        modifier = modifier.clearAndSetSemantics { },
        dynamicProperties = dynamic,
        renderMode = RenderMode.HARDWARE,
        enableMergePaths = false,
    )
}

private fun restProgress(config: IconConfig, stateOn: Boolean?): Float {
    if (stateOn == null) return 0f
    // The toggle ends with its thumb on the right. The play/pause clip starts at pause.
    return if (stateOn == (config == IconConfig.ADAPTIVE)) 1f else 0f
}

@Composable
private fun NativeIcon(config: IconConfig, tint: Color, cue: Int, modifier: Modifier) {
    val alpha = remember { Animatable(1f) }
    val seen = remember { intArrayOf(cue) }
    LaunchedEffect(cue) {
        if (cue == seen[0]) return@LaunchedEffect
        seen[0] = cue
        if (!motionAllowed()) return@LaunchedEffect
        alpha.snapTo(0.72f)
        alpha.animateTo(1f, tween(config.durationMs, easing = EaseOut))
    }
    val resource = if (config == IconConfig.FUEL) R.drawable.icon_fuel_pump else R.drawable.icon_speedometer
    Image(
        painterResource(resource),
        contentDescription = null,
        modifier = modifier.alpha(alpha.value),
        colorFilter = ColorFilter.tint(tint),
    )
}

/**
 * Press, focus and keyboard behaviour for a tappable icon or row: a faint mint wash while pressed
 * and a mint outline when focused. 48 dp is the caller's job through [size].
 */
@Composable
fun Modifier.rideAction(
    label: String,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(100.dp),
    enabled: Boolean = true,
    role: Role = Role.Button,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    return this
        .semantics { contentDescription = label }
        .drawBehind {
            if (pressed) drawRoundRect(RideColors.Mint.copy(alpha = 0.2f), cornerRadius = CornerRadius(size.minDimension / 2))
        }
        .then(if (focused) Modifier.border(2.dp, RideColors.Mint, shape) else Modifier)
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

val IconSize: Dp = 48.dp
