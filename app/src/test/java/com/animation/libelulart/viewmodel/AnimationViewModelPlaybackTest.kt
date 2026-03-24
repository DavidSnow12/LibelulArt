package com.animation.libelulart.viewmodel

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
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
}
