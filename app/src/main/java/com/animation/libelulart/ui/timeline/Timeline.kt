package com.animation.libelulart.ui.timeline

import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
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
import com.animation.libelulart.ui.UiTestTags
import androidx.compose.ui.zIndex
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.isClipBlock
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
import kotlin.math.max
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
private val BLOCK_RESIZE_HIT_WIDTH = 28.dp
private val BLOCK_RESIZE_DRAG_THRESHOLD = 6.dp
private val TIMELINE_RANGE_HANDLE_WIDTH = 14.dp
private val TIMELINE_RANGE_HANDLE_HEIGHT = 36.dp
private val TIMELINE_RANGE_HANDLE_HIT_PADDING = 10.dp
private const val TIMELINE_MIN_OVERVIEW_SCALE_X = 0.22f
private const val TIMELINE_MAX_OVERVIEW_SCALE_X = 1f
private const val TIMELINE_MIN_OVERVIEW_SCALE_Y = 0.35f
private const val TIMELINE_MAX_OVERVIEW_SCALE_Y = 1f
private const val TIMELINE_PAN_X_STEP_DEADZONE_PX = 0.12f
private const val TIMELINE_PAN_Y_STEP_DEADZONE_PX = 0.18f
private const val TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX = 3f
private const val TIMELINE_SCROLL_X_SMOOTHING = 0.72f
private const val TIMELINE_SCROLL_Y_SMOOTHING = 0.42f
private const val TIMELINE_FLING_SAMPLE_WINDOW_MS = 90L
private const val TIMELINE_FLING_MIN_SPEED_PX_PER_SEC = 1050f
private const val TIMELINE_FLING_MAX_SPEED_PX_PER_SEC = 2200f
private const val TIMELINE_FLING_STOP_SPEED_PX_PER_SEC = 90f
private const val TIMELINE_FLING_FRICTION_PER_FRAME = 0.72f
private const val TIMELINE_FLING_MAX_DURATION_MS = 200L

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
    val density = LocalDensity.current
    var fpsMenuExpanded by remember { mutableStateOf(false) }
    var onionMenuExpanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var gestureViewportOverride by remember { mutableStateOf<TimelineViewportState?>(null) }
    var panFlingJob by remember { mutableStateOf<Job?>(null) }
    val displayViewport = gestureViewportOverride ?: viewModel.timelineViewport
    val timelineStructureState = viewModel.getTimelineRenderState(viewport = displayViewport)
    val displayRenderOffsetX = 0f
    val overviewScaleX = viewModel.timelineOverviewScaleX.coerceIn(
        TIMELINE_MIN_OVERVIEW_SCALE_X,
        TIMELINE_MAX_OVERVIEW_SCALE_X
    )
    val overviewScaleY = viewModel.timelineOverviewScaleY.coerceIn(
        TIMELINE_MIN_OVERVIEW_SCALE_Y,
        TIMELINE_MAX_OVERVIEW_SCALE_Y
    )
    val frameSlotWidth = BASE_FRAME_WIDTH * timelineFrameSlotMultiplier(
        fps = viewModel.project.fps,
        zoom = displayViewport.zoom
    ) * overviewScaleX
    val rowHeight = TIMELINE_ROW_HEIGHT * overviewScaleY
    val rowSpacing = TIMELINE_VERTICAL_SPACING * overviewScaleY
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

    val toggleFpsMenu = {
        fpsMenuExpanded = !fpsMenuExpanded
        if (fpsMenuExpanded) onionMenuExpanded = false
    }
    val openOnionMenu = {
        onionMenuExpanded = true
        fpsMenuExpanded = false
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
            onOpenOnionMenu = openOnionMenu,
            onDismissOnionMenu = { onionMenuExpanded = false },
        )
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val bodyViewportWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val bodyViewportHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
            val rulerHeightPx = with(density) { RULER_HEIGHT.toPx() }
            val surfaceViewportHeightPx = (bodyViewportHeightPx - rulerHeightPx).coerceAtLeast(1f)
            val renderState = viewModel.getTimelineRenderState(
                viewport = displayViewport,
                slotWidthPx = with(density) { frameSlotWidth.toPx() },
                rowHeightPx = with(density) { rowHeight.toPx() },
                rowSpacingPx = with(density) { rowSpacing.toPx() },
                viewportWidthPx = bodyViewportWidthPx,
                viewportHeightPx = surfaceViewportHeightPx
            )
            val displayViewport = gestureViewportOverride ?: renderState.viewport
            val placements = renderState.visiblePlacements
            val blocksById = renderState.blocksById
            val totalColumns = renderState.totalColumns
            val totalRows = renderState.totalRows
            val contentWidth = (TIMELINE_GRID_PADDING * 2) + (frameSlotWidth * totalColumns)
            val contentHeight = (TIMELINE_GRID_PADDING * 2) +
                (rowHeight * totalRows) +
                (rowSpacing * (totalRows - 1).coerceAtLeast(0))
            Column(modifier = Modifier.fillMaxSize()) {
                TimelineRuler(
                    viewModel = viewModel,
                    totalColumns = totalColumns,
                    totalRows = totalRows,
                    contentWidth = contentWidth,
                    frameSlotWidth = frameSlotWidth,
                    rowHeight = rowHeight,
                    rowSpacing = rowSpacing,
                    viewport = displayViewport,
                    surfaceViewportHeightPx = surfaceViewportHeightPx,
                    overviewScaleX = overviewScaleX,
                    overviewScaleY = overviewScaleY,
                    firstVisibleColumn = renderState.firstVisibleColumn,
                    lastVisibleColumn = renderState.lastVisibleColumn,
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
                    previewableBlockIds = renderState.previewableBlockIds,
                    detailMode = renderState.detailMode,
                    totalColumns = totalColumns,
                    totalRows = totalRows,
                    frameSlotWidth = frameSlotWidth,
                    rowHeight = rowHeight,
                    rowSpacing = rowSpacing,
                    contentWidth = contentWidth,
                    contentHeight = contentHeight,
                    viewport = displayViewport,
                    overviewScaleX = overviewScaleX,
                    overviewScaleY = overviewScaleY,
                    firstVisibleColumn = renderState.firstVisibleColumn,
                    lastVisibleColumn = renderState.lastVisibleColumn,
                    firstVisibleRow = renderState.firstVisibleRow,
                    lastVisibleRow = renderState.lastVisibleRow,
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
        }
        TimelineFooter(
            timestamp = viewModel.getTimestamp(),
            fps = viewModel.project.fps,
            fpsMenuExpanded = fpsMenuExpanded,
            onToggleFpsMenu = toggleFpsMenu,
            onSelectFps = { preset ->
                fpsMenuExpanded = false
                viewModel.updateCurrentProjectFps(preset)
            },
            onDismissFpsMenu = { fpsMenuExpanded = false }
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
    onOpenOnionMenu: () -> Unit,
    onDismissOnionMenu: () -> Unit,
) {
    val selectionModeActive = viewModel.isTimelineSelectionMode
    val rangeStart = viewModel.rangeStartSlot
    val rangeEnd = viewModel.rangeEndSlot
    val rangeLabel = when {
        rangeStart != null && rangeEnd != null -> {
            val start = kotlin.math.min(rangeStart, rangeEnd) + 1
            val end = kotlin.math.max(rangeStart, rangeEnd) + 1
            "Rango: $start-$end"
        }
        rangeStart != null -> "Rango: ${rangeStart + 1}-..."
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.TIMELINE_HEADER)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = viewModel.getTimelineContextLabel(),
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        if (viewModel.isEditingClip) {
            TimelineHeaderActionChip(
                label = "Salir clip",
                testTag = UiTestTags.TIMELINE_EXIT_CLIP,
                active = true,
                onClick = viewModel::exitClip
            )
            Spacer(modifier = Modifier.width(6.dp))
        } else if (viewModel.canEnterCurrentClip() && !selectionModeActive) {
            TimelineHeaderActionChip(
                label = "Entrar clip",
                testTag = UiTestTags.TIMELINE_ENTER_CLIP,
                onClick = viewModel::enterClip
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        TimelineIconButton(
            icon = if (viewModel.isPlaying) TimelineIcons.Pause else TimelineIcons.Play,
            contentDescription = "Play",
            testTag = UiTestTags.TIMELINE_PLAY,
            active = viewModel.isPlaying,
            onClick = viewModel::togglePlayback
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.OnionSkin,
            contentDescription = "Onion Skin",
            testTag = UiTestTags.TIMELINE_ONION,
            active = viewModel.onionSkinSettings.enabled,
            onClick = viewModel::toggleOnionSkin,
            onLongClick = onOpenOnionMenu
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.Layers,
            contentDescription = "Layers",
            testTag = UiTestTags.TIMELINE_LAYERS,
            active = showLayersPanel,
            onClick = onToggleLayersPanel
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineHeaderActionChip(
            label = if (selectionModeActive) "Seleccion (${viewModel.getSelectedBlockCount()})" else "Seleccion",
            testTag = UiTestTags.TIMELINE_SELECTION,
            active = selectionModeActive,
            onClick = {
                if (selectionModeActive) {
                    viewModel.exitTimelineSelectionMode()
                } else {
                    viewModel.enterTimelineSelectionMode()
                }
            }
        )
        Spacer(modifier = Modifier.width(6.dp))
        if (selectionModeActive) {
            TimelineHeaderActionChip(
                label = "Rango",
                testTag = UiTestTags.TIMELINE_RANGE,
                active = viewModel.isTimelineRangeMode,
                onClick = {
                    if (viewModel.isTimelineRangeMode) {
                        viewModel.exitTimelineRangeMode()
                    } else {
                        viewModel.enterTimelineRangeMode()
                    }
                }
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Ripple",
                testTag = UiTestTags.TIMELINE_RIPPLE,
                active = viewModel.isTimelineRippleMode,
                onClick = viewModel::toggleTimelineRippleMode
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (rangeStart != null || rangeEnd != null || viewModel.isTimelineRangeMode) {
                TimelineHeaderActionChip(
                    label = "Limpiar",
                    testTag = UiTestTags.TIMELINE_CLEAR_RANGE,
                    onClick = viewModel::clearRangeSelection
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            TimelineHeaderActionChip(
                label = "Duplicar",
                testTag = UiTestTags.TIMELINE_DUPLICATE_SELECTION,
                onClick = viewModel::duplicateSelectedBlocks
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (viewModel.canConvertSelectionToClip()) {
                TimelineHeaderActionChip(
                    label = "Clip",
                    testTag = UiTestTags.TIMELINE_CONVERT_CLIP,
                    onClick = viewModel::convertSelectionToClip
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            TimelineHeaderActionChip(
                label = "Borrar",
                testTag = UiTestTags.TIMELINE_DELETE_SELECTION,
                onClick = viewModel::deleteSelectedBlocks
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Cancelar",
                testTag = UiTestTags.TIMELINE_CANCEL_SELECTION,
                onClick = viewModel::exitTimelineSelectionMode
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (rangeLabel != null) {
                Text(
                    text = rangeLabel,
                    color = AccentPink.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
        }
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!selectionModeActive) {
                    TimelineIconButton(
                        icon = TimelineIcons.FrameActions,
                        contentDescription = "Agregar frame",
                        testTag = UiTestTags.TIMELINE_ADD_FRAME,
                        onClick = viewModel::addFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TimelineIconButton(
                        icon = TimelineIcons.DuplicateFrame,
                        contentDescription = "Duplicar frame",
                        testTag = UiTestTags.TIMELINE_DUPLICATE_FRAME,
                        onClick = viewModel::duplicateFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TimelineIconButton(
                        icon = TimelineIcons.DeleteFrame,
                        contentDescription = "Borrar frame",
                        testTag = UiTestTags.TIMELINE_DELETE_FRAME,
                        isDestructive = true,
                        onClick = viewModel::deleteFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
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
        }
    }
}

@Composable
private fun TimelineHeaderActionChip(
    label: String,
    testTag: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) AccentPink.copy(alpha = 0.16f) else DarkSurfaceVariant.copy(alpha = 0.92f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = 1.dp,
                color = if (active) AccentPink.copy(alpha = 0.88f) else DividerColor.copy(alpha = 0.28f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) AccentPink else TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun TimelineIconButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    active: Boolean = false,
    isWide: Boolean = false,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val backgroundColor = when {
        isDestructive && active -> Color(0x55FF6B6B)
        isDestructive -> Color(0x22FF6B6B)
        active -> AccentPink.copy(alpha = 0.18f)
        else -> DarkSurface
    }
    val borderColor = when {
        isDestructive && active -> Color(0xFFFF8A80)
        isDestructive -> Color(0xCCFF6B6B)
        active -> AccentPink.copy(alpha = 0.95f)
        else -> DividerColor.copy(alpha = 0.35f)
    }
    val iconTint = when {
        isDestructive -> Color(0xFFFF8A80)
        active -> AccentPink
        else -> TextPrimary
    }

    Box(
        modifier = Modifier
            .testTag(testTag)
            .size(width = if (isWide) 42.dp else TIMELINE_BUTTON_SIZE, height = TIMELINE_BUTTON_SIZE)
            .background(backgroundColor, RoundedCornerShape(11.dp))
            .border(
                1.dp,
                borderColor,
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
            tint = iconTint,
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
    totalRows: Int,
    contentWidth: Dp,
    frameSlotWidth: Dp,
    rowHeight: Dp,
    rowSpacing: Dp,
    viewport: TimelineViewportState,
    surfaceViewportHeightPx: Float,
    overviewScaleX: Float,
    overviewScaleY: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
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
    val rowHeightPx = with(density) { rowHeight.toPx() }
    val rowSpacingPx = with(density) { rowSpacing.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val contentHeightPx = (paddingPx * 2f) +
        (rowHeightPx * totalRows) +
        (rowSpacingPx * (totalRows - 1).coerceAtLeast(0))
    val playheadHitWidthPx = with(density) { PLAYHEAD_HIT_WIDTH.toPx() }
    val playheadGripWidthPx = with(density) { PLAYHEAD_GRIP_WIDTH.toPx() }
    val playheadGeometry = TimelineGeometry(slotWidthPx, 0f, 0f, paddingPx)
    val latestTotalColumns by rememberUpdatedState(totalColumns)

BoxWithConstraints(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_RULER)) {
        val viewportWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
        val navigationModifier = rememberTimelineNavigationModifier(
            viewModel = viewModel,
            viewport = viewport,
            paddingPx = paddingPx,
            contentWidthPx = contentWidthPx,
            contentHeightPx = contentHeightPx,
            viewportWidthPx = viewportWidthPx,
            gestureViewportHeightPx = with(density) { RULER_HEIGHT.toPx() },
            trackViewportHeightPx = surfaceViewportHeightPx,
            slotWidthPx = slotWidthPx,
            rowHeightPx = rowHeightPx,
            rowSpacingPx = rowSpacingPx,
            totalColumns = totalColumns,
            totalRows = totalRows,
            overviewScaleX = overviewScaleX,
            overviewScaleY = overviewScaleY,
            allowVerticalPan = false,
            onPreviewViewport = onPreviewViewport,
            onPreviewRenderOffsetX = onPreviewRenderOffsetX,
            onCommitViewport = onCommitViewport,
            onStartPanFling = onStartPanFling,
            onCancelPanFling = onCancelPanFling
        )
        val effectiveScrollX = viewport.scrollX - renderOffsetX
        val playheadX = paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - effectiveScrollX
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(navigationModifier)
                .pointerInput(slotWidthPx, paddingPx) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        onCancelPanFling()
                        val pointerId = down.id
                        val startPosition = down.position
                        val dynamicMaxSlot = (latestTotalColumns - 1).coerceAtLeast(0).toFloat()
                        viewModel.clearStaleTimelineInteractionLock()

                        if (viewModel.isTimelineRangeMode) {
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
                                        viewModel.setRangeBoundaryFromSlot(slot)
                                        change.consume()
                                    }
                                    return@awaitEachGesture
                                }
                                if (!moved && (change.position - startPosition).getDistance() > 6f) {
                                    moved = true
                                }
                            }
                            return@awaitEachGesture
                        }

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
                            viewModel.forceEndTimelineInteraction()
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                return@awaitEachGesture
                            }
                        }

                        var moved = false
                        var didPan = false
                        var panViewport = currentViewportProvider()
                        var lastPanPosition = startPosition
                        val motionSamples = ArrayDeque<TimelineMotionSample>()
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (event.changes.count { it.pressed } >= 2) {
                                if (didPan) {
                                    onPreviewRenderOffsetX(0f)
                                    onCommitViewport(panViewport)
                                }
                                return@awaitEachGesture
                            }
                            if (!change.pressed) {
                                if (didPan) {
                                    val velocityX = estimateTimelineHorizontalVelocityPxPerSecond(motionSamples)
                                    onPreviewRenderOffsetX(0f)
                                    if (abs(velocityX) >= TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
                                        onStartPanFling(
                                            panViewport,
                                            velocityX,
                                            contentWidthPx,
                                            contentHeightPx,
                                            viewportWidthPx,
                                            surfaceViewportHeightPx
                                        )
                                    } else {
                                        onCommitViewport(panViewport)
                                    }
                                } else if (!moved) {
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

                            val shouldStartPan = hasMeaningfulOneFingerPan(
                                startPosition = startPosition,
                                currentPosition = change.position,
                                allowVerticalPan = false,
                                thresholdPx = TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX
                            )
                            if (!didPan && shouldStartPan) {
                                moved = true
                                didPan = true
                                lastPanPosition = change.position
                                motionSamples.clear()
                                recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), change.position)
                            }
                            if (didPan) {
                                val panDeltaX = applyPanDeadzone(
                                    change.position.x - lastPanPosition.x,
                                    TIMELINE_PAN_X_STEP_DEADZONE_PX
                                )
                                lastPanPosition = change.position
                                val targetViewport = TimelineLayoutEngine.clampViewport(
                                    viewport = TimelineViewportState(
                                        scrollX = panViewport.scrollX - panDeltaX,
                                        scrollY = panViewport.scrollY,
                                        zoom = panViewport.zoom
                                    ),
                                    contentWidthPx = contentWidthPx,
                                    contentHeightPx = contentHeightPx,
                                    viewportWidthPx = viewportWidthPx,
                                    viewportHeightPx = surfaceViewportHeightPx
                                )
                                val updatedViewport = smoothTimelineViewportStep(
                                    previous = panViewport,
                                    target = targetViewport,
                                    allowVerticalPan = false
                                )
                                if (updatedViewport != panViewport) {
                                    panViewport = updatedViewport
                                    recordTimelineMotionSample(
                                        motionSamples,
                                        SystemClock.uptimeMillis(),
                                        change.position
                                    )
                                    onPreviewViewport(updatedViewport)
                                    onPreviewRenderOffsetX(0f)
                                    change.consume()
                                }
                            } else if (!moved && shouldStartPan) {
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
                    modifier = Modifier
                        .offset { IntOffset(screenX.roundToInt(), 0) }
                        .width(frameSlotWidth)
                        .fillMaxSize()
                        .semantics {
                            contentDescription = "Ruler Frame ${column + 1}"
                        },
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
    previewableBlockIds: Set<Long>,
    detailMode: TimelineDetailMode,
    totalColumns: Int,
    totalRows: Int,
    frameSlotWidth: Dp,
    rowHeight: Dp,
    rowSpacing: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    viewport: TimelineViewportState,
    overviewScaleX: Float,
    overviewScaleY: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    firstVisibleRow: Int,
    lastVisibleRow: Int,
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
    val resizeHitTargetPx = with(density) { BLOCK_RESIZE_HIT_WIDTH.toPx() }
    val resizeDragThresholdPx = with(density) { BLOCK_RESIZE_DRAG_THRESHOLD.toPx() }
    val rangeHandleWidthPx = with(density) { TIMELINE_RANGE_HANDLE_WIDTH.toPx() }
    val rangeHandleHeightPx = with(density) { TIMELINE_RANGE_HANDLE_HEIGHT.toPx() }
    val rangeHandleHitPaddingPx = with(density) { TIMELINE_RANGE_HANDLE_HIT_PADDING.toPx() }
    val previewContentInsetPx = 3f
    val dragLaneBadgeTextPaint = remember(density) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(128, 255, 255, 255)
            textAlign = AndroidPaint.Align.CENTER
            textSize = with(density) { 10.sp.toPx() }
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }
    val previewTargetLongEdgePx = viewModel.getTimelinePreviewLongEdgePx(
        detailMode = detailMode,
        availableHeightPx = (rowHeightPx - (previewContentInsetPx * 2f)).coerceAtLeast(1f)
    )
    var boxSelectionSession by remember { mutableStateOf<TimelineBoxSelectionSession?>(null) }
    val previewImages = remember { mutableStateMapOf<Long, TimelinePreviewImageState>() }
    val visiblePreviewRequests = if (detailMode == TimelineDetailMode.MINIMAL) {
        emptyList()
    } else {
        placements.mapNotNull { placement ->
            if (!previewableBlockIds.contains(placement.blockId)) return@mapNotNull null
            TimelinePreviewRequest(
                blockId = placement.blockId,
                cacheKey = viewModel.getBlockPreviewCacheKey(
                    blockId = placement.blockId,
                    detailMode = detailMode,
                    previewLongEdgePx = previewTargetLongEdgePx
                )
            )
        }
    }
    val freezeTimelinePreviewUpdates = viewModel.isPlaying || viewModel.timelineScrubSession != null

    LaunchedEffect(visiblePreviewRequests, freezeTimelinePreviewUpdates) {
        if (freezeTimelinePreviewUpdates) {
            return@LaunchedEffect
        }
        val activeBlockIds = visiblePreviewRequests.mapTo(linkedSetOf()) { it.blockId }
        previewImages.keys
            .filter { blockId -> !activeBlockIds.contains(blockId) }
            .forEach(previewImages::remove)

        visiblePreviewRequests.forEach { request ->
            val currentState = previewImages[request.blockId]
            if (currentState?.cacheKey == request.cacheKey && currentState.image != null) {
                return@forEach
            }
            PreviewBitmapCache.get(request.cacheKey)?.let { cached ->
                previewImages[request.blockId] = TimelinePreviewImageState(
                    cacheKey = request.cacheKey,
                    image = cached
                )
                return@forEach
            }
            if (currentState?.loadingKey == request.cacheKey) return@forEach
            previewImages[request.blockId] = TimelinePreviewImageState(
                cacheKey = currentState?.cacheKey,
                image = currentState?.image,
                loadingKey = request.cacheKey
            )
            launch {
                val loaded = PreviewBitmapCache.getOrLoad(request.cacheKey) {
                    viewModel.renderTimelineBlockPreviewBitmap(
                        blockId = request.blockId,
                        detailMode = detailMode,
                        targetLongEdgePx = previewTargetLongEdgePx
                    )
                }
                if (visiblePreviewRequests.any { it.blockId == request.blockId && it.cacheKey == request.cacheKey }) {
                    val latestState = previewImages[request.blockId]
                    if (latestState?.loadingKey == request.cacheKey) {
                        previewImages[request.blockId] = TimelinePreviewImageState(
                            cacheKey = request.cacheKey,
                            image = loaded
                        )
                    }
                }
            }
        }
    }

BoxWithConstraints(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_SURFACE)) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }
        val navigationModifier = rememberTimelineNavigationModifier(
            viewModel = viewModel,
            viewport = viewport,
            paddingPx = paddingPx,
            contentWidthPx = contentWidthPx,
            contentHeightPx = contentHeightPx,
            viewportWidthPx = viewportWidthPx,
            gestureViewportHeightPx = viewportHeightPx,
            trackViewportHeightPx = viewportHeightPx,
            slotWidthPx = slotWidthPx,
            rowHeightPx = rowHeightPx,
            rowSpacingPx = rowSpacingPx,
            totalColumns = totalColumns,
            totalRows = totalRows,
            overviewScaleX = overviewScaleX,
            overviewScaleY = overviewScaleY,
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
        val activeDragSession = viewModel.timelineDragSession

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(navigationModifier)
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
                        val rangeStartSlot = viewModel.rangeStartSlot
                        val rangeEndSlot = viewModel.rangeEndSlot
                        val draggedRangeHandle = if (
                            viewModel.isTimelineSelectionMode &&
                            !viewModel.isTimelineRangeMode &&
                            downHit == null &&
                            rangeStartSlot != null &&
                            rangeEndSlot != null
                        ) {
                            val normalizedStart = kotlin.math.min(rangeStartSlot, rangeEndSlot)
                            val normalizedEndExclusive = kotlin.math.max(rangeStartSlot, rangeEndSlot) + 1
                            val startHandleX = paddingPx + (normalizedStart * slotWidthPx)
                            val endHandleX = paddingPx + (normalizedEndExclusive * slotWidthPx)
                            when {
                                kotlin.math.abs(downContentX - startHandleX) <= (rangeHandleWidthPx * 0.5f) + rangeHandleHitPaddingPx ->
                                    TimelineRangeHandle.START
                                kotlin.math.abs(downContentX - endHandleX) <= (rangeHandleWidthPx * 0.5f) + rangeHandleHitPaddingPx ->
                                    TimelineRangeHandle.END
                                else -> null
                            }
                        } else {
                            null
                        }
                        if (draggedRangeHandle != null) {
                            down.consume()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (!change.pressed) break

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
                                val liveRenderOffsetX = currentRenderOffsetXProvider()
                                val slot = TimelineLayoutEngine.clampSlot(
                                    TimelineLayoutEngine.playheadSlotFromContentX(
                                        contentX = liveViewport.scrollX + change.position.x - liveRenderOffsetX,
                                        geometry = geometry
                                    ),
                                    dynamicMaxSlot
                                )
                                viewModel.updateRangeHandleSlot(draggedRangeHandle, slot)
                                change.consume()
                            }
                            return@awaitEachGesture
                        }
                        if (viewModel.isTimelineRangeMode) {
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                viewModel.forceEndTimelineInteraction()
                                if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                    return@awaitEachGesture
                                }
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
                                        viewModel.setRangeBoundaryFromSlot(slot)
                                        change.consume()
                                    }
                                    break
                                }
                                if (!moved && (change.position - startViewportPosition).getDistance() > 6f) {
                                    moved = true
                                }
                            }
                            return@awaitEachGesture
                        }

                        val resizeGripWidthPx = downHit?.let { hit ->
                            val baseGripWidthPx = resizeHitTargetPx.coerceAtMost(hit.widthPx.coerceAtLeast(0f))
                            if (
                                viewModel.isTimelineSelectionMode &&
                                shouldShowBlockResizeHandle(viewModel = viewModel, blockId = hit.blockId)
                            ) {
                                max(baseGripWidthPx, hit.widthPx * 0.18f)
                                    .coerceAtMost((baseGripWidthPx + 26f).coerceAtMost(hit.widthPx.coerceAtLeast(0f)))
                            } else {
                                baseGripWidthPx
                            }
                        } ?: 0f
                        val isResizeGripCandidate = downHit != null &&
                            canStartBlockResize(
                                viewModel = viewModel,
                                blockId = downHit.blockId
                            ) &&
                            TimelineLayoutEngine.hitTestResizeGrip(
                                hit = downHit,
                                contentX = downContentX,
                                gripWidthPx = resizeGripWidthPx,
                                handleHitWidthPx = resizeGripWidthPx
                            )

                        if (isResizeGripCandidate) {
                            if (
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE &&
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                            ) {
                                viewModel.forceEndTimelineInteraction()
                                if (
                                    viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE &&
                                    viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                                ) {
                                    return@awaitEachGesture
                                }
                            }
                            if (
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE &&
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                            ) {
                                return@awaitEachGesture
                            }
                            var resizeStarted = false
                            try {
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    if (event.changes.count { it.pressed } >= 2) break

                                    if (!resizeStarted) {
                                        val horizontalDelta = change.position.x - startViewportPosition.x
                                        val verticalDelta = abs(change.position.y - startViewportPosition.y)
                                        if (
                                            abs(horizontalDelta) >= resizeDragThresholdPx &&
                                            abs(horizontalDelta) >= verticalDelta
                                        ) {
                                            viewModel.focusBlockForTimelineInteraction(downHit.blockId)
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
                                                    break
                                                }
                                            }

                                            resizeStarted = true
                                        } else {
                                            continue
                                        }
                                    }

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
                                if (resizeStarted) {
                                    if (viewModel.timelineResizeSession != null) {
                                        viewModel.endBlockResize()
                                    } else {
                                        viewModel.clearStaleTimelineInteractionLock()
                                    }
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
                            return@awaitEachGesture
                        }

                        if (downHit != null) {
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                viewModel.forceEndTimelineInteraction()
                                if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                    return@awaitEachGesture
                                }
                            }

                            val pointerOffsetInBlock = Offset(
                                x = (downContentX - downHit.leftPx).coerceIn(0f, downHit.widthPx),
                                y = (downContentY - downHit.topPx).coerceIn(0f, downHit.heightPx)
                            )
                            if (viewModel.isTimelineSelectionMode) {
                                val selectedAtDown = viewModel.isBlockSelected(downHit.blockId)
                                // Immediately focus the block on touch-down for responsive feel
                                if (!selectedAtDown) {
                                    viewModel.selectOnlyBlock(downHit.blockId)
                                }
                                // If selectOnlyBlock exited selection mode (non-clip block),
                                // fall through to the normal drag handler below
                                if (!viewModel.isTimelineSelectionMode) {
                                    // Re-run from the normal (non-selection) path
                                    if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                        viewModel.clearStaleTimelineInteractionLock()
                                        if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                            return@awaitEachGesture
                                        }
                                    }
                                    viewModel.focusBlockForTimelineInteraction(downHit.blockId)
                                    var didMoveNormal = false
                                    try {
                                        down.consume()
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
                                                allowVertical = true
                                            )
                                            if (autoScroll != Offset.Zero) {
                                                viewModel.updateTimelineViewport(
                                                    scrollX = liveViewport.scrollX + autoScroll.x,
                                                    scrollY = liveViewport.scrollY + autoScroll.y,
                                                    zoom = liveViewport.zoom
                                                )
                                                liveViewport = currentViewportProvider()
                                            }
                                            val liveRenderOffsetX = currentRenderOffsetXProvider()
                                            val pointerContentX = liveViewport.scrollX + change.position.x - liveRenderOffsetX
                                            val pointerContentY = liveViewport.scrollY + change.position.y
                                            val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                            val targetTop = pointerContentY - pointerOffsetInBlock.y
                                            val targetSlot = TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                            val targetLane = TimelineLayoutEngine.laneFromContentY(targetTop, geometry)
                                            viewModel.updateBlockDrag(pointerTimeSlot = targetSlot, pointerLane = targetLane, hoveredTargetBlockId = null)
                                            if (!didMoveNormal && (change.position - startViewportPosition).getDistance() > 2f) didMoveNormal = true
                                            if (autoScroll != Offset.Zero) didMoveNormal = true
                                            change.consume()
                                        }
                                    } finally {
                                        if (viewModel.timelineDragSession != null || viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_DRAG) {
                                            if (didMoveNormal) viewModel.endBlockDrag() else { viewModel.cancelBlockDrag(); viewModel.selectBlock(downHit.blockId) }
                                        }
                                    }
                                    return@awaitEachGesture
                                }
                                var didMove = false
                                var dragStarted = false
                                try {
                                    down.consume()
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                        if (!change.pressed) break
                                        if (event.changes.count { it.pressed } >= 2) {
                                            break
                                        }

                                        val movementDistance = (change.position - startViewportPosition).getDistance()
                                        if (!dragStarted && movementDistance > 2f) {
                                            if (!viewModel.beginMultiBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                                break
                                            }
                                            dragStarted = true
                                        }

                                        if (dragStarted) {
                                            var liveViewport = currentViewportProvider()
                                            val pointerContentX =
                                                liveViewport.scrollX + change.position.x - currentRenderOffsetXProvider()
                                            val pointerContentY = liveViewport.scrollY + change.position.y
                                            val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                            val targetTop = pointerContentY - pointerOffsetInBlock.y
                                            val targetSlot = TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                            val targetLane = TimelineLayoutEngine.laneFromContentY(targetTop, geometry)
                                            viewModel.updateMultiBlockDrag(targetSlot, targetLane)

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
                                            didMove = didMove || movementDistance > 2f || autoScroll != Offset.Zero
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    if (dragStarted) {
                                        if (didMove) {
                                            viewModel.endMultiBlockDrag()
                                        } else {
                                            viewModel.cancelMultiBlockDrag()
                                        }
                                    } else if (!dragStarted) {
                                        if (selectedAtDown) {
                                            // Tapping already-selected block deselects it
                                            viewModel.toggleBlockSelection(downHit.blockId)
                                        }
                                        // If not selectedAtDown, selectOnlyBlock was already called above
                                    }
                                }
                                return@awaitEachGesture
                            }
                            // Immediately select the block on touch-down for responsive feel
                            viewModel.selectBlock(downHit.blockId)
                            if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                    return@awaitEachGesture
                                }
                            }
                            viewModel.focusBlockForTimelineInteraction(downHit.blockId)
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

                                    var liveViewport = currentViewportProvider()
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
                                        liveViewport = currentViewportProvider()
                                    }

                                    val liveRenderOffsetX = currentRenderOffsetXProvider()
                                    val pointerContentX =
                                        liveViewport.scrollX + change.position.x - liveRenderOffsetX
                                    val pointerContentY = liveViewport.scrollY + change.position.y
                                    val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                    val targetTop = pointerContentY - pointerOffsetInBlock.y
                                    val targetSlot = TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                    val targetLane = TimelineLayoutEngine.laneFromContentY(targetTop, geometry)
                                    viewModel.updateBlockDrag(
                                        pointerTimeSlot = targetSlot,
                                        pointerLane = targetLane,
                                        hoveredTargetBlockId = null
                                    )

                                    if (!didMove && (change.position - startViewportPosition).getDistance() > 2f) {
                                        didMove = true
                                    }
                                    if (autoScroll != Offset.Zero) {
                                        didMove = true
                                    }
                                    change.consume()
                                }
                            } finally {
                                if (viewModel.timelineDragSession != null || viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_DRAG) {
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
                            viewModel.forceEndTimelineInteraction()
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                return@awaitEachGesture
                            }
                        }

                        if (viewModel.isTimelineSelectionMode) {
                            var startedBoxSelection = false
                            val boxStartSlot = TimelineLayoutEngine.blockSlotFromContentX(downContentX, geometry)
                            val boxStartLane = TimelineLayoutEngine.laneFromContentY(downContentY, geometry)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break

                                    val movementDistance = (change.position - startViewportPosition).getDistance()
                                    if (!startedBoxSelection && movementDistance > 4f) {
                                        startedBoxSelection = true
                                        boxSelectionSession = TimelineBoxSelectionSession(
                                            startSlot = boxStartSlot,
                                            startLane = boxStartLane,
                                            currentSlot = boxStartSlot,
                                            currentLane = boxStartLane
                                        )
                                    }

                                    if (startedBoxSelection) {
                                        var liveViewport = currentViewportProvider()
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
                                            liveViewport = currentViewportProvider()
                                        }
                                        val liveRenderOffsetX = currentRenderOffsetXProvider()
                                        val currentSlot = TimelineLayoutEngine.blockSlotFromContentX(
                                            liveViewport.scrollX + change.position.x - liveRenderOffsetX,
                                            geometry
                                        )
                                        val currentLane = TimelineLayoutEngine.laneFromContentY(
                                            liveViewport.scrollY + change.position.y,
                                            geometry
                                        )
                                        boxSelectionSession = boxSelectionSession?.copy(
                                            currentSlot = currentSlot,
                                            currentLane = currentLane
                                        )
                                        change.consume()
                                    }
                                }
                            } finally {
                                if (startedBoxSelection) {
                                    boxSelectionSession?.let { session ->
                                        viewModel.addBlocksFromBoxSelection(
                                            slotStart = session.startSlot,
                                            slotEnd = session.currentSlot,
                                            laneStart = session.startLane,
                                            laneEnd = session.currentLane
                                        )
                                    }
                                    boxSelectionSession = null
                                } else {
                                    viewModel.clearBlockSelection()
                                }
                            }
                        } else {
                            var moved = false
                            var didPan = false
                            var panViewport = currentViewportProvider()
                            var lastPanPosition = startViewportPosition
                            val motionSamples = ArrayDeque<TimelineMotionSample>()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                if (event.changes.count { it.pressed } >= 2) {
                                    if (didPan) {
                                        onPreviewRenderOffsetX(0f)
                                        onCommitViewport(panViewport)
                                    }
                                    return@awaitEachGesture
                                }
                                if (!change.pressed) {
                                    if (didPan) {
                                        val velocityX = estimateTimelineHorizontalVelocityPxPerSecond(motionSamples)
                                        onPreviewRenderOffsetX(0f)
                                        if (abs(velocityX) >= TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
                                            onStartPanFling(
                                                panViewport,
                                                velocityX,
                                                contentWidthPx,
                                                contentHeightPx,
                                                viewportWidthPx,
                                                viewportHeightPx
                                            )
                                        } else {
                                            onCommitViewport(panViewport)
                                        }
                                    } else if (!moved) {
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
                                val shouldStartPan = hasMeaningfulOneFingerPan(
                                    startPosition = startViewportPosition,
                                    currentPosition = change.position,
                                    allowVerticalPan = true,
                                    thresholdPx = TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX
                                )
                                if (!didPan && shouldStartPan) {
                                    moved = true
                                    didPan = true
                                    lastPanPosition = change.position
                                    motionSamples.clear()
                                    recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), change.position)
                                }
                                if (didPan) {
                                    val panDeltaX = applyPanDeadzone(
                                        change.position.x - lastPanPosition.x,
                                        TIMELINE_PAN_X_STEP_DEADZONE_PX
                                    )
                                    val panDeltaY = applyPanDeadzone(
                                        change.position.y - lastPanPosition.y,
                                        TIMELINE_PAN_Y_STEP_DEADZONE_PX
                                    )
                                    lastPanPosition = change.position
                                    val targetViewport = TimelineLayoutEngine.clampViewport(
                                        viewport = TimelineViewportState(
                                            scrollX = panViewport.scrollX - panDeltaX,
                                            scrollY = panViewport.scrollY - panDeltaY,
                                            zoom = panViewport.zoom
                                        ),
                                        contentWidthPx = contentWidthPx,
                                        contentHeightPx = contentHeightPx,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx
                                    )
                                    val updatedViewport = smoothTimelineViewportStep(
                                        previous = panViewport,
                                        target = targetViewport,
                                        allowVerticalPan = true
                                    )
                                    if (updatedViewport != panViewport) {
                                        panViewport = updatedViewport
                                        recordTimelineMotionSample(
                                            motionSamples,
                                            SystemClock.uptimeMillis(),
                                            change.position
                                        )
                                        onPreviewViewport(updatedViewport)
                                        onPreviewRenderOffsetX(0f)
                                        change.consume()
                                    }
                                } else if (!moved && shouldStartPan) {
                                    moved = true
                                }
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val rangeStart = viewModel.rangeStartSlot
                val rangeEnd = viewModel.rangeEndSlot
                if (rangeStart != null && rangeEnd != null) {
                    val startSlot = kotlin.math.min(rangeStart, rangeEnd).coerceAtLeast(0)
                    val endSlotInclusive = kotlin.math.max(rangeStart, rangeEnd).coerceAtLeast(startSlot)
                    val bandLeft = paddingPx + (startSlot * slotWidthPx) - effectiveScrollX
                    val bandRight = paddingPx + ((endSlotInclusive + 1) * slotWidthPx) - effectiveScrollX
                    for (slot in startSlot..endSlotInclusive) {
                        val slotLeft = paddingPx + (slot * slotWidthPx) - effectiveScrollX
                        val slotRight = slotLeft + slotWidthPx
                        val visibleLeft = slotLeft.coerceAtLeast(0f)
                        val visibleRight = slotRight.coerceAtMost(size.width)
                        val slotWidth = (visibleRight - visibleLeft).coerceAtLeast(0f)
                        if (slotWidth <= 0f) continue
                        drawRect(
                            color = AccentPink.copy(alpha = if ((slot - startSlot) % 2 == 0) 0.10f else 0.16f),
                            topLeft = Offset(visibleLeft, 0f),
                            size = Size(width = slotWidth, height = size.height)
                        )
                        drawLine(
                            color = AccentPink.copy(alpha = 0.24f),
                            start = Offset(slotLeft, 0f),
                            end = Offset(slotLeft, size.height),
                            strokeWidth = 1f
                        )
                    }
                    drawLine(
                        color = AccentPink.copy(alpha = 0.82f),
                        start = Offset(bandLeft, 0f),
                        end = Offset(bandLeft, size.height),
                        strokeWidth = 2f
                    )
                    drawLine(
                        color = AccentPink.copy(alpha = 0.82f),
                        start = Offset(bandRight, 0f),
                        end = Offset(bandRight, size.height),
                        strokeWidth = 2f
                    )
                    val handleTop = ((size.height - rangeHandleHeightPx) * 0.5f).coerceAtLeast(0f)
                    listOf(bandLeft, bandRight).forEach { handleX ->
                        drawRoundRect(
                            color = AccentPink.copy(alpha = 0.94f),
                            topLeft = Offset(handleX - (rangeHandleWidthPx * 0.5f), handleTop),
                            size = Size(rangeHandleWidthPx, rangeHandleHeightPx.coerceAtMost(size.height)),
                            cornerRadius = CornerRadius(10f, 10f)
                        )
                        drawRoundRect(
                            color = DarkBackground.copy(alpha = 0.55f),
                            topLeft = Offset(handleX - 1f, handleTop + 8f),
                            size = Size(2f, (rangeHandleHeightPx - 16f).coerceAtLeast(8f)),
                            cornerRadius = CornerRadius(2f, 2f)
                        )
                    }
                } else if (rangeStart != null) {
                    val markerX = paddingPx + (rangeStart.coerceAtLeast(0) * slotWidthPx) - effectiveScrollX
                    drawLine(
                        color = AccentPink.copy(alpha = 0.82f),
                        start = Offset(markerX, 0f),
                        end = Offset(markerX, size.height),
                        strokeWidth = 2f
                    )
                }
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

            Canvas(modifier = Modifier.fillMaxSize()) {
                placements.forEach { placement ->
                    val block = blocksById[placement.blockId] ?: return@forEach
                    val isClipBlock = block.isClipBlock()
                    val durationUnits = viewModel.getBlockDurationUnits(block.id).coerceAtLeast(1)
                    val blockLeftPx = geometry.paddingPx +
                        (placement.timeIndex * geometry.slotWidthPx) -
                        effectiveScrollX
                    val blockWidthPx = durationUnits * geometry.slotWidthPx
                    val blockTopPx = geometry.paddingPx +
                        (placement.laneIndex * (rowHeightPx + rowSpacingPx)) -
                        viewport.scrollY
                    val isFocused = viewModel.getTimelineFocusedBlockId() == placement.blockId
                    val isSelected = if (viewModel.isTimelineSelectionMode) {
                        viewModel.isBlockSelected(placement.blockId)
                    } else {
                        isFocused
                    }
                    val isActive = isFocused || isSelected
                    val showResizeHandle = shouldShowBlockResizeHandle(
                        viewModel = viewModel,
                        blockId = placement.blockId
                    )
                    val resizeHitWidthPx = resizeHitTargetPx.coerceAtMost(blockWidthPx.coerceAtLeast(0f))
                    val previewLeftPx = blockLeftPx + previewContentInsetPx
                    val previewTopPx = blockTopPx + previewContentInsetPx
                    val previewRightPx = (blockLeftPx + blockWidthPx - previewContentInsetPx) -
                        if (showResizeHandle) resizeHitWidthPx else 0f
                    val previewBottomPx = blockTopPx + rowHeightPx - previewContentInsetPx
                    drawRect(
                        color = when {
                            isClipBlock && isActive -> Color(0xFF344652)
                            isClipBlock -> Color(0xFF26323A)
                            isActive -> Color(0xFF3A3A3C)
                            else -> Color(0xFF2C2C2E)
                        },
                        topLeft = Offset(blockLeftPx, blockTopPx),
                        size = Size(blockWidthPx, rowHeightPx)
                    )
                    if (detailMode != TimelineDetailMode.MINIMAL) {
                        val previewLayout = computeTimelinePreviewCardLayout(
                            clipLeftPx = previewLeftPx,
                            clipTopPx = previewTopPx,
                            clipRightPx = previewRightPx,
                            clipBottomPx = previewBottomPx,
                            canvasAspectRatio = viewModel.getCanvasAspectRatio(),
                            viewportWidthPx = size.width
                        )
                        if (previewLayout != null) {
                            clipRect(
                                left = previewLayout.clipLeftPx,
                                top = previewLayout.clipTopPx,
                                right = previewLayout.clipRightPx,
                                bottom = previewLayout.clipBottomPx
                            ) {
                                drawRoundRect(
                                    color = if (isClipBlock) {
                                        Color(0xFF64D2FF).copy(
                                            alpha = if (detailMode == TimelineDetailMode.COMPACT) 0.10f else 0.14f
                                        )
                                    } else {
                                        Color.White.copy(
                                            alpha = if (detailMode == TimelineDetailMode.COMPACT) 0.05f else 0.08f
                                        )
                                    },
                                    topLeft = Offset(previewLayout.cardLeftPx, previewLayout.cardTopPx),
                                    size = Size(previewLayout.cardWidthPx, previewLayout.cardHeightPx),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                                previewImages[placement.blockId]?.image?.let { preview ->
                                    drawImage(
                                        image = preview,
                                        dstOffset = IntOffset(
                                            x = previewLayout.cardLeftPx.roundToInt(),
                                            y = previewLayout.cardTopPx.roundToInt()
                                        ),
                                        dstSize = IntSize(
                                            width = previewLayout.cardWidthPx.roundToInt().coerceAtLeast(1),
                                            height = previewLayout.cardHeightPx.roundToInt().coerceAtLeast(1)
                                        ),
                                        filterQuality = FilterQuality.Low
                                    )
                                }
                            }
                        }
                    }
                    if (isClipBlock) {
                        val clipBadgeHeightPx = if (detailMode == TimelineDetailMode.COMPACT) 14f else 16f
                        val clipBadgeWidthPx = 34f
                        val clipBadgeLeftPx = (blockLeftPx + 6f).coerceAtMost(blockLeftPx + blockWidthPx - clipBadgeWidthPx - 4f)
                        val clipBadgeTopPx = (blockTopPx + 6f).coerceAtMost(blockTopPx + rowHeightPx - clipBadgeHeightPx - 4f)
                        if (clipBadgeWidthPx + 10f < blockWidthPx) {
                            drawRoundRect(
                                color = Color(0xFF64D2FF).copy(alpha = 0.20f),
                                topLeft = Offset(clipBadgeLeftPx, clipBadgeTopPx),
                                size = Size(clipBadgeWidthPx, clipBadgeHeightPx),
                                cornerRadius = CornerRadius(clipBadgeHeightPx * 0.5f, clipBadgeHeightPx * 0.5f)
                            )
                            drawContext.canvas.nativeCanvas.drawText(
                                "CLIP",
                                clipBadgeLeftPx + (clipBadgeWidthPx * 0.5f),
                                clipBadgeTopPx + (clipBadgeHeightPx * 0.7f),
                                dragLaneBadgeTextPaint.apply {
                                    color = android.graphics.Color.argb(168, 223, 244, 255)
                                }
                            )
                            dragLaneBadgeTextPaint.color = android.graphics.Color.argb(128, 255, 255, 255)
                        }
                    }
                    if (activeDragSession != null && placement.blockId == activeDragSession.anchorBlockId) {
                        val laneLabel = (placement.laneIndex + 1).toString()
                        val badgeHeightPx = if (detailMode == TimelineDetailMode.COMPACT) 16f else 18f
                        val badgeWidthPx = 24f
                        val badgeLeftPx = (blockLeftPx + blockWidthPx - badgeWidthPx - 6f).coerceAtLeast(blockLeftPx + 4f)
                        val badgeTopPx = (blockTopPx + rowHeightPx - badgeHeightPx - 6f).coerceAtLeast(blockTopPx + 4f)
                        drawRoundRect(
                            color = Color(0xFF8E8E93).copy(alpha = 0.28f),
                            topLeft = Offset(badgeLeftPx, badgeTopPx),
                            size = Size(badgeWidthPx, badgeHeightPx),
                            cornerRadius = CornerRadius(badgeHeightPx * 0.5f, badgeHeightPx * 0.5f)
                        )
                        drawContext.canvas.nativeCanvas.drawText(
                            laneLabel,
                            badgeLeftPx + (badgeWidthPx * 0.5f),
                            badgeTopPx + (badgeHeightPx * 0.68f),
                            dragLaneBadgeTextPaint
                        )
                    }
                    drawRect(
                        color = when {
                            isActive -> Color(0xFFFF2D55)
                            isClipBlock -> Color(0xFF64D2FF).copy(alpha = 0.82f)
                            else -> Color(0xFF48484A)
                        },
                        topLeft = Offset(blockLeftPx, blockTopPx),
                        size = Size(blockWidthPx, rowHeightPx),
                        style = Stroke(width = if (isActive) 3f else 2f)
                    )
                    if (showResizeHandle && resizeHitWidthPx > 0f) {
                        val handleVisualWidthPx = (resizeHitWidthPx * 0.34f).coerceIn(5f, 10f)
                        val handleLeftPx = (blockLeftPx + blockWidthPx - resizeHitWidthPx)
                            .coerceAtLeast(blockLeftPx)
                        val handleHeightPx = (rowHeightPx - 16f).coerceAtLeast(12f)
                        val handleTopPx = blockTopPx + ((rowHeightPx - handleHeightPx) * 0.5f)
                        val handleCenterX = handleLeftPx + (resizeHitWidthPx * 0.5f)
                        drawRoundRect(
                            color = AccentPink.copy(
                                alpha = if (viewModel.timelineResizeSession?.blockId == placement.blockId) 0.94f else 0.72f
                            ),
                            topLeft = Offset(
                                x = handleCenterX - (handleVisualWidthPx * 0.5f),
                                y = handleTopPx
                            ),
                            size = Size(handleVisualWidthPx, handleHeightPx),
                            cornerRadius = CornerRadius(3f, 3f)
                        )
                    }
                }
            }

            boxSelectionSession?.let { session ->
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(9f)
                ) {
                    val left = paddingPx + (kotlin.math.min(session.startSlot, session.currentSlot) * slotWidthPx) - effectiveScrollX
                    val right = paddingPx + (kotlin.math.max(session.startSlot, session.currentSlot) * slotWidthPx) - effectiveScrollX
                    val top = paddingPx + (kotlin.math.min(session.startLane, session.currentLane) * rowStep) - viewport.scrollY
                    val bottom = paddingPx + (kotlin.math.max(session.startLane, session.currentLane) * rowStep) - viewport.scrollY
                    val width = (right - left).coerceAtLeast(0f)
                    val height = (bottom - top).coerceAtLeast(0f)
                    if (width > 0f || height > 0f) {
                        drawRect(
                            color = AccentPink.copy(alpha = 0.30f),
                            topLeft = Offset(left, top),
                            size = Size(width = width, height = height)
                        )
                        drawRect(
                            color = AccentPink.copy(alpha = 0.95f),
                            topLeft = Offset(left, top),
                            size = Size(width = width, height = height),
                            style = Stroke(width = 2.5f)
                        )
                    }
                }
            }
        }
    }
}

