package com.animation.libelulart.ui.timeline

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineGeometry
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineViewportState
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

private val RULER_HEIGHT = 34.dp
private val TIMELINE_ROW_HEIGHT = 64.dp
private val TIMELINE_GRID_PADDING = 12.dp
private val TIMELINE_VERTICAL_SPACING = 8.dp
private val FPS_PRESETS = listOf(8, 12, 24, 30)
private val TIMELINE_BUTTON_SIZE = 32.dp
private val PLAYHEAD_HIT_WIDTH = 38.dp
private val PLAYHEAD_GRIP_WIDTH = 22.dp
private val PLAYHEAD_GRIP_HEIGHT = 14.dp
private val ONION_COLOR_PRESETS = listOf(
    0xFFFF6B8A,
    0xFFFF9F43,
    0xFFFFE66D,
    0xFF6BCB77,
    0xFF4D96FF,
    0xFFB983FF,
    0xFF000000
)
private val BLOCK_DRAG_EXCLUSION = 18.dp
private val TIMELINE_AUTO_SCROLL_EDGE = 44.dp
private val TIMELINE_AUTO_SCROLL_STEP = 28.dp
private val TIMELINE_ZOOM_WHEEL_WIDTH = 34.dp
private val TIMELINE_ZOOM_WHEEL_GAP = 8.dp
private val TIMELINE_OVERVIEW_WHEEL_HEIGHT = 22.dp
private val TIMELINE_OVERVIEW_WHEEL_TOP_GAP = 6.dp
private const val TIMELINE_ZOOM_STEP_DEADZONE = 0.001f
private const val TIMELINE_PAN_X_STEP_DEADZONE_PX = 0.12f
private const val TIMELINE_PAN_Y_STEP_DEADZONE_PX = 0.18f
private const val TIMELINE_PINCH_VERTICAL_PAN_FACTOR = 0.15f
private const val TIMELINE_SCROLL_X_SMOOTHING = 0.72f
private const val TIMELINE_SCROLL_Y_SMOOTHING = 0.42f
private const val TIMELINE_ZOOM_SMOOTHING = 0.80f
private const val TIMELINE_FLING_SAMPLE_WINDOW_MS = 90L
private const val TIMELINE_FLING_MIN_SPEED_PX_PER_SEC = 1050f
private const val TIMELINE_FLING_MAX_SPEED_PX_PER_SEC = 2200f
private const val TIMELINE_FLING_STOP_SPEED_PX_PER_SEC = 90f
private const val TIMELINE_FLING_FRICTION_PER_FRAME = 0.72f
private const val TIMELINE_FLING_MAX_DURATION_MS = 200L
private const val TIMELINE_MEANINGFUL_ZOOM_THRESHOLD = 0.035f
private const val EXTRA_TIMELINE_COLUMNS = 6
private const val EXTRA_TIMELINE_ROWS = 3

