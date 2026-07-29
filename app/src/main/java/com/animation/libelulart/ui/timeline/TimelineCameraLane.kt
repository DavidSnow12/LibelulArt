package com.animation.libelulart.ui.timeline

// T-26: extracted from Timeline.kt for maintainability.
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.TimelineMarker
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBoxSelectionSession
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.timeline.TimelineGeometry
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineRangeHandle
import com.animation.libelulart.timeline.TimelineViewportState
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.AudioTeal
import com.animation.libelulart.ui.theme.AudioTealDim
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.ErrorRed
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.os.SystemClock
internal fun cameraInterpolationLabel(type: com.animation.libelulart.model.CameraInterpolation): String =
    when (type) {
        com.animation.libelulart.model.CameraInterpolation.SMOOTH -> "Suave"
        com.animation.libelulart.model.CameraInterpolation.LINEAR -> "Lineal"
        com.animation.libelulart.model.CameraInterpolation.HOLD -> "Corte"
        com.animation.libelulart.model.CameraInterpolation.EASE_IN -> "Entrada"
        com.animation.libelulart.model.CameraInterpolation.EASE_OUT -> "Salida"
        com.animation.libelulart.model.CameraInterpolation.BEZIER -> "Bézier"
    }

internal fun cameraInterpolationColor(type: com.animation.libelulart.model.CameraInterpolation): Color =
    when (type) {
        com.animation.libelulart.model.CameraInterpolation.SMOOTH -> Color(0xFF4FC3F7)
        com.animation.libelulart.model.CameraInterpolation.LINEAR -> Color(0xFF81C784)
        com.animation.libelulart.model.CameraInterpolation.HOLD -> Color(0xFFFFB74D)
        com.animation.libelulart.model.CameraInterpolation.EASE_IN -> Color(0xFFBA68C8)
        com.animation.libelulart.model.CameraInterpolation.EASE_OUT -> Color(0xFF64B5F6)
        com.animation.libelulart.model.CameraInterpolation.BEZIER -> Color(0xFFFF8A65)
    }