private enum class TimelineNavigationMode {
    TWO_FINGER_PAN,
    THREE_FINGER_SCALE
}

private data class TimelineThreeFingerScaleSession(
    val initialViewport: TimelineViewportState,
    val initialScaleX: Float,
    val initialScaleY: Float,
    val initialSlotWidthPx: Float,
    val initialRowHeightPx: Float,
    val initialRowSpacingPx: Float,
    val initialCentroid: Offset
)

@Composable
private fun rememberTimelineNavigationModifier(
    viewModel: AnimationViewModel,
    viewport: TimelineViewportState,
    paddingPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    viewportWidthPx: Float,
    gestureViewportHeightPx: Float,
    trackViewportHeightPx: Float,
    slotWidthPx: Float,
    rowHeightPx: Float,
    rowSpacingPx: Float,
    totalColumns: Int,
    totalRows: Int,
    overviewScaleX: Float,
    overviewScaleY: Float,
    allowVerticalPan: Boolean,
    onPreviewViewport: (TimelineViewportState) -> Unit,
    onPreviewRenderOffsetX: (Float) -> Unit,
    onCommitViewport: (TimelineViewportState) -> Unit,
    onStartPanFling: (TimelineViewportState, Float, Float, Float, Float, Float) -> Unit,
    onCancelPanFling: () -> Unit
): Modifier {
    val currentViewport by rememberUpdatedState(viewport)
    val currentPaddingPx by rememberUpdatedState(paddingPx)
    val currentContentWidthPx by rememberUpdatedState(contentWidthPx)
    val currentContentHeightPx by rememberUpdatedState(contentHeightPx)
    val currentViewportWidthPx by rememberUpdatedState(viewportWidthPx)
    val currentGestureViewportHeightPx by rememberUpdatedState(gestureViewportHeightPx)
    val currentTrackViewportHeightPx by rememberUpdatedState(trackViewportHeightPx)
    val currentSlotWidthPx by rememberUpdatedState(slotWidthPx)
    val currentRowHeightPx by rememberUpdatedState(rowHeightPx)
    val currentRowSpacingPx by rememberUpdatedState(rowSpacingPx)
    val currentTotalColumns by rememberUpdatedState(totalColumns)
    val currentTotalRows by rememberUpdatedState(totalRows)
    val currentOverviewScaleX by rememberUpdatedState(overviewScaleX)
    val currentOverviewScaleY by rememberUpdatedState(overviewScaleY)
    val previewViewport by rememberUpdatedState(onPreviewViewport)
    val previewRenderOffsetX by rememberUpdatedState(onPreviewRenderOffsetX)
    val commitViewport by rememberUpdatedState(onCommitViewport)
    val startPanFling by rememberUpdatedState(onStartPanFling)
    val cancelPanFling by rememberUpdatedState(onCancelPanFling)
    val beginTimelineNavigation by rememberUpdatedState(viewModel::beginTimelineNavigation)
    val endTimelineNavigation by rememberUpdatedState(viewModel::endTimelineNavigation)
    val updateOverviewScaleX by rememberUpdatedState(viewModel::updateTimelineOverviewScaleX)
    val updateOverviewScaleY by rememberUpdatedState(viewModel::updateTimelineOverviewScaleY)

    return Modifier.pointerInput(allowVerticalPan) {
        awaitEachGesture {
            val activePointers = mutableMapOf<PointerId, Offset>()
            val motionSamples = ArrayDeque<TimelineMotionSample>()
            var gestureViewport = currentViewport
            var gestureScaleX = currentOverviewScaleX
            var gestureScaleY = currentOverviewScaleY
            var ownsNavigation = false
            var didNavigate = false
            var activeMode: TimelineNavigationMode? = null
            var lastPanCentroid: Offset? = null
            var scaleSession: TimelineThreeFingerScaleSession? = null

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                event.changes.forEach { change ->
                    if (change.pressed) {
                        activePointers[change.id] = change.position
                    } else {
                        activePointers.remove(change.id)
                    }
                }

                val nextMode = when (activePointers.size) {
                    2 -> TimelineNavigationMode.TWO_FINGER_PAN
                    3 -> TimelineNavigationMode.THREE_FINGER_SCALE
                    else -> null
                }

                if (nextMode == null) {
                    if (activePointers.isEmpty()) break
                    activeMode = null
                    lastPanCentroid = null
                    scaleSession = null
                    motionSamples.clear()
                    continue
                }

                if (!ownsNavigation) {
                    if (!beginTimelineNavigation()) {
                        continue
                    }
                    ownsNavigation = true
                    cancelPanFling()
                }

                if (activeMode != nextMode) {
                    activeMode = nextMode
                    lastPanCentroid = null
                    scaleSession = null
                    motionSamples.clear()
                }

                val centroid = calculatePointerCentroid(activePointers.values)

                when (activeMode) {
                    TimelineNavigationMode.TWO_FINGER_PAN -> {
                        if (lastPanCentroid == null) {
                            lastPanCentroid = centroid
                            recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), centroid)
                            continue
                        }

                        val panDeltaX = applyPanDeadzone(
                            centroid.x - lastPanCentroid!!.x,
                            TIMELINE_PAN_X_STEP_DEADZONE_PX
                        )
                        val panDeltaY = if (allowVerticalPan) {
                            applyPanDeadzone(
                                centroid.y - lastPanCentroid!!.y,
                                TIMELINE_PAN_Y_STEP_DEADZONE_PX
                            )
                        } else {
                            0f
                        }
                        lastPanCentroid = centroid

                        val targetViewport = TimelineLayoutEngine.clampViewport(
                            viewport = TimelineViewportState(
                                scrollX = gestureViewport.scrollX - panDeltaX,
                                scrollY = gestureViewport.scrollY - panDeltaY,
                                zoom = gestureViewport.zoom
                            ),
                            contentWidthPx = currentContentWidthPx,
                            contentHeightPx = currentContentHeightPx,
                            viewportWidthPx = currentViewportWidthPx,
                            viewportHeightPx = currentTrackViewportHeightPx
                        )
                        val updatedViewport = smoothTimelineViewportStep(
                            previous = gestureViewport,
                            target = targetViewport,
                            allowVerticalPan = allowVerticalPan
                        )

                        if (updatedViewport != gestureViewport) {
                            gestureViewport = updatedViewport
                            didNavigate = true
                            recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), centroid)
                            previewViewport(updatedViewport)
                            previewRenderOffsetX(0f)
                            event.changes.filter { it.pressed }.forEach { it.consume() }
                        }
                    }

                    TimelineNavigationMode.THREE_FINGER_SCALE -> {
                        val session = scaleSession ?: TimelineThreeFingerScaleSession(
                            initialViewport = gestureViewport,
                            initialScaleX = gestureScaleX,
                            initialScaleY = gestureScaleY,
                            initialSlotWidthPx = currentSlotWidthPx,
                            initialRowHeightPx = currentRowHeightPx,
                            initialRowSpacingPx = currentRowSpacingPx,
                            initialCentroid = centroid
                        ).also {
                            scaleSession = it
                        }

                        val requestedScaleX = TimelineLayoutEngine.scaleFromHorizontalGestureDelta(
                            initialScale = session.initialScaleX,
                            deltaX = centroid.x - session.initialCentroid.x,
                            viewportWidthPx = currentViewportWidthPx,
                            minScale = TIMELINE_MIN_OVERVIEW_SCALE_X,
                            maxScale = TIMELINE_MAX_OVERVIEW_SCALE_X
                        )
                            val verticalScaleDelta = (
                            (session.initialCentroid.y - centroid.y) /
                                currentGestureViewportHeightPx.coerceAtLeast(1f)
                            ) * (TIMELINE_MAX_OVERVIEW_SCALE_Y - TIMELINE_MIN_OVERVIEW_SCALE_Y)
                        val requestedScaleY = (session.initialScaleY + verticalScaleDelta)
                            .coerceIn(TIMELINE_MIN_OVERVIEW_SCALE_Y, TIMELINE_MAX_OVERVIEW_SCALE_Y)

                        val horizontalResult = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
                            currentScale = session.initialScaleX,
                            requestedScale = requestedScaleX,
                            scrollX = session.initialViewport.scrollX,
                            focusViewportX = centroid.x.coerceIn(0f, currentViewportWidthPx),
                            viewportWidthPx = currentViewportWidthPx,
                            paddingPx = currentPaddingPx,
                            currentSlotWidthPx = session.initialSlotWidthPx,
                            totalColumns = currentTotalColumns,
                            minScale = TIMELINE_MIN_OVERVIEW_SCALE_X,
                            maxScale = TIMELINE_MAX_OVERVIEW_SCALE_X
                        )
                        val verticalResult = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
                            currentScale = session.initialScaleY,
                            requestedScale = requestedScaleY,
                            scrollY = session.initialViewport.scrollY,
                            focusViewportY = mapGestureViewportYToTrackViewport(
                                gestureViewportY = centroid.y,
                                gestureViewportHeightPx = currentGestureViewportHeightPx,
                                trackViewportHeightPx = currentTrackViewportHeightPx
                            ),
                            viewportHeightPx = currentTrackViewportHeightPx,
                            paddingPx = currentPaddingPx,
                            currentRowHeightPx = session.initialRowHeightPx,
                            currentRowSpacingPx = session.initialRowSpacingPx,
                            totalRows = currentTotalRows,
                            minScale = TIMELINE_MIN_OVERVIEW_SCALE_Y,
                            maxScale = TIMELINE_MAX_OVERVIEW_SCALE_Y
                        )
                        val updatedViewport = TimelineLayoutEngine.clampViewport(
                            viewport = gestureViewport.copy(
                                scrollX = horizontalResult.scrollX,
                                scrollY = verticalResult.scrollY
                            ),
                            contentWidthPx = horizontalResult.contentWidthPx,
                            contentHeightPx = verticalResult.contentHeightPx,
                            viewportWidthPx = currentViewportWidthPx,
                            viewportHeightPx = currentTrackViewportHeightPx
                        )
                        val scaleChanged = abs(horizontalResult.scale - gestureScaleX) >= 0.0001f ||
                            abs(verticalResult.scale - gestureScaleY) >= 0.0001f

                        if (scaleChanged || updatedViewport != gestureViewport) {
                            gestureScaleX = horizontalResult.scale
                            gestureScaleY = verticalResult.scale
                            gestureViewport = updatedViewport
                            didNavigate = true
                            updateOverviewScaleX(horizontalResult.scale)
                            updateOverviewScaleY(verticalResult.scale)
                            previewViewport(updatedViewport)
                            previewRenderOffsetX(0f)
                            event.changes.filter { it.pressed }.forEach { it.consume() }
                        }
                    }
                }
            }

            if (ownsNavigation) {
                if (didNavigate) {
                    val endedWithPan = activeMode == TimelineNavigationMode.TWO_FINGER_PAN
                    val velocityX = estimateTimelineHorizontalVelocityPxPerSecond(motionSamples)
                    if (endedWithPan && abs(velocityX) >= TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
                        previewRenderOffsetX(0f)
                        startPanFling(
                            gestureViewport,
                            velocityX,
                            currentContentWidthPx,
                            currentContentHeightPx,
                            currentViewportWidthPx,
                            currentTrackViewportHeightPx
                        )
                    } else {
                        previewRenderOffsetX(0f)
                        commitViewport(gestureViewport)
                    }
                }
                previewRenderOffsetX(0f)
                endTimelineNavigation()
            }
        }
    }
}

