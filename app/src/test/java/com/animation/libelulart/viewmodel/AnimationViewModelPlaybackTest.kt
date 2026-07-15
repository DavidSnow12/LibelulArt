package com.animation.libelulart.viewmodel

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelPlaybackTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Playback QA", fps = 20, projectWidth = 4, projectHeight = 4)
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks.clear()
        scene.blocks += listOf(
            TimelineBlock(name = "A", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f)),
            TimelineBlock(name = "B", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame(durationMultiplier = 1f))
        )
        viewModel.selectBlock(scene.blocks.first().id)
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun playback_advancesFramesAndRestoresOnionSkinWhenStopped() {
        viewModel.setOnionSkinEnabled(true)
        val initialFrame = viewModel.currentFrameIndex

        viewModel.togglePlayback()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))

        assertTrue(viewModel.isPlaying)
        assertFalse(viewModel.onionSkinSettings.enabled)
        assertNotEquals(initialFrame, viewModel.currentFrameIndex)

        viewModel.stopPlayback()

        assertFalse(viewModel.isPlaying)
        assertTrue(viewModel.onionSkinSettings.enabled)
    }

    @Test
    fun selectingFrameDuringPlayback_stopsPlaybackAndRestoresOnionSkin() {
        viewModel.setOnionSkinEnabled(true)
        viewModel.togglePlayback()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))

        assertTrue(viewModel.isPlaying)
        assertFalse(viewModel.onionSkinSettings.enabled)

        viewModel.selectFrame(0)

        assertFalse(viewModel.isPlaying)
        assertTrue(viewModel.onionSkinSettings.enabled)
        assertTrue(viewModel.currentFrameIndex == 0)
    }

    @Test
    fun undoDuringPlayback_stopsPlaybackAndRestoresOnionSkin() {
        viewModel.setOnionSkinEnabled(true)
        viewModel.pushUndoSnapshot()
        viewModel.togglePlayback()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))

        assertTrue(viewModel.isPlaying)
        assertFalse(viewModel.onionSkinSettings.enabled)

        viewModel.undo()

        assertFalse(viewModel.isPlaying)
        assertTrue(viewModel.onionSkinSettings.enabled)
    }

    @Test
    fun playbackAllScenes_advancesSequentiallyAcrossMultipleScenesAndLoops() {
        viewModel.stopPlayback()

        val scene1 = requireNotNull(viewModel.getCurrentScene())
        scene1.blocks.clear()
        scene1.blocks += listOf(
            TimelineBlock(name = "S1-F0", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
            TimelineBlock(name = "S1-F1", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame())
        )

        // Select scene 1 and first block to make sure it's the active one
        viewModel.selectScene(scene1.id)
        viewModel.selectBlock(scene1.blocks.first().id)

        // Create scene 2 but do NOT add blocks while it is active to avoid cache mismatch
        viewModel.createScene("Scene 2")
        val scene2 = requireNotNull(viewModel.getCurrentScene())
        scene2.blocks.clear()

        // Select scene 1 first
        viewModel.selectScene(scene1.id)
        viewModel.selectFrame(0)

        // Now add blocks to Scene 2 (it is inactive, so its cache is not built yet)
        scene2.blocks += listOf(
            TimelineBlock(name = "S2-F0", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
            TimelineBlock(name = "S2-F1", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame())
        )

        assertFalse(viewModel.isPlaying)
        assertFalse(viewModel.isPlayingAllScenes)

        viewModel.toggleAllScenesPlayback()
        assertTrue(viewModel.isPlaying)
        assertTrue(viewModel.isPlayingAllScenes)

        // S1-F0 -> S1-F1
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60))
        org.junit.Assert.assertEquals(scene1.id, viewModel.getCurrentScene()?.id)
        org.junit.Assert.assertEquals(1, viewModel.currentFrameIndex)

        // S1-F1 -> S2-F0
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        org.junit.Assert.assertEquals(scene2.id, viewModel.getCurrentScene()?.id)
        org.junit.Assert.assertEquals(0, viewModel.currentFrameIndex)

        // S2-F0 -> S2-F1
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        org.junit.Assert.assertEquals(scene2.id, viewModel.getCurrentScene()?.id)
        org.junit.Assert.assertEquals(1, viewModel.currentFrameIndex)

        // S2-F1 -> S1-F0
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        org.junit.Assert.assertEquals(scene1.id, viewModel.getCurrentScene()?.id)
        org.junit.Assert.assertEquals(0, viewModel.currentFrameIndex)

        viewModel.stopPlayback()
        assertFalse(viewModel.isPlaying)
        assertFalse(viewModel.isPlayingAllScenes)
    }

    @Test
    fun playbackAllScenes_doesNotClearUndoHistoryDuringSceneTransitions() {
        viewModel.stopPlayback()

        val scene1 = requireNotNull(viewModel.getCurrentScene())
        scene1.blocks.clear()
        scene1.blocks += listOf(
            TimelineBlock(name = "S1-F0", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame()),
            TimelineBlock(name = "S1-F1", timeIndex = 1, laneIndex = 0, zOrder = 0, frame = Frame())
        )

        // Select scene 1 and active block
        viewModel.selectScene(scene1.id)
        viewModel.selectBlock(scene1.blocks.first().id)

        viewModel.createScene("Scene 2")
        val scene2 = requireNotNull(viewModel.getCurrentScene())
        scene2.blocks.clear()

        // Select scene 1 again
        viewModel.selectScene(scene1.id)
        viewModel.selectBlock(scene1.blocks.first().id)

        // Add block to inactive scene 2
        scene2.blocks += listOf(
            TimelineBlock(name = "S2-F0", timeIndex = 0, laneIndex = 0, zOrder = 0, frame = Frame())
        )

        // Initialize raster for the active layer so that history snapshot can be taken
        val activeBlock = requireNotNull(viewModel.getCurrentBlock())
        WorkspaceCompositor.ensureLayerRaster(activeBlock.frame.layers.first(), viewModel.project)

        // Push an undo snapshot to simulate user history
        viewModel.pushUndoSnapshot()
        assertTrue(viewModel.canUndo)

        viewModel.toggleAllScenesPlayback()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(140))

        org.junit.Assert.assertEquals(scene2.id, viewModel.getCurrentScene()?.id)

        viewModel.stopPlayback()

        // Verify undo stack was NOT cleared!
        assertTrue(viewModel.canUndo)
    }
}
