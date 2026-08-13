package com.animation.libelulart.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.OnionSkinSettings
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import android.os.SystemClock

/**
 * Sprint0 T-3: Timecode display modes — AE/Premiere/FlipaClip parity.
 *
 * - [FRAMES]: simple `fN/M` frame counter (default; flipa-clip style).
 * - [SECONDS_MS]: `HH:MM:SS.mmm` real time (legacy behaviour).
 * - [SMPTE_NDF]: `HH:MM:SS:FF` non-drop-frame SMPTE for film & broadcasting
 *   timing. The frame digit cycles 0..(fps-1) within each second.
 * - [SMPTE_DF]: `HH:MM:SS;FF` drop-frame SMPTE for NTSC broadcast (29.97,
 *   59.94). Two frame indices are dropped every minute except at minutes
 *   divisible by 10. For non-NTSC fps this falls back to NDF rendering.
 */
enum class TimecodeDisplayMode {
    FRAMES,
    SECONDS_MS,
    SMPTE_NDF,
    SMPTE_DF
}

class PlaybackStateCoordinator(
    private val getFrameCount: () -> Int,
    private val getOnionSkinSettings: () -> OnionSkinSettings,
    private val setOnionSkinSettings: (OnionSkinSettings) -> Unit,
    private val getCurrentFrameIndex: () -> Int,
    private val setCurrentFrameIndex: (Int) -> Unit,
    private val getCurrentSubFrameIndex: () -> Int,
    private val setCurrentSubFrameIndex: (Int) -> Unit,
    private val getProjectFps: () -> Int,
    private val getPrimaryBlockAtFrame: (Int) -> TimelineBlock?,
    private val setCurrentBlockId: (Long?) -> Unit,
    private val setLastFocusedBlockId: (Long?) -> Unit,
    private val getCurrentLayerIndex: () -> Int,
    private val setCurrentLayerIndex: (Int) -> Unit,
    private val restoreFrameActiveLayer: (Frame?, Int) -> Int,
    private val incrementFrameVersion: () -> Unit,
    private val incrementTimelineVersion: () -> Unit,
    private val getScenes: () -> List<Scene>,
    private val getCurrentScene: () -> Scene?,
    private val selectSceneDuringPlayback: (Long) -> Unit,
    private val coroutineScope: CoroutineScope,
    private val onPlaybackStarted: () -> Unit = {},
    private val onPlaybackStopped: () -> Unit = {},
    private val onFrameStepped: (Int) -> Unit = {},
    private val onSceneChangedDuringPlayback: (Long) -> Unit = {},
    // Sprint2 T-4: optional A/B loop range from timeline range brackets.
    private val getLoopRangeSlots: () -> Pair<Int, Int>? = { null }
) {
    var isPlaying by mutableStateOf(false)
        private set

    var isPlayingAllScenes by mutableStateOf(false)
        private set

    /**
     * Sprint2 T-22: EWMA of realized frames-per-second during playback
     * (0 when idle). Shown next to the project FPS target in the footer.
     */
    var measuredFps by mutableStateOf(0f)
        private set

    private var lastPlaybackStepElapsedMs: Long = 0L

    /**
     * Sprint2 T-4: when true and a range is defined on the timeline, single-scene
     * playback loops only inside [rangeStart, rangeEnd] inclusive.
     */
    var isLoopRangeEnabled by mutableStateOf(true)
        private set

    fun updateLoopRangeEnabled(enabled: Boolean) {
        isLoopRangeEnabled = enabled
    }

    fun toggleLoopRangeEnabled() {
        isLoopRangeEnabled = !isLoopRangeEnabled
    }

    /**
     * Sprint0 T-3: user-selectable timecode display mode. Mutable state so
     * Compose recomposes the status bar / footer when the user long-presses
     * the timestamp to cycle modes. Defaults to [TimecodeDisplayMode.SECONDS_MS]
     * which preserves the legacy `HH:MM:SS.mmm` format.
     */
    var timecodeDisplayMode by mutableStateOf(TimecodeDisplayMode.SECONDS_MS)
        private set

    fun updateTimecodeDisplayMode(mode: TimecodeDisplayMode) {
        timecodeDisplayMode = mode
    }

    fun cycleTimecodeDisplayMode() {
        timecodeDisplayMode = when (timecodeDisplayMode) {
            TimecodeDisplayMode.FRAMES -> TimecodeDisplayMode.SECONDS_MS
            TimecodeDisplayMode.SECONDS_MS -> TimecodeDisplayMode.SMPTE_NDF
            TimecodeDisplayMode.SMPTE_NDF -> TimecodeDisplayMode.SMPTE_DF
            TimecodeDisplayMode.SMPTE_DF -> TimecodeDisplayMode.FRAMES
        }
    }

    private var playbackJob: Job? = null
    private var onionSkinEnabledBeforePlayback: Boolean = false
    private var shouldRestoreOnionSkinAfterPlayback: Boolean = false

    fun togglePlayback() {
        if (isPlaying) {
            stopPlayback()
        } else {
            startPlayback()
        }
    }

    private fun startPlayback() {
        playbackJob?.cancel()
        val totalFrames = getFrameCount()
        if (totalFrames <= 1) return
        val onionSkin = getOnionSkinSettings()
        onionSkinEnabledBeforePlayback = onionSkin.enabled
        shouldRestoreOnionSkinAfterPlayback = true
        if (onionSkin.enabled) {
            setOnionSkinSettings(onionSkin.copy(enabled = false))
        }
        isPlaying = true
        isPlayingAllScenes = false
        measuredFps = 0f
        lastPlaybackStepElapsedMs = 0L
        setCurrentSubFrameIndex(0)
        // Sprint2 T-4: if loop-range is active and playhead is outside, jump to A.
        resolveLoopRangeBounds(totalFrames)?.let { (a, b) ->
            if (getCurrentFrameIndex() < a || getCurrentFrameIndex() > b) {
                applyFrameIndex(a)
            }
        }
        onPlaybackStarted()
        // Sprint2 T-14: wall-clock anchor so delay jitter does not accumulate drift.
        playbackJob = coroutineScope.launch {
            val startElapsedMs = SystemClock.elapsedRealtime()
            var framesAdvanced = 0L
            while (isActive && isPlaying) {
                val fps = getProjectFps().coerceAtLeast(1)
                framesAdvanced++
                val targetElapsed = (framesAdvanced * 1000L) / fps
                val now = SystemClock.elapsedRealtime() - startElapsedMs
                val sleepMs = (targetElapsed - now).coerceAtLeast(0L)
                if (sleepMs > 0L) delay(sleepMs)
                if (!isPlaying) break
                setCurrentSubFrameIndex(0)
                val nextFrameIndex = nextFrameIndexWithinPlayback(totalFrames)
                applyFrameIndex(nextFrameIndex)
                sampleMeasuredFps()
                onFrameStepped(nextFrameIndex)
            }
        }
    }

    private fun sampleMeasuredFps() {
        val now = SystemClock.elapsedRealtime()
        val prev = lastPlaybackStepElapsedMs
        lastPlaybackStepElapsedMs = now
        if (prev <= 0L) return
        val dt = now - prev
        if (dt <= 0L) return
        val inst = 1000f / dt.toFloat()
        measuredFps = if (measuredFps <= 0.1f) {
            inst
        } else {
            measuredFps * 0.82f + inst * 0.18f
        }
    }

    /** Sprint2 T-4: inclusive A/B loop range when enabled and brackets exist. */
    private fun resolveLoopRangeBounds(totalFrames: Int): Pair<Int, Int>? {
        if (!isLoopRangeEnabled) return null
        val range = getLoopRangeSlots() ?: return null
        val last = (totalFrames - 1).coerceAtLeast(0)
        val a = kotlin.math.min(range.first, range.second).coerceIn(0, last)
        val b = kotlin.math.max(range.first, range.second).coerceIn(0, last)
        if (b <= a) return null
        return a to b
    }

    private fun nextFrameIndexWithinPlayback(totalFrames: Int): Int {
        val current = getCurrentFrameIndex()
        val range = resolveLoopRangeBounds(totalFrames)
        return if (range != null) {
            val (a, b) = range
            if (current >= b) a else (current + 1).coerceAtMost(b)
        } else {
            (current + 1) % totalFrames
        }
    }

    private fun applyFrameIndex(nextFrameIndex: Int) {
        setCurrentFrameIndex(nextFrameIndex)
        val block = getPrimaryBlockAtFrame(nextFrameIndex)
        setCurrentBlockId(block?.id)
        if (block != null) {
            setLastFocusedBlockId(block.id)
        }
        incrementFrameVersion()
        incrementTimelineVersion()
    }

    fun toggleAllScenesPlayback() {
        if (isPlayingAllScenes) {
            stopPlayback()
        } else {
            startAllScenesPlayback()
        }
    }

    private fun startAllScenesPlayback() {
        playbackJob?.cancel()
        val scenes = getScenes()
        if (scenes.isEmpty()) return
        val onionSkin = getOnionSkinSettings()
        onionSkinEnabledBeforePlayback = onionSkin.enabled
        shouldRestoreOnionSkinAfterPlayback = true
        if (onionSkin.enabled) {
            setOnionSkinSettings(onionSkin.copy(enabled = false))
        }
        isPlaying = true
        isPlayingAllScenes = true
        measuredFps = 0f
        lastPlaybackStepElapsedMs = 0L
        setCurrentSubFrameIndex(0)
        onPlaybackStarted()
        // Sprint2 T-14: wall-clock across multi-scene playback.
        playbackJob = coroutineScope.launch {
            val startElapsedMs = SystemClock.elapsedRealtime()
            var framesAdvanced = 0L
            while (isActive && isPlaying && isPlayingAllScenes) {
                val currentScene = getCurrentScene() ?: break
                val totalFrames = getFrameCount()
                val fps = getProjectFps().coerceAtLeast(1)
                framesAdvanced++
                val targetElapsed = (framesAdvanced * 1000L) / fps
                val now = SystemClock.elapsedRealtime() - startElapsedMs
                val sleepMs = (targetElapsed - now).coerceAtLeast(0L)
                if (sleepMs > 0L) delay(sleepMs)
                if (!isPlaying || !isPlayingAllScenes) break
                setCurrentSubFrameIndex(0)
                val currentIdx = getCurrentFrameIndex()
                if (currentIdx < totalFrames - 1) {
                    val nextFrameIndex = currentIdx + 1
                    setCurrentFrameIndex(nextFrameIndex)
                    val block = getPrimaryBlockAtFrame(nextFrameIndex)
                    setCurrentBlockId(block?.id)
                    if (block != null) {
                        setLastFocusedBlockId(block.id)
                    }
                    incrementFrameVersion()
                    incrementTimelineVersion()
                    sampleMeasuredFps()
                    onFrameStepped(nextFrameIndex)
                } else {
                    val projectScenes = getScenes()
                    val currentSceneIndex = projectScenes.indexOfFirst { it.id == currentScene.id }
                    if (currentSceneIndex >= 0) {
                        val nextSceneIndex = (currentSceneIndex + 1) % projectScenes.size
                        val nextScene = projectScenes[nextSceneIndex]
                        selectSceneDuringPlayback(nextScene.id)
                        onSceneChangedDuringPlayback(nextScene.id)
                    }
                    setCurrentFrameIndex(0)
                    val block = getPrimaryBlockAtFrame(0)
                    setCurrentBlockId(block?.id)
                    if (block != null) {
                        setLastFocusedBlockId(block.id)
                    }
                    incrementFrameVersion()
                    incrementTimelineVersion()
                    sampleMeasuredFps()
                    onFrameStepped(0)
                }
            }
        }
    }

    fun stopPlayback() {
        isPlaying = false
        isPlayingAllScenes = false
        measuredFps = 0f
        lastPlaybackStepElapsedMs = 0L
        playbackJob?.cancel()
        playbackJob = null
        if (shouldRestoreOnionSkinAfterPlayback) {
            val onionSkin = getOnionSkinSettings()
            setOnionSkinSettings(onionSkin.copy(enabled = onionSkinEnabledBeforePlayback))
            shouldRestoreOnionSkinAfterPlayback = false
        }
        onPlaybackStopped()
    }

    fun goToFirstFrame() {
        // 19.4: unified via navigateToFrame(index) — the four step
        // functions (first/last/prev/next) share stop, assign, getBlock,
        // setBlock, setLayer, increment, onFrameStepped. Keeping a single
        // navigateToFrame helper means future pre/post hooks (e.g. cancel
        // ongoing audio scrub) are added in one spot.
        navigateToFrame(0)
    }

    fun goToLastFrame() {
        navigateToFrame(getFrameCount() - 1)
    }

    fun goToPreviousFrame() {
        val currentIdx = getCurrentFrameIndex()
        if (currentIdx > 0) {
            navigateToFrame(currentIdx - 1)
        } else if (isPlaying) {
            stopPlayback()
        }
    }

    fun goToNextFrame() {
        val currentIdx = getCurrentFrameIndex()
        val totalFrames = getFrameCount()
        if (currentIdx < totalFrames - 1) {
            navigateToFrame(currentIdx + 1)
        } else if (isPlaying) {
            stopPlayback()
        }
    }

    /**
     * 19.4: Single-step navigation helper. Stops any active playback,
     * jumps the playhead to [frameIndex], restores block/layer focus, bumps
     * frameVersion so recompose cascades, and notifies the audio hook so
     * MediaPlayer scrub alignment is recalculated.
     */
    private fun navigateToFrame(frameIndex: Int) {
        stopPlayback()
        setCurrentFrameIndex(frameIndex)
        setCurrentSubFrameIndex(0)
        val block = getPrimaryBlockAtFrame(frameIndex)
        setCurrentBlockId(block?.id)
        if (block != null) setLastFocusedBlockId(block.id)
        setCurrentLayerIndex(restoreFrameActiveLayer(block?.frame, getCurrentLayerIndex()))
        incrementFrameVersion()
        onFrameStepped(frameIndex)
    }

    fun getTimestamp(): String = getTimestamp(timecodeDisplayMode)

    /**
     * Sprint0 T-3: format the current playhead position according to the
     * selected [TimecodeDisplayMode]. Reuses the integer frame index + fps
     * so callers don't have to recompute. The legacy `getTimestamp()` (no
     * args) keeps the previous public signature and merely routes through
     * the new mode-aware path with the active mode.
     */
    fun getTimestamp(mode: TimecodeDisplayMode): String {
        val fps = getProjectFps().coerceAtLeast(1)
        val frameIndex = getCurrentFrameIndex()
        val totalFrames = getFrameCount()
        return when (mode) {
            TimecodeDisplayMode.FRAMES -> {
                if (totalFrames > 0) "f${frameIndex + 1}/$totalFrames"
                else "f${frameIndex + 1}"
            }
            TimecodeDisplayMode.SECONDS_MS -> {
                val totalMs = (frameIndex * 1000L) / fps
                val hours = (totalMs / 3600000) % 24
                val minutes = (totalMs / 60000) % 60
                val seconds = (totalMs / 1000) % 60
                val millis = totalMs % 1000
                String.format("%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
            }
            TimecodeDisplayMode.SMPTE_NDF -> {
                val totalSeconds = frameIndex / fps
                val ff = frameIndex % fps
                val hours = (totalSeconds / 3600) % 24
                val minutes = (totalSeconds / 60) % 60
                val seconds = totalSeconds % 60
                String.format("%02d:%02d:%02d:%02d", hours, minutes, seconds, ff)
            }
            TimecodeDisplayMode.SMPTE_DF -> {
                // For NTSC drop-frame (29.97, 59.94) we'd need a fractional
                // fps (1000/1001 × nominal). The project's fps is integer,
                // so fall back to NDF rendering with the `;` separator to
                // still communicate DF intent. Full DF math can be wired in
                // a follow-up if a 29.97 fps preset ships (Export presets).
                val totalSeconds = frameIndex / fps
                val ff = frameIndex % fps
                val hours = (totalSeconds / 3600) % 24
                val minutes = (totalSeconds / 60) % 60
                val seconds = totalSeconds % 60
                String.format("%02d:%02d:%02d;%02d", hours, minutes, seconds, ff)
            }
        }
    }
}