@Composable
fun Timeline(
    viewModel: AnimationViewModel,
    timelineHeight: Dp,
    onHeightChange: (Float) -> Unit,
    showLayersPanel: Boolean = false,
    onToggleLayersPanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val timelineVersion = viewModel.timelineVersion
    val renderState = viewModel.getTimelineRenderState()
    val density = LocalDensity.current
    var fpsMenuExpanded by remember { mutableStateOf(false) }
    var frameActionsMenuExpanded by remember { mutableStateOf(false) }
    var onionMenuExpanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var gestureViewportOverride by remember { mutableStateOf<TimelineViewportState?>(null) }
    var panFlingJob by remember { mutableStateOf<Job?>(null) }
    val displayViewport = gestureViewportOverride ?: renderState.viewport
    val displayRenderOffsetX = 0f
    val placements = renderState.placements
    val blocksById = viewModel.getBlocks().associateBy { it.id }
    val overviewScaleX = viewModel.timelineOverviewScaleX.coerceIn(0.22f, 1f)
    val overviewScaleY = viewModel.timelineOverviewScaleY.coerceIn(0.35f, 1f)
    val frameSlotWidth = BASE_FRAME_WIDTH * timelineFrameSlotMultiplier(
        fps = viewModel.project.fps,
        zoom = displayViewport.zoom
    ) * overviewScaleX
    val rowHeight = TIMELINE_ROW_HEIGHT * overviewScaleY
    val rowSpacing = TIMELINE_VERTICAL_SPACING * overviewScaleY
    val totalColumns = maxOf(
        viewModel.getFrameCount() + EXTRA_TIMELINE_COLUMNS,
        (placements.maxOfOrNull { it.timeIndex + viewModel.getBlockDurationUnits(it.blockId) } ?: 1) + 4
    )
    val totalRows = maxOf(3, (placements.maxOfOrNull { it.laneIndex } ?: 0) + EXTRA_TIMELINE_ROWS)
    val contentWidth = (TIMELINE_GRID_PADDING * 2) + (frameSlotWidth * totalColumns)
    val contentHeight = (TIMELINE_GRID_PADDING * 2) +
        (rowHeight * totalRows) +
        (rowSpacing * (totalRows - 1).coerceAtLeast(0))
    val stopPanFling: (Boolean) -> Unit = { commitCurrent ->
        val hadActiveFling = panFlingJob != null
        panFlingJob?.cancel()
        panFlingJob = null
        if (commitCurrent && hadActiveFling) {
            gestureViewportOverride?.let { flingViewport ->
                viewModel.updateTimelineViewport(
                    flingViewport.scrollX,
                    flingViewport.scrollY,
                    flingViewport.zoom
                )
            }
            gestureViewportOverride = null
        }
    }
    val cancelPanFling = { stopPanFling(true) }
    DisposableEffect(Unit) {
        onDispose {
            stopPanFling(false)
        }
    }
    val previewViewport: (TimelineViewportState) -> Unit = { nextViewport ->
        gestureViewportOverride = nextViewport
    }
    val previewRenderOffsetX: (Float) -> Unit = { _ -> }
    val commitViewport: (TimelineViewportState) -> Unit = { nextViewport ->
        stopPanFling(false)
        gestureViewportOverride = null
        viewModel.updateTimelineViewport(nextViewport.scrollX, nextViewport.scrollY, nextViewport.zoom)
    }
    val startPanFling: (
        TimelineViewportState,
        Float,
        Float,
        Float,
        Float,
        Float
    ) -> Unit = { startViewport, initialVelocityPxPerSec, flingContentWidthPx, flingContentHeightPx, flingViewportWidthPx, flingViewportHeightPx ->
        stopPanFling(false)
        val initialVelocity = initialVelocityPxPerSec
            .coerceIn(-TIMELINE_FLING_MAX_SPEED_PX_PER_SEC, TIMELINE_FLING_MAX_SPEED_PX_PER_SEC)
        if (abs(initialVelocity) < TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
            commitViewport(startViewport)
        } else {
            panFlingJob = coroutineScope.launch {
                var animatedViewport = startViewport
                var velocityPxPerSec = initialVelocity
                val startFrameNanos = withFrameNanos { it }
                var previousFrameNanos = startFrameNanos
                gestureViewportOverride = animatedViewport

                while (isActive) {
                    val frameNanos = withFrameNanos { it }
                    val elapsedMs = (frameNanos - startFrameNanos) / 1_000_000L
                    if (elapsedMs >= TIMELINE_FLING_MAX_DURATION_MS) break

                    val deltaMs = ((frameNanos - previousFrameNanos) / 1_000_000f).coerceAtLeast(1f)
                    previousFrameNanos = frameNanos
                    if (abs(velocityPxPerSec) < TIMELINE_FLING_STOP_SPEED_PX_PER_SEC) break

                    val nextViewport = TimelineLayoutEngine.clampViewport(
                        viewport = animatedViewport.copy(
                            scrollX = animatedViewport.scrollX - (velocityPxPerSec * (deltaMs / 1000f))
                        ),
                        contentWidthPx = flingContentWidthPx,
                        contentHeightPx = flingContentHeightPx,
                        viewportWidthPx = flingViewportWidthPx,
                        viewportHeightPx = flingViewportHeightPx
                    )
                    if (abs(nextViewport.scrollX - animatedViewport.scrollX) < 0.1f) break

                    animatedViewport = nextViewport
                    gestureViewportOverride = animatedViewport
                    val decay = TIMELINE_FLING_FRICTION_PER_FRAME.pow(deltaMs / 16.6667f)
                    velocityPxPerSec *= decay
                }

                panFlingJob = null
                commitViewport(animatedViewport)
            }
        }
    }
    val currentViewportProvider = {
        gestureViewportOverride ?: viewModel.timelineViewport
    }
    val currentRenderOffsetXProvider = {
        0f
    }
    val applyHorizontalOverviewScale: (Float, Float) -> Unit = { requestedScale, bodyViewportWidthPx ->
        stopPanFling(false)
        gestureViewportOverride = null
        val currentViewport = viewModel.timelineViewport
        val currentScale = viewModel.timelineOverviewScaleX.coerceIn(0.22f, 1f)
        val newScale = requestedScale.coerceIn(0.22f, 1f)
        if (abs(newScale - currentScale) >= 0.0001f) {
            val scaleFactor = newScale / currentScale
            val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
            val viewportCenterX = bodyViewportWidthPx * 0.5f
            val focusContentX = currentViewport.scrollX + viewportCenterX
            val focusRelativeX = (focusContentX - paddingPx).coerceAtLeast(0f)
            val newFocusContentX = paddingPx + (focusRelativeX * scaleFactor)
            val baseFrameWidthPx = with(density) { BASE_FRAME_WIDTH.toPx() }
            val newContentWidthPx = (paddingPx * 2f) +
                (
                    baseFrameWidthPx *
                        timelineFrameSlotMultiplier(viewModel.project.fps, currentViewport.zoom) *
                        newScale *
                        totalColumns
                    )
            val maxScrollX = maxOf(0f, newContentWidthPx - bodyViewportWidthPx)
            val newScrollX = (newFocusContentX - viewportCenterX).coerceIn(0f, maxScrollX)
            viewModel.updateTimelineOverviewScaleX(newScale)
            viewModel.updateTimelineViewport(
                scrollX = newScrollX,
                scrollY = currentViewport.scrollY,
                zoom = currentViewport.zoom
            )
        }
    }
    val applyVerticalOverviewScale: (Float, Float) -> Unit = { requestedScale, bodyViewportHeightPx ->
        stopPanFling(false)
        gestureViewportOverride = null
        val currentViewport = viewModel.timelineViewport
        val currentScale = viewModel.timelineOverviewScaleY.coerceIn(0.35f, 1f)
        val newScale = requestedScale.coerceIn(0.35f, 1f)
        if (abs(newScale - currentScale) >= 0.0001f) {
            val scaleFactor = newScale / currentScale
            val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
            val viewportCenterY = bodyViewportHeightPx * 0.5f
            val focusContentY = currentViewport.scrollY + viewportCenterY
            val focusRelativeY = (focusContentY - paddingPx).coerceAtLeast(0f)
            val newFocusContentY = paddingPx + (focusRelativeY * scaleFactor)
            val rowHeightPx = with(density) { TIMELINE_ROW_HEIGHT.toPx() } * newScale
            val rowSpacingPx = with(density) { TIMELINE_VERTICAL_SPACING.toPx() } * newScale
            val newContentHeightPx = (paddingPx * 2f) +
                (rowHeightPx * totalRows) +
                (rowSpacingPx * (totalRows - 1).coerceAtLeast(0))
            val maxScrollY = maxOf(0f, newContentHeightPx - bodyViewportHeightPx)
            val centeredScrollY = (newFocusContentY - viewportCenterY).coerceIn(0f, maxScrollY)
            val keepTopPinned = currentViewport.scrollY <= paddingPx
            val newScrollY = if (keepTopPinned) 0f else centeredScrollY
            viewModel.updateTimelineOverviewScaleY(newScale)
            viewModel.updateTimelineViewport(
                scrollX = currentViewport.scrollX,
                scrollY = newScrollY,
                zoom = currentViewport.zoom
            )
        }
    }

    val toggleFpsMenu = {
        fpsMenuExpanded = !fpsMenuExpanded
        if (fpsMenuExpanded) frameActionsMenuExpanded = false
        if (fpsMenuExpanded) onionMenuExpanded = false
    }
    val toggleFrameActionsMenu = {
        frameActionsMenuExpanded = !frameActionsMenuExpanded
        if (frameActionsMenuExpanded) fpsMenuExpanded = false
        if (frameActionsMenuExpanded) onionMenuExpanded = false
    }
    val openOnionMenu = {
        onionMenuExpanded = true
        fpsMenuExpanded = false
        frameActionsMenuExpanded = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(timelineHeight)
            .background(DarkBackground)
    ) {
        TimelineResizeHandle(onHeightChange = onHeightChange)
        TimelineHeader(
            viewModel = viewModel,
            showLayersPanel = showLayersPanel,
            onToggleLayersPanel = onToggleLayersPanel,
            onionMenuExpanded = onionMenuExpanded,
            frameActionsMenuExpanded = frameActionsMenuExpanded,
            fpsMenuExpanded = fpsMenuExpanded,
            onOpenOnionMenu = openOnionMenu,
            onToggleFrameActionsMenu = toggleFrameActionsMenu,
            onToggleFpsMenu = toggleFpsMenu,
            onDismissOnionMenu = { onionMenuExpanded = false },
            onDismissFrameActionsMenu = { frameActionsMenuExpanded = false },
            onDismissFpsMenu = { fpsMenuExpanded = false }
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val bodyAreaWidth = maxWidth - TIMELINE_ZOOM_WHEEL_WIDTH - TIMELINE_ZOOM_WHEEL_GAP
            val overviewWheelWidth = (bodyAreaWidth * 0.42f).coerceAtLeast(132.dp)
            val overviewWheelStart = (bodyAreaWidth - overviewWheelWidth) / 2
            val bodyViewportWidthPx = with(density) {
                (maxWidth - TIMELINE_ZOOM_WHEEL_WIDTH - TIMELINE_ZOOM_WHEEL_GAP).toPx().coerceAtLeast(1f)
            }
            val bodyViewportHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
            Row(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                    TimelineRuler(
                        viewModel = viewModel,
                        totalColumns = totalColumns,
                        contentWidth = contentWidth,
                        frameSlotWidth = frameSlotWidth,
                        viewport = displayViewport,
                        currentViewportProvider = currentViewportProvider,
                        renderOffsetX = displayRenderOffsetX,
                        currentRenderOffsetXProvider = currentRenderOffsetXProvider,
                        onPreviewViewport = previewViewport,
                        onPreviewRenderOffsetX = previewRenderOffsetX,
                        onCommitViewport = commitViewport,
                        onStartPanFling = startPanFling,
                        onCancelPanFling = cancelPanFling,
                        modifier = Modifier.fillMaxWidth().height(RULER_HEIGHT).background(DarkBackground)
                    )
                    TimelineSurface(
                        viewModel = viewModel,
                        blocksById = blocksById,
                        placements = placements,
                        totalColumns = totalColumns,
                        totalRows = totalRows,
                        frameSlotWidth = frameSlotWidth,
                        rowHeight = rowHeight,
                        rowSpacing = rowSpacing,
                        contentWidth = contentWidth,
                        contentHeight = contentHeight,
                        viewport = displayViewport,
                        currentViewportProvider = currentViewportProvider,
                        renderOffsetX = displayRenderOffsetX,
                        currentRenderOffsetXProvider = currentRenderOffsetXProvider,
                        onPreviewViewport = previewViewport,
                        onPreviewRenderOffsetX = previewRenderOffsetX,
                        onCommitViewport = commitViewport,
                        onStartPanFling = startPanFling,
                        onCancelPanFling = cancelPanFling,
                        shouldCommitViewportClamp = gestureViewportOverride == null,
                        modifier = Modifier.fillMaxWidth().weight(1f).background(DarkPanel)
                    )
                }
                Spacer(modifier = Modifier.width(TIMELINE_ZOOM_WHEEL_GAP))
                TimelineZoomWheel(
                    scale = overviewScaleX,
                    onScaleChange = { applyHorizontalOverviewScale(it, bodyViewportWidthPx) },
                    modifier = Modifier
                        .width(TIMELINE_ZOOM_WHEEL_WIDTH)
                        .fillMaxHeight()
                )
            }
        }
        TimelineFooter(
            timestamp = viewModel.getTimestamp(),
            fps = viewModel.project.fps,
            verticalScale = overviewScaleY,
            onVerticalScaleChange = {
                applyVerticalOverviewScale(
                    it,
                    with(density) { timelineHeight.toPx().coerceAtLeast(1f) }
                )
            },
            onToggleFpsMenu = toggleFpsMenu
        )
    }
}

