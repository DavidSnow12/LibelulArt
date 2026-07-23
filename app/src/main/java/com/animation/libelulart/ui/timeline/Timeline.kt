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
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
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

// Unified timeline (Dreams-like): one ruler + one free block surface.
// Camera keyframe track appears only when keys exist or Camera Perform is active.
private val RULER_HEIGHT = 40.dp
private val MARKER_LANE_HEIGHT = 0.dp
private val CAMERA_LANE_HEIGHT = 22.dp
private val AUDIO_LANE_HEIGHT = 0.dp
private val TIMELINE_ROW_HEIGHT = 56.dp
private val TIMELINE_GRID_PADDING = 8.dp
private val TIMELINE_VERTICAL_SPACING = 4.dp
private const val TIMELINE_CAMERA_LONG_PRESS_MS = 450L
private val FPS_PRESETS = listOf(8, 12, 24, 30)
private val TIMELINE_BUTTON_SIZE = 40.dp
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
private val TIMELINE_AUTO_SCROLL_EDGE = 56.dp
private val TIMELINE_AUTO_SCROLL_STEP = 36.dp
private val BLOCK_RESIZE_HIT_WIDTH = 28.dp
private val BLOCK_RESIZE_DRAG_THRESHOLD = 4.dp
private val TIMELINE_RANGE_HANDLE_WIDTH = 14.dp
private val TIMELINE_RANGE_HANDLE_HEIGHT = 36.dp
private val TIMELINE_RANGE_HANDLE_HIT_PADDING = 10.dp
// Dreams-like: allow zoom-in past base (max > 1) and deeper zoom-out.
private const val TIMELINE_MIN_OVERVIEW_SCALE_X = 0.15f
private const val TIMELINE_MAX_OVERVIEW_SCALE_X = 2.5f
private const val TIMELINE_MIN_OVERVIEW_SCALE_Y = 0.28f
private const val TIMELINE_MAX_OVERVIEW_SCALE_Y = 2.0f
// 1:1 finger tracking — no deadzone / lag (Procreate Dreams feel).
private const val TIMELINE_PAN_X_STEP_DEADZONE_PX = 0f
private const val TIMELINE_PAN_Y_STEP_DEADZONE_PX = 0f
private const val TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX = 2.5f
private const val TIMELINE_SCROLL_X_SMOOTHING = 1f
private const val TIMELINE_SCROLL_Y_SMOOTHING = 1f
/** Pinch span ratio must exceed this before 2-finger mode locks to zoom. */
private const val TIMELINE_PINCH_ZOOM_LOCK_THRESHOLD = 0.015f
/** Block drag starts after this movement (px) so tiny taps still select. */
private const val TIMELINE_BLOCK_DRAG_SLOP_PX = 6f
// 19.7: TIMELINE_FLING_* (SAMPLE_WINDOW / MIN_SPEED / MAX_SPEED / STOP_SPEED /
// FRICTION / MAX_DURATION) moved to TimelineFlingController.kt as `internal`
// const vals so both Timeline locals and the controller can read them.

