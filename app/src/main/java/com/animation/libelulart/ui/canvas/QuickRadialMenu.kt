package com.animation.libelulart.ui.canvas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.UiTestTags
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * U-12: Procreate/Blender-style pie / radial quick menu.
 * Appears centered on [centerPx] (canvas coordinates). Drag or tap a wedge to select.
 */
enum class QuickRadialAction {
    PEN,
    BRUSH,
    ERASER,
    SMUDGE,
    FILL,
    LASSO,
    EYEDROPPER,
    UNDO,
    REDO
}

data class QuickRadialItem(
    val action: QuickRadialAction,
    val label: String,
    val glyph: String
)

val DEFAULT_QUICK_RADIAL_ITEMS: List<QuickRadialItem> = listOf(
    QuickRadialItem(QuickRadialAction.PEN, "Lápiz", "𖥅"),
    QuickRadialItem(QuickRadialAction.BRUSH, "Pincel", "✦"),
    QuickRadialItem(QuickRadialAction.ERASER, "Borrar", "⌫"),
    QuickRadialItem(QuickRadialAction.SMUDGE, "Difuminar", "≋"),
    QuickRadialItem(QuickRadialAction.FILL, "Relleno", "ꗃ"),
    QuickRadialItem(QuickRadialAction.LASSO, "Lazo", "𖣸"),
    QuickRadialItem(QuickRadialAction.EYEDROPPER, "Gotero", "⊕"),
    QuickRadialItem(QuickRadialAction.UNDO, "Deshacer", "☚")
)

fun QuickRadialAction.toDrawingToolOrNull(): DrawingTool? = when (this) {
    QuickRadialAction.PEN -> DrawingTool.PEN
    QuickRadialAction.BRUSH -> DrawingTool.BRUSH
    QuickRadialAction.ERASER -> DrawingTool.ERASER
    QuickRadialAction.SMUDGE -> DrawingTool.SMUDGE
    QuickRadialAction.FILL -> DrawingTool.FILL
    QuickRadialAction.LASSO -> DrawingTool.LASSO
    else -> null
}

@Composable
fun QuickRadialMenu(
    centerPx: Offset,
    items: List<QuickRadialItem> = DEFAULT_QUICK_RADIAL_ITEMS,
    currentTool: DrawingTool,
    onSelect: (QuickRadialAction) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { 108.dp.toPx() }
    val holePx = with(density) { 34.dp.toPx() }
    val scale = remember { Animatable(0.72f) }
    var highlighted by remember { mutableIntStateOf(-1) }
    var pointerDown by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 420f))
    }

    fun indexAt(pos: Offset): Int {
        val dx = pos.x - centerPx.x
        val dy = pos.y - centerPx.y
        val dist = hypot(dx, dy)
        if (dist < holePx * 0.85f) return -1 // center = dismiss
        if (dist > radiusPx * 1.15f) return -2 // outside = dismiss zone
        // atan2: 0 = east, CCW. Rotate so first item is top (-90°).
        var angle = atan2(dy, dx) // -PI..PI
        angle += (PI / 2.0).toFloat()
        if (angle < 0) angle += (2 * PI).toFloat()
        val slice = (2 * PI).toFloat() / items.size
        return ((angle / slice).toInt()).coerceIn(0, items.lastIndex)
    }

    fun commitAt(pos: Offset) {
        when (val idx = indexAt(pos)) {
            -1, -2 -> onDismiss()
            else -> if (idx in items.indices) onSelect(items[idx].action)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag(UiTestTags.QUICK_RADIAL_MENU)
            .pointerInput(centerPx, items) {
                detectTapGestures(
                    onTap = { pos -> commitAt(pos) }
                )
            }
            .pointerInput(centerPx, items) {
                detectDragGestures(
                    onDragStart = { pos ->
                        pointerDown = true
                        highlighted = indexAt(pos)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        highlighted = indexAt(change.position)
                    },
                    onDragEnd = {
                        pointerDown = false
                        val idx = highlighted
                        highlighted = -1
                        if (idx >= 0 && idx < items.size) {
                            onSelect(items[idx].action)
                        } else {
                            onDismiss()
                        }
                    },
                    onDragCancel = {
                        pointerDown = false
                        highlighted = -1
                        onDismiss()
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Dim scrim
            drawRect(Color.Black.copy(alpha = 0.42f))

            val n = items.size.coerceAtLeast(1)
            val sweep = 360f / n
            val startBase = -90f - sweep / 2f
            val s = scale.value
            val r = radiusPx * s
            val hole = holePx * s

            // Outer ring fill
            for (i in 0 until n) {
                val start = startBase + i * sweep
                val isHi = i == highlighted
                val isActiveTool = when (items[i].action) {
                    QuickRadialAction.PEN -> currentTool == DrawingTool.PEN
                    QuickRadialAction.BRUSH -> currentTool == DrawingTool.BRUSH
                    QuickRadialAction.ERASER -> currentTool == DrawingTool.ERASER
                    QuickRadialAction.SMUDGE -> currentTool == DrawingTool.SMUDGE
                    QuickRadialAction.FILL -> currentTool == DrawingTool.FILL
                    QuickRadialAction.LASSO -> currentTool == DrawingTool.LASSO ||
                        currentTool == DrawingTool.TRANSFORM
                    else -> false
                }
                val fill = when {
                    isHi -> Color(0xFFE91E8C).copy(alpha = 0.92f)
                    isActiveTool -> Color(0xFF3D5AFE).copy(alpha = 0.78f)
                    else -> Color(0xFF2C2C30).copy(alpha = 0.94f)
                }
                drawArc(
                    color = fill,
                    startAngle = start,
                    sweepAngle = sweep - 1.2f,
                    useCenter = true,
                    topLeft = Offset(centerPx.x - r, centerPx.y - r),
                    size = Size(r * 2, r * 2)
                )
            }

            // Hollow center
            drawCircle(Color(0xFF1A1A1E).copy(alpha = 0.96f), radius = hole, center = centerPx)
            drawCircle(
                color = Color.White.copy(alpha = 0.18f),
                radius = hole,
                center = centerPx,
                style = Stroke(width = 2f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.12f),
                radius = r,
                center = centerPx,
                style = Stroke(width = 2f)
            )

            val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = with(density) { 11.dp.toPx() }
                isFakeBoldText = true
            }
            val glyphPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = with(density) { 16.dp.toPx() }
            }

            for (i in 0 until n) {
                val midAngleDeg = startBase + i * sweep + sweep / 2f
                val midRad = Math.toRadians(midAngleDeg.toDouble())
                val labelR = (hole + r) * 0.52f
                val lx = centerPx.x + (cos(midRad) * labelR).toFloat()
                val ly = centerPx.y + (sin(midRad) * labelR).toFloat()
                drawContext.canvas.nativeCanvas.drawText(items[i].glyph, lx, ly - 4f, glyphPaint)
                drawContext.canvas.nativeCanvas.drawText(items[i].label, lx, ly + 16f, labelPaint)
            }

            // Center hint
            val hint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(200, 200, 200, 200)
                textAlign = android.graphics.Paint.Align.CENTER
                textSize = with(density) { 9.dp.toPx() }
            }
            drawContext.canvas.nativeCanvas.drawText(
                if (pointerDown && highlighted >= 0) "Soltar" else "Cerrar",
                centerPx.x,
                centerPx.y + 4f,
                hint
            )
        }
    }
}

