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
internal enum class TimelineNavigationMode {
    /** 2 fingers: pan by default; locks to pinch-zoom once span changes enough. */
    TWO_FINGER_NAV,
    THREE_FINGER_SCALE
}

internal data class TimelineThreeFingerScaleSession(
    val initialViewport: TimelineViewportState,
    val initialScaleX: Float,
    val initialScaleY: Float,
    val initialSlotWidthPx: Float,
    val initialRowHeightPx: Float,
    val initialRowSpacingPx: Float,
    val initialCentroid: Offset
)

/** Direction a 2-finger pinch is locked to once it resolves. */
internal enum class TimelinePinchAxis {
    BOTH,
    HORIZONTAL,
    VERTICAL
}

/** 2-finger session: tracks span for multiplicative pinch (Dreams-like). */
internal data class TimelineTwoFingerNavSession(
    var initialScaleX: Float,
    var initialScaleY: Float,
    var initialScrollX: Float,
    var initialScrollY: Float,
    var initialSpan: Float,
    var initialHorizontalSpan: Float,
    var initialVerticalSpan: Float,
    var initialSlotWidthPx: Float,
    var initialRowHeightPx: Float,
    var initialRowSpacingPx: Float,
    var initialFocusX: Float,
    var initialFocusY: Float,
    var lockedToPinch: Boolean = false,
    var axis: TimelinePinchAxis = TimelinePinchAxis.BOTH
)