@Composable
fun Timeline(
    viewModel: AnimationViewModel,
    timelineHeight: Dp,
    onHeightChange: (Float) -> Unit,
    showLayersPanel: Boolean = false,
    onToggleLayersPanel: () -> Unit = {},
    onImportAudio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val timelineVersion = viewModel.timelineVersion
    val density = LocalDensity.current
    var fpsMenuExpanded by remember { mutableStateOf(false) }
    var onionMenuExpanded by remember { mutableStateOf(false) }
    // Long-press empty surface → pick Camera or Audio (Dreams-like add menu).
    var trackAddMenuOffset by remember { mutableStateOf<DpOffset?>(null) }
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
            val showCameraTrack = viewModel.isCameraPerformMode ||
                viewModel.getCameraKeyframesForCurrentScene().isNotEmpty()
            val cameraLaneHeightPx = if (showCameraTrack) {
                with(density) { CAMERA_LANE_HEIGHT.toPx() }
            } else {
                0f
            }
            val surfaceViewportHeightPx =
                (bodyViewportHeightPx - rulerHeightPx - cameraLaneHeightPx).coerceAtLeast(1f)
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
                // Camera key track (Dreams-like): only when performing or keys exist.
                // No tap-to-create — keys come from Camera Perform on the stage.
                if (showCameraTrack) {
                    TimelineCameraLane(
                        viewModel = viewModel,
                        frameSlotWidth = frameSlotWidth,
                        viewport = displayViewport,
                        renderOffsetX = displayRenderOffsetX,
                        firstVisibleColumn = renderState.firstVisibleColumn,
                        lastVisibleColumn = renderState.lastVisibleColumn,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(CAMERA_LANE_HEIGHT)
                            .background(
                                if (viewModel.isCameraPerformMode) {
                                    Color(0xFF4FC3F7).copy(alpha = 0.18f)
                                } else {
                                    DarkBackground.copy(alpha = 0.75f)
                                }
                            )
                    )
                }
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
                        onLongPressAddTrack = { offsetPx ->
                            trackAddMenuOffset = with(density) {
                                DpOffset(offsetPx.x.toDp(), offsetPx.y.toDp())
                            }
                        },
                        modifier = Modifier.fillMaxSize().background(DarkPanel)
                    )
                    // Long-press menu: Cámara / Audio
                    DropdownMenu(
                        expanded = trackAddMenuOffset != null,
                        onDismissRequest = { trackAddMenuOffset = null },
                        offset = trackAddMenuOffset ?: DpOffset.Zero,
                        modifier = Modifier
                            .background(DarkSurfaceVariant)
                            .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":addMenu")
                    ) {
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = TimelineIcons.Camera,
                                        contentDescription = null,
                                        tint = Color(0xFF4FC3F7),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column {
                                        Text("Cámara", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Mover, zoom y rotar el encuadre",
                                            color = TextDimmed,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            },
                            onClick = {
                                trackAddMenuOffset = null
                                viewModel.enterCameraPerformMode()
                            },
                            modifier = Modifier.testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":menuCamera")
                        )
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = TimelineIcons.MusicNote,
                                        contentDescription = null,
                                        tint = AudioTeal,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column {
                                        Text("Audio", color = TextPrimary, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Importar pista de audio",
                                            color = TextDimmed,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                            },
                            onClick = {
                                trackAddMenuOffset = null
                                onImportAudio()
                            },
                            modifier = Modifier.testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":menuAudio")
                        )
                    }
                }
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
            text = viewModel.project.name,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        TimelineIconButton(
            icon = if (viewModel.isPlaying) TimelineIcons.Pause else TimelineIcons.Play,
            contentDescription = "Play",
            testTag = UiTestTags.TIMELINE_PLAY,
            active = viewModel.isPlaying,
            onClick = viewModel::togglePlayback
        )
        Spacer(modifier = Modifier.width(6.dp))
        // Dreams-like Camera Perform: toggle; also entered via long-press on surface.
        TimelineHeaderActionChip(
            label = if (viewModel.isCameraPerformMode) "Cámara ✓" else "Cámara",
            testTag = UiTestTags.TIMELINE_CAMERA_LANE + ":toggle",
            active = viewModel.isCameraPerformMode,
            leadingIcon = TimelineIcons.Camera,
            onClick = { viewModel.toggleCameraPerformMode() }
        )
        if (viewModel.isCameraPerformMode && viewModel.getCameraKeyframesForCurrentScene().isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            TimelineHeaderActionChip(
                label = "Limpiar",
                testTag = UiTestTags.TIMELINE_CAMERA_LANE + ":clear",
                active = false,
                onClick = { viewModel.clearAllCameraKeyframes() }
            )
        }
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
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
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
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (active) AccentPink else TextPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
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
        isDestructive && active -> ErrorRed
        isDestructive -> Color(0xCCFF6B6B)
        active -> AccentPink.copy(alpha = 0.95f)
        else -> DividerColor.copy(alpha = 0.35f)
    }
    val iconTint = when {
        isDestructive -> ErrorRed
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

@OptIn(ExperimentalFoundationApi::class)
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
                            return@awaitEachGesture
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
            // Ruler is navigation-only: numbers + playhead. No tap-to-create
            // markers/camera keys (Dreams creates keys via Playhead Action /
            // Perform mode, not by tapping the ruler).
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineMarkerLane(
    viewModel: AnimationViewModel,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    renderOffsetX: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val effectiveScrollX = viewport.scrollX - renderOffsetX

    val markers = viewModel.getMarkersForCurrentScene()
    val markersBySlot = remember(markers, viewModel.timelineVersion) {
        markers.associateBy { it.timeSlot }
    }

    Box(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_MARKER_LANE)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Draw subtle lane divider at top
            drawLine(
                color = DividerColor.copy(alpha = 0.25f),
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1f
            )
        }

        // Draw markers for visible columns only
        for (column in firstVisibleColumn..lastVisibleColumn) {
            val marker = markersBySlot[column] ?: continue
            val screenX = paddingPx + (column * slotWidthPx) - effectiveScrollX

            Box(
                modifier = Modifier
                    .offset { IntOffset(screenX.roundToInt(), 0) }
                    .width(frameSlotWidth)
                    .height(MARKER_LANE_HEIGHT)
                    .testTag(UiTestTags.timelineMarker(marker.id))
                    .combinedClickable(
                        onClick = { /* tap on existing marker — could open edit popup */ },
                        onLongClick = { viewModel.removeMarker(marker.id) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.width / 2f
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r)      // top
                        lineTo(cx + r, cy)       // right
                        lineTo(cx, cy + r)       // bottom
                        lineTo(cx - r, cy)       // left
                        close()
                    }
                    drawPath(path, Color(marker.color))
                }
            }
        }

        // Tap on empty slot to add a marker
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(-1f)
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) { /* handled by pointerInput below */ }
                .pointerInput(slotWidthPx, paddingPx, effectiveScrollX) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            val tapContentX = effectiveScrollX + up.position.x
                            val slot = ((tapContentX - paddingPx) / slotWidthPx).toInt()
                                .coerceAtLeast(0)
                            if (markersBySlot[slot] == null) {
                                viewModel.addMarker(timeSlot = slot)
                            }
                        }
                    }
                }
        )
    }
}

