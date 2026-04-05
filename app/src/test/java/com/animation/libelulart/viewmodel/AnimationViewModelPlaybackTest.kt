package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Color
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.durationUnits
import com.animation.libelulart.test.TestProjectFactory
import com.animation.libelulart.timeline.TimelineDetailMode
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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
        assertNotNull(viewModel.currentBlockId)
        assertTrue(viewModel.getCurrentBlock()?.id == viewModel.currentBlockId)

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
    fun playbackWithDuplicatedClip_reusesSharedClipCacheAcrossMultipleDuplicates() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks[0].frame.layers.clear()
        scene.blocks[0].frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.RED
        )
        scene.blocks[1].frame.layers.clear()
        scene.blocks[1].frame.layers += TestProjectFactory.solidStageLayer(
            project = viewModel.project,
            color = Color.BLUE
        )
        val firstBlockId = scene.blocks[0].id
        val secondBlockId = scene.blocks[1].id

        viewModel.enterTimelineSelectionMode()
        viewModel.selectBlock(firstBlockId)
        viewModel.selectBlock(secondBlockId)
        assertTrue(viewModel.canConvertSelectionToClip())
        assertTrue(viewModel.convertSelectionToClip())

        val originalClipHost = requireNotNull(viewModel.getCurrentBlock())
        assertNotNull(originalClipHost.clip)
        val originalPreviewKey = viewModel.getBlockPreviewCacheKey(
            originalClipHost.id,
            TimelineDetailMode.DETAILED,
            previewLongEdgePx = 4
        )

        viewModel.duplicateFrame()

        val firstDuplicatedClipHost = requireNotNull(viewModel.getCurrentBlock())
        assertNotEquals(originalClipHost.id, firstDuplicatedClipHost.id)
        assertNotNull(firstDuplicatedClipHost.clip)
        val firstDuplicatePreviewKey = viewModel.getBlockPreviewCacheKey(
            firstDuplicatedClipHost.id,
            TimelineDetailMode.DETAILED,
            previewLongEdgePx = 4
        )
        assertEquals(originalPreviewKey, firstDuplicatePreviewKey)

        val sourceEntriesAfterFirstDuplicate = viewModel.getClipSourceBitmapCacheEntryCount()
        val stageEntriesAfterFirstDuplicate = viewModel.getClipStageBitmapCacheEntryCount()
        val workspaceEntriesAfterFirstDuplicate = viewModel.getClipWorkspaceRasterCacheEntryCount()

        assertTrue(viewModel.hasCachedClipStageBitmap(firstDuplicatedClipHost.id, firstDuplicatedClipHost.timeIndex))
        assertTrue(viewModel.hasCachedClipWorkspaceRaster(firstDuplicatedClipHost.id, firstDuplicatedClipHost.timeIndex))
        if (firstDuplicatedClipHost.durationUnits() > 1) {
            assertTrue(viewModel.hasCachedClipStageBitmap(firstDuplicatedClipHost.id, firstDuplicatedClipHost.timeIndex + 1))
            assertTrue(viewModel.hasCachedClipWorkspaceRaster(firstDuplicatedClipHost.id, firstDuplicatedClipHost.timeIndex + 1))
        }

        viewModel.duplicateFrame()

        val secondDuplicatedClipHost = requireNotNull(viewModel.getCurrentBlock())
        assertNotEquals(firstDuplicatedClipHost.id, secondDuplicatedClipHost.id)
        assertNotNull(secondDuplicatedClipHost.clip)

        assertEquals(sourceEntriesAfterFirstDuplicate, viewModel.getClipSourceBitmapCacheEntryCount())
        assertEquals(stageEntriesAfterFirstDuplicate, viewModel.getClipStageBitmapCacheEntryCount())
        assertEquals(workspaceEntriesAfterFirstDuplicate, viewModel.getClipWorkspaceRasterCacheEntryCount())

        val duplicatedPreviewKeyAtStart = viewModel.getBlockPreviewCacheKey(
            secondDuplicatedClipHost.id,
            TimelineDetailMode.DETAILED,
            previewLongEdgePx = 4
        )
        assertEquals(firstDuplicatePreviewKey, duplicatedPreviewKeyAtStart)
        assertTrue(viewModel.hasCachedClipStageBitmap(secondDuplicatedClipHost.id, secondDuplicatedClipHost.timeIndex))
        assertTrue(viewModel.hasCachedClipWorkspaceRaster(secondDuplicatedClipHost.id, secondDuplicatedClipHost.timeIndex))
        if (secondDuplicatedClipHost.durationUnits() > 1) {
            assertTrue(viewModel.hasCachedClipStageBitmap(secondDuplicatedClipHost.id, secondDuplicatedClipHost.timeIndex + 1))
            assertTrue(viewModel.hasCachedClipWorkspaceRaster(secondDuplicatedClipHost.id, secondDuplicatedClipHost.timeIndex + 1))
        }

        viewModel.selectFrame(secondDuplicatedClipHost.timeIndex + 1)
        val duplicatedPreviewKeyAtNext = viewModel.getBlockPreviewCacheKey(
            secondDuplicatedClipHost.id,
            TimelineDetailMode.DETAILED,
            previewLongEdgePx = 4
        )
        assertEquals(duplicatedPreviewKeyAtStart, duplicatedPreviewKeyAtNext)

        viewModel.selectFrame(secondDuplicatedClipHost.timeIndex)
        val playbackStartFrame = viewModel.currentFrameIndex

        viewModel.togglePlayback()

        assertTrue(viewModel.hasCachedPlaybackCompositeBitmap(playbackStartFrame))
        val nextPlaybackFrame = (playbackStartFrame + 1) % viewModel.getFrameCount()
        assertTrue(viewModel.hasCachedPlaybackCompositeBitmap(nextPlaybackFrame))

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(700))

        assertTrue(viewModel.isPlaying)
        assertTrue(viewModel.currentFrameIndex != playbackStartFrame)
        assertTrue(viewModel.getCurrentBlock()?.clip != null)
    }
}