@Composable
internal fun rememberTimelineNavigationModifier(
    viewModel: AnimationViewModel,
    viewport: TimelineViewportState,
    paddingPx: Float,
    contentWidthPx: Float,
    contentHeightPx: Float,
    viewportWidthPx: Float,
    gestureViewportHeightPx: Float,
    trackViewportHeightPx: Float,
    slotWidthPx: Float,
    unitSlotWidthPx: Float,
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
    val currentUnitSlotWidthPx by rememberUpdatedState(unitSlotWidthPx)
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
                        val currentSpanH = calculateHorizontalSpan(activePointers.values)
                        val currentSpanV = calculateVerticalSpan(activePointers.values)
                        val liveFocusY = mapGestureViewportYToTrackViewport(
                            gestureViewportY = centroid.y,
                            gestureViewportHeightPx = currentGestureViewportHeightPx,
                            trackViewportHeightPx = currentTrackViewportHeightPx
                        )
                        val session = twoFingerSession ?: TimelineTwoFingerNavSession(
                            initialScaleX = gestureScaleX,
                            initialScaleY = gestureScaleY,
                            initialScrollX = gestureViewport.scrollX,
                            initialScrollY = gestureViewport.scrollY,
                            initialSpan = span.coerceAtLeast(1f),
                            initialHorizontalSpan = currentSpanH.coerceAtLeast(1f),
                            initialVerticalSpan = currentSpanV.coerceAtLeast(1f),
                            initialSlotWidthPx = currentSlotWidthPx,
                            initialRowHeightPx = currentRowHeightPx,
                            initialRowSpacingPx = currentRowSpacingPx,
                            initialFocusX = centroid.x,
                            initialFocusY = liveFocusY
                        ).also { twoFingerSession = it }

                        // Lock to pinch once span ratio moves past threshold (Dreams-like).
                        if (!session.lockedToPinch && session.initialSpan > 1f) {
                            val ratio = span / session.initialSpan
                            if (abs(ratio - 1f) >= TIMELINE_PINCH_ZOOM_LOCK_THRESHOLD) {
                                session.lockedToPinch = true
                                // Re-anchor at lock time so a prior two-finger pan
                                // does not steal the content under the fingers.
                                session.initialScaleX = gestureScaleX
                                session.initialScaleY = gestureScaleY
                                session.initialScrollX = gestureViewport.scrollX
                                session.initialScrollY = gestureViewport.scrollY
                                session.initialSpan = span.coerceAtLeast(1f)
                                session.initialHorizontalSpan = currentSpanH.coerceAtLeast(1f)
                                session.initialVerticalSpan = currentSpanV.coerceAtLeast(1f)
                                session.initialSlotWidthPx = currentSlotWidthPx
                                session.initialRowHeightPx = currentRowHeightPx
                                session.initialRowSpacingPx = currentRowSpacingPx
                                session.initialFocusX = centroid.x
                                session.initialFocusY = liveFocusY
                                // Resolve the dominant gesture axis (Callipeg-like):
                                // a near-horizontal pinch (wide / tall >= 1.6)
                                // scales X-only; a near-vertical one scales Y;
                                // otherwise both axes scale together.
                                val aspect = session.initialHorizontalSpan /
                                    session.initialVerticalSpan.coerceAtLeast(1f)
                                session.axis = when {
                                    aspect >= 1.6f -> TimelinePinchAxis.HORIZONTAL
                                    aspect <= 0.625f -> TimelinePinchAxis.VERTICAL
                                    else -> TimelinePinchAxis.BOTH
                                }
                            }
                        }

                        if (session.lockedToPinch) {
                            // Per-axis span ratio: horizontal span controls X,
                            // vertical span controls Y. Each is clamped to a
                            // generous range so the zoom never snaps or jumps.
                            val hRatio = (currentSpanH /
                                session.initialHorizontalSpan.coerceAtLeast(1f))
                                .coerceIn(0.15f, 6f)
                            val vRatio = (currentSpanV /
                                session.initialVerticalSpan.coerceAtLeast(1f))
                                .coerceIn(0.15f, 6f)
                            val spanRatio = (span / session.initialSpan.coerceAtLeast(1f))
                                .coerceIn(0.15f, 6f)

                            val xRatio = when (session.axis) {
                                TimelinePinchAxis.HORIZONTAL -> hRatio
                                TimelinePinchAxis.VERTICAL -> 1f
                                TimelinePinchAxis.BOTH -> spanRatio
                            }
                            val yRatio = when (session.axis) {
                                TimelinePinchAxis.HORIZONTAL -> 1f
                                TimelinePinchAxis.VERTICAL -> vRatio
                                TimelinePinchAxis.BOTH -> spanRatio
                            }

                            val requestedScaleX = (session.initialScaleX * xRatio)
                                .coerceIn(TIMELINE_MIN_OVERVIEW_SCALE_X, TIMELINE_MAX_OVERVIEW_SCALE_X)
                            val requestedScaleY = (session.initialScaleY * yRatio)
                                .coerceIn(TIMELINE_MIN_OVERVIEW_SCALE_Y, TIMELINE_MAX_OVERVIEW_SCALE_Y)
                            val liveFocusX = centroid.x.coerceIn(0f, currentViewportWidthPx)
                            val renderedNewSlotWidthPx = if (currentUnitSlotWidthPx > 0f) {
                                TimelineZoomLimits.clampSlotWidthPx(
                                    currentUnitSlotWidthPx * requestedScaleX
                                )
                            } else {
                                null
                            }
                            // Anchor the content that was under the fingers at pinch
                            // lock; follow the live centroid so a drifting pinch pans.
                            val horizontalResult = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
                                currentScale = session.initialScaleX,
                                requestedScale = requestedScaleX,
                                scrollX = session.initialScrollX,
                                focusViewportX = session.initialFocusX,
                                viewportWidthPx = currentViewportWidthPx,
                                paddingPx = currentPaddingPx,
                                currentSlotWidthPx = session.initialSlotWidthPx,
                                totalColumns = currentTotalColumns,
                                minScale = TIMELINE_MIN_OVERVIEW_SCALE_X,
                                maxScale = TIMELINE_MAX_OVERVIEW_SCALE_X,
                                liveFocusViewportX = liveFocusX,
                                renderedNewSlotWidthPx = renderedNewSlotWidthPx
                            )
                            val verticalResult = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
                                currentScale = session.initialScaleY,
                                requestedScale = requestedScaleY,
                                scrollY = session.initialScrollY,
                                focusViewportY = session.initialFocusY,
                                viewportHeightPx = currentTrackViewportHeightPx,
                                paddingPx = currentPaddingPx,
                                currentRowHeightPx = session.initialRowHeightPx,
                                currentRowSpacingPx = session.initialRowSpacingPx,
                                totalRows = currentTotalRows,
                                minScale = TIMELINE_MIN_OVERVIEW_SCALE_Y,
                                maxScale = TIMELINE_MAX_OVERVIEW_SCALE_Y,
                                liveFocusViewportY = liveFocusY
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

                        val liveFocusX = centroid.x.coerceIn(0f, currentViewportWidthPx)
                        val liveFocusY = mapGestureViewportYToTrackViewport(
                            gestureViewportY = centroid.y,
                            gestureViewportHeightPx = currentGestureViewportHeightPx,
                            trackViewportHeightPx = currentTrackViewportHeightPx
                        )
                        val renderedNewSlotWidthPx = if (currentUnitSlotWidthPx > 0f) {
                            TimelineZoomLimits.clampSlotWidthPx(
                                currentUnitSlotWidthPx * requestedScaleX
                            )
                        } else {
                            null
                        }
                        val horizontalResult = TimelineLayoutEngine.scaleHorizontallyAroundViewportFocus(
                            currentScale = session.initialScaleX,
                            requestedScale = requestedScaleX,
                            scrollX = session.initialViewport.scrollX,
                            focusViewportX = session.initialCentroid.x.coerceIn(0f, currentViewportWidthPx),
                            viewportWidthPx = currentViewportWidthPx,
                            paddingPx = currentPaddingPx,
                            currentSlotWidthPx = session.initialSlotWidthPx,
                            totalColumns = currentTotalColumns,
                            minScale = TIMELINE_MIN_OVERVIEW_SCALE_X,
                            maxScale = TIMELINE_MAX_OVERVIEW_SCALE_X,
                            liveFocusViewportX = liveFocusX,
                            renderedNewSlotWidthPx = renderedNewSlotWidthPx
                        )
                        val verticalResult = TimelineLayoutEngine.scaleVerticallyAroundViewportFocus(
                            currentScale = session.initialScaleY,
                            requestedScale = requestedScaleY,
                            scrollY = session.initialViewport.scrollY,
                            focusViewportY = mapGestureViewportYToTrackViewport(
                                gestureViewportY = session.initialCentroid.y,
                                gestureViewportHeightPx = currentGestureViewportHeightPx,
                                trackViewportHeightPx = currentTrackViewportHeightPx
                            ),
                            viewportHeightPx = currentTrackViewportHeightPx,
                            paddingPx = currentPaddingPx,
                            currentRowHeightPx = session.initialRowHeightPx,
                            currentRowSpacingPx = session.initialRowSpacingPx,
                            totalRows = currentTotalRows,
                            minScale = TIMELINE_MIN_OVERVIEW_SCALE_Y,
                            maxScale = TIMELINE_MAX_OVERVIEW_SCALE_Y,
                            liveFocusViewportY = liveFocusY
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

internal data class TimelineMotionSample(
    val uptimeMillis: Long,
    val centroid: Offset
)

internal data class TimelinePreviewRequest(
    val blockId: Long,
    val cacheKey: String
)

internal data class TimelinePreviewImageState(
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

internal fun shouldShowBlockResizeHandle(
    viewModel: AnimationViewModel,
    blockId: Long
): Boolean {
    val activeBlockId = viewModel.currentBlockId ?: return false
    if (activeBlockId != blockId) return false
    return !viewModel.isTimelineSelectionMode || viewModel.isBlockSelected(blockId)
}

internal fun calculatePointerCentroid(points: Collection<Offset>): Offset {
    if (points.isEmpty()) return Offset.Zero
    return points.fold(Offset.Zero) { acc, offset -> acc + offset } / points.size.toFloat()
}

internal fun calculateHorizontalSpan(points: Collection<Offset>): Float {
    if (points.isEmpty()) return 0f
    val minX = points.minOf { it.x }
    val maxX = points.maxOf { it.x }
    return (maxX - minX).coerceAtLeast(0f)
}

internal fun calculateVerticalSpan(points: Collection<Offset>): Float {
    if (points.isEmpty()) return 0f
    val minY = points.minOf { it.y }
    val maxY = points.maxOf { it.y }
    return (maxY - minY).coerceAtLeast(0f)
}

/** Mean distance from centroid — used for 2-finger pinch span ratio. */
internal fun averageDistanceToCentroid(points: Collection<Offset>): Float {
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

internal fun hasMeaningfulOneFingerPan(
    startPosition: Offset,
    currentPosition: Offset,
    allowVerticalPan: Boolean,
    thresholdPx: Float
): Boolean {
    val deltaX = abs(currentPosition.x - startPosition.x)
    val deltaY = abs(currentPosition.y - startPosition.y)
    return deltaX > thresholdPx || (allowVerticalPan && deltaY > thresholdPx)
}

internal fun mapGestureViewportYToTrackViewport(
    gestureViewportY: Float,
    gestureViewportHeightPx: Float,
    trackViewportHeightPx: Float
): Float {
    if (trackViewportHeightPx <= 0f) return 0f
    if (gestureViewportHeightPx <= 0f) return (trackViewportHeightPx * 0.5f)
    val normalized = (gestureViewportY / gestureViewportHeightPx).coerceIn(0f, 1f)
    return normalized * trackViewportHeightPx
}

internal fun recordTimelineMotionSample(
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
 * Falls back to first-last when only two samples exist.
 */
internal fun estimateTimelineHorizontalVelocityPxPerSecond(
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

internal fun smoothTimelineViewportStep(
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

internal fun interpolateFloat(start: Float, end: Float, factor: Float): Float {
    return start + ((end - start) * factor.coerceIn(0f, 1f))
}

internal fun applyPanDeadzone(delta: Float, threshold: Float): Float {
    return if (abs(delta) < threshold) 0f else delta
}

internal fun timelineFrameSlotMultiplier(fps: Int, zoom: Float): Float {
    val fpsFactor = when (fps) {
        8 -> 1.15f
        12 -> 1f
        24 -> 0.82f
        30 -> 0.72f
        else -> (12f / fps.coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
    }
    // Multiplier range is intentionally wide; final slot width is clamped
    // by TimelineZoomLimits.clampSlotWidthPx in Timeline (Sprint2 T-12).
    return (zoom * fpsFactor).coerceIn(0.15f, 9f)
}
