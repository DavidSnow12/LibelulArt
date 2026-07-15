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
import kotlinx.coroutines.launch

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
    private val onSceneChangedDuringPlayback: (Long) -> Unit = {}
) {
    var isPlaying by mutableStateOf(false)
        private set

    var isPlayingAllScenes by mutableStateOf(false)
        private set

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
        setCurrentSubFrameIndex(0)
        onPlaybackStarted()
        playbackJob = coroutineScope.launch {
            while (isPlaying) {
                delay((1000L / getProjectFps()).coerceAtLeast(16L))
                setCurrentSubFrameIndex(0)
                val nextFrameIndex = (getCurrentFrameIndex() + 1) % totalFrames
                setCurrentFrameIndex(nextFrameIndex)
                val block = getPrimaryBlockAtFrame(nextFrameIndex)
                setCurrentBlockId(block?.id)
                if (block != null) {
                    setLastFocusedBlockId(block.id)
                }
                incrementFrameVersion()
                incrementTimelineVersion()
                onFrameStepped(nextFrameIndex)
            }
        }
    }

    fun toggleAllScenesPlayback() {
        if (isPlayingAllScenes) {
            stopPlayback()
        } else {
            startAllScenesPlayback()
        }
    }

    private fun startAllScenesPlayback() {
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
        setCurrentSubFrameIndex(0)
        onPlaybackStarted()
        playbackJob = coroutineScope.launch {
            while (isPlaying && isPlayingAllScenes) {
                val currentScene = getCurrentScene() ?: break
                val totalFrames = getFrameCount()
                delay((1000L / getProjectFps()).coerceAtLeast(16L))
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
                    onFrameStepped(0)
                }
            }
        }
    }

    fun stopPlayback() {
        isPlaying = false
        isPlayingAllScenes = false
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

    fun getTimestamp(): String {
        val totalMs = (getCurrentFrameIndex() * 1000L) / getProjectFps()
        val hours = (totalMs / 3600000) % 24
        val minutes = (totalMs / 60000) % 60
        val seconds = (totalMs / 1000) % 60
        val millis = totalMs % 1000
        return String.format("%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
    }
}
