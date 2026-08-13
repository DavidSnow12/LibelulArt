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
import com.animation.libelulart.ui.UiTestTags
import androidx.compose.ui.zIndex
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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.withTimeoutOrNull

// Unified timeline (Dreams-like): one ruler + one free block surface.
// Sprint2 T-26: this file is the orchestrator only. Lanes, header, ruler,
// surface, navigation helpers and footer live in sibling files under ui/timeline/.
// Layout metrics: TimelineMetrics.kt · fling: TimelineFlingController.kt.

@Composable
fun Timeline(
    viewModel: AnimationViewModel,
    timelineHeight: Dp,
    onHeightChange: (Float) -> Unit,
    onHeightChangeFinished: () -> Unit = {},
    showLayersPanel: Boolean = false,
    onToggleLayersPanel: () -> Unit = {},
    onImportAudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val timelineVersion = viewModel.timelineVersion
    val density = LocalDensity.current
    var fpsMenuExpanded by remember { mutableStateOf(false) }
    var onionMenuExpanded by remember { mutableStateOf(false) }
    // Long-press empty surface -> Frame / Camera / Audio menu at press slot.
    var trackAddMenuOffset by remember { mutableStateOf<DpOffset?>(null) }
    var trackAddMenuTimeSlot by remember { mutableStateOf(0) }
    var trackAddMenuLane by remember { mutableStateOf(0) }
    // 19.7: pan/scroll fling state + START_PAN_FLING lambda now encapsulated
    // in TimelineFlingController. Previously the closures `stopPanFling`,
    // `cancelPanFling`, `previewViewport`, `commitViewport`, `startPanFling`
    // plus `panFlingJob` / `gestureViewportOverride` were ~150 inline lines
    // inside this Composable.
    val flingController = rememberTimelineFlingController(
        currentModelViewport = { viewModel.timelineViewport },
        commitViewportToModel = { nextViewport ->
            viewModel.updateTimelineViewport(
                nextViewport.scrollX,
                nextViewport.scrollY,
                nextViewport.zoom
            )
        }
    )
    val displayViewport = flingController.displayViewport
    val displayRenderOffsetX = 0f
    val overviewScaleX = viewModel.timelineOverviewScaleX.coerceIn(
        TIMELINE_MIN_OVERVIEW_SCALE_X,
        TIMELINE_MAX_OVERVIEW_SCALE_X
    )
    val overviewScaleY = viewModel.timelineOverviewScaleY.coerceIn(
        TIMELINE_MIN_OVERVIEW_SCALE_Y,
        TIMELINE_MAX_OVERVIEW_SCALE_Y
    )
    // Sprint2 T-12: compute raw slot width then clamp to TimelineZoomLimits.
    val unitFrameSlotWidth = BASE_FRAME_WIDTH * timelineFrameSlotMultiplier(
        fps = viewModel.project.fps,
        zoom = displayViewport.zoom
    )
    val rawFrameSlotWidth = unitFrameSlotWidth * overviewScaleX
    val unitSlotWidthPx = with(density) { unitFrameSlotWidth.toPx() }
    val frameSlotWidth = with(density) {
        TimelineZoomLimits.clampSlotWidthPx(rawFrameSlotWidth.toPx()).toDp()
    }
    val rowHeight = TIMELINE_ROW_HEIGHT * overviewScaleY
    val rowSpacing = TIMELINE_VERTICAL_SPACING * overviewScaleY
    DisposableEffect(Unit) {
        onDispose {
            flingController.stopPanFling(false)
        }
    }
    val previewViewport: (TimelineViewportState) -> Unit = { nextViewport ->
        flingController.previewViewport(nextViewport)
    }
    val previewRenderOffsetX: (Float) -> Unit = { _ -> }
    val commitViewport: (TimelineViewportState) -> Unit = { nextViewport ->
        flingController.commitViewport(nextViewport)
    }
    val cancelPanFling = { flingController.cancelPanFling() }
    val startPanFling: (
        TimelineViewportState,
        Float,
        Float,
        Float,
        Float,
        Float
    ) -> Unit = { startViewport, initialVelocityPxPerSec, flingContentWidthPx, flingContentHeightPx, flingViewportWidthPx, flingViewportHeightPx ->
        flingController.startPanFling(
            startViewport = startViewport,
            initialVelocityPxPerSec = initialVelocityPxPerSec,
            flingContentWidthPx = flingContentWidthPx,
            flingContentHeightPx = flingContentHeightPx,
            flingViewportWidthPx = flingViewportWidthPx,
            flingViewportHeightPx = flingViewportHeightPx
        )
    }
    val currentViewportProvider = {
        flingController.displayViewport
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
        TimelineResizeHandle(
            onHeightChange = onHeightChange,
            onHeightChangeFinished = onHeightChangeFinished
        )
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
            val markerLaneHeightPx = with(density) { MARKER_LANE_HEIGHT.toPx() }
            // Sprint2 T-23: camera lane always visible; collapsed when empty.
            val cameraExpanded = viewModel.isCameraPerformMode ||
                viewModel.getCameraKeyframesForCurrentScene().isNotEmpty()
            val cameraLaneHeight = if (cameraExpanded) CAMERA_LANE_HEIGHT else CAMERA_LANE_COLLAPSED_HEIGHT
            val cameraLaneHeightPx = with(density) { cameraLaneHeight.toPx() }
            // Sprint2 T-19: dual-row ruler when slots are very narrow.
            val dualRuler = with(density) { frameSlotWidth.toPx() } < 9f
            val rulerHeight = if (dualRuler) RULER_HEIGHT_DUAL else RULER_HEIGHT
            val rulerHeightPx = with(density) { rulerHeight.toPx() }
            val surfaceViewportHeightPx =
                (bodyViewportHeightPx - rulerHeightPx - markerLaneHeightPx - cameraLaneHeightPx)
                    .coerceAtLeast(1f)
            val renderState = viewModel.getTimelineRenderState(
                viewport = displayViewport,
                slotWidthPx = with(density) { frameSlotWidth.toPx() },
                rowHeightPx = with(density) { rowHeight.toPx() },
                rowSpacingPx = with(density) { rowSpacing.toPx() },
                viewportWidthPx = bodyViewportWidthPx,
                viewportHeightPx = surfaceViewportHeightPx
            )
            val displayViewport = flingController.displayViewport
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
                    unitSlotWidthPx = unitSlotWidthPx,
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
                    dualRowTimecode = dualRuler,
                    modifier = Modifier.fillMaxWidth().height(rulerHeight).background(DarkBackground)
                )
                TimelineMarkerLane(
                    viewModel = viewModel,
                    frameSlotWidth = frameSlotWidth,
                    viewport = displayViewport,
                    renderOffsetX = displayRenderOffsetX,
                    firstVisibleColumn = renderState.firstVisibleColumn,
                    lastVisibleColumn = renderState.lastVisibleColumn,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(MARKER_LANE_HEIGHT)
                        .background(
                            if (viewModel.isMarkerPlacementMode) {
                                AccentPink.copy(alpha = 0.14f)
                            } else {
                                DarkBackground.copy(alpha = 0.92f)
                            }
                        )
                )
                // Sprint2 T-23: camera lane always visible (collapsed invite strip when empty).
                TimelineCameraLane(
                    viewModel = viewModel,
                    frameSlotWidth = frameSlotWidth,
                    viewport = displayViewport,
                    renderOffsetX = displayRenderOffsetX,
                    firstVisibleColumn = renderState.firstVisibleColumn,
                    lastVisibleColumn = renderState.lastVisibleColumn,
                    collapsed = !cameraExpanded,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cameraLaneHeight)
                        .background(
                            if (viewModel.isCameraPerformMode) {
                                Color(0xFF4FC3F7).copy(alpha = 0.18f)
                            } else if (cameraExpanded) {
                                DarkBackground.copy(alpha = 0.75f)
                            } else {
                                Color(0xFF4FC3F7).copy(alpha = 0.10f)
                            }
                        )
                )
                Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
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
                        unitSlotWidthPx = unitSlotWidthPx,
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
                        shouldCommitViewportClamp = !flingController.isFlinging,
                        onLongPressAddTrack = { offsetPx, timeSlot, laneIndex ->
                            trackAddMenuTimeSlot = timeSlot
                            trackAddMenuLane = laneIndex
                            // Slight nudge so the menu sits just under the finger.
                            trackAddMenuOffset = with(density) {
                                DpOffset(
                                    x = offsetPx.x.toDp() - 56.dp,
                                    y = offsetPx.y.toDp() + 8.dp
                                )
                            }
                        },
                        modifier = Modifier.fillMaxSize().background(DarkPanel)
                    )
                    // Long-press menu: Frame + Camera + Audio
                    DropdownMenu(
                        expanded = trackAddMenuOffset != null,
                        onDismissRequest = { trackAddMenuOffset = null },
                        offset = trackAddMenuOffset ?: DpOffset.Zero,
                        modifier = Modifier
                            .background(DarkSurfaceVariant, RoundedCornerShape(16.dp))
                            .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":addMenu")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(AccentPink.copy(alpha = 0.22f))
                                    .clickable {
                                        val slot = trackAddMenuTimeSlot
                                        val lane = trackAddMenuLane
                                        trackAddMenuOffset = null
                                        viewModel.addFrameAt(timeSlot = slot, laneIndex = lane)
                                    }
                                    .testTag(UiTestTags.TIMELINE_ADD_FRAME + ":menu"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TimelineIcons.FrameActions,
                                    contentDescription = "Frame",
                                    tint = AccentPink,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4FC3F7).copy(alpha = 0.22f))
                                    .clickable {
                                        trackAddMenuOffset = null
                                        viewModel.selectFrame(trackAddMenuTimeSlot)
                                        viewModel.enterCameraPerformMode()
                                    }
                                    .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":menuCamera"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TimelineIcons.Camera,
                                    contentDescription = "Cámara",
                                    tint = Color(0xFF4FC3F7),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(AudioTeal.copy(alpha = 0.22f))
                                    .clickable {
                                        trackAddMenuOffset = null
                                        onImportAudio()
                                    }
                                    .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":menuAudio"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = TimelineIcons.MusicNote,
                                    contentDescription = "Audio",
                                    tint = AudioTeal,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
        TimelineFooter(
            timestamp = viewModel.getTimestamp(),
            fps = viewModel.project.fps,
            measuredFps = viewModel.measuredFps,
            isPlaying = viewModel.isPlaying,
            fpsMenuExpanded = fpsMenuExpanded,
            onToggleFpsMenu = toggleFpsMenu,
            onSelectFps = { preset ->
                fpsMenuExpanded = false
                viewModel.updateCurrentProjectFps(preset)
            },
            onDismissFpsMenu = { fpsMenuExpanded = false },
            onCycleTimecodeMode = { viewModel.cycleTimecodeDisplayMode() }
        )
    }
}
