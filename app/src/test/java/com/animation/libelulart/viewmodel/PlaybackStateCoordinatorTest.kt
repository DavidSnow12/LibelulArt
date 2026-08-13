package com.animation.libelulart.viewmodel

import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.OnionSkinSettings
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TimelineBlock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PlaybackStateCoordinatorTest {

    private var frameIndex = 0
    private var subFrameIndex = 0
    private var currentBlockId: Long? = null
    private var lastFocusedBlockId: Long? = null
    private var currentLayerIndex = 0
    private var frameVersion = 0
    private var timelineVersion = 0
    private var onionSettings = OnionSkinSettings(enabled = true)
    private var playbackStartedCount = 0
    private var playbackStoppedCount = 0
    private var frameSteppedCount = 0
    private var sceneChangedId: Long? = null

    private lateinit var scope: CoroutineScope
    private lateinit var coordinator: PlaybackStateCoordinator

    private val blocks = listOf(
        TimelineBlock(name = "A", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
        TimelineBlock(name = "B", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame()),
        TimelineBlock(name = "C", timeIndex = 2, laneIndex = 0, zOrder = 0, frame = Frame())
    )
    private val scenes = listOf(Scene(name = "S1", blocks = blocks.toMutableList()))

    @Before
    fun setUp() {
        frameIndex = 0
        subFrameIndex = 0
        currentBlockId = null
        lastFocusedBlockId = null
        currentLayerIndex = 0
        frameVersion = 0
        timelineVersion = 0
        onionSettings = OnionSkinSettings(enabled = true)
        playbackStartedCount = 0
        playbackStoppedCount = 0
        frameSteppedCount = 0
        sceneChangedId = null

        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        coordinator = PlaybackStateCoordinator(
            getFrameCount = { 3 },
            getOnionSkinSettings = { onionSettings },
            setOnionSkinSettings = { onionSettings = it },
            getCurrentFrameIndex = { frameIndex },
            setCurrentFrameIndex = { frameIndex = it },
            getCurrentSubFrameIndex = { subFrameIndex },
            setCurrentSubFrameIndex = { subFrameIndex = it },
            getProjectFps = { 10 },
            getPrimaryBlockAtFrame = { idx -> blocks.getOrNull(idx) },
            setCurrentBlockId = { currentBlockId = it },
            setLastFocusedBlockId = { lastFocusedBlockId = it },
            getCurrentLayerIndex = { currentLayerIndex },
            setCurrentLayerIndex = { currentLayerIndex = it },
            restoreFrameActiveLayer = { _, idx -> idx },
            incrementFrameVersion = { frameVersion++ },
            incrementTimelineVersion = { timelineVersion++ },
            getScenes = { scenes },
            getCurrentScene = { scenes.firstOrNull() },
            selectSceneDuringPlayback = { sceneChangedId = it },
            coroutineScope = scope,
            onPlaybackStarted = { playbackStartedCount++ },
            onPlaybackStopped = { playbackStoppedCount++ },
            onFrameStepped = { frameSteppedCount++ },
            onSceneChangedDuringPlayback = { sceneChangedId = it }
        )
    }

    @After
    fun tearDown() {
        coordinator.stopPlayback()
    }

    @Test
    fun goToFirstFrame_setsIndexToZero() {
        frameIndex = 2
        coordinator.goToFirstFrame()
        assertEquals(0, frameIndex)
        assertEquals(0, subFrameIndex)
        assertEquals(blocks[0].id, currentBlockId)
    }

    @Test
    fun goToLastFrame_setsIndexToLast() {
        frameIndex = 0
        coordinator.goToLastFrame()
        assertEquals(2, frameIndex)
        assertEquals(blocks[2].id, currentBlockId)
    }

    @Test
    fun goToPreviousFrame_decrementsIndex() {
        frameIndex = 2
        coordinator.goToPreviousFrame()
        assertEquals(1, frameIndex)
    }

    @Test
    fun goToPreviousFrame_atZero_doesNotGoNegative() {
        frameIndex = 0
        coordinator.goToPreviousFrame()
        assertEquals(0, frameIndex)
    }

    @Test
    fun goToNextFrame_incrementsIndex() {
        frameIndex = 0
        coordinator.goToNextFrame()
        assertEquals(1, frameIndex)
    }

    @Test
    fun goToNextFrame_atLast_doesNotExceed() {
        frameIndex = 2
        coordinator.goToNextFrame()
        assertEquals(2, frameIndex)
    }

    @Test
    fun startAllScenesPlayback_cancelsSingleSceneLoop() {
        coordinator.togglePlayback()
        assertTrue(coordinator.isPlaying)
        assertFalse(coordinator.isPlayingAllScenes)

        coordinator.toggleAllScenesPlayback()
        assertTrue(coordinator.isPlaying)
        assertTrue(coordinator.isPlayingAllScenes)

        coordinator.stopPlayback()
        assertFalse(coordinator.isPlaying)
        assertFalse(coordinator.isPlayingAllScenes)
    }

    @Test
    fun stopPlayback_isNotPlaying() {
        assertFalse(coordinator.isPlaying)
    }

    @Test
    fun stopPlayback_restoresOnionSkin() {
        assertTrue(onionSettings.enabled)
        coordinator.togglePlayback()
        assertFalse(onionSettings.enabled)
        coordinator.stopPlayback()
        assertTrue(onionSettings.enabled)
    }

    @Test
    fun getTimestamp_formatsCorrectly() {
        frameIndex = 0
        assertEquals("00:00:00.000", coordinator.getTimestamp())

        frameIndex = 10 // at 10 fps = 1 second
        assertEquals("00:00:01.000", coordinator.getTimestamp())

        frameIndex = 600 // 60 seconds
        assertEquals("00:01:00.000", coordinator.getTimestamp())
    }

    @Test
    fun navigateToFrame_bumpsFrameVersion() {
        val before = frameVersion
        coordinator.goToFirstFrame()
        assertTrue(frameVersion > before)
    }

    @Test
    fun navigateToFrame_setsBlockFocus() {
        frameIndex = 0
        coordinator.goToLastFrame()
        assertEquals(blocks[2].id, lastFocusedBlockId)
    }

    @Test
    fun togglePlayback_whenNotPlaying_startsPlayback() {
        assertFalse(coordinator.isPlaying)
        coordinator.togglePlayback()
        assertTrue(coordinator.isPlaying)
        coordinator.stopPlayback()
    }

    @Test
    fun togglePlayback_whenPlaying_stopsPlayback() {
        coordinator.togglePlayback()
        assertTrue(coordinator.isPlaying)
        coordinator.togglePlayback()
        assertFalse(coordinator.isPlaying)
    }

    @Test
    fun playbackStarted_callbackInvoked() {
        coordinator.togglePlayback()
        assertEquals(1, playbackStartedCount)
        coordinator.stopPlayback()
        assertEquals(1, playbackStoppedCount)
    }
}