private data class TimelineMotionSample(
    val uptimeMillis: Long,
    val centroid: Offset
)

private data class TimelinePreviewRequest(
    val blockId: Long,
    val cacheKey: String
)

private data class TimelinePreviewImageState(
    val cacheKey: String? = null,
    val image: ImageBitmap? = null,
    val loadingKey: String? = null
)

internal data class TimelinePreviewCardSize(
    val widthPx: Float,
    val heightPx: Float
)

internal data class TimelinePreviewCardLayout(
    val clipLeftPx: Float,
    val clipTopPx: Float,
    val clipRightPx: Float,
    val clipBottomPx: Float,
    val cardLeftPx: Float,
    val cardTopPx: Float,
    val cardWidthPx: Float,
    val cardHeightPx: Float
)

internal fun computeTimelinePreviewCardSize(
    clipWidthPx: Float,
    clipHeightPx: Float,
    canvasAspectRatio: Float
): TimelinePreviewCardSize? {
    if (clipWidthPx < 8f || clipHeightPx < 8f) return null
    val cardHeightPx = clipHeightPx.coerceAtLeast(1f)
    val safeAspectRatio = canvasAspectRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
    val cardWidthPx = (cardHeightPx * safeAspectRatio).coerceAtLeast(1f)
    return TimelinePreviewCardSize(widthPx = cardWidthPx, heightPx = cardHeightPx)
}

