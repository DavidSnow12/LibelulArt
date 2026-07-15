package com.animation.libelulart.ui.timeline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineViewportState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

/**
 * 19.7: Pan/scroll fling controller, extracted from [Timeline] (the central
 * timeline Surface). Previously ~150 lines of state + closures (`panFlingJob`,
 * `gestureViewportOverride`, `stopPanFling`, `cancelPanFling`, `previewViewport`,
 * `commitViewport`, `startPanFling`) lived inline inside [Timeline]. Moving
 * them into this holder lets [Timeline] read just the resulting viewport
 * state + dispatch user gestures, and makes the friction/velocity tuning
 * constants searchable in one place.
 *
 * The friction/velocity profile is calibrated for the timeline surface:
 *   - `MAX_SPEED_PX_PER_SEC` 2200 px/s — caps screen-wide fast finger flings.
 *   - `MIN_SPEED_PX_PER_SEC` 1050 px/s — flings below this are treated as
 *     immediate commits (no animation) to avoid jitter on small flicks.
 *   - `STOP_SPEED_PX_PER_SEC` 90 px/s — below this the fling halts and commits.
 *   - `FRICTION_PER_FRAME` 0.72 — multiplicative friction applied each 16ms
 *     step (60fps baseline), so speed halves every ~3 frames ≈ 50 ms.
 *   - `MAX_DURATION_MS` 200 ms — absolute cap so a fling can't outlast a
 *     long press + release cycle.
 */
internal const val TIMELINE_FLING_SAMPLE_WINDOW_MS = 90L
internal const val TIMELINE_FLING_MIN_SPEED_PX_PER_SEC = 1050f
internal const val TIMELINE_FLING_MAX_SPEED_PX_PER_SEC = 2200f
internal const val TIMELINE_FLING_STOP_SPEED_PX_PER_SEC = 90f
internal const val TIMELINE_FLING_FRICTION_PER_FRAME = 0.72f
internal const val TIMELINE_FLING_MAX_DURATION_MS = 200L

/**
 * Mutable fling state + the four viewport dispatch closures (`stop`, `cancel`,
 * `preview`, `commit`, `start`). Compose-side functions read [displayViewport]
 * to render the live (override-or-model) viewport and dispatch velocity via
 * [startPanFling].
 */
@Stable
internal class TimelineFlingController(
    private val coroutineScope: CoroutineScope,
    private val currentModelViewport: () -> TimelineViewportState,
    private val commitViewportToModel: (TimelineViewportState) -> Unit
) {
    private var gestureViewportOverrideState = mutableStateOf<TimelineViewportState?>(null)
    private var panFlingJobState = mutableStateOf<Job?>(null)

    /** Live viewport honouring an in-flight fling override; falls back to the
     *  model viewport when no animation is running. */
    val displayViewport: TimelineViewportState
        get() = gestureViewportOverrideState.value ?: currentModelViewport()

    /** Exposed as a State so Compose recomposition subscribes correctly. */
    val displayViewportState: State<TimelineViewportState>
        get() = gestureViewportOverrideState.value
            ?.let { overridden ->
                androidx.compose.runtime.derivedStateOf { overridden }
            } ?: androidx.compose.runtime.derivedStateOf { currentModelViewport() }

    /** True while the surface is mid-fling — used by [TimelineSurface] to
     *  decide whether to clamp the viewport itself or let the in-flight
     *  gesture override do it. */
    val isFlinging: Boolean
        get() = panFlingJobState.value != null

    /** Stops any active fling; when [commitCurrent] is true also publishes the
     *  override viewport to the underlying view model. */
    fun stopPanFling(commitCurrent: Boolean) {
        val hadActiveFling = panFlingJobState.value != null
        panFlingJobState.value?.cancel()
        panFlingJobState.value = null
        if (commitCurrent && hadActiveFling) {
            gestureViewportOverrideState.value?.let { flingViewport ->
                commitViewportToModel(flingViewport)
            }
            gestureViewportOverrideState.value = null
        }
    }

    /** Convenience cancellation hook bound to long-press gestures. */
    fun cancelPanFling() = stopPanFling(true)

    /** Show a transient preview viewport without committing it to the model. */
    fun previewViewport(nextViewport: TimelineViewportState) {
        gestureViewportOverrideState.value = nextViewport
    }

    /** Commit a viewport finalisation: stops the fling (without committing
     *  since we already have the target) and pushes the new viewport to the
     *  underlying view model. */
    fun commitViewport(nextViewport: TimelineViewportState) {
        stopPanFling(false)
        gestureViewportOverrideState.value = null
        commitViewportToModel(nextViewport)
    }

    /**
     * Launch an animated fling from [startViewport] at [initialVelocityPxPerSec].
     * Each frame mutates `gestureViewportOverride` and decays velocity by
     * [TIMELINE_FLING_FRICTION_PER_FRAME]; [TimelineLayoutEngine.clampViewport]
     * keeps the override within content bounds. The fling stops when:
     *   - velocity drops below [TIMELINE_FLING_STOP_SPEED_PX_PER_SEC],
     *   - max duration [TIMELINE_FLING_MAX_DURATION_MS] is exceeded,
     *   - or the clamped viewport stops moving (hit the scroll boundary).
     */
    fun startPanFling(
        startViewport: TimelineViewportState,
        initialVelocityPxPerSec: Float,
        flingContentWidthPx: Float,
        flingContentHeightPx: Float,
        flingViewportWidthPx: Float,
        flingViewportHeightPx: Float
    ) {
        stopPanFling(false)
        val initialVelocity = initialVelocityPxPerSec
            .coerceIn(-TIMELINE_FLING_MAX_SPEED_PX_PER_SEC, TIMELINE_FLING_MAX_SPEED_PX_PER_SEC)
        if (abs(initialVelocity) < TIMELINE_FLING_MIN_SPEED_PX_PER_SEC) {
            commitViewport(startViewport)
            return
        }
        panFlingJobState.value = coroutineScope.launch {
            var animatedViewport = startViewport
            var velocityPxPerSec = initialVelocity
            val startFrameNanos = withFrameNanos { it }
            var previousFrameNanos = startFrameNanos
            gestureViewportOverrideState.value = animatedViewport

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
                gestureViewportOverrideState.value = animatedViewport
                val decay = TIMELINE_FLING_FRICTION_PER_FRAME.pow(deltaMs / 16.6667f)
                velocityPxPerSec *= decay
            }

            panFlingJobState.value = null
            commitViewport(animatedViewport)
        }
    }
}

/**
 * Compose-side factory: builds a [TimelineFlingController] tied to the
 * current [Timeline] coroutine scope and view-model viewport hooks. The
 * returned controller is `remember`-bounded, so a recomposition of the
 * Timeline recomposition continues using the same in-flight fling job.
 */
@Composable
internal fun rememberTimelineFlingController(
    currentModelViewport: () -> TimelineViewportState,
    commitViewportToModel: (TimelineViewportState) -> Unit
): TimelineFlingController {
    val coroutineScope = rememberCoroutineScope()
    val controller = remember(coroutineScope) {
        TimelineFlingController(
            coroutineScope = coroutineScope,
            currentModelViewport = currentModelViewport,
            commitViewportToModel = commitViewportToModel
        )
    }
    return controller
}
