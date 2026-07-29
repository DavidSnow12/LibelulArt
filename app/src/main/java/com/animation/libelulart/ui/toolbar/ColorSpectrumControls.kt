package com.animation.libelulart.ui.toolbar

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalTextStyle
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import kotlin.math.roundToInt

@Composable
internal fun ColorSpectrumControls(
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var hue by remember { mutableStateOf(0f) }
    var saturation by remember { mutableStateOf(1f) }
    var value by remember { mutableStateOf(1f) }

    LaunchedEffect(currentColor) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(currentColor, hsv)
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SpectrumSquare(
            hue = hue,
            saturation = saturation,
            value = value,
            onHueSaturationChange = { newHue, newSaturation ->
                hue = newHue
                saturation = newSaturation
                onColorSelected(Color.hsv(hue, saturation, value).toArgb())
            }
        )

        BrightnessSlider(
            hue = hue,
            saturation = saturation,
            value = value,
            onValueChange = { newValue ->
                value = newValue
                onColorSelected(Color.hsv(hue, saturation, value).toArgb())
            }
        )

        // Sprint0 U-1: numeric input block — hex field, three RGB sliders
        // and the matched HSV triplet. Editing the hex updates the spectrum
        // (via the same single atom `onColorSelected`), and dragging the
        // spectrum drives the hex/RGB/HSV readouts. The whole block is
        // collated via a `ColorNumericControls` sub-Composable so existing
        // callers (TopToolbar.ColorPickerDropdown) consume it transparently
        // by just leaving the new section appended to the existing Column.
        ColorNumericControls(
            currentColor = currentColor,
            onColorSelected = onColorSelected
        )
    }
}

/**
 * Sprint0 U-1: numeric color inputs — hex `#RRGGBB`, R/G/B sliders, HSV
 * numeric label. Edits re-route through `onColorSelected` exactly as the
 * SpectrumSquare/BrightnessSlider already do, so the upstream state,
 * recent-color history and palette chips stay in sync. Layout fits the
 * existing dropdown width (220dp spectrum + 12dp spacing) without scrolling.
 */
@Composable
private fun ColorNumericControls(
    currentColor: Int,
    onColorSelected: (Int) -> Unit
) {
    val r = AndroidColor.red(currentColor)
    val g = AndroidColor.green(currentColor)
    val b = AndroidColor.blue(currentColor)
    val hsv = remember(currentColor) {
        FloatArray(3).also { AndroidColor.colorToHSV(currentColor, it) }
    }

    // Local editable hex text. Reset whenever the source-of-truth color
    // changes (spectrum drag, swatch tap or external caller) so the field
    // always shows the active color. Invalid hex is preserved for typing
    // UX and never propagated upstream.
    var hexInput by remember(currentColor) { mutableStateOf(formatHex(currentColor)) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = hexInput,
            onValueChange = { typed ->
                hexInput = typed
                val parsed = parseHex(typed)
                if (parsed != null) onColorSelected(parsed)
            },
            label = { Text("HEX", fontSize = 10.sp) },
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp),
            keyboardOptions = KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Ascii
            ),
            modifier = Modifier.fillMaxWidth()
        )

        ChannelSlider(
            label = "R",
            value = r,
            trackBrush = Brush.horizontalGradient(
                listOf(
                    Color(0xFF000000.toInt()).copy(alpha = 0.0f),
                    Color(0xFFFF0000.toInt())
                )
            ),
            onValueChange = { newChannel -> onColorSelected(AndroidColor.argb(255, newChannel, g, b)) }
        )
        ChannelSlider(
            label = "G",
            value = g,
            trackBrush = Brush.horizontalGradient(
                listOf(
                    Color(0xFF000000.toInt()).copy(alpha = 0.0f),
                    Color(0xFF00FF00.toInt())
                )
            ),
            onValueChange = { newChannel -> onColorSelected(AndroidColor.argb(255, r, newChannel, b)) }
        )
        ChannelSlider(
            label = "B",
            value = b,
            trackBrush = Brush.horizontalGradient(
                listOf(
                    Color(0xFF000000.toInt()).copy(alpha = 0.0f),
                    Color(0xFF0000FF.toInt())
                )
            ),
            onValueChange = { newChannel -> onColorSelected(AndroidColor.argb(255, r, g, newChannel)) }
        )

        Text(
            text = "H ${hsv[0].roundToInt()}° · S ${(hsv[1] * 100).roundToInt()}% · V ${(hsv[2] * 100).roundToInt()}%",
            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun ChannelSlider(
    label: String,
    value: Int,
    trackBrush: Brush,
    onValueChange: (Int) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            fontSize = 10.sp,
            modifier = Modifier.width(12.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(14.dp)
                .clip(RoundedCornerShape(6.dp))
                .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(6.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        onValueChange(((offset.x / size.width) * 255f).roundToInt().coerceIn(0, 255))
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        onValueChange(((change.position.x / size.width) * 255f).roundToInt().coerceIn(0, 255))
                        change.consume()
                    }
                }
        ) {
            drawRect(brush = trackBrush)
            val indicatorX = (value / 255f) * size.width
            drawCircle(
                color = Color.White,
                radius = 6f,
                center = Offset(indicatorX, size.height / 2f),
                style = Stroke(width = 2f)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = "$value",
            fontSize = 10.sp,
            modifier = Modifier.width(28.dp)
        )
    }
}

