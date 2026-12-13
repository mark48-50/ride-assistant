package com.example.rideassistant.ui.components

import android.view.Gravity
import android.view.WindowManager
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.rideassistant.ui.theme.RideColors
import com.example.rideassistant.ui.theme.RideText
import com.example.rideassistant.ui.theme.motionAllowed

/** A full-width button in the sheet palette. Minimum height 48 dp. */
@Composable
fun RideButton(
    text: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    outlineColor: Color = RideColors.Mint,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val fill = when {
        primary && pressed -> RideColors.OffWhite300
        primary -> RideColors.Mint
        pressed -> RideColors.FocusFocus
        else -> RideColors.SheetBack
    }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(fill, shape)
            .border(1.dp, if (primary) RideColors.Mint else RideColors.SheetLine, shape)
            .clickable(source, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = RideText.body(15, if (primary) RideColors.SheetBack else RideColors.Ink, bold = primary))
    }
}

/** A numeric field: label above, solid field below, optional error line. */
@Composable
fun RideField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    decimal: Boolean = true,
) {
    Column(modifier.fillMaxWidth().padding(top = 10.dp)) {
        BasicText(label, style = RideText.body(14, RideColors.SheetMuted))
        Box(
            Modifier
                .padding(top = 4.dp)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(RideColors.Back, RoundedCornerShape(10.dp))
                .border(1.dp, if (error != null) RideColors.SheetCoral else RideColors.Line, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = RideText.body(17),
                cursorBrush = SolidColor(RideColors.Mint),
                keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                decorationBox = { inner ->
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        BasicText(placeholder, style = RideText.body(17, RideColors.SheetMuted))
                    }
                    inner()
                },
            )
        }
        if (error != null) {
            BasicText(error, Modifier.padding(top = 3.dp), style = RideText.body(12, RideColors.SheetCoral))
        }
    }
}

/** Centered themed dialog, the Compose form of `ThemedSheet`. [alert] adds the coral pulsing outline. */
@Composable
fun ThemedDialog(
    title: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    alert: Boolean = false,
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pulse = if (alert && motionAllowed()) {
            rememberInfiniteTransition(label = "alert").animateFloat(
                0.35f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "alertPulse",
            ).value
        } else 1f
        Column(
            modifier
                .padding(16.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .background(RideColors.SheetPanel, RoundedCornerShape(22.dp))
                .border(if (alert) 2.dp else 1.dp, if (alert) RideColors.SheetCoral.copy(alpha = pulse) else RideColors.SheetLine, RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicText(title, Modifier.semantics { heading() }, style = RideText.body(24, bold = true))
            content()
        }
    }
}

/** Bottom-anchored sheet used by the fuel and settings forms. Moves up with the keyboard. */
@Composable
fun BottomDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setGravity(Gravity.BOTTOM)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        Column(
            Modifier
                .imePadding()
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .background(RideColors.Panel, RoundedCornerShape(24.dp))
                .border(1.dp, RideColors.Line, RoundedCornerShape(24.dp))
                .verticalScroll(rememberScrollState())
                .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 18.dp),
        ) {
            BasicText(title, Modifier.semantics { heading() }, style = RideText.body(25, bold = true))
            content()
        }
    }
}

@Composable
fun SheetText(text: String, modifier: Modifier = Modifier, color: Color = RideColors.SheetMuted, size: Int = 14) {
    BasicText(text, modifier.padding(top = 2.dp), style = RideText.body(size, color))
}

fun Modifier.gap(top: Dp): Modifier = this.padding(top = top)
