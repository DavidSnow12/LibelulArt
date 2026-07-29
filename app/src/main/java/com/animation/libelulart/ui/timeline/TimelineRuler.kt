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
@Composable
internal fun TimelineRuler(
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
    /** Sprint2 T-19: show seconds row when slot width is very narrow. */
    dualRowTimecode: Boolean = false,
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
            // Ruler is navigation-only: adaptive ticks + labels + playhead.
            // Label step grows when slots are narrow so digits never overlap
            // (the previous path drew every frame number -> double digits when zoomed out).
            val labelStep = when {
                slotWidthPx >= 36f -> 1
                slotWidthPx >= 22f -> 2
                slotWidthPx >= 14f -> 5
                slotWidthPx >= 9f -> 10
                slotWidthPx >= 5f -> 20
                else -> 50
            }
            val minorTickStep = when {
                slotWidthPx >= 22f -> 1
                slotWidthPx >= 10f -> 5
                else -> labelStep
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                val tickTop = size.height * 0.42f
                val majorTop = size.height * 0.18f
                for (column in firstVisibleColumn..lastVisibleColumn) {
                    val x = paddingPx + (column * slotWidthPx) - effectiveScrollX
                    val isMajor = column % labelStep == 0
                    val isMinor = column % minorTickStep == 0
                    if (!isMajor && !isMinor) continue
                    drawLine(
                        color = DividerColor.copy(alpha = if (isMajor) 0.55f else 0.22f),
                        start = Offset(x, if (isMajor) majorTop else tickTop),
                        end = Offset(x, size.height),
                        strokeWidth = if (isMajor) 1.1f else 0.9f
                    )
                }
            }
            // Only place a label composable on major ticks (not every column).
            val labelStart = ((firstVisibleColumn + labelStep - 1) / labelStep) * labelStep
            val fps = viewModel.project.fps.coerceAtLeast(1)
            for (column in labelStart..lastVisibleColumn step labelStep) {
                val centerX = paddingPx + ((column + 0.5f) * slotWidthPx) - effectiveScrollX
                val labelWidthPx = (slotWidthPx * labelStep * 0.92f).coerceIn(24f, if (dualRowTimecode) 72f else 64f)
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset((centerX - labelWidthPx * 0.5f).roundToInt(), 0)
                        }
                        .width(with(density) { labelWidthPx.toDp() })
                        .fillMaxSize()
                        .semantics {
                            contentDescription = "Ruler Frame ${column + 1}"
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (dualRowTimecode) {
                        // Sprint2 T-19: frame number + seconds when zoomed out.
                        val seconds = column.toFloat() / fps
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "${column + 1}",
                                color = if (column == viewModel.currentFrameIndex) AccentPink else TextDimmed,
                                fontSize = 7.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                text = String.format("%.1fs", seconds),
                                color = TextDimmed.copy(alpha = 0.75f),
                                fontSize = 6.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        Text(
                            text = "${column + 1}",
                            color = if (column == viewModel.currentFrameIndex) AccentPink else TextDimmed,
                            fontSize = 8.sp,
                            fontWeight = if (column == viewModel.currentFrameIndex) {
                                FontWeight.SemiBold
                            } else {
                                FontWeight.Normal
                            },
                            maxLines = 1,
                            softWrap = false
                        )
                    }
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
