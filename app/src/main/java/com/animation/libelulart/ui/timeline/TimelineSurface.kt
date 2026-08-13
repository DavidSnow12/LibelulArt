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
import androidx.compose.foundation.layout.BoxScope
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
@Composable
internal fun TimelineSurface(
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
    unitSlotWidthPx: Float,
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
    onLongPressAddTrack: (viewportOffset: Offset, timeSlot: Int, laneIndex: Int) -> Unit = { _, _, _ -> },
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
    // Sprint2 T-24: auto-scroll step grows with lane count so deep stacks keep up.
    val autoScrollStepPx = with(density) {
        val base = TIMELINE_AUTO_SCROLL_STEP.toPx()
        val laneBoost = 1f + (totalRows - 1).coerceIn(0, 10) * 0.12f
        base * laneBoost
    }
    val dragExclusionPx = with(density) { BLOCK_DRAG_EXCLUSION.toPx() }
    val resizeHitTargetPx = with(density) { BLOCK_RESIZE_HIT_WIDTH.toPx() }
    val resizeDragThresholdPx = with(density) { BLOCK_RESIZE_DRAG_THRESHOLD.toPx() }
    val rangeHandleWidthPx = with(density) { TIMELINE_RANGE_HANDLE_WIDTH.toPx() }
    val rangeHandleHeightPx = with(density) { TIMELINE_RANGE_HANDLE_HEIGHT.toPx() }
    // Sprint2 T-25: expand hit padding so range handles meet ≥44×44dp touch target.
    val rangeHandleHitPaddingPx = with(density) {
        val minTouch = TIMELINE_MIN_TOUCH_TARGET.toPx()
        val base = TIMELINE_RANGE_HANDLE_HIT_PADDING.toPx()
        val needX = ((minTouch - rangeHandleWidthPx) * 0.5f).coerceAtLeast(0f)
        max(base, needX)
    }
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
    // Sprint2 T-11: live marquee preview ids while dragging the box.
    val boxPreviewIds = remember(
        boxSelectionSession,
        viewModel.boxSelectionMode,
        viewModel.timelineVersion,
        blocksById
    ) {
        val session = boxSelectionSession ?: return@remember emptySet()
        viewModel.previewBoxSelectionIds(
            slotStart = session.startSlot,
            slotEnd = session.currentSlot,
            laneStart = session.startLane,
            laneEnd = session.currentLane
        )
    }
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
            unitSlotWidthPx = unitSlotWidthPx,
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
                                viewModel.clearStaleTimelineInteractionLock()
                                if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                    return@awaitEachGesture
                                }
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
                                                .coerceIn(0f, (totalRows - 1).coerceAtLeast(0).toFloat())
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
                                                val desired = TimelineViewportState(
                                                    scrollX = liveViewport.scrollX + autoScroll.x,
                                                    scrollY = liveViewport.scrollY + autoScroll.y,
                                                    zoom = liveViewport.zoom
                                                )
                                                val clamped = TimelineLayoutEngine.clampViewport(
                                                    viewport = desired,
                                                    contentWidthPx = contentWidthPx,
                                                    contentHeightPx = contentHeightPx,
                                                    viewportWidthPx = viewportWidthPx,
                                                    viewportHeightPx = viewportHeightPx
                                                )
                                                viewModel.updateTimelineViewport(
                                                    scrollX = clamped.scrollX,
                                                    scrollY = clamped.scrollY,
                                                    zoom = clamped.zoom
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

                            // ── Default mode on a block ─────────────────────────────
                            // Swipe (1 finger) → pan the timeline (left/right/up/down).
                            // Long-press still → drag the block.
                            // Quick tap → select the block.
                            // Previously any touch on a block stole the gesture for drag,
                            // so pan only worked on empty gaps and felt "broken".
                            viewModel.clearStaleTimelineInteractionLock()
                            down.consume()
                            val blockGestureKind = withTimeoutOrNull(TIMELINE_BLOCK_DRAG_LONG_PRESS_MS) {
                                while (true) {
                                    val poll = awaitPointerEvent(PointerEventPass.Initial)
                                    val c = poll.changes.firstOrNull { it.id == pointerId }
                                    if (c == null || !c.pressed) {
                                        return@withTimeoutOrNull "tap"
                                    }
                                    if (poll.changes.count { it.pressed } >= 2) {
                                        return@withTimeoutOrNull "multi"
                                    }
                                    val dist = (c.position - startViewportPosition).getDistance()
                                    if (dist > TIMELINE_ONE_FINGER_PAN_START_THRESHOLD_PX) {
                                        return@withTimeoutOrNull "pan"
                                    }
                                    c.consume()
                                }
                                @Suppress("UNREACHABLE_CODE")
                                "tap"
                            }

                            when (blockGestureKind) {
                                null -> {
                                    // Held still long enough → drag the block.
                                    if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                        viewModel.clearStaleTimelineInteractionLock()
                                        if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                            return@awaitEachGesture
                                        }
                                    }
                                    viewModel.selectBlock(downHit.blockId)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    var didMove = false
                                    try {
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Initial)
                                            val change =
                                                event.changes.firstOrNull { it.id == pointerId } ?: break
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
                                                val desired = TimelineViewportState(
                                                    scrollX = liveViewport.scrollX + autoScroll.x,
                                                    scrollY = liveViewport.scrollY + autoScroll.y,
                                                    zoom = liveViewport.zoom
                                                )
                                                val clamped = TimelineLayoutEngine.clampViewport(
                                                    viewport = desired,
                                                    contentWidthPx = contentWidthPx,
                                                    contentHeightPx = contentHeightPx,
                                                    viewportWidthPx = viewportWidthPx,
                                                    viewportHeightPx = viewportHeightPx
                                                )
                                                viewModel.updateTimelineViewport(
                                                    scrollX = clamped.scrollX,
                                                    scrollY = clamped.scrollY,
                                                    zoom = clamped.zoom
                                                )
                                                liveViewport = currentViewportProvider()
                                            }

                                            val liveRenderOffsetX = currentRenderOffsetXProvider()
                                            val pointerContentX =
                                                liveViewport.scrollX + change.position.x - liveRenderOffsetX
                                            val pointerContentY =
                                                liveViewport.scrollY + change.position.y
                                            val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                            val targetTop = pointerContentY - pointerOffsetInBlock.y
                                            val targetSlot =
                                                TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                            val targetLane = TimelineLayoutEngine.laneFromContentY(
                                                targetTop,
                                                geometry
                                            ).coerceIn(
                                                0f,
                                                (totalRows - 1).coerceAtLeast(0).toFloat()
                                            )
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
                                            if (autoScroll != Offset.Zero) didMove = true
                                            change.consume()
                                        }
                                    } finally {
                                        val activeDragBlock =
                                            viewModel.timelineDragSession?.draggedBlockId
                                        if (activeDragBlock == downHit.blockId) {
                                            if (didMove) {
                                                viewModel.endBlockDrag()
                                            } else {
                                                viewModel.cancelBlockDrag()
                                                viewModel.selectBlock(downHit.blockId)
                                            }
                                        }
                                    }
                                }

                                "pan", "multi" -> {
                                    // 1-finger swipe (even starting on a block) pans the timeline.
                                    var didPan = false
                                    var panViewport = currentViewportProvider()
                                    var lastPanPosition = startViewportPosition
                                    val motionSamples = ArrayDeque<TimelineMotionSample>()
                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId } ?: break
                                        if (event.changes.count { it.pressed } >= 2) {
                                            if (didPan) {
                                                onPreviewRenderOffsetX(0f)
                                                onCommitViewport(panViewport)
                                            }
                                            break
                                        }
                                        if (!change.pressed) {
                                            if (didPan) {
                                                val velocityX =
                                                    estimateTimelineHorizontalVelocityPxPerSecond(
                                                        motionSamples
                                                    )
                                                onPreviewRenderOffsetX(0f)
                                                if (abs(velocityX) >=
                                                    TIMELINE_FLING_MIN_SPEED_PX_PER_SEC
                                                ) {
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
                                            didPan = true
                                            lastPanPosition = change.position
                                            motionSamples.clear()
                                            recordTimelineMotionSample(
                                                motionSamples,
                                                SystemClock.uptimeMillis(),
                                                change.position
                                            )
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
                                            }
                                            change.consume()
                                        }
                                    }
                                }

                                else -> {
                                    // Quick tap → focus the block (no drag).
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.selectBlock(downHit.blockId)
                                }
                            }
                            return@awaitEachGesture
                        }

                        // Stale locks (aborted drag/resize) must not block pan.
                        if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                            viewModel.clearStaleTimelineInteractionLock()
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
                            // Long-press on empty space -> Camera/Audio menu.
                            // withTimeoutOrNull is required: awaitPointerEvent blocks while the
                            // finger is still, so a wall-clock while-loop never fires on hold.
                            if (downHit == null) {
                                val longPressResult = withTimeoutOrNull(TIMELINE_ADD_TRACK_LONG_PRESS_MS) {
                                    while (true) {
                                        val poll = awaitPointerEvent(PointerEventPass.Initial)
                                        val c = poll.changes.firstOrNull { it.id == pointerId }
                                        if (c == null || !c.pressed) {
                                            return@withTimeoutOrNull false // released early
                                        }
                                        if (poll.changes.count { it.pressed } >= 2) {
                                            return@withTimeoutOrNull false // multi-touch -> pan/zoom
                                        }
                                        if ((c.position - startViewportPosition).getDistance() >
                                            TIMELINE_LONG_PRESS_SLOP_PX
                                        ) {
                                            return@withTimeoutOrNull false // dragged -> pan
                                        }
                                        c.consume()
                                    }
                                    @Suppress("UNREACHABLE_CODE")
                                    false
                                }
                                if (longPressResult == null) {
                                    // Timed out while still holding still -> open add menu
                                    // at the exact slot/lane under the finger.
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val pressSlot = TimelineLayoutEngine.blockSlotFromContentX(
                                        downContentX,
                                        geometry
                                    ).roundToInt().coerceAtLeast(0)
                                    val pressLane = TimelineLayoutEngine.laneFromContentY(
                                        downContentY,
                                        geometry
                                    ).roundToInt().coerceAtLeast(0)
                                    onLongPressAddTrack(startViewportPosition, pressSlot, pressLane)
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
                                // Released early or moved -> fall through to pan/tap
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
                modifier = Modifier.offset {
                    val playheadX = paddingPx +
                        ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) -
                        effectiveScrollX
                    IntOffset((playheadX - 1f).roundToInt(), 0)
                }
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
                    val isBoxPreview = placement.blockId in boxPreviewIds
                    val isActive = isFocused || isSelected || isBoxPreview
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
                    // Sprint2 T-10: color label strip on left edge of block chip
                    if (block.labelColor != 0) {
                        val stripW = (blockWidthPx * 0.08f).coerceIn(3f, 8f)
                        drawRect(
                            color = Color(block.labelColor),
                            topLeft = Offset(blockLeftPx, blockTopPx),
                            size = Size(stripW, rowHeightPx)
                        )
                    }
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
                            // Sprint2 T-20: pick resolution; narrow chips use ≤80 buckets + Path.
                            val peaksLow = clip.peakSamples
                            val peaksHigh = clip.peakSamplesHigh
                            val sourcePeaks = when {
                                peaksHigh.isNotEmpty() && wfWidthPx > peaksLow.size * 1.5f -> peaksHigh
                                peaksLow.isNotEmpty() -> peaksLow
                                else -> FloatArray(0)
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
                                val targetBuckets = when {
                                    wfWidthPx < 48f -> 24
                                    wfWidthPx < 120f -> 80
                                    else -> minOf(sourcePeaks.size, wfWidthPx.toInt().coerceAtLeast(1))
                                }
                                val displayPeaks = downsamplePeaksMax(sourcePeaks, targetBuckets)
                                val pxPerPeak = wfWidthPx / displayPeaks.size.coerceAtLeast(1)
                                // Single Path envelope (top + bottom reverse) for GPU-friendly stroke.
                                val path = androidx.compose.ui.graphics.Path()
                                displayPeaks.forEachIndexed { index, peak ->
                                    val x = wfLeftPx + index * pxPerPeak + pxPerPeak * 0.5f
                                    val amplitude = (peak * halfHeight).coerceIn(0f, halfHeight)
                                    if (index == 0) {
                                        path.moveTo(x, wfCenterY - amplitude)
                                    } else {
                                        path.lineTo(x, wfCenterY - amplitude)
                                    }
                                }
                                for (index in displayPeaks.lastIndex downTo 0) {
                                    val peak = displayPeaks[index]
                                    val x = wfLeftPx + index * pxPerPeak + pxPerPeak * 0.5f
                                    val amplitude = (peak * halfHeight).coerceIn(0f, halfHeight)
                                    path.lineTo(x, wfCenterY + amplitude)
                                }
                                path.close()
                                drawPath(
                                    path = path,
                                    color = barColor.copy(alpha = 0.55f)
                                )
                                drawPath(
                                    path = path,
                                    color = barColor,
                                    style = Stroke(width = 1.1f)
                                )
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
                        color = when {
                            isBoxPreview && !isSelected -> AccentPink.copy(alpha = 0.85f)
                            block.isAudio -> if (isActive) AudioTeal else AudioTeal.copy(alpha = 0.45f)
                            isActive -> Color(0xFFFF2D55)
                            else -> DividerColor
                        },
                        topLeft = Offset(blockLeftPx, blockTopPx),
                        size = Size(blockWidthPx, rowHeightPx),
                        style = Stroke(width = if (isActive || isBoxPreview) 3f else 2f)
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

            TimelineFindPlayheadButtons(
                viewModel = viewModel,
                paddingPx = paddingPx,
                slotWidthPx = slotWidthPx,
                effectiveScrollX = effectiveScrollX,
                viewportWidthPx = viewportWidthPx
            )
        }
    }
}