internal fun computeTimelinePreviewCardOffset(
    clipLeftPx: Float,
    clipWidthPx: Float,
    cardWidthPx: Float,
    viewportWidthPx: Float
): Float {
    if (clipWidthPx <= 0f || cardWidthPx <= 0f) return 0f
    if (cardWidthPx > clipWidthPx) {
        return (clipWidthPx - cardWidthPx) * 0.5f
    }
    val travelPx = clipWidthPx - cardWidthPx
    if (travelPx <= 6f) {
        return travelPx * 0.5f
    }
    val viewportCenterPx = viewportWidthPx * 0.5f
    val progress = ((viewportCenterPx - clipLeftPx) / clipWidthPx).coerceIn(0f, 1f)
    return progress * travelPx
}

internal fun computeTimelinePreviewCardLayout(
    clipLeftPx: Float,
    clipTopPx: Float,
    clipRightPx: Float,
    clipBottomPx: Float,
    canvasAspectRatio: Float,
    viewportWidthPx: Float
): TimelinePreviewCardLayout? {
    val clipWidthPx = (clipRightPx - clipLeftPx).coerceAtLeast(0f)
    val clipHeightPx = (clipBottomPx - clipTopPx).coerceAtLeast(0f)
    val cardSize = computeTimelinePreviewCardSize(
        clipWidthPx = clipWidthPx,
        clipHeightPx = clipHeightPx,
        canvasAspectRatio = canvasAspectRatio
    ) ?: return null
    val offsetX = computeTimelinePreviewCardOffset(
        clipLeftPx = clipLeftPx,
        clipWidthPx = clipWidthPx,
        cardWidthPx = cardSize.widthPx,
        viewportWidthPx = viewportWidthPx
    )
    val cardTopPx = clipTopPx + ((clipHeightPx - cardSize.heightPx) * 0.5f)
    return TimelinePreviewCardLayout(
        clipLeftPx = clipLeftPx,
        clipTopPx = clipTopPx,
        clipRightPx = clipRightPx,
        clipBottomPx = clipBottomPx,
        cardLeftPx = clipLeftPx + offsetX,
        cardTopPx = cardTopPx,
        cardWidthPx = cardSize.widthPx,
        cardHeightPx = cardSize.heightPx
    )
}

