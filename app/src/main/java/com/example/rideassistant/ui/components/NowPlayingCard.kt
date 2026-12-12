package com.example.rideassistant.ui.components

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.rideassistant.domain.IconConfig
import com.example.rideassistant.media.RideAudioMachine
import com.example.rideassistant.ui.NowPlayingUi
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import java.util.Locale

/**
 * The music card. Position is polled twice a second only while it is visible and a track plays,
 * and held in a float that only the progress bar's draw phase reads.
 */
@Composable
fun NowPlayingCard(
    ui: NowPlayingUi,
    resumeMs: Long,
    position: () -> Long,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlayPause: () -> Unit,
    onChoosePlayer: () -> Unit,
    onEnableAccess: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = ui.musicEnabled
    var progress by remember { mutableFloatStateOf(0f) }
    var elapsedText by remember { mutableStateOf("0:00") }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(ui.durationMs, ui.pausable, ui.title, enabled) {
        while (true) {
            if (!dragging) {
                val now = position()
                progress = if (ui.durationMs > 0) now.toFloat() / ui.durationMs else 0f
                elapsedText = clock(now)
            }
            kotlinx.coroutines.delay(if (ui.pausable) 500 else 1000)
        }
    }
    val fraction = (resumeMs.toFloat() / RideAudioMachine.RESUME_WINDOW_MS).coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .fillMaxWidth()
                .alpha(if (enabled) 1f else 0.45f)
                .background(RideColors.Panel, RoundedCornerShape(12.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(12.dp))
                .padding(10.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Cover(ui)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    BasicText(ui.heading, style = RideText.body(11, RideColors.Muted))
                    BasicText(ui.title, style = RideText.body(17, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (ui.artist.isNotEmpty()) {
                        BasicText(ui.artist, style = RideText.body(13, RideColors.Muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier
                            .heightIn(min = 48.dp)
                            .clickable(enabled = enabled, role = Role.Button, onClick = onChoosePlayer),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        BasicText(
                            ui.source.ifEmpty { "Choose music app" },
                            style = RideText.body(12, RideColors.Mint, bold = true), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (!ui.hasAccess) {
                RideButton("Enable music access", Modifier.padding(top = 4.dp), enabled = enabled) { onEnableAccess() }
            }
            Seek(progress, enabled && ui.canSeek && ui.durationMs > 0, Modifier.padding(top = 4.dp)) { value, done ->
                dragging = !done
                progress = value
                elapsedText = clock((value * ui.durationMs).toLong())
                if (done) onSeek((value * ui.durationMs).toLong())
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BasicText(elapsedText, style = RideText.body(11, RideColors.Muted))
                Box(Modifier.weight(1f))
                BasicText(if (ui.durationMs > 0) clock(ui.durationMs) else "-:--", style = RideText.body(11, RideColors.Muted))
            }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Transport(IconConfig.PREVIOUS, "Previous track", enabled && ui.canPrevious, null, onPrevious)
                Box(contentAlignment = Alignment.Center) {
                    // The resume window, drawn as a thin outline that shrinks while the countdown runs.
                    Canvas(Modifier.size(64.dp)) {
                        if (fraction > 0f) {
                            drawRoundRect(
                                RideColors.Mint, Offset(2.dp.toPx(), 2.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 4.dp.toPx()),
                                CornerRadius(32.dp.toPx()), style = Stroke(2.dp.toPx()),
                                alpha = fraction.coerceAtLeast(0.2f),
                            )
                        }
                    }
                    Transport(IconConfig.PLAY_PAUSE, if (ui.pausable) "Pause" else "Play", enabled && ui.canPlayPause, !ui.pausable, onPlayPause)
                }
                Transport(IconConfig.NEXT, "Next track", enabled && ui.canNext, null, onNext)
            }
            if (resumeMs > 0) {
                BasicText(
                    "Auto resume on move · ${clock(resumeMs)}", Modifier.padding(top = 2.dp),
                    style = RideText.body(11, RideColors.Mint),
                )
            }
        }
    }
}

@Composable
private fun Cover(ui: NowPlayingUi) {
    Box(
        Modifier.size(62.dp).clip(RoundedCornerShape(10.dp)).background(RideColors.CoverBack),
        contentAlignment = Alignment.Center,
    ) {
        if (ui.artwork != null) {
            Image(ui.artwork, contentDescription = null, Modifier.size(62.dp), contentScale = ContentScale.Crop)
        } else {
            BasicText("♫", style = RideText.body(28, RideColors.Mint))
        }
    }
}

@Composable
private fun Transport(config: IconConfig, label: String, enabled: Boolean, on: Boolean?, onClick: () -> Unit) {
    Box(
        Modifier
            .size(52.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .semantics { contentDescription = label }
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedIcon(config, RideColors.Ink, Modifier.size(34.dp), stateOn = on)
    }
}

@Composable
private fun Seek(progress: Float, enabled: Boolean, modifier: Modifier, onChange: (Float, Boolean) -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics { contentDescription = "Track position" }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { onChange((it.x / size.width).coerceIn(0f, 1f), true) }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                var value = 0f
                detectHorizontalDragGestures(
                    onDragStart = { value = (it.x / size.width).coerceIn(0f, 1f); onChange(value, false) },
                    onDragEnd = { onChange(value, true) },
                    onDragCancel = { onChange(value, true) },
                ) { change, _ -> value = (change.position.x / size.width).coerceIn(0f, 1f); onChange(value, false) }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Canvas(Modifier.fillMaxWidth().height(32.dp)) {
            val y = size.height / 2
            val h = 4.dp.toPx()
            drawRoundRect(RideColors.TankCell, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
            drawRoundRect(RideColors.Mint, Offset(0f, y - h / 2), Size(size.width * progress.coerceIn(0f, 1f), h), CornerRadius(h / 2))
            if (enabled) drawCircle(RideColors.OffWhite200, 7.dp.toPx(), Offset(size.width * progress.coerceIn(0f, 1f), y))
        }
    }
}

private fun clock(ms: Long): String {
    val seconds = Math.max(0, (ms + 999) / 1000)
    return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)
}

@Suppress("unused")
private val unusedClock get() = SystemClock.elapsedRealtime()