@Composable
private fun TimelineResizeHandle(onHeightChange: (Float) -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(12.dp).pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                if (dragAmount.y != 0f) onHeightChange(-dragAmount.y)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.width(48.dp).height(4.dp)
                .background(DividerColor, RoundedCornerShape(999.dp))
        )
    }
}

@Composable
private fun TimelineHeader(
    viewModel: AnimationViewModel,
    showLayersPanel: Boolean,
    onToggleLayersPanel: () -> Unit,
    onionMenuExpanded: Boolean,
    frameActionsMenuExpanded: Boolean,
    fpsMenuExpanded: Boolean,
    onOpenOnionMenu: () -> Unit,
    onToggleFrameActionsMenu: () -> Unit,
    onToggleFpsMenu: () -> Unit,
    onDismissOnionMenu: () -> Unit,
    onDismissFrameActionsMenu: () -> Unit,
    onDismissFpsMenu: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = viewModel.project.name,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        TimelineIconButton(
            icon = if (viewModel.isPlaying) TimelineIcons.Pause else TimelineIcons.Play,
            contentDescription = "Play",
            active = viewModel.isPlaying,
            onClick = viewModel::togglePlayback
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.OnionSkin,
            contentDescription = "Onion Skin",
            active = viewModel.onionSkinSettings.enabled,
            onClick = viewModel::toggleOnionSkin,
            onLongClick = onOpenOnionMenu
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.Layers,
            contentDescription = "Layers",
            active = showLayersPanel,
            onClick = onToggleLayersPanel
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TimelineIconButton(
                    icon = TimelineIcons.FrameActions,
                    contentDescription = "Frame Actions",
                    onClick = onToggleFrameActionsMenu
                )
                Spacer(modifier = Modifier.width(6.dp))
                TimelineIconButton(
                    icon = TimelineIcons.Fps,
                    contentDescription = "FPS",
                    isWide = true,
                    onClick = onToggleFpsMenu
                )
            }

            DropdownMenu(
                modifier = Modifier.background(DarkPanel),
                expanded = onionMenuExpanded,
                onDismissRequest = onDismissOnionMenu,
                offset = DpOffset(x = (-186).dp, y = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(242.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Onion Skin",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Activado", color = TextDimmed, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = viewModel.onionSkinSettings.enabled,
                            onCheckedChange = { viewModel.setOnionSkinEnabled(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OnionSliderRow(
                        label = "Frames previos",
                        valueText = viewModel.onionSkinSettings.previousFrames.toString(),
                        value = viewModel.onionSkinSettings.previousFrames.toFloat(),
                        valueRange = 1f..5f,
                        onValueChange = { viewModel.setOnionSkinPreviousFrames(it.roundToInt().coerceIn(1, 5)) }
                    )
                    OnionSliderRow(
                        label = "Frames proximos",
                        valueText = viewModel.onionSkinSettings.nextFrames.toString(),
                        value = viewModel.onionSkinSettings.nextFrames.toFloat(),
                        valueRange = 1f..5f,
                        onValueChange = { viewModel.setOnionSkinNextFrames(it.roundToInt().coerceIn(1, 5)) }
                    )
                    OnionSliderRow(
                        label = "Opacidad previa",
                        valueText = "${(viewModel.onionSkinSettings.previousOpacity * 100f).roundToInt()}%",
                        value = viewModel.onionSkinSettings.previousOpacity,
                        valueRange = 0f..1f,
                        onValueChange = { viewModel.setOnionSkinPreviousOpacity(it) }
                    )
                    OnionSliderRow(
                        label = "Opacidad proxima",
                        valueText = "${(viewModel.onionSkinSettings.nextOpacity * 100f).roundToInt()}%",
                        value = viewModel.onionSkinSettings.nextOpacity,
                        valueRange = 0f..1f,
                        onValueChange = { viewModel.setOnionSkinNextOpacity(it) }
                    )
                    Text("Color previo", color = TextDimmed, fontSize = 10.sp)
                    OnionColorRow(
                        selectedColor = viewModel.onionSkinSettings.previousColor,
                        onColorSelected = viewModel::setOnionSkinPreviousColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Color proximo", color = TextDimmed, fontSize = 10.sp)
                    OnionColorRow(
                        selectedColor = viewModel.onionSkinSettings.nextColor,
                        onColorSelected = viewModel::setOnionSkinNextColor
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Mantener presionado: 500 ms",
                        color = TextDimmed.copy(alpha = 0.72f),
                        fontSize = 9.sp
                    )
                }
            }

            DropdownMenu(
                expanded = frameActionsMenuExpanded,
                onDismissRequest = onDismissFrameActionsMenu,
                offset = DpOffset(x = (-56).dp, y = (-146).dp)
            ) {
                DropdownMenuItem(
                    text = { Text("Agregar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.addFrame()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Duplicar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.duplicateFrame()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Borrar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.deleteFrame()
                    }
                )
            }

            DropdownMenu(
                expanded = fpsMenuExpanded,
                onDismissRequest = onDismissFpsMenu,
                offset = DpOffset(x = 0.dp, y = (-196).dp)
            ) {
                FPS_PRESETS.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text("$preset FPS") },
                        onClick = {
                            onDismissFpsMenu()
                            viewModel.updateCurrentProjectFps(preset)
                        }
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun TimelineIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    isWide: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(width = if (isWide) 42.dp else TIMELINE_BUTTON_SIZE, height = TIMELINE_BUTTON_SIZE)
            .background(if (active) AccentPink.copy(alpha = 0.18f) else DarkSurface, RoundedCornerShape(11.dp))
            .border(
                1.dp,
                if (active) AccentPink.copy(alpha = 0.95f) else DividerColor.copy(alpha = 0.35f),
                RoundedCornerShape(11.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) AccentPink else TextPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun OnionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextDimmed, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = TextPrimary, fontSize = 10.sp)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AccentPink,
                activeTrackColor = AccentPink.copy(alpha = 0.9f),
                inactiveTrackColor = DividerColor.copy(alpha = 0.6f)
            )
        )
    }
}

@Composable
private fun OnionColorRow(
    selectedColor: Int,
    onColorSelected: (Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ONION_COLOR_PRESETS.forEach { colorValue ->
            val selected = selectedColor == colorValue.toInt()
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(20.dp)
                    .background(Color(colorValue), CircleShape)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) AccentPink else DividerColor,
                        shape = CircleShape
                    )
                    .clickable { onColorSelected(colorValue.toInt()) }
            )
        }
    }
}

