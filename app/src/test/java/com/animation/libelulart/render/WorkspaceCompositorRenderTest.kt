package com.animation.libelulart.render

import android.graphics.Color
import android.graphics.Rect
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.test.TestProjectFactory
import com.animation.libelulart.test.assertBitmapPixel
import com.animation.libelulart.test.assertBitmapPixelNear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WorkspaceCompositorRenderTest {

    @Test
    fun renderSceneFrameStageBitmap_appliesSolidBackgroundWhenNoBlocksAreVisible() {
        val project = TestProjectFactory.project(
            canvasWidth = 4,
            canvasHeight = 4,
            scenes = mutableListOf(TestProjectFactory.scene(blocks = mutableListOf()))
        )

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.SOLID_COLOR,
            backgroundColor = Color.YELLOW
        )

        assertNotNull(bitmap)
        bitmap!!
        assertBitmapPixel(bitmap, 1, 1, Color.YELLOW)
        bitmap.recycle()
    }

    @Test
    fun renderSceneFrameStageBitmap_respectsLayerOpacityAndOrder() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val bottom = TestProjectFactory.solidStageLayer(project, Color.RED)
        val top = TestProjectFactory.solidStageLayer(
            project = project,
            color = Color.BLUE,
            opacity = 0.5f,
            rect = Rect(0, 0, 4, 4)
        )
        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += listOf(bottom, top)

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT
        )

        assertNotNull(bitmap)
        bitmap!!
        assertBitmapPixelNear(bitmap, 0, 0, Color.argb(255, 127, 0, 127), tolerance = 4)
        bitmap.recycle()
    }

    @Test
    fun renderSceneFrameStageBitmap_rendersTransparentBackgroundForEmptyPixel() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += TestProjectFactory.solidStageLayer(
            project = project,
            color = Color.GREEN,
            rect = Rect(0, 0, 2, 2)
        )

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT
        )

        assertNotNull(bitmap)
        bitmap!!
        assertBitmapPixel(bitmap, 0, 0, Color.GREEN)
        assertBitmapPixel(bitmap, 3, 3, Color.TRANSPARENT)
        bitmap.recycle()
    }

    @Test
    fun buildSceneCompositeLayers_keepsUpperLaneAboveLowerLane() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val scene = project.scenes.first()
        val lowerLane = TimelineBlock(
            name = "Lower",
            timeIndex = 0,
            laneIndex = 2,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    TestProjectFactory.solidStageLayer(project, Color.BLUE)
                )
            )
        )
        val upperLane = TimelineBlock(
            name = "Upper",
            timeIndex = 0,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    TestProjectFactory.solidStageLayer(project, Color.RED)
                )
            )
        )
        scene.blocks.clear()
        scene.blocks += listOf(lowerLane, upperLane)

        val composite = WorkspaceCompositor.buildSceneCompositeLayers(scene, frameIndex = 0, project = project)
        val slice = WorkspaceCompositor.splitSceneCompositeLayers(
            compositeLayers = composite,
            currentBlockId = upperLane.id,
            currentLayerIndex = 0
        )

        assertEquals(1, slice.layersBelowCurrent.size)
        assertEquals(lowerLane.frame.layers.first().raster, slice.layersBelowCurrent.first().raster)
        assertEquals(upperLane.frame.layers.first().raster, slice.currentLayerRaster)
        assertTrue(slice.layersAboveCurrent.isEmpty())
    }

    @Test
    fun splitSceneCompositeLayers_placesCurrentLayerBetweenOwnNeighbors() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val first = TestProjectFactory.solidStageLayer(project, Color.RED)
        val current = TestProjectFactory.solidStageLayer(project, Color.GREEN, opacity = 0.5f)
        val last = TestProjectFactory.solidStageLayer(project, Color.BLUE)
        val block = project.scenes.first().blocks.first()
        block.frame.layers.clear()
        block.frame.layers += listOf(first, current, last)

        val composite = WorkspaceCompositor.buildSceneCompositeLayers(project.scenes.first(), frameIndex = 0, project = project)
        val slice = WorkspaceCompositor.splitSceneCompositeLayers(
            compositeLayers = composite,
            currentBlockId = block.id,
            currentLayerIndex = 1
        )

        assertEquals(first.raster, slice.layersBelowCurrent.single().raster)
        assertEquals(current.raster, slice.currentLayerRaster)
        assertEquals(0.5f, slice.currentLayerOpacity, 0.001f)
        assertEquals(last.raster, slice.layersAboveCurrent.single().raster)
    }

    @Test
    fun splitSceneCompositeLayers_hidesCurrentLayerWhenItIsInvisible() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val visible = TestProjectFactory.solidStageLayer(project, Color.RED)
        val hidden = TestProjectFactory.solidStageLayer(project, Color.BLUE, isVisible = false)
        val block = project.scenes.first().blocks.first()
        block.frame.layers.clear()
        block.frame.layers += listOf(visible, hidden)

        val composite = WorkspaceCompositor.buildSceneCompositeLayers(project.scenes.first(), frameIndex = 0, project = project)
        val slice = WorkspaceCompositor.splitSceneCompositeLayers(
            compositeLayers = composite,
            currentBlockId = block.id,
            currentLayerIndex = 1
        )

        assertFalse(slice.showCurrentLayer)
        assertNull(slice.currentLayerRaster)
        assertEquals(visible.raster, slice.layersBelowCurrent.single().raster)
    }

    @Test
    fun renderSceneFrameStageBitmap_appliesMultiplyBlendMode() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val bottom = TestProjectFactory.solidStageLayer(project, Color.YELLOW)
        val top = TestProjectFactory.solidStageLayer(project, Color.MAGENTA)
        top.blendMode = LayerBlendMode.MULTIPLY
        
        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += listOf(bottom, top)

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT
        )

        assertNotNull(bitmap)
        bitmap!!
        // Multiply:
        // Yellow (255, 255, 255, 0) -> R=1, G=1, B=0
        // Magenta (255, 255, 0, 255) -> R=1, G=0, B=1
        // Multiply color: (255, 255, 0, 0) -> Color.RED
        assertBitmapPixelNear(bitmap, 0, 0, Color.RED, tolerance = 4)
        bitmap.recycle()
    }

    @Test
    fun renderSceneFrameStageBitmap_appliesScreenBlendMode() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val bottom = TestProjectFactory.solidStageLayer(project, Color.RED)
        val top = TestProjectFactory.solidStageLayer(project, Color.GREEN)
        top.blendMode = LayerBlendMode.SCREEN

        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += listOf(bottom, top)

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT
        )

        assertNotNull(bitmap)
        bitmap!!
        // Screen:
        // Red (255, 255, 0, 0)
        // Green (255, 0, 255, 0)
        // Screen color: Red + Green - Red * Green -> Yellow (255, 255, 255, 0)
        assertBitmapPixelNear(bitmap, 0, 0, Color.YELLOW, tolerance = 4)
        bitmap.recycle()
    }

    @Test
    fun renderSceneFrameStageBitmap_appliesAddBlendMode() {
        val project = TestProjectFactory.project(canvasWidth = 4, canvasHeight = 4)
        val bottom = TestProjectFactory.solidStageLayer(project, Color.rgb(100, 0, 0))
        val top = TestProjectFactory.solidStageLayer(project, Color.rgb(0, 150, 0))
        top.blendMode = LayerBlendMode.ADD

        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers += listOf(bottom, top)

        val bitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = project.scenes.first(),
            frameIndex = 0,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT
        )

        assertNotNull(bitmap)
        bitmap!!
        // Add:
        // (100, 0, 0) + (0, 150, 0) -> (100, 150, 0)
        assertBitmapPixelNear(bitmap, 0, 0, Color.rgb(100, 150, 0), tolerance = 4)
        bitmap.recycle()
    }
}
