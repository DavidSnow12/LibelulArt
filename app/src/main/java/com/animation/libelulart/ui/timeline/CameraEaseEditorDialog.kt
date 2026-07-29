package com.animation.libelulart.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.model.CameraInterpolation
import com.animation.libelulart.model.CameraKeyframe
import com.animation.libelulart.model.CameraMath
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary

/**
 * T-6: cubic-bezier ease editor for a camera keyframe segment.
 * Presets + free handles + optional per-axis (zoom / rotation) overrides.
 */
@Composable
fun CameraEaseEditorDialog(
    keyframe: CameraKeyframe,
    onDismiss: () -> Unit,
    onApply: (
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        zoomInterp: CameraInterpolation?,
        rotInterp: CameraInterpolation?
    ) -> Unit
) {
    var x1 by remember(keyframe.id) { mutableFloatStateOf(keyframe.easeX1.coerceIn(0f, 1f)) }
    var y1 by remember(keyframe.id) { mutableFloatStateOf(keyframe.easeY1) }
    var x2 by remember(keyframe.id) { mutableFloatStateOf(keyframe.easeX2.coerceIn(0f, 1f)) }
    var y2 by remember(keyframe.id) { mutableFloatStateOf(keyframe.easeY2) }
    var zoomInterp by remember(keyframe.id) {
        mutableStateOf(keyframe.zoomInterpolation)
    }
    var rotInterp by remember(keyframe.id) {
        mutableStateOf(keyframe.rotationInterpolation)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .testTag(UiTestTags.CAMERA_EASE_EDITOR),
        containerColor = DarkSurface,
        title = {
            Text(
                "Curva de cámara · frame ${keyframe.timeSlot + 1}",
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Bézier cúbica (CSS cubic-bezier) entre esta key y la siguiente.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                BezierCurvePreview(
                    x1 = x1, y1 = y1, x2 = x2, y2 = y2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BEZIER_PRESETS.forEach { preset ->
                        val selected =
                            absClose(x1, preset.x1) && absClose(y1, preset.y1) &&
                                absClose(x2, preset.x2) && absClose(y2, preset.y2)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) AccentPink.copy(alpha = 0.22f)
                                    else DarkSurfaceVariant.copy(alpha = 0.8f)
                                )
                                .border(
                                    1.dp,
                                    if (selected) AccentPink else DividerColor.copy(alpha = 0.35f),
                                    RoundedCornerShape(999.dp)
                                )
                                .clickable {
                                    x1 = preset.x1
                                    y1 = preset.y1
                                    x2 = preset.x2
                                    y2 = preset.y2
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                preset.label,
                                color = if (selected) AccentPink else TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                EaseSlider("X1", x1, 0f, 1f) { x1 = it }
                EaseSlider("Y1", y1, -0.5f, 1.5f) { y1 = it }
                EaseSlider("X2", x2, 0f, 1f) { x2 = it }
                EaseSlider("Y2", y2, -0.5f, 1.5f) { y2 = it }

                Text(
                    "Por eje (opcional)",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                AxisInterpRow(
                    label = "Zoom",
                    value = zoomInterp,
                    onChange = { zoomInterp = it }
                )
                AxisInterpRow(
                    label = "Rotación",
                    value = rotInterp,
                    onChange = { rotInterp = it }
                )
                Text(
                    "Pan usa siempre la curva principal. Zoom/rotación pueden heredar o divergir.",
                    color = TextSecondary,
                    fontSize = 9.sp
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onApply(x1, y1, x2, y2, zoomInterp, rotInterp)
                    onDismiss()
                }
            ) {
                Text("Aplicar", color = AccentPink)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun EaseSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    onChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextSecondary, fontSize = 10.sp)
            Text("%.2f".format(value), color = TextPrimary, fontSize = 10.sp)
        }
        Slider(
            value = value.coerceIn(min, max),
            onValueChange = onChange,
            valueRange = min..max,
            colors = SliderDefaults.colors(
                thumbColor = AccentPink,
                activeTrackColor = AccentPink
            )
        )
    }
}

@Composable
private fun AxisInterpRow(
    label: String,
    value: CameraInterpolation?,
    onChange: (CameraInterpolation?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val options = listOf<Pair<String, CameraInterpolation?>>(
                "Heredar" to null
            ) + CameraInterpolation.entries.map { it.name to it }
            options.forEach { (name, interp) ->
                val selected = value == interp
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (selected) AccentPink.copy(alpha = 0.2f)
                            else DarkSurfaceVariant.copy(alpha = 0.7f)
                        )
                        .clickable { onChange(interp) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when (name) {
                            "Heredar" -> "Heredar"
                            "SMOOTH" -> "Suave"
                            "LINEAR" -> "Lineal"
                            "HOLD" -> "Corte"
                            "EASE_IN" -> "In"
                            "EASE_OUT" -> "Out"
                            "BEZIER" -> "Bézier"
                            else -> name
                        },
                        color = if (selected) AccentPink else TextPrimary,
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BezierCurvePreview(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    modifier: Modifier = Modifier
) {
    val curveColor = Color(0xFFFF8A65)
    val guideColor = Color.White.copy(alpha = 0.18f)
    Canvas(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, DividerColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        val pad = 8f
        val w = size.width - pad * 2
        val h = size.height - pad * 2
        fun mapX(t: Float) = pad + t * w
        fun mapY(v: Float) = pad + (1f - v.coerceIn(-0.25f, 1.25f).let {
            // map -0.25..1.25 → 0..1 for display
            ((it + 0.25f) / 1.5f).coerceIn(0f, 1f)
        }) * h

        // Grid
        drawLine(guideColor, Offset(mapX(0f), mapY(0f)), Offset(mapX(1f), mapY(0f)), 1f)
        drawLine(guideColor, Offset(mapX(0f), mapY(1f)), Offset(mapX(1f), mapY(1f)), 1f)
        drawLine(guideColor, Offset(mapX(0f), mapY(0f)), Offset(mapX(0f), mapY(1f)), 1f)
        drawLine(guideColor, Offset(mapX(1f), mapY(0f)), Offset(mapX(1f), mapY(1f)), 1f)
        // Diagonal linear
        drawLine(
            Color.White.copy(alpha = 0.12f),
            Offset(mapX(0f), mapY(0f)),
            Offset(mapX(1f), mapY(1f)),
            1.2f
        )
        // Control handles
        drawLine(
            Color(0xFF81D4FA).copy(alpha = 0.7f),
            Offset(mapX(0f), mapY(0f)),
            Offset(mapX(x1), mapY(y1)),
            1.5f
        )
        drawLine(
            Color(0xFF81D4FA).copy(alpha = 0.7f),
            Offset(mapX(1f), mapY(1f)),
            Offset(mapX(x2), mapY(y2)),
            1.5f
        )
        drawCircle(Color(0xFF81D4FA), 5f, Offset(mapX(x1), mapY(y1)))
        drawCircle(Color(0xFF81D4FA), 5f, Offset(mapX(x2), mapY(y2)))

        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val t = i / steps.toFloat()
            val y = CameraMath.cubicBezierEase(t, x1, y1, x2, y2)
            val p = Offset(mapX(t), mapY(y))
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        drawPath(path, curveColor, style = Stroke(width = 3f))
    }
}

private data class BezierPreset(
    val label: String,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
)

private val BEZIER_PRESETS = listOf(
    BezierPreset("Ease", 0.25f, 0.1f, 0.25f, 1f),
    BezierPreset("In-Out", 0.42f, 0f, 0.58f, 1f),
    BezierPreset("In", 0.42f, 0f, 1f, 1f),
    BezierPreset("Out", 0f, 0f, 0.58f, 1f),
    BezierPreset("Linear", 0f, 0f, 1f, 1f),
    BezierPreset("Snap", 0.7f, 0f, 0.3f, 1f),
    BezierPreset("Overshoot", 0.34f, 1.4f, 0.64f, 1f)
)

private fun absClose(a: Float, b: Float): Boolean = kotlin.math.abs(a - b) < 0.02f
