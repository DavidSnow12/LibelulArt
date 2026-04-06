package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AnimationViewModelClipSelectionGapTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Clip Gap QA", projectWidth = 4, projectHeight = 4)
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun activeClipSelectionStaysCommitableAcrossEmptyFrameGap() {
        val scene = requireNotNull(viewModel.getCurrentScene())
        scene.blocks.clear()

        val anchor = TimelineBlock(
            name = "Anchor",
            timeIndex = 0,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame()
        ).also { block ->
            block.frame.layers.clear()
            block.frame.layers += TestProjectFactory.solidStageLayer(
                project = viewModel.project,
                color = Color.RED
            )
        }
        val companion = TimelineBlock(
            name = "Companion",
            timeIndex = 2,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame()
        ).also { block ->
            block.frame.layers.clear()
            block.frame.layers += TestProjectFactory.solidStageLayer(
                project = viewModel.project,
                color = Color.BLUE
            )
        }
        val tail = TimelineBlock(
            name = "Tail",
            timeIndex = 5,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame()
        )

        scene.blocks += listOf(anchor, companion, tail)
        viewModel.selectBlock(anchor.id)
        viewModel.enterTimelineSelectionMode()
        viewModel.toggleBlockSelection(companion.id)
        assertTrue(viewModel.convertSelectionToClip())

        val clipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.clip != null })
        viewModel.selectBlock(clipBlock.id)
        viewModel.selectTool(DrawingTool.LASSO)

        val clipboard = requireNotNull(viewModel.buildCurrentClipInstanceClipboard())
        clipboard.bitmap.recycle()
        viewModel.setCanvasSelectionActive(true)

        val originalCorners = requireNotNull(viewModel.getCurrentClipInstanceInitialCorners())
        val updatedCorners = originalCorners.copyOf().apply {
            for (index in indices step 2) {
                this[index] += 1.5f
                this[index + 1] += 0.75f
            }
        }

        viewModel.selectFrame(4)

        assertEquals(4, viewModel.currentFrameIndex)
        assertFalse(viewModel.isCurrentBlockClipInstanceEditableOnCanvas())

        viewModel.commitCurrentClipInstanceTransform(updatedCorners)

        val updatedClipBlock = requireNotNull(viewModel.getBlocks().firstOrNull { it.id == clipBlock.id })
        assertNotNull(updatedClipBlock)
        assertFalse(updatedClipBlock.instanceTransform.isIdentity)
    }
}
