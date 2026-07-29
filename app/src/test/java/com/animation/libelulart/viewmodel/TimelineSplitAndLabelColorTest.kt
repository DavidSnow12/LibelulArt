package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TimelineSplitAndLabelColorTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Split QA",
            fps = 12,
            projectWidth = 1920,
            projectHeight = 1080
        )
    }

    @Test
    fun splitBlockAtPlayhead_splitsDrawingBlockIntoTwo() {
        val scene = viewModel.getCurrentScene()!!
        scene.blocks.clear()
        val block = TimelineBlock(
            name = "Long",
            timeIndex = 0,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(durationMultiplier = 8f)
        )
        scene.blocks.add(block)
        viewModel.selectBlock(block.id)
        viewModel.selectFrame(4) // playhead inside [0, 8)

        assertTrue(viewModel.splitBlockAtPlayhead(block.id))

        val blocks = viewModel.getBlocks().sortedBy { it.timeIndex }
        assertEquals(2, blocks.size)
        assertEquals(0, blocks[0].timeIndex)
        assertEquals(4, blocks[0].frame.durationMultiplier.toInt())
        assertEquals(4, blocks[1].timeIndex)
        assertEquals(4, blocks[1].frame.durationMultiplier.toInt())
    }

    @Test
    fun splitBlockAtPlayhead_rejectsEdges() {
        val scene = viewModel.getCurrentScene()!!
        scene.blocks.clear()
        val block = TimelineBlock(
            name = "Edge",
            timeIndex = 2,
            laneIndex = 0,
            frame = Frame(durationMultiplier = 4f)
        )
        scene.blocks.add(block)
        viewModel.selectBlock(block.id)
        viewModel.selectFrame(2)
        assertFalse(viewModel.splitBlockAtPlayhead(block.id))
        viewModel.selectFrame(6)
        assertFalse(viewModel.splitBlockAtPlayhead(block.id))
    }

    @Test
    fun setBlockLabelColor_andCycle_updatesAndPersists() {
        val block = viewModel.getBlocks().first()
        viewModel.setBlockLabelColor(block.id, 0xFFE53935.toInt())
        assertEquals(0xFFE53935.toInt(), block.labelColor)

        viewModel.cycleBlockLabelColor(block.id)
        assertTrue(block.labelColor != 0xFFE53935.toInt() || block.labelColor == 0)

        viewModel.saveProjectNow()
        val loaded = AnimationViewModel(application)
        loaded.loadProject(viewModel.currentProjectId)
        val loadedBlock = loaded.getBlocks().first { it.id == block.id }
        assertEquals(block.labelColor, loadedBlock.labelColor)
    }

    @Test
    fun onionKeyframesOnly_walksDistinctBlocks() {
        val scene = viewModel.getCurrentScene()!!
        scene.blocks.clear()
        // Three key cels at 0, 3, 6 with holds
        listOf(0, 3, 6).forEachIndexed { i, t ->
            scene.blocks.add(
                TimelineBlock(
                    name = "K$i",
                    timeIndex = t,
                    laneIndex = 0,
                    frame = Frame(durationMultiplier = 3f)
                )
            )
        }
        viewModel.selectFrame(7) // inside third key
        viewModel.setOnionSkinEnabled(true)
        viewModel.setOnionSkinPreviousFrames(2)
        viewModel.setOnionSkinKeyframesOnly(true)

        val prev = viewModel.getOnionSkinPreviousFrames()
        assertEquals(2, prev.size)
    }
}