/**
 * Camera keyframe lane:
 * - drag diamond -> retime (snaps to frame center)
 * - tap -> popup: edit pose / change interpolation type / delete
 * - long-press -> delete
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineCameraLane(
    viewModel: AnimationViewModel,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    renderOffsetX: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    /** Sprint2 T-23: thin invite strip when no keys / not performing. */
    collapsed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val effectiveScrollX = viewport.scrollX - renderOffsetX
    val keyframes = viewModel.getCameraKeyframesForCurrentScene()
    val maxSlot = (viewModel.getFrameCount() - 1).coerceAtLeast(0)
    val timelineVersion = viewModel.timelineVersion

    var draggingKeyId by remember { mutableStateOf<Long?>(null) }
    var dragCenterX by remember { mutableStateOf(0f) }
    var dragSnapSlot by remember { mutableStateOf(0) }
    var menuKeyId by remember { mutableStateOf<Long?>(null) }
    var menuAnchorX by remember { mutableStateOf(0f) }

    fun centerXForSlot(slot: Int): Float =
        paddingPx + (slot + 0.5f) * slotWidthPx - effectiveScrollX

    fun slotFromCenterX(centerX: Float): Int {
        val contentX = centerX + effectiveScrollX
        val slotF = (contentX - paddingPx) / slotWidthPx - 0.5f
        return slotF.roundToInt().coerceIn(0, maxSlot)
    }

    if (collapsed) {
        // Sprint2 T-23: thin invite strip — use Camera Perform on stage to add keys.
        Box(
            modifier = modifier
                .clipToBounds()
                .testTag(UiTestTags.TIMELINE_CAMERA_LANE)
                .clickable {
                    // Soft affordance: enter camera perform if not already.
                    if (!viewModel.isCameraPerformMode) {
                        viewModel.toggleCameraPerformMode()
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawLine(
                    color = Color(0xFF4FC3F7).copy(alpha = 0.55f),
                    start = Offset(0f, size.height * 0.5f),
                    end = Offset(size.width, size.height * 0.5f),
                    strokeWidth = 1.5f
                )
            }
            Text(
                text = "Cámara · perform",
                color = Color(0xFF4FC3F7).copy(alpha = 0.75f),
                fontSize = 8.sp,
                modifier = Modifier.padding(start = 8.dp)
            )
        }
        return
    }

    Box(
        modifier = modifier
            .clipToBounds()
            .testTag(UiTestTags.TIMELINE_CAMERA_LANE)
            // Whole-lane gesture: hit-test diamonds in content space so drag
            // math stays stable (no per-box local coords drift).
            .pointerInput(slotWidthPx, paddingPx, maxSlot, timelineVersion, keyframes.map { it.id to it.timeSlot }) {
                val hitHalf = (slotWidthPx * 0.55f).coerceAtLeast(18f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    val fingerX0 = down.position.x
                    // Find nearest key under the finger.
                    val hit = keyframes.minByOrNull { kf ->
                        kotlin.math.abs(centerXForSlot(kf.timeSlot) - fingerX0)
                    }?.takeIf { kf ->
                        kotlin.math.abs(centerXForSlot(kf.timeSlot) - fingerX0) <= hitHalf
                    }
                    if (hit == null) return@awaitEachGesture
                    down.consume()

                    val originCenter = centerXForSlot(hit.timeSlot)
                    val grabOffset = fingerX0 - originCenter
                    var dragged = false
                    var longPressed = false
                    var lastHapticSlot = hit.timeSlot
                    draggingKeyId = hit.id
                    dragSnapSlot = hit.timeSlot
                    dragCenterX = originCenter
                    try {
                        val holdResult = withTimeoutOrNull(TIMELINE_ADD_TRACK_LONG_PRESS_MS) {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == pointerId }
                                    ?: return@withTimeoutOrNull "cancel"
                                if (!change.pressed) return@withTimeoutOrNull "up"
                                val center = change.position.x - grabOffset
                                if (kotlin.math.abs(center - originCenter) > TIMELINE_BLOCK_DRAG_SLOP_PX) {
                                    dragged = true
                                    dragCenterX = center
                                    dragSnapSlot = slotFromCenterX(center)
                                    change.consume()
                                    return@withTimeoutOrNull "drag"
                                }
                                change.consume()
                            }
                            @Suppress("UNREACHABLE_CODE")
                            "cancel"
                        }
                        when (holdResult) {
                            null -> {
                                longPressed = true
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.removeCameraKeyframe(hit.id)
                                while (true) {
                                    val e = awaitPointerEvent(PointerEventPass.Main)
                                    val c = e.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!c.pressed) break
                                    c.consume()
                                }
                            }
                            "drag" -> {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                    val change = event.changes.firstOrNull { it.id == pointerId }
                                        ?: break
                                    if (!change.pressed) break
                                    val center = change.position.x - grabOffset
                                    dragCenterX = center
                                    val slot = slotFromCenterX(center)
                                    if (slot != lastHapticSlot) {
                                        lastHapticSlot = slot
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    dragSnapSlot = slot
                                    change.consume()
                                }
                            }
                            else -> Unit
                        }
                    } finally {
                        val wasDrag = dragged
                        val finalSlot = dragSnapSlot
                        val endCenter = dragCenterX
                        draggingKeyId = null
                        when {
                            longPressed -> Unit
                            wasDrag -> {
                                if (finalSlot != hit.timeSlot) {
                                    viewModel.moveCameraKeyframe(hit.id, finalSlot)
                                }
                            }
                            else -> {
                                // Tap -> open type / actions menu at the key.
                                menuKeyId = hit.id
                                menuAnchorX = endCenter
                            }
                        }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = DividerColor.copy(alpha = 0.25f),
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1f
            )
            if (draggingKeyId != null) {
                val gx = centerXForSlot(dragSnapSlot)
                drawLine(
                    color = Color(0xFF4FC3F7).copy(alpha = 0.65f),
                    start = Offset(gx, 0f),
                    end = Offset(gx, size.height),
                    strokeWidth = 2f
                )
                // Target slot highlight
                val left = gx - slotWidthPx * 0.5f
                drawRect(
                    color = Color(0xFF4FC3F7).copy(alpha = 0.12f),
                    topLeft = Offset(left, 0f),
                    size = Size(slotWidthPx, size.height)
                )
            }
        }

        val keysSnapshot = remember(keyframes, timelineVersion) { keyframes.toList() }
        keysSnapshot.forEach { kf ->
            val isDragging = draggingKeyId == kf.id
            val centerX = if (isDragging) dragCenterX else centerXForSlot(kf.timeSlot)
            if (!isDragging &&
                (kf.timeSlot < firstVisibleColumn - 1 || kf.timeSlot > lastVisibleColumn + 1)
            ) {
                return@forEach
            }
            val color = cameraInterpolationColor(kf.interpolation)
            val diamond = if (isDragging) 14.dp else 11.dp
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (centerX - with(density) { diamond.toPx() } * 0.5f).roundToInt(),
                            0
                        )
                    }
                    .size(width = diamond, height = CAMERA_LANE_HEIGHT)
                    .zIndex(if (isDragging) 4f else 1f)
                    .testTag(UiTestTags.timelineCameraKeyframe(kf.id)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(diamond)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.minDimension / 2f
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                    drawPath(path, color)
                    // HOLD: square core mark so cuts are obvious.
                    if (kf.interpolation == com.animation.libelulart.model.CameraInterpolation.HOLD) {
                        val s = r * 0.35f
                        drawRect(
                            color = Color.White.copy(alpha = 0.9f),
                            topLeft = Offset(cx - s, cy - s),
                            size = Size(s * 2f, s * 2f)
                        )
                    }
                    if (isDragging) {
                        drawPath(path, Color.White.copy(alpha = 0.4f), style = Stroke(1.5f))
                    }
                }
            }
        }

        // Tap menu: pick interpolation type / edit / delete
        val menuKf = menuKeyId?.let { id -> keyframes.firstOrNull { it.id == id } }
        if (menuKf != null) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { menuKeyId = null },
                offset = with(density) {
                    DpOffset(menuAnchorX.toDp() - 72.dp, CAMERA_LANE_HEIGHT)
                },
                modifier = Modifier
                    .background(DarkSurfaceVariant, RoundedCornerShape(12.dp))
                    .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":keyMenu")
            ) {
                Text(
                    text = "Keyframe · frame ${menuKf.timeSlot + 1}",
                    color = Color(0xFF4FC3F7),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
                DropdownMenuItem(
                    text = { Text("Editar pose", color = Color.White, fontSize = 13.sp) },
                    onClick = {
                        val id = menuKf.id
                        menuKeyId = null
                        viewModel.openCameraKeyframe(id)
                    }
                )
                Text(
                    text = "Tipo de movimiento",
                    color = TextDimmed,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
                )
                com.animation.libelulart.model.CameraInterpolation.entries.forEach { type ->
                    val selected = menuKf.interpolation == type
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(cameraInterpolationColor(type))
                                )
                                Text(
                                    text = cameraInterpolationLabel(type),
                                    color = if (selected) Color.White else TextPrimary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 13.sp
                                )
                                if (selected) {
                                    Text("\u2713", color = Color(0xFF4FC3F7), fontSize = 12.sp)
                                }
                            }
                        },
                        onClick = {
                            viewModel.setCameraKeyframeInterpolation(menuKf.id, type)
                            // BEZIER opens the ease editor from the VM; keep menu closed.
                            menuKeyId = null
                        }
                    )
                }
                DropdownMenuItem(
                    text = {
                        Text(
                            if (menuKf.interpolation == com.animation.libelulart.model.CameraInterpolation.BEZIER) {
                                "Editar curva Bézier…"
                            } else {
                                "Curva Bézier avanzada…"
                            },
                            color = Color(0xFFFF8A65),
                            fontSize = 13.sp
                        )
                    },
                    onClick = {
                        val id = menuKf.id
                        menuKeyId = null
                        viewModel.openCameraEaseEditor(id)
                    }
                )
                DropdownMenuItem(
                    text = { Text("Eliminar", color = Color(0xFFFF8A80), fontSize = 13.sp) },
                    onClick = {
                        val id = menuKf.id
                        menuKeyId = null
                        viewModel.removeCameraKeyframe(id)
                    }
                )
            }
        }
    }
}