@Composable
private fun TimelineRuler(
    viewModel: AnimationViewModel,
    totalColumns: Int,
    contentWidth: Dp,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    currentViewportProvider: () -> TimelineViewportState,
    renderOffsetX: Float,
    currentRenderOffsetXProvider: () -> Float,
    onPreviewViewport: (TimelineViewportState) -> Unit,
    onPreviewRenderOffsetX: (Float) -> Unit,
    onCommitViewport: (TimelineViewportState) -> Unit,
    onStartPanFling: (TimelineViewportState, Float, Float, Float, Float, Float) -> Unit,
    onCancelPanFling: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val playheadHitWidthPx = with(density) { PLAYHEAD_HIT_WIDTH.toPx() }
    val playheadGripWidthPx = with(density) { PLAYHEAD_GRIP_WIDTH.toPx() }
    val playheadGeometry = TimelineGeometry(slotWidthPx, 0f, 0f, paddingPx)
    val latestTotalColumns by rememberUpdatedState(totalColumns)

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val transformModifier = rememberTimelineTransformModifier(
            viewModel = viewModel,
            viewport = viewport,
            contentWidthPx = contentWidthPx,
            contentHeightPx = with(density) { RULER_HEIGHT.toPx() },
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = with(density) { RULER_HEIGHT.toPx() },
            allowVerticalPan = false,
            onPreviewViewport = onPreviewViewport,
            onPreviewRenderOffsetX = onPreviewRenderOffsetX,
            onCommitViewport = onCommitViewport,
            onStartPanFling = onStartPanFling,
            onCancelPanFling = onCancelPanFling
        )
        val effectiveScrollX = viewport.scrollX - renderOffsetX
        val playheadX = paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - effectiveScrollX
        val firstVisibleColumn = ((effectiveScrollX - paddingPx) / slotWidthPx).toInt().coerceAtLeast(0)
        val lastVisibleColumn = ceil((effectiveScrollX + viewportWidthPx - paddingPx) / slotWidthPx)
            .toInt().coerceAtMost(totalColumns - 1)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(transformModifier)
                .pointerInput(slotWidthPx, paddingPx) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        onCancelPanFling()
                        val pointerId = down.id
                        val startPosition = down.position
                        val dynamicMaxSlot = (latestTotalColumns - 1).coerceAtLeast(0).toFloat()
                        viewModel.clearStaleTimelineInteractionLock()

                        val viewportNow = currentViewportProvider()
                        val renderOffsetNow = currentRenderOffsetXProvider()
                        val playheadCenterViewportX =
                            paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) -
                                (viewportNow.scrollX - renderOffsetNow)
                        val playheadHit = abs(startPosition.x - playheadCenterViewportX) <= (playheadHitWidthPx * 0.5f)

                        if (playheadHit) {
                            val anchorPx = playheadCenterViewportX - startPosition.x
                            val startSlot = TimelineLayoutEngine.clampSlot(
                                TimelineLayoutEngine.playheadSlotFromContentX(
                                contentX = viewportNow.scrollX + playheadCenterViewportX - renderOffsetNow,
                                geometry = playheadGeometry
                                ),
                                dynamicMaxSlot
                            )
                            if (!viewModel.beginPlayheadScrub(startSlot, anchorPx)) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginPlayheadScrub(startSlot, anchorPx)) return@awaitEachGesture
                            }

                            try {
                                down.consume()

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    val liveViewport = currentViewportProvider()
                                    val liveRenderOffset = currentRenderOffsetXProvider()
                                    val liveAnchor = viewModel.timelineScrubSession?.playheadDragAnchorPx ?: anchorPx
                                    val playheadCenterX = change.position.x + liveAnchor
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = liveViewport.scrollX + playheadCenterX - liveRenderOffset,
                                            geometry = playheadGeometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.updatePlayheadScrub(slot)
                                    change.consume()
                                }
                            } finally {
                                viewModel.endPlayheadScrub()
                            }
                            return@awaitEachGesture
                        }

                        viewModel.clearStaleTimelineInteractionLock()
                        if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                            return@awaitEachGesture
                        }

                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (!moved) {
                                    val tapViewport = currentViewportProvider()
                                    val tapRenderOffset = currentRenderOffsetXProvider()
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = tapViewport.scrollX + change.position.x - tapRenderOffset,
                                            geometry = playheadGeometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.selectFrameAtSlot(slot)
                                    change.consume()
                                }
                                return@awaitEachGesture
                            }
                            if (!moved && (change.position - startPosition).getDistance() > 6f) {
                                moved = true
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (column in firstVisibleColumn..lastVisibleColumn) {
                    val x = paddingPx + (column * slotWidthPx) - effectiveScrollX
                    drawLine(DividerColor.copy(alpha = 0.28f), Offset(x, 0f), Offset(x, size.height), 1f)
                }
            }
            for (column in firstVisibleColumn..lastVisibleColumn) {
                val screenX = paddingPx + (column * slotWidthPx) - effectiveScrollX
                Box(
                    modifier = Modifier.offset { IntOffset(screenX.roundToInt(), 0) }.width(frameSlotWidth).fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${column + 1}",
                        color = if (column == viewModel.currentFrameIndex) AccentPink else TextDimmed,
                        fontSize = 10.sp,
                        fontWeight = if (column == viewModel.currentFrameIndex) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
            Box(
                modifier = Modifier.offset { IntOffset((playheadX - 1f).roundToInt(), 0) }
                    .width(2.dp).fillMaxSize().background(AccentPink).zIndex(2f)
            )
            Box(
                modifier = Modifier.offset {
                    IntOffset(
                        x = (playheadX - (playheadGripWidthPx * 0.5f)).roundToInt(),
                        y = with(density) { 2.dp.roundToPx() }
                    )
                }
                    .width(PLAYHEAD_GRIP_WIDTH)
                    .height(PLAYHEAD_GRIP_HEIGHT)
                    .background(AccentPink, RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp, topStart = 6.dp, topEnd = 6.dp))
                    .border(1.dp, AccentPink.copy(alpha = 0.95f), RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp, topStart = 6.dp, topEnd = 6.dp))
                    .zIndex(4f)
            )
        }
    }
}