private fun shouldShowBlockResizeHandle(
    viewModel: AnimationViewModel,
    blockId: Long
): Boolean {
    val activeBlockId = viewModel.getTimelineFocusedBlockId() ?: return false
    if (activeBlockId != blockId) return false
    return !viewModel.isTimelineSelectionMode || viewModel.isBlockSelected(blockId)
}

private fun canStartBlockResize(
    viewModel: AnimationViewModel,
    blockId: Long
): Boolean {
    return true
}

private fun calculatePointerCentroid(points: Collection<Offset>): Offset {
    if (points.isEmpty()) return Offset.Zero
    return points.fold(Offset.Zero) { acc, offset -> acc + offset } / points.size.toFloat()
}

private fun calculateHorizontalSpan(points: Collection<Offset>): Float {
    if (points.isEmpty()) return 0f
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    return (maxX - minX).coerceAtLeast(0f)
}

private fun hasMeaningfulOneFingerPan(
    startPosition: Offset,
    currentPosition: Offset,
    allowVerticalPan: Boolean,
    thresholdPx: Float
): Boolean {
    val deltaX = abs(currentPosition.x - startPosition.x)
    val deltaY = abs(currentPosition.y - startPosition.y)
    return deltaX > thresholdPx || (allowVerticalPan && deltaY > thresholdPx)
}

private fun mapGestureViewportYToTrackViewport(
    gestureViewportY: Float,
    gestureViewportHeightPx: Float,
    trackViewportHeightPx: Float
): Float {
    if (trackViewportHeightPx <= 0f) return 0f
    if (gestureViewportHeightPx <= 0f) return (trackViewportHeightPx * 0.5f)
    val normalized = (gestureViewportY / gestureViewportHeightPx).coerceIn(0f, 1f)
    return normalized * trackViewportHeightPx
}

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
        zoom = target.zoom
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
private fun TimelineFooter(
    timestamp: String,
    fps: Int,
    fpsMenuExpanded: Boolean,
    onToggleFpsMenu: () -> Unit,
    onSelectFps: (Int) -> Unit,
    onDismissFpsMenu: () -> Unit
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
            Box {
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
                DropdownMenu(
                    expanded = fpsMenuExpanded,
                    onDismissRequest = onDismissFpsMenu,
                    offset = DpOffset(x = 0.dp, y = (-8).dp)
                ) {
                    FPS_PRESETS.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text("$preset FPS") },
                            onClick = { onSelectFps(preset) }
                        )
                    }
                }
            }
        }
    }
}