/** Sprint0 U-1: format an ARGB-int color as a `#RRGGBB` hex string (6 chars). */
private fun formatHex(color: Int): String =
    "#%06X".format(color and 0xFFFFFF)

/** Sprint0 U-1: parse a hex string back to an ARGB-int color or null on failure. */
private fun parseHex(s: String): Int? {
    val trimmed = s.trim().removePrefix("#").lowercase()
    return try {
        when (trimmed.length) {
            6 -> {
                val rgb = trimmed.toLong(16)
                AndroidColor.argb(255, ((rgb shr 16) and 0xFF).toInt(), ((rgb shr 8) and 0xFF).toInt(), (rgb and 0xFF).toInt())
            }
            3 -> {
                // CSS shorthand #RGB → #RRGGBB
                val expanded = trimmed.map { "$it$it" }.joinToString("")
                val rgb = expanded.toLong(16)
                AndroidColor.argb(255, ((rgb shr 16) and 0xFF).toInt(), ((rgb shr 8) and 0xFF).toInt(), (rgb and 0xFF).toInt())
            }
            8 -> trimmed.toLong(16).toInt()
            else -> null
        }
    } catch (_: NumberFormatException) {
        null
    }
}

@Composable
internal fun ColorPreviewSwatch(
    color: Int,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    circular: Boolean = false
) {
    val shape = if (circular) CircleShape else RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color(color))
            .border(1.dp, DarkSurfaceVariant, shape)
    )
}

@Composable
private fun SpectrumSquare(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSaturationChange: (Float, Float) -> Unit
) {
    val corner = RoundedCornerShape(12.dp)
    val hueGradient = Brush.horizontalGradient(
        listOf(
            Color.hsv(0f, 1f, 1f),
            Color.hsv(60f, 1f, 1f),
            Color.hsv(120f, 1f, 1f),
            Color.hsv(180f, 1f, 1f),
            Color.hsv(240f, 1f, 1f),
            Color.hsv(300f, 1f, 1f),
            Color.hsv(360f, 1f, 1f)
        )
    )

    Canvas(
        modifier = Modifier
            .size(220.dp)
            .clip(corner)
            .border(1.dp, DarkSurfaceVariant, corner)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val newHue = (offset.x / size.width).coerceIn(0f, 1f) * 360f
                    val newSaturation = (offset.y / size.height).coerceIn(0f, 1f)
                    onHueSaturationChange(newHue, newSaturation)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val newHue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                    val newSaturation = (change.position.y / size.height).coerceIn(0f, 1f)
                    onHueSaturationChange(newHue, newSaturation)
                    change.consume()
                }
            }
    ) {
        drawRect(brush = hueGradient)
        drawRect(brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent)))
        drawRect(color = Color.Black.copy(alpha = (1f - value).coerceIn(0f, 1f)))

        val selectorX = (hue / 360f).coerceIn(0f, 1f) * size.width
        val selectorY = saturation.coerceIn(0f, 1f) * size.height
        drawCircle(
            color = Color.White,
            radius = 10f,
            center = Offset(selectorX, selectorY),
            style = Stroke(width = 3f)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = 11.5f,
            center = Offset(selectorX, selectorY),
            style = Stroke(width = 1.5f)
        )
    }
}

@Composable
private fun BrightnessSlider(
    hue: Float,
    saturation: Float,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val corner = RoundedCornerShape(8.dp)
    val fullColor = Color.hsv(hue, saturation, 1f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .clip(corner)
            .border(1.dp, DarkSurfaceVariant, corner)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val newValue = (offset.x / size.width).coerceIn(0f, 1f)
                    onValueChange(newValue)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val newValue = (change.position.x / size.width).coerceIn(0f, 1f)
                    onValueChange(newValue)
                    change.consume()
                }
            }
    ) {
        drawRect(brush = Brush.horizontalGradient(listOf(Color.Black, fullColor)))
        val indicatorX = value.coerceIn(0f, 1f) * size.width
        drawCircle(
            color = Color.White,
            radius = 7f,
            center = Offset(indicatorX, size.height / 2f),
            style = Stroke(width = 2.5f)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = 8.5f,
            center = Offset(indicatorX, size.height / 2f),
            style = Stroke(width = 1.5f)
        )
    }
}