@Composable
private fun TimelineSurface(
    viewModel: AnimationViewModel,
    blocksById: Map<Long, TimelineBlock>,
    placements: List<TimelineBlockPlacement>,
    totalColumns: Int,
    totalRows: Int,
    frameSlotWidth: Dp,
    rowHeight: Dp,
    rowSpacing: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    viewport: TimelineViewportState,
    currentViewportProvider: () -> TimelineViewportState,
    renderOffsetX: Float,
    currentRenderOffsetXProvider: () -> Float,
    onPreviewViewport: (TimelineViewportState) -> Unit,
    onPreviewRenderOffsetX: (Float) -> Unit,
    onCommitViewport: (TimelineViewportState) -> Unit,
    onStartPanFling: (TimelineViewportState, Float, Float, Float, Float, Float) -> Unit,
    onCancelPanFling: () -> Unit,
    shouldCommitViewportClamp: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val rowHeightPx = with(density) { rowHeight.toPx() }
    val rowSpacingPx = with(density) { rowSpacing.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val contentHeightPx = with(density) { contentHeight.toPx() }
    val geometry = TimelineGeometry(slotWidthPx, rowHeightPx, rowSpacingPx, paddingPx)
    val latestPlacements by rememberUpdatedState(placements)
    val latestBlocksById by rememberUpdatedState(blocksById)
    val latestTotalColumns by rememberUpdatedState(totalColumns)
    val autoScrollEdgePx = with(density) { TIMELINE_AUTO_SCROLL_EDGE.toPx() }
    val autoScrollStepPx = with(density) { TIMELINE_AUTO_SCROLL_STEP.toPx() }
    val dragExclusionPx = with(density) { BLOCK_DRAG_EXCLUSION.toPx() }
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val transformModifier = rememberTimelineTransformModifier(
            viewModel = viewModel,
            viewport = viewport,
            contentWidthPx = contentWidthPx,
            contentHeightPx = contentHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            allowVerticalPan = true,
            onPreviewViewport = onPreviewViewport,
            onPreviewRenderOffsetX = onPreviewRenderOffsetX,
            onCommitViewport = onCommitViewport,
            onStartPanFling = onStartPanFling,
            onCancelPanFling = onCancelPanFling
        )

        LaunchedEffect(contentWidthPx, contentHeightPx, viewportWidthPx, viewportHeightPx, viewport, shouldCommitViewportClamp) {
            val clamped = TimelineLayoutEngine.clampViewport(
                viewport = viewport,
                contentWidthPx = contentWidthPx,
                contentHeightPx = contentHeightPx,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx
            )
            if (shouldCommitViewportClamp && clamped != viewport) {
                viewModel.updateTimelineViewport(clamped.scrollX, clamped.scrollY, clamped.zoom)
            }
        }

        val effectiveScrollX = viewport.scrollX - renderOffsetX
        val playheadX = paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - effectiveScrollX
        val rowStep = rowHeightPx + rowSpacingPx
        val firstVisibleColumn = ((effectiveScrollX - paddingPx) / slotWidthPx).toInt().coerceAtLeast(0)
        val lastVisibleColumn = ceil((effectiveScrollX + viewportWidthPx - paddingPx) / slotWidthPx)
            .toInt().coerceAtMost(totalColumns)
        val firstVisibleRow = ((viewport.scrollY - paddingPx) / rowStep).toInt().coerceAtLeast(0)
        val lastVisibleRow = ceil((viewport.scrollY + viewportHeightPx - paddingPx) / rowStep)
            .toInt().coerceAtMost(totalRows)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(transformModifier)
                .pointerInput(slotWidthPx, rowHeightPx, rowSpacingPx, paddingPx) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        onCancelPanFling()
                        val pointerId = down.id
                        val startViewportPosition = down.position
                        val dynamicMaxSlot = (latestTotalColumns - 1).coerceAtLeast(0).toFloat()
                        viewModel.clearStaleTimelineInteractionLock()
                        val startViewport = currentViewportProvider()
                        val startRenderOffsetX = currentRenderOffsetXProvider()
                        val downContentX = startViewport.scrollX + startViewportPosition.x - startRenderOffsetX
                        val downContentY = startViewport.scrollY + startViewportPosition.y
                        val downHit = TimelineLayoutEngine.hitTestBlock(
                            placements = latestPlacements,
                            blocksById = latestBlocksById,
                            contentX = downContentX,
                            contentY = downContentY,
                            geometry = geometry
                        )

                        val isResizeZone = downHit != null &&
                            TimelineLayoutEngine.hitTestResizeGrip(
                                hit = downHit,
                                contentX = downContentX,
                                gripWidthPx = dragExclusionPx
                            )

                        if (isResizeZone) {
                            if (
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE &&
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                            ) {
                                return@awaitEachGesture
                            }
                            if (!viewModel.beginBlockResize(
                                    blockId = downHit.blockId,
                                    startTimeIndex = downHit.placement.timeIndex,
                                    initialDurationUnits = viewModel.getBlockDurationUnits(downHit.blockId),
                                    anchorLeftContentX = downHit.leftPx,
                                    initialPointerContentX = downContentX,
                                    laneIndex = downHit.placement.laneIndex
                                )
                            ) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginBlockResize(
                                        blockId = downHit.blockId,
                                        startTimeIndex = downHit.placement.timeIndex,
                                        initialDurationUnits = viewModel.getBlockDurationUnits(downHit.blockId),
                                        anchorLeftContentX = downHit.leftPx,
                                        initialPointerContentX = downContentX,
                                        laneIndex = downHit.placement.laneIndex
                                    )
                                ) {
                                    return@awaitEachGesture
                                }
                            }

                            if (viewModel.currentBlockId != downHit.blockId) {
                                viewModel.selectBlock(downHit.blockId)
                            }

                            try {
                                down.consume()
                                viewModel.updateBlockResize(downContentX, slotWidthPx)
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    if (event.changes.count { it.pressed } >= 2) break

                                    var liveViewport = currentViewportProvider()
                                    val autoScroll = TimelineLayoutEngine.computeAutoScrollDelta(
                                        pointerViewportX = change.position.x,
                                        pointerViewportY = change.position.y,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        edgeThresholdPx = autoScrollEdgePx,
                                        maxStepPx = autoScrollStepPx,
                                        allowVertical = false
                                    )
                                    if (autoScroll != Offset.Zero) {
                                        viewModel.updateTimelineViewport(
                                            scrollX = liveViewport.scrollX + autoScroll.x,
                                            scrollY = liveViewport.scrollY,
                                            zoom = liveViewport.zoom
                                        )
                                        liveViewport = currentViewportProvider()
                                    }

                                    val pointerContentX =
                                        liveViewport.scrollX + change.position.x - currentRenderOffsetXProvider()
                                    viewModel.updateBlockResize(pointerContentX, slotWidthPx)
                                    change.consume()
                                }
                            } finally {
                                if (viewModel.timelineResizeSession?.blockId == downHit.blockId) {
                                    viewModel.endBlockResize()
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
                            return@awaitEachGesture
                        }

                        if (downHit != null) {
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                return@awaitEachGesture
                            }

                            val pointerOffsetInBlock = Offset(
                                x = (downContentX - downHit.leftPx).coerceIn(0f, downHit.widthPx),
                                y = (downContentY - downHit.topPx).coerceIn(0f, downHit.heightPx)
                            )
                            if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                    return@awaitEachGesture
                                }
                            }
                            viewModel.selectBlock(downHit.blockId)
                            var didMove = false
                            try {
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    if (event.changes.count { it.pressed } >= 2) {
                                        break
                                    }

                                    val liveViewport = currentViewportProvider()
                                    val pointerContentX =
                                        liveViewport.scrollX + change.position.x - currentRenderOffsetXProvider()
                                    val pointerContentY = liveViewport.scrollY + change.position.y
                                    val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                    val targetTop = pointerContentY - pointerOffsetInBlock.y
                                    val targetSlot = TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                    val targetLane = TimelineLayoutEngine.laneFromContentY(targetTop, geometry)
                                    viewModel.updateBlockDrag(targetSlot, targetLane)

                                    val autoScroll = TimelineLayoutEngine.computeAutoScrollDelta(
                                        pointerViewportX = change.position.x,
                                        pointerViewportY = change.position.y,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        edgeThresholdPx = autoScrollEdgePx,
                                        maxStepPx = autoScrollStepPx,
                                        allowVertical = true
                                    )
                                    if (autoScroll != Offset.Zero) {
                                        viewModel.updateTimelineViewport(
                                            scrollX = liveViewport.scrollX + autoScroll.x,
                                            scrollY = liveViewport.scrollY + autoScroll.y,
                                            zoom = liveViewport.zoom
                                        )
                                    }

                                    if (!didMove && (change.position - startViewportPosition).getDistance() > 2f) {
                                        didMove = true
                                    }
                                    if (autoScroll != Offset.Zero) {
                                        didMove = true
                                    }
                                    change.consume()
                                }
                            } finally {
                                val activeDragBlock = viewModel.timelineDragSession?.draggedBlockId
                                if (activeDragBlock == downHit.blockId) {
                                    if (didMove) {
                                        viewModel.endBlockDrag()
                                    } else {
                                        viewModel.cancelBlockDrag()
                                        viewModel.selectBlock(downHit.blockId)
                                    }
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                            return@awaitEachGesture
                        }

                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (!moved) {
                                    val liveViewport = currentViewportProvider()
                                    val liveRenderOffsetX = currentRenderOffsetXProvider()
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = liveViewport.scrollX + change.position.x - liveRenderOffsetX,
                                            geometry = geometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.selectFrameAtSlot(slot)
                                    change.consume()
                                }
                                break
                            }
                            if (!moved && (change.position - startViewportPosition).getDistance() > 6f) {
                                moved = true
                            }
                        }
                    }
                }
        ) {
            val isTimelineTransforming =
                viewModel.activeTimelineInteraction == TimelineActiveInteraction.TRANSFORM_2_FINGERS
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (column in firstVisibleColumn..lastVisibleColumn) {
                    val x = paddingPx + (column * slotWidthPx) - effectiveScrollX
                    drawLine(
                        color = DividerColor.copy(alpha = if (column == viewModel.currentFrameIndex) 0.56f else 0.22f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = if (column == viewModel.currentFrameIndex) 2f else 1f
                    )
                }
                for (row in firstVisibleRow..lastVisibleRow) {
                    val y = paddingPx + (row * rowStep) - viewport.scrollY
                    drawLine(
                        color = DividerColor.copy(alpha = 0.18f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }
                drawRect(color = DividerColor.copy(alpha = 0.22f), style = Stroke(width = 1f))
            }

            Box(
                modifier = Modifier.offset { IntOffset((playheadX - 1f).roundToInt(), 0) }
                    .width(2.dp).fillMaxSize().background(AccentPink.copy(alpha = 0.95f)).zIndex(1f)
            )

            val stablePlacements = placements.sortedWith(
                compareBy<TimelineBlockPlacement> { it.laneIndex }
                    .thenBy { it.timeIndex }
                    .thenBy { it.zOrder }
                    .thenBy { it.blockId }
            )
            stablePlacements.forEach { placement ->
                key(placement.blockId, placement.timeIndex, viewModel.getBlockDurationUnits(placement.blockId)) {
                    val block = blocksById[placement.blockId]
                    if (block != null) {
                        val blockLeftPx = TimelineLayoutEngine.blockLeftPx(placement, geometry)
                    val blockTopPx = TimelineLayoutEngine.blockTopPx(placement, geometry)
                    val blockRightPx = blockLeftPx + (viewModel.getBlockDurationUnits(block.id) * slotWidthPx)
                    val blockBottomPx = blockTopPx + rowHeightPx
                    val shouldCull =
                        viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE &&
                            !isTimelineTransforming
                    val isVisible = !shouldCull ||
                        (
                            blockRightPx >= effectiveScrollX - slotWidthPx &&
                                    blockLeftPx <= effectiveScrollX + viewportWidthPx + slotWidthPx &&
                                    blockBottomPx >= viewport.scrollY - rowHeightPx &&
                                    blockTopPx <= viewport.scrollY + viewportHeightPx + rowHeightPx
                                )

                        if (isVisible) {
                            TimelineBlockCard(
                                viewModel = viewModel,
                                block = block,
                                placement = placement,
                                geometry = geometry,
                                frameSlotWidth = frameSlotWidth,
                                rowHeight = rowHeight,
                                viewport = viewport,
                                viewportWidthPx = viewportWidthPx,
                                renderOffsetX = renderOffsetX,
                                isTransforming = isTimelineTransforming
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineBlockCard(
    viewModel: AnimationViewModel,
    block: TimelineBlock,
    placement: TimelineBlockPlacement,
    geometry: TimelineGeometry,
    frameSlotWidth: Dp,
    rowHeight: Dp,
    viewport: TimelineViewportState,
    viewportWidthPx: Float,
    renderOffsetX: Float,
    isTransforming: Boolean
) {
    val blockLeftContentPx = TimelineLayoutEngine.blockLeftPx(placement, geometry)
    val baseLeftPx = TimelineLayoutEngine.blockLeftPx(placement, geometry) - (viewport.scrollX - renderOffsetX)
    val baseTopPx = TimelineLayoutEngine.blockTopPx(placement, geometry) - viewport.scrollY
    val isSelected = viewModel.currentBlockId == block.id
    val durationUnits = viewModel.getBlockDurationUnits(block.id)
    val blockWidthPx = durationUnits * geometry.slotWidthPx

    Box(
        modifier = Modifier
            .zIndex(if (isSelected) 4f else 2f)
            .offset {
                IntOffset(
                    x = baseLeftPx.roundToInt(),
                    y = baseTopPx.roundToInt()
                )
            }
    ) {
        Box(modifier = Modifier.height(rowHeight)) {
            FrameThumbnail(
                previewKey = viewModel.getBlockPreviewCacheKey(block.id),
                bitmapProvider = { viewModel.renderBlockComposite(block.id) },
                isSelected = isSelected,
                isDragging = viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_DRAG && isSelected,
                frameIndex = placement.timeIndex,
                durationUnits = durationUnits,
                frameSlotWidth = frameSlotWidth,
                frameHeight = rowHeight,
                showResizeRight = true,
                blockWidthPx = blockWidthPx,
                viewportScrollX = viewport.scrollX,
                viewportWidthPx = viewportWidthPx,
                blockLeftContentPx = blockLeftContentPx,
                renderOffsetX = renderOffsetX,
                isTransforming = isTransforming,
                onClick = {},
            )

            Box(
                modifier = Modifier.offset(x = 8.dp, y = 6.dp).size(24.dp)
                    .background(
                        if (isSelected) AccentPink.copy(alpha = 0.22f) else DarkSurface.copy(alpha = 0.85f),
                        CircleShape
                    )
                    .border(
                        1.dp,
                        if (isSelected) AccentPink.copy(alpha = 0.95f) else DividerColor.copy(alpha = 0.25f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${placement.laneIndex + 1}",
                    color = if (isSelected) AccentPink else TextDimmed,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun rememberTimelineTransformModifier(
    viewModel: AnimationViewModel,
    viewport: TimelineViewportState,
    contentWidthPx: Float,
    contentHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    allowVerticalPan: Boolean,
    onPreviewViewport: (TimelineViewportState) -> Unit,
    onPreviewRenderOffsetX: (Float) -> Unit,
    onCommitViewport: (TimelineViewportState) -> Unit,
    onStartPanFling: (TimelineViewportState, Float, Float, Float, Float, Float) -> Unit,
    onCancelPanFling: () -> Unit
): Modifier {
    val currentViewport by rememberUpdatedState(viewport)
    val previewViewport by rememberUpdatedState(onPreviewViewport)
    val previewRenderOffsetX by rememberUpdatedState(onPreviewRenderOffsetX)
    val commitViewport by rememberUpdatedState(onCommitViewport)
    val startPanFling by rememberUpdatedState(onStartPanFling)
    val cancelPanFling by rememberUpdatedState(onCancelPanFling)
    val beginTimelineTransform by rememberUpdatedState(viewModel::beginTimelineTransform)
    val endTimelineTransform by rememberUpdatedState(viewModel::endTimelineTransform)

    return Modifier.pointerInput(contentWidthPx, contentHeightPx, viewportWidthPx, viewportHeightPx, allowVerticalPan) {
        awaitEachGesture {
            val activePointers = mutableMapOf<PointerId, Offset>()
            val motionSamples = ArrayDeque<TimelineMotionSample>()
            var gestureViewport = currentViewport
            var ownsTransform = false
            var didTransform = false
            var lastCentroid: Offset? = null

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                event.changes.forEach { change ->
                    if (change.pressed) {
                        activePointers[change.id] = change.position
                    } else {
                        activePointers.remove(change.id)
                    }
                }

                if (activePointers.size >= 2) {
                    if (!ownsTransform) {
                        if (!beginTimelineTransform()) {
                            continue
                        }
                        ownsTransform = true
                        cancelPanFling()
                    }

                    val centroid = activePointers.values.fold(Offset.Zero) { acc, offset -> acc + offset } /
                        activePointers.size.toFloat()
                    if (lastCentroid == null) {
                        lastCentroid = centroid
                        motionSamples.clear()
                        recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), centroid)
                        continue
                    }

                    val panDeltaX = applyPanDeadzone(centroid.x - lastCentroid!!.x, TIMELINE_PAN_X_STEP_DEADZONE_PX)
                    val panDeltaY = if (allowVerticalPan) {
                        applyPanDeadzone(centroid.y - lastCentroid!!.y, TIMELINE_PAN_Y_STEP_DEADZONE_PX)
                    } else {
                        0f
                    }
                    lastCentroid = centroid
                    val targetViewport = TimelineLayoutEngine.clampViewport(
                        viewport = TimelineViewportState(
                            scrollX = gestureViewport.scrollX - panDeltaX,
                            scrollY = gestureViewport.scrollY - panDeltaY,
                            zoom = gestureViewport.zoom
                        ),
                        contentWidthPx = contentWidthPx,
                        contentHeightPx = contentHeightPx,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx
                    )
                    val updatedViewport = TimelineLayoutEngine.clampViewport(
                        viewport = TimelineViewportState(
                            scrollX = interpolateFloat(
                                gestureViewport.scrollX,
                                targetViewport.scrollX,
                                TIMELINE_SCROLL_X_SMOOTHING
                            ),
                            scrollY = if (allowVerticalPan) {
                                interpolateFloat(
                                    gestureViewport.scrollY,
                                    targetViewport.scrollY,
                                    TIMELINE_SCROLL_Y_SMOOTHING
                                )
                            } else {
                                gestureViewport.scrollY
                            },
                            zoom = gestureViewport.zoom
                        ),
                        contentWidthPx = contentWidthPx,
                        contentHeightPx = contentHeightPx,
                        viewportWidthPx = viewportWidthPx,
                        viewportHeightPx = viewportHeightPx
                    )

                    if (updatedViewport != gestureViewport) {
                        gestureViewport = updatedViewport
                        didTransform = true
                        recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), centroid)
                        previewViewport(updatedViewport)
                        previewRenderOffsetX(0f)
                        event.changes.filter { it.pressed }.forEach { it.consume() }
                    }
                } else {
                    if (activePointers.isEmpty()) break
                    lastCentroid = null
                }
            }

            if (ownsTransform) {
                if (didTransform) {
                    val velocityX = estimateTimelineHorizontalVelocityPxPerSecond(motionSamples)
                    if (abs(velocityX) >= TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
                        previewRenderOffsetX(0f)
                        startPanFling(
                            gestureViewport,
                            velocityX,
                            contentWidthPx,
                            contentHeightPx,
                            viewportWidthPx,
                            viewportHeightPx
                        )
                    } else {
                        previewRenderOffsetX(0f)
                        commitViewport(gestureViewport)
                    }
                }
                previewRenderOffsetX(0f)
                endTimelineTransform()
            }
        }
    }
}

private data class TimelineMotionSample(
    val uptimeMillis: Long,
    val centroid: Offset
)

private fun recordTimelineMotionSample(
    samples: ArrayDeque<TimelineMotionSample>,
    uptimeMillis: Long,
    centroid: Offset
) {
    samples.addLast(TimelineMotionSample(uptimeMillis, centroid))
    val cutoff = uptimeMillis - TIMELINE_FLING_SAMPLE_WINDOW_MS
    while (samples.size > 2 && samples.first().uptimeMillis < cutoff) {
        samples.removeFirst()
    }
}

private fun estimateTimelineHorizontalVelocityPxPerSecond(
    samples: ArrayDeque<TimelineMotionSample>
): Float {
    if (samples.size < 2) return 0f
    val first = samples.first()
    val last = samples.last()
    val deltaTimeSec = (last.uptimeMillis - first.uptimeMillis) / 1000f
    if (deltaTimeSec <= 0f) return 0f
    return (last.centroid.x - first.centroid.x) / deltaTimeSec
}

private fun smoothTimelineViewportStep(
    previous: TimelineViewportState,
    target: TimelineViewportState,
    allowVerticalPan: Boolean
): TimelineViewportState {
    return TimelineViewportState(
        scrollX = interpolateFloat(previous.scrollX, target.scrollX, TIMELINE_SCROLL_X_SMOOTHING),
        scrollY = if (allowVerticalPan) {
            interpolateFloat(previous.scrollY, target.scrollY, TIMELINE_SCROLL_Y_SMOOTHING)
        } else {
            target.scrollY
        },
        zoom = interpolateFloat(previous.zoom, target.zoom, TIMELINE_ZOOM_SMOOTHING)
    )
}

private fun interpolateFloat(start: Float, end: Float, factor: Float): Float {
    return start + ((end - start) * factor.coerceIn(0f, 1f))
}

private fun applyPanDeadzone(delta: Float, threshold: Float): Float {
    return if (abs(delta) < threshold) 0f else delta
}

private fun timelineFrameSlotMultiplier(fps: Int, zoom: Float): Float {
    val fpsFactor = when (fps) {
        8 -> 1.15f
        12 -> 1f
        24 -> 0.82f
        30 -> 0.72f
        else -> (12f / fps.coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
    }
    return (zoom * fpsFactor).coerceIn(0.35f, 3.2f)
}

@Composable
private fun TimelineZoomWheel(
    scale: Float,
    onScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedScale = scale.coerceIn(0.22f, 1f)
    val normalizedScale = ((clampedScale - 0.22f) / (1f - 0.22f)).coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier
            .background(DarkSurface, RoundedCornerShape(14.dp))
            .border(1.dp, DividerColor.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 8.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val heightPx = size.height.toFloat().coerceAtLeast(1f)
                        val nextScale = 0.22f + ((1f - (offset.y / heightPx).coerceIn(0f, 1f)) * (1f - 0.22f))
                        onScaleChange(nextScale)
                    }
                ) { change, _ ->
                    val heightPx = size.height.toFloat().coerceAtLeast(1f)
                    val nextScale = 0.22f + ((1f - (change.position.y / heightPx).coerceIn(0f, 1f)) * (1f - 0.22f))
                    onScaleChange(nextScale)
                    change.consume()
                }
            }
    ) {
        val trackHeight = maxHeight - 44.dp
        val handleTravel = (trackHeight - 22.dp).coerceAtLeast(0.dp)
        val handleOffset = handleTravel * (1f - normalizedScale)

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "1:1",
                color = TextDimmed,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .width(18.dp),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight()
                        .background(DividerColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                )
                Box(
                    modifier = Modifier
                        .offset(y = handleOffset)
                        .size(18.dp, 22.dp)
                        .background(AccentPink, RoundedCornerShape(999.dp))
                        .border(1.dp, AccentPink.copy(alpha = 0.95f), RoundedCornerShape(999.dp))
                )
            }
            Text(
                text = "Wide",
                color = TextDimmed,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TimelineOverviewWheel(
    scale: Float,
    onScaleChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val clampedScale = scale.coerceIn(0.35f, 1f)
    val normalizedScale = ((clampedScale - 0.35f) / (1f - 0.35f)).coerceIn(0f, 1f)
    BoxWithConstraints(
        modifier = modifier
            .background(DarkSurfaceVariant, RoundedCornerShape(12.dp))
            .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 5.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset ->
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val nextScale = 0.35f + ((offset.x / widthPx).coerceIn(0f, 1f) * (1f - 0.35f))
                        onScaleChange(nextScale)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        val nextScale = 0.35f + ((change.position.x / widthPx).coerceIn(0f, 1f) * (1f - 0.35f))
                        onScaleChange(nextScale)
                    }
                )
            }
    ) {
        val handleTravel = (maxWidth - 28.dp).coerceAtLeast(0.dp)
        val handleOffset = handleTravel * normalizedScale

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(DividerColor.copy(alpha = 0.32f))
        )

        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset(x = handleOffset)
                .width(28.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(8.dp))
                .background(AccentPink.copy(alpha = 0.94f))
        )

        Text(
            text = "Flat",
            color = TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterStart)
        )

        Text(
            text = "Tall",
            color = TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.CenterEnd)
        )
    }
}

@Composable
private fun TimelineFooter(
    timestamp: String,
    fps: Int,
    verticalScale: Float,
    onVerticalScaleChange: (Float) -> Unit,
    onToggleFpsMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = timestamp,
                color = TextDimmed,
                fontSize = 10.sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .background(DarkSurfaceVariant, RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleFpsMenu)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "FPS $fps",
                    color = AccentPink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        TimelineOverviewWheel(
            scale = verticalScale,
            onScaleChange = onVerticalScaleChange,
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth(0.30f)
                .height(TIMELINE_OVERVIEW_WHEEL_HEIGHT)
        )
    }
}
