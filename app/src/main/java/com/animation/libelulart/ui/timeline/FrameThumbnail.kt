package com.animation.libelulart.ui.timeline

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.CanvasWhite
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TimelineFrameBorder
import com.animation.libelulart.ui.theme.TimelineSelectedFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Base width for a 1x multiplier frame */
val BASE_FRAME_WIDTH = 72.dp
val FRAME_HEIGHT = 64.dp
private val HANDLE_WIDTH = 6.dp

/**
 * Frame thumbnail with:
 * - Variable width based on durationMultiplier
 * - Visual resize handles rendered by the card
 * - Animated visual feedback for selection and drag states
 */
@Composable
fun FrameThumbnail(
    previewKey: String,
    bitmapProvider: () -> Bitmap?,
    shouldRenderPreview: Boolean,
    detailMode: TimelineDetailMode,
    isSelected: Boolean,
    isDragging: Boolean = false,
    frameIndex: Int = 0,
    durationUnits: Int = 1,
    frameSlotWidth: androidx.compose.ui.unit.Dp = BASE_FRAME_WIDTH,
    frameHeight: androidx.compose.ui.unit.Dp = FRAME_HEIGHT,
    showResizeLeft: Boolean = false,
    showResizeRight: Boolean = false,
    blockWidthPx: Float,
    viewportScrollX: Float,
    viewportWidthPx: Float,
    blockLeftContentPx: Float,
    renderOffsetX: Float = 0f,
    isTransforming: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(0.dp)
    val frameWidth = frameSlotWidth * durationUnits.coerceAtLeast(1)
    val density = LocalDensity.current
    // Sprint2 T-13: previews for DETAILED + COMPACT (not only DETAILED).
    val showPreviewContent = shouldRenderPreview && detailMode != TimelineDetailMode.MINIMAL
    val showFrameNumber = detailMode != TimelineDetailMode.MINIMAL

    val borderColor by animateColorAsState(
        targetValue = when {
            isDragging -> AccentPink
            isSelected -> TimelineSelectedFrame
            else -> TimelineFrameBorder
        },
        animationSpec = if (detailMode == TimelineDetailMode.DETAILED) tween(150) else snap(),
        label = "borderColor"
    )
    val borderWidth by animateDpAsState(
        targetValue = when {
            isDragging -> 2.5.dp
            isSelected -> 2.dp
            else -> 1.dp
        },
        animationSpec = if (detailMode == TimelineDetailMode.DETAILED) spring() else snap(),
        label = "borderWidth"
    )
    val bgColor by animateColorAsState(
        targetValue = if (isSelected) DarkSurface else DarkSurfaceVariant,
        animationSpec = if (detailMode == TimelineDetailMode.DETAILED) tween(150) else snap(),
        label = "bgColor"
    )
    val scale by animateFloatAsState(
        targetValue = 1f,
        animationSpec = if (detailMode == TimelineDetailMode.DETAILED) tween(160) else snap(),
        label = "frameScale"
    )
    val wiggleOffset by animateDpAsState(
        targetValue = 0.dp,
        animationSpec = if (detailMode == TimelineDetailMode.DETAILED) tween(90) else snap(),
        label = "wiggleOffset"
    )
    val latestBitmapProvider by rememberUpdatedState(bitmapProvider)
    val previewBitmap by produceState<ImageBitmap?>(
        initialValue = if (showPreviewContent) PreviewBitmapCache.get(previewKey) else null,
        key1 = previewKey,
        key2 = showPreviewContent,
        key3 = detailMode
    ) {
        if (!showPreviewContent) {
            value = null
            return@produceState
        }
        val cached = PreviewBitmapCache.get(previewKey)
        if (cached != null) {
            value = cached
            return@produceState
        }

        value = withContext(Dispatchers.Default) {
            val source = latestBitmapProvider() ?: return@withContext null
            if (source.isRecycled) return@withContext null

            // Sprint2 T-13: quality scales with detailMode (was fixed 12%).
            val scale = when (detailMode) {
                TimelineDetailMode.DETAILED -> 0.22f
                TimelineDetailMode.COMPACT -> 0.12f
                TimelineDetailMode.MINIMAL -> 0.06f
            }
            val previewWidth = maxOf(1, (source.width * scale).toInt())
            val previewHeight = maxOf(1, (source.height * scale).toInt())
            val preview = if (source.width == previewWidth && source.height == previewHeight) {
                source.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                Bitmap.createScaledBitmap(source, previewWidth, previewHeight, true)
            }
            PreviewBitmapCache.putBitmap(previewKey, preview)
        }
    }

    Box(
        modifier = modifier
            .offset(x = wiggleOffset)
            .scale(scale)
            .width(frameWidth)
            .height(frameHeight)
            .clip(shape)
            .border(borderWidth, borderColor, shape)
            .background(bgColor)
            .pointerInput(onClick) {
                awaitEachGesture {
                    val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                    val downChange = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                    val pointerId = downChange.id
                    val startPosition = downChange.position
                    var moved = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!moved && (change.position - startPosition).getDistance() > 6f) {
                            moved = true
                        }
                        if (!change.pressed) {
                            if (!moved) {
                                onClick()
                            }
                            break
                        }
                    }
                }
        }
    ) {
        val contentStartPadding = if (showResizeLeft) HANDLE_WIDTH + 2.dp else 2.dp
        val contentEndPadding = if (showResizeRight) HANDLE_WIDTH + 2.dp else 2.dp
        val previewCardWidth = if (detailMode == TimelineDetailMode.MINIMAL) {
            (frameWidth - contentStartPadding - contentEndPadding).coerceAtLeast(10.dp)
        } else {
            (frameSlotWidth - contentStartPadding - contentEndPadding).coerceAtLeast(24.dp)
        }
        val restingPreviewOffsetPx = with(density) {
            val contentStartPaddingPx = contentStartPadding.toPx()
            val contentEndPaddingPx = contentEndPadding.toPx()
            val previewCardWidthPx = previewCardWidth.toPx()
            val contentWidthPx = (blockWidthPx - contentStartPaddingPx - contentEndPaddingPx)
                .coerceAtLeast(previewCardWidthPx)
            val travelPx = (contentWidthPx - previewCardWidthPx).coerceAtLeast(0f)
            if (detailMode != TimelineDetailMode.DETAILED || durationUnits <= 1 || travelPx <= 6f) {
                0f
            } else {
                val contentLeftPx = blockLeftContentPx + contentStartPaddingPx
                val viewportCenterPx = viewportScrollX - renderOffsetX + (viewportWidthPx * 0.5f)
                // Move the preview based on how the viewport center travels across the long block.
                val rawProgress = ((viewportCenterPx - contentLeftPx) / contentWidthPx).coerceIn(0f, 1f)
                (rawProgress * travelPx).coerceIn(0f, travelPx)
            }
        }
        val animatedPreviewOffsetPx by animateFloatAsState(
            targetValue = restingPreviewOffsetPx,
            animationSpec = if (isTransforming || detailMode != TimelineDetailMode.DETAILED) {
                snap()
            } else {
                tween(durationMillis = 90)
            },
            label = "previewOffset"
        )
        val previewOffsetPx = if (isTransforming) restingPreviewOffsetPx else animatedPreviewOffsetPx

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = contentStartPadding, end = contentEndPadding, top = 2.dp, bottom = 2.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(previewOffsetPx.roundToInt(), 0) }
                    .width(previewCardWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (detailMode == TimelineDetailMode.MINIMAL) {
                            CanvasWhite.copy(alpha = 0.03f)
                        } else {
                            CanvasWhite.copy(alpha = 0.08f)
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                previewBitmap?.let { resolvedPreview ->
                    Image(
                        bitmap = resolvedPreview,
                        contentDescription = "Frame $frameIndex",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } ?: run {
                    if (showFrameNumber) {
                        Text(
                            text = "${frameIndex + 1}",
                            color = TextDimmed.copy(alpha = 0.5f),
                            fontSize = if (detailMode == TimelineDetailMode.COMPACT) 9.sp else 10.sp
                        )
                    }
                }
            }
        }

        if (showResizeLeft) {
            ResizeHandle(
                modifier = Modifier.align(Alignment.CenterStart),
                isSelected = isSelected
            )
        }

        if (showResizeRight) {
            ResizeHandle(
                modifier = Modifier.align(Alignment.CenterEnd),
                isSelected = isSelected
            )
        }

        if (isSelected && !isDragging) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .width(24.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 2.dp))
                    .background(AccentPink)
            )
        }
    }
}

@Composable
private fun ResizeHandle(
    modifier: Modifier = Modifier,
    isSelected: Boolean
) {
    Box(
        modifier = modifier
            .width(HANDLE_WIDTH + 8.dp)
            .fillMaxHeight(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(2.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(
                    if (isSelected) AccentPink.copy(alpha = 0.6f)
                    else TimelineFrameBorder.copy(alpha = 0.4f)
                )
        )
    }
}
