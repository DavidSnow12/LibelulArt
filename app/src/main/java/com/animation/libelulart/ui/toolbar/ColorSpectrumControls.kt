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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.animation.libelulart.ui.theme.DarkSurfaceVariant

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
