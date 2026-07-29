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
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineAudioLane(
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
