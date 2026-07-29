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
@OptIn(ExperimentalFoundationApi::class)
internal fun TimelineFooter(
    timestamp: String,
    fps: Int,
    measuredFps: Float = 0f,
    isPlaying: Boolean = false,
    fpsMenuExpanded: Boolean,
    onToggleFpsMenu: () -> Unit,
    onSelectFps: (Int) -> Unit,
    onDismissFpsMenu: () -> Unit,
    onCycleTimecodeMode: () -> Unit = {}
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
            // Sprint0 T-3: long-press the timestamp to cycle timecode display
            // modes (FRAMES <-> SECONDS_MS <-> SMPTE_NDF <-> SMPTE_DF).
            Text(
                text = timestamp,
                color = TextDimmed,
                fontSize = 10.sp,
                modifier = Modifier
                    .weight(1f)
                    .combinedClickable(
                        onClick = {},
                        onLongClick = onCycleTimecodeMode
                    )
            )
            Box {
                Box(
                    modifier = Modifier
                        .background(DarkSurfaceVariant, RoundedCornerShape(10.dp))
                        .clickable(onClick = onToggleFpsMenu)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // Sprint2 T-22: show measured FPS next to target while playing
                    Text(
                        text = if (isPlaying && measuredFps > 0.5f) {
                            "FPS $fps · ~${measuredFps.roundToInt()}"
                        } else {
                            "FPS $fps"
                        },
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