/**
 * Fase 9: dedicated camera keyframe lane (tap empty slot = identity keyframe,
 * long-press existing = remove). Diamonds in cyan to distinguish from markers.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineCameraLane(
    viewModel: AnimationViewModel,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    renderOffsetX: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val effectiveScrollX = viewport.scrollX - renderOffsetX
    val keyframes = viewModel.getCameraKeyframesForCurrentScene()
    val bySlot = remember(keyframes, viewModel.timelineVersion) {
        keyframes.associateBy { it.timeSlot }
    }
    val cameraColor = Color(0xFF4FC3F7)

    Box(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_CAMERA_LANE)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = DividerColor.copy(alpha = 0.25f),
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1f
            )
        }
        for (column in firstVisibleColumn..lastVisibleColumn) {
            val kf = bySlot[column] ?: continue
            val screenX = paddingPx + (column * slotWidthPx) - effectiveScrollX
            Box(
                modifier = Modifier
                    .offset { IntOffset(screenX.roundToInt(), 0) }
                    .width(frameSlotWidth)
                    .height(CAMERA_LANE_HEIGHT)
                    .testTag(UiTestTags.timelineCameraKeyframe(kf.id))
                    .combinedClickable(
                        onClick = { },
                        onLongClick = { viewModel.removeCameraKeyframe(kf.id) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.width / 2f
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                    drawPath(path, cameraColor)
                }
            }
        }
        // Empty area: no tap-to-create. Long-press on surface enters Perform.
        // Keys are written from stage gestures while isCameraPerformMode.
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = TimelineIcons.Camera,
                contentDescription = "Cámara",
                tint = cameraColor,
                modifier = Modifier.size(14.dp)
            )
            if (viewModel.isCameraPerformMode) {
                Text(
                    text = "CÁMARA",
                    color = cameraColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TimelineAudioLane(
    viewModel: AnimationViewModel,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    renderOffsetX: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val fps = viewModel.project.fps.coerceAtLeast(1)
    val effectiveScrollX = viewport.scrollX - renderOffsetX

    val clips = viewModel.getAudioClipsForCurrentScene()
    val clipsByVersion = remember(clips, viewModel.timelineVersion) { clips.toList() }

    val laneHeightPx = with(density) { AUDIO_LANE_HEIGHT.toPx() }
    val centerY = laneHeightPx / 2f

    BoxWithConstraints(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_AUDIO_LANE)) {
        val laneWidthPx = with(density) { maxWidth.toPx() }
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Subtle lane divider on top and bottom
            drawLine(
                color = DividerColor.copy(alpha = 0.25f),
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1f
            )
            drawLine(
                color = DividerColor.copy(alpha = 0.18f),
                start = Offset(0f, size.height),
                end = Offset(size.width, size.height),
                strokeWidth = 1f
            )
            // Center baseline for waveform
            drawLine(
                color = DividerColor.copy(alpha = 0.14f),
                start = Offset(0f, centerY),
                end = Offset(size.width, centerY),
                strokeWidth = 1f
            )
        }

        // Empty hint: when no audio clips exist, show a single subtle text indicating lane purpose
        if (clipsByVersion.isEmpty()) {
            Text(
                text = "Audio",
                color = TextDimmed.copy(alpha = 0.55f),
                fontSize = 9.sp,
                modifier = Modifier
                    .padding(start = 8.dp, top = 4.dp)
                    .testTag(UiTestTags.TIMELINE_AUDIO_LANE + ":empty")
            )
        }

        // Render each visible clip's waveform bar
        clipsByVersion.forEach { clip ->
            val clipStartScreenX = paddingPx + (clip.startSlot * slotWidthPx) - effectiveScrollX
            val msPerSlot = 1000f / fps
            val durationSlots = if (clip.durationMs > 0) {
                (clip.durationMs / msPerSlot).coerceAtLeast(1f)
            } else {
                1f
            }
            val clipWidthPx = (durationSlots * slotWidthPx).coerceAtLeast(slotWidthPx)

            // Cull non-visible clips
            if (clipStartScreenX + clipWidthPx < 0f) return@forEach
            if (clipStartScreenX > laneWidthPx) return@forEach

            Box(
                modifier = Modifier
                    .offset { IntOffset(clipStartScreenX.roundToInt(), 0) }
                    .width(with(density) { clipWidthPx.toDp() })
                    .height(AUDIO_LANE_HEIGHT)
                    .testTag(UiTestTags.timelineAudioClip(clip.id))
                    .clipToBounds()
                    .background(
                        color = if (clip.muted) AudioTealDim.copy(alpha = 0.45f) else AudioTealDim.copy(alpha = 0.30f),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .border(
                        width = 1.dp,
                        color = if (clip.muted) DividerColor else AudioTeal.copy(alpha = 0.45f),
                        shape = RoundedCornerShape(4.dp)
                    )
                    .combinedClickable(
                        onClick = { /* could open edit popup */ },
                        onLongClick = { viewModel.removeAudioClip(clip.id) }
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 2.dp, vertical = 3.dp)) {
                    val halfHeight = (size.height / 2f) * 0.9f
                    val centerYLocal = size.height / 2f
                    val barColor = if (clip.muted) TextDimmed else AudioTeal
                    val peaksLow = clip.peakSamples
                    val peaksHigh = clip.peakSamplesHigh
                    if (peaksLow.isEmpty() && peaksHigh.isEmpty()) {
                        drawLine(
                            color = barColor.copy(alpha = 0.4f),
                            start = Offset(0f, centerYLocal),
                            end = Offset(size.width, centerYLocal),
                            strokeWidth = 1.4f
                        )
                        return@Canvas
                    }
                    val widthPx = size.width
                    val sourcePeaks = if (peaksHigh.isNotEmpty() && widthPx > peaksLow.size) {
                        peaksHigh
                    } else {
                        peaksLow
                    }
                    if (sourcePeaks.isEmpty()) return@Canvas
                    val pxPerPeak = widthPx / sourcePeaks.size
                    if (pxPerPeak >= 1f) {
                        sourcePeaks.forEachIndexed { index, peak ->
                            val x = index * pxPerPeak
                            val amplitude = (peak * halfHeight).coerceIn(0f, halfHeight)
                            drawLine(
                                color = barColor,
                                start = Offset(x + pxPerPeak / 2f, centerYLocal - amplitude - 2f),
                                end = Offset(x + pxPerPeak / 2f, centerYLocal + amplitude + 2f),
                                strokeWidth = (pxPerPeak * 0.85f).coerceAtLeast(1f)
                            )
                        }
                    } else {
                        val peaksPerPx = (sourcePeaks.size / widthPx).coerceAtLeast(1f)
                        val pxCount = widthPx.toInt().coerceAtLeast(1)
                        for (px in 0 until pxCount) {
                            val startIdx = (px * peaksPerPx).toInt()
                            val endIdx = ((px + 1) * peaksPerPx).toInt().coerceAtMost(sourcePeaks.size)
                            var maxPeak = 0f
                            var j = startIdx
                            while (j < endIdx) {
                                val v = abs(sourcePeaks[j])
                                if (v > maxPeak) maxPeak = v
                                j++
                            }
                            val amplitude = (maxPeak * halfHeight).coerceIn(0f, halfHeight)
                            drawLine(
                                color = barColor,
                                start = Offset(px + 0.5f, centerYLocal - amplitude - 2f),
                                end = Offset(px + 0.5f, centerYLocal + amplitude + 2f),
                                strokeWidth = 1f
                            )
                        }
                    }
                }
                // Clip name label (truncated) sitting at the left edge
                Text(
                    text = clip.name.ifBlank { "Audio" },
                    color = TextPrimary.copy(alpha = if (clip.muted) 0.4f else 0.85f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    modifier = Modifier
                        .padding(start = 4.dp, top = 1.dp)
                        .align(Alignment.TopStart)
                )
            }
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
    onLongPressAddTrack: (Offset) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val rowHeightPx = with(density) { rowHeight.toPx() }
    val rowSpacingPx = with(density) { rowSpacing.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val contentHeightPx = with(density) { contentHeight.toPx() }
    val geometry = TimelineGeometry(slotWidthPx, rowHeightPx, rowSpacingPx, paddingPx)
    val latestPlacements by rememberUpdatedState(placements)
    val latestBlocksById by rememberUpdatedState(blocksById)
    val audioClipsByBlockId = remember(viewModel.currentProjectId, viewModel.currentSceneId, viewModel.timelineVersion) {
        viewModel.getAudioClipsForCurrentScene().associateBy { it.id }
    }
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
    val previewImages = remember(viewModel.currentProjectId) { mutableStateMapOf<Long, TimelinePreviewImageState>() }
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

    LaunchedEffect(visiblePreviewRequests) {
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
                                max(baseGripWidthPx, hit.widthPx * 0.34f)
                                    .coerceAtMost(hit.widthPx.coerceAtLeast(0f))
                            } else {
                                baseGripWidthPx
                            }
                        } ?: 0f
                        val isResizeGripCandidate = downHit != null &&
                            shouldShowBlockResizeHandle(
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
                                if (resizeStarted && viewModel.timelineResizeSession?.blockId == downHit.blockId) {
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
                            if (viewModel.isTimelineSelectionMode) {
                                val wasSelectedAtDown = viewModel.isBlockSelected(downHit.blockId)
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
                                        if (wasSelectedAtDown && !dragStarted &&
                                            movementDistance > TIMELINE_BLOCK_DRAG_SLOP_PX
                                        ) {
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
                                            didMove = didMove ||
                                                movementDistance > TIMELINE_BLOCK_DRAG_SLOP_PX ||
                                                autoScroll != Offset.Zero
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    val activeDragBlock = viewModel.timelineDragSession?.anchorBlockId
                                    if (dragStarted && activeDragBlock == downHit.blockId) {
                                        if (didMove) {
                                            viewModel.endMultiBlockDrag()
                                        } else {
                                            viewModel.cancelMultiBlockDrag()
                                        }
                                    } else if (!dragStarted) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.toggleBlockSelection(downHit.blockId)
                                        if (viewModel.isBlockSelected(downHit.blockId)) {
                                            viewModel.selectBlock(downHit.blockId)
                                        }
                                    }
                                }
                                return@awaitEachGesture
                            }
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

                                    if (!didMove &&
                                        (change.position - startViewportPosition).getDistance() >
                                        TIMELINE_BLOCK_DRAG_SLOP_PX
                                    ) {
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
                            // Dreams-like long-press on empty surface → Camera Perform.
                            // awaitLongPressOrCancellation returns non-null on long-press;
                            // null means finger moved/up before timeout → fall through to pan/tap.
                            if (downHit == null) {
                                val longPress = awaitLongPressOrCancellation(pointerId)
                                if (longPress != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    // Show Cámara / Audio picker at press point
                                    onLongPressAddTrack(startViewportPosition)
                                    while (true) {
                                        val holdEvent = awaitPointerEvent(PointerEventPass.Initial)
                                        val holdChange =
                                            holdEvent.changes.firstOrNull { it.id == pointerId }
                                                ?: break
                                        if (!holdChange.pressed) break
                                        holdChange.consume()
                                    }
                                    return@awaitEachGesture
                                }
                            }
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
                val dragSession = viewModel.timelineDragSession
                placements.forEach { placement ->
                    val block = blocksById[placement.blockId] ?: return@forEach
                    val durationUnits = viewModel.getBlockDurationUnits(block.id).coerceAtLeast(1)
                    // Dreams-like: dragged blocks follow finger in sub-pixel space.
                    val isDragged = dragSession != null && placement.blockId in dragSession.draggedBlockIds
                    val drawTime = if (isDragged && dragSession != null) {
                        val rel = dragSession.relativeOffsetsByBlockId[placement.blockId]
                        dragSession.visualTimeSlot + (rel?.timeOffset?.toFloat() ?: 0f)
                    } else {
                        placement.timeIndex.toFloat()
                    }
                    val drawLane = if (isDragged && dragSession != null) {
                        val rel = dragSession.relativeOffsetsByBlockId[placement.blockId]
                        dragSession.visualLane + (rel?.laneOffset?.toFloat() ?: 0f)
                    } else {
                        placement.laneIndex.toFloat()
                    }
                    val blockLeftPx = geometry.paddingPx +
                        (drawTime * geometry.slotWidthPx) -
                        effectiveScrollX
                    val blockWidthPx = durationUnits * geometry.slotWidthPx
                    val blockTopPx = geometry.paddingPx +
                        (drawLane * (rowHeightPx + rowSpacingPx)) -
                        viewport.scrollY
                    val isFocused = viewModel.currentBlockId == placement.blockId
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
                        color = if (block.isAudio) {
                            if (isActive) AudioTealDim.copy(alpha = 0.85f) else AudioTealDim.copy(alpha = 0.55f)
                        } else if (isActive) DarkSurfaceVariant else DarkSurface,
                        topLeft = Offset(blockLeftPx, blockTopPx),
                        size = Size(blockWidthPx, rowHeightPx)
                    )
                    if (block.isAudio) {
                        val audioClipId = block.audioClipId
                        val clip = audioClipsByBlockId.values.firstOrNull { it.id == audioClipId }
                        if (clip != null) {
                            val wfLeftPx = blockLeftPx + previewContentInsetPx
                            val wfTopPx = blockTopPx + previewContentInsetPx
                            val wfRightPx = (blockLeftPx + blockWidthPx - previewContentInsetPx)
                                .coerceAtLeast(wfLeftPx + 1f)
                            val wfBottomPx = blockTopPx + rowHeightPx - previewContentInsetPx
                            val wfWidthPx = (wfRightPx - wfLeftPx).coerceAtLeast(1f)
                            val wfHeightPx = (wfBottomPx - wfTopPx).coerceAtLeast(1f)
                            val wfCenterY = wfTopPx + (wfHeightPx * 0.5f)
                            val halfHeight = (wfHeightPx * 0.45f).coerceAtLeast(1f)
                            val peaksLow = clip.peakSamples
                            val peaksHigh = clip.peakSamplesHigh
                            val sourcePeaks = if (peaksHigh.isNotEmpty() && wfWidthPx > peaksLow.size) {
                                peaksHigh
                            } else {
                                peaksLow
                            }
                            val barColor = if (clip.muted) TextDimmed else AudioTeal
                            if (sourcePeaks.isEmpty()) {
                                drawLine(
                                    color = barColor.copy(alpha = 0.4f),
                                    start = Offset(wfLeftPx, wfCenterY),
                                    end = Offset(wfRightPx, wfCenterY),
                                    strokeWidth = 1.4f
                                )
                            } else {
                                val pxPerPeak = wfWidthPx / sourcePeaks.size
                                if (pxPerPeak >= 1f) {
                                    sourcePeaks.forEachIndexed { index, peak ->
                                        val x = wfLeftPx + index * pxPerPeak
                                        val amplitude = (peak * halfHeight).coerceIn(0f, halfHeight)
                                        drawLine(
                                            color = barColor,
                                            start = Offset(x + pxPerPeak * 0.5f, wfCenterY - amplitude),
                                            end = Offset(x + pxPerPeak * 0.5f, wfCenterY + amplitude),
                                            strokeWidth = (pxPerPeak * 0.85f).coerceAtLeast(1f)
                                        )
                                    }
                                } else {
                                    val peaksPerPx = (sourcePeaks.size / wfWidthPx).coerceAtLeast(1f)
                                    val pxCount = wfWidthPx.toInt().coerceAtLeast(1)
                                    for (px in 0 until pxCount) {
                                        val startIdx = (px * peaksPerPx).toInt()
                                        val endIdx = ((px + 1) * peaksPerPx).toInt().coerceAtMost(sourcePeaks.size)
                                        var maxPeak = 0f
                                        var j = startIdx
                                        while (j < endIdx) {
                                            val v = abs(sourcePeaks[j])
                                            if (v > maxPeak) maxPeak = v
                                            j++
                                        }
                                        val amplitude = (maxPeak * halfHeight).coerceIn(0f, halfHeight)
                                        drawLine(
                                            color = barColor,
                                            start = Offset(wfLeftPx + px + 0.5f, wfCenterY - amplitude),
                                            end = Offset(wfLeftPx + px + 0.5f, wfCenterY + amplitude),
                                            strokeWidth = 1f
                                        )
                                    }
                                }
                            }
                            drawContext.canvas.nativeCanvas.drawText(
                                clip.name.ifBlank { "Audio" },
                                wfLeftPx + 4f,
                                wfTopPx + 12f,
                                android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                                    color = (if (clip.muted) TextDimmed else TextPrimary).toArgb()
                                    textSize = with(density) { 9.sp.toPx() }
                                    isFakeBoldText = true
                                }
                            )
                        }
                    } else if (detailMode != TimelineDetailMode.MINIMAL) {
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
                                    color = Color.White.copy(
                                        alpha = if (detailMode == TimelineDetailMode.COMPACT) 0.05f else 0.08f
                                    ),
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
                        color = if (block.isAudio) {
                            if (isActive) AudioTeal else AudioTeal.copy(alpha = 0.45f)
                        } else if (isActive) Color(0xFFFF2D55) else DividerColor,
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
    /** 2 fingers: pan by default; locks to pinch-zoom once span changes enough. */
    TWO_FINGER_NAV,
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

/** 2-finger session: tracks span for multiplicative pinch (Dreams-like). */
private data class TimelineTwoFingerNavSession(
    val initialScaleX: Float,
    val initialScaleY: Float,
    val initialSpan: Float,
    val initialSlotWidthPx: Float,
    val initialRowHeightPx: Float,
    val initialRowSpacingPx: Float,
    var lockedToPinch: Boolean = false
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
            var twoFingerSession: TimelineTwoFingerNavSession? = null
            var endedWithPan = false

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
                    2 -> TimelineNavigationMode.TWO_FINGER_NAV
                    3 -> TimelineNavigationMode.THREE_FINGER_SCALE
                    else -> null
                }

                if (nextMode == null) {
                    if (activePointers.isEmpty()) break
                    activeMode = null
                    lastPanCentroid = null
                    scaleSession = null
                    twoFingerSession = null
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
                    twoFingerSession = null
                    motionSamples.clear()
                }

                val centroid = calculatePointerCentroid(activePointers.values)

                when (activeMode) {
                    TimelineNavigationMode.TWO_FINGER_NAV -> {
                        val span = averageDistanceToCentroid(activePointers.values)
                        val session = twoFingerSession ?: TimelineTwoFingerNavSession(
                            initialScaleX = gestureScaleX,
                            initialScaleY = gestureScaleY,
                            initialSpan = span.coerceAtLeast(1f),
                            initialSlotWidthPx = currentSlotWidthPx,
                            initialRowHeightPx = currentRowHeightPx,
                            initialRowSpacingPx = currentRowSpacingPx
                        ).also { twoFingerSession = it }

                        // Lock to pinch once span ratio moves past threshold (Dreams-like).
                        if (!session.lockedToPinch && session.initialSpan > 1f) {
                            val ratio = span / session.initialSpan
                            if (abs(ratio - 1f) >= TIMELINE_PINCH_ZOOM_LOCK_THRESHOLD) {
                                session.lockedToPinch = true
                            }
                        }

                        if (session.lockedToPinch) {
                            val spanRatio = (span / session.initialSpan.coerceAtLeast(1f))
                                .coerceIn(0.25f, 4f)
                            val requestedScaleX = (session.initialScaleX * spanRatio)
                                .coerceIn(TIMELINE_MIN_OVERVIEW_SCALE_X, TIMELINE_MAX_OVERVIEW_SCALE_X)
                            val requestedScaleY = (session.initialScaleY * spanRatio)
                                .coerceIn(TIMELINE_MIN_OVERVIEW_SCALE_Y, TIMELINE_MAX_OVERVIEW_SCALE_Y)
                            val horizontalResult = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
                                currentScale = session.initialScaleX,
                                requestedScale = requestedScaleX,
                                scrollX = gestureViewport.scrollX,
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
                                scrollY = gestureViewport.scrollY,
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
                            if (abs(horizontalResult.scale - gestureScaleX) >= 0.0001f ||
                                abs(verticalResult.scale - gestureScaleY) >= 0.0001f ||
                                updatedViewport != gestureViewport
                            ) {
                                gestureScaleX = horizontalResult.scale
                                gestureScaleY = verticalResult.scale
                                gestureViewport = updatedViewport
                                didNavigate = true
                                endedWithPan = false
                                updateOverviewScaleX(horizontalResult.scale)
                                updateOverviewScaleY(verticalResult.scale)
                                previewViewport(updatedViewport)
                                previewRenderOffsetX(0f)
                                event.changes.filter { it.pressed }.forEach { it.consume() }
                            }
                            lastPanCentroid = centroid
                        } else {
                            // Two-finger pan (1:1)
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
                                endedWithPan = true
                                recordTimelineMotionSample(motionSamples, SystemClock.uptimeMillis(), centroid)
                                previewViewport(updatedViewport)
                                previewRenderOffsetX(0f)
                                event.changes.filter { it.pressed }.forEach { it.consume() }
                            }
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
    val activeBlockId = viewModel.currentBlockId ?: return false
    if (activeBlockId != blockId) return false
    return !viewModel.isTimelineSelectionMode || viewModel.isBlockSelected(blockId)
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

/** Mean distance from centroid — used for 2-finger pinch span ratio. */
private fun averageDistanceToCentroid(points: Collection<Offset>): Float {
    if (points.isEmpty()) return 0f
    val c = calculatePointerCentroid(points)
    var sum = 0f
    for (p in points) {
        val dx = p.x - c.x
        val dy = p.y - c.y
        sum += kotlin.math.sqrt(dx * dx + dy * dy)
    }
    return sum / points.size.toFloat()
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

/**
 * Weighted velocity: recent samples count more (Dreams-like release feel).
 * Falls back to first↔last when only two samples exist.
 */
private fun estimateTimelineHorizontalVelocityPxPerSecond(
    samples: ArrayDeque<TimelineMotionSample>
): Float {
    if (samples.size < 2) return 0f
    if (samples.size == 2) {
        val first = samples.first()
        val last = samples.last()
        val dt = (last.uptimeMillis - first.uptimeMillis) / 1000f
        if (dt <= 0f) return 0f
        return (last.centroid.x - first.centroid.x) / dt
    }
    // Use last ~half of the window with linear weights.
    val list = samples.toList()
    val startIdx = (list.size / 2).coerceAtMost(list.lastIndex - 1)
    var weightedSum = 0f
    var weightTotal = 0f
    for (i in startIdx until list.lastIndex) {
        val a = list[i]
        val b = list[i + 1]
        val dt = (b.uptimeMillis - a.uptimeMillis) / 1000f
        if (dt <= 0f) continue
        val w = (i - startIdx + 1).toFloat()
        weightedSum += ((b.centroid.x - a.centroid.x) / dt) * w
        weightTotal += w
    }
    if (weightTotal <= 0f) {
        val first = list.first()
        val last = list.last()
        val dt = (last.uptimeMillis - first.uptimeMillis) / 1000f
        if (dt <= 0f) return 0f
        return (last.centroid.x - first.centroid.x) / dt
    }
    return weightedSum / weightTotal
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
    // Wider range so overview zoom-in (scale > 1) still expands slots.
    return (zoom * fpsFactor).coerceIn(0.25f, 4.5f)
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