@Composable
private fun BoxScope.TimelineFindPlayheadButtons(
    viewModel: AnimationViewModel,
    paddingPx: Float,
    slotWidthPx: Float,
    effectiveScrollX: Float,
    viewportWidthPx: Float
) {
    val playheadScreenX = paddingPx +
        ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) -
        effectiveScrollX
    val margin = 8f
    if (playheadScreenX < margin) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 4.dp)
                .size(36.dp)
                .zIndex(12f)
                .clip(CircleShape)
                .background(DarkSurfaceVariant.copy(alpha = 0.92f))
                .border(1.dp, AccentPink.copy(alpha = 0.7f), CircleShape)
                .testTag(UiTestTags.TIMELINE_FIND_PLAYHEAD_LEFT)
                .clickable {
                    viewModel.scrollPlayheadIntoView(
                        viewportWidthPx = viewportWidthPx,
                        slotWidthPx = slotWidthPx,
                        paddingPx = paddingPx
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text("◀", color = AccentPink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    } else if (playheadScreenX > viewportWidthPx - margin) {
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp)
                .size(36.dp)
                .zIndex(12f)
                .clip(CircleShape)
                .background(DarkSurfaceVariant.copy(alpha = 0.92f))
                .border(1.dp, AccentPink.copy(alpha = 0.7f), CircleShape)
                .testTag(UiTestTags.TIMELINE_FIND_PLAYHEAD_RIGHT)
                .clickable {
                    viewModel.scrollPlayheadIntoView(
                        viewportWidthPx = viewportWidthPx,
                        slotWidthPx = slotWidthPx,
                        paddingPx = paddingPx
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Text("▶", color = AccentPink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Sprint2 T-20: max-pool downsample peaks for overview waveforms. */
internal fun downsamplePeaksMax(source: FloatArray, buckets: Int): FloatArray {
    if (source.isEmpty() || buckets <= 0) return FloatArray(0)
    if (source.size <= buckets) return source
    val out = FloatArray(buckets)
    val step = source.size.toFloat() / buckets
    for (i in 0 until buckets) {
        val start = (i * step).toInt().coerceIn(0, source.lastIndex)
        val end = (((i + 1) * step).toInt()).coerceIn(start + 1, source.size)
        var maxPeak = 0f
        var j = start
        while (j < end) {
            val v = abs(source[j])
            if (v > maxPeak) maxPeak = v
            j++
        }
        out[i] = maxPeak
    }
    return out
}
