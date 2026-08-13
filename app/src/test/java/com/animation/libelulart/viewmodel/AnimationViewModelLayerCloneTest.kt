package com.animation.libelulart.viewmodel

import android.app.Application
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class AnimationViewModelLayerCloneTest {

    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        viewModel = AnimationViewModel(ApplicationProvider.getApplicationContext<Application>())
        viewModel.createNewProject(
            name = "Clone QA",
            fps = 8,
            projectWidth = 8,
            projectHeight = 8
        )
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun deleteCurrentLayer_withStaleIndex_doesNotCrash() {
        viewModel.addLayer()
        viewModel.selectLayer(1)
        val frame = requireNotNull(viewModel.getCurrentFrame())
        assertTrue(frame.layers.size >= 2)
        frame.layers.removeAt(1)
        viewModel.deleteCurrentLayer()
        assertTrue(frame.layers.isNotEmpty())
    }

    @Test
    fun mergeCurrentLayerDown_withStaleIndex_doesNotCrash() {
        viewModel.addLayer()
        viewModel.selectLayer(1)
        val frame = requireNotNull(viewModel.getCurrentFrame())
        frame.layers.removeAt(1)
        viewModel.mergeCurrentLayerDown()
        assertTrue(frame.layers.isNotEmpty())
    }

    @Test
    fun duplicateCurrentLayer_afterReload_doesNotShareTiles() {
        val project = viewModel.project
        val painted = TestProjectFactory.solidStageLayer(project, Color.RED)
        painted.isAlphaLocked = true
        val frame = viewModel.getCurrentFrame() ?: error("no frame")
        frame.layers.clear()
        frame.layers.add(painted)
        viewModel.selectLayer(0)
        assertTrue(viewModel.saveProjectNow())
        val projectId = viewModel.currentProjectId

        val reloaded = AnimationViewModel(ApplicationProvider.getApplicationContext())
        assertTrue(reloaded.loadProject(projectId))
        reloaded.selectLayer(0)
        reloaded.duplicateCurrentLayer()

        val original = reloaded.getCurrentLayers()[0]
        val copy = reloaded.getCurrentLayers()[1]
        assertTrue(copy.isAlphaLocked)
        assertNotEquals(original.id, copy.id)
        assertTrue(original.sourceRef == null || original.sourceRef !== copy.sourceRef)
        assertTrue(copy.raster != null || copy.sourceRef == null)

        WorkspaceCompositor.ensureLayerRaster(original, reloaded.project)
        val stage = WorkspaceCompositor.stageRect(reloaded.project)
        original.raster?.drawBitmapAt(
            android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.BLUE)
            },
            stage.left.toFloat(),
            stage.top.toFloat()
        )
        original.sourceRef = null
        assertTrue(reloaded.saveProjectNow())

        val verify = AnimationViewModel(ApplicationProvider.getApplicationContext())
        assertTrue(verify.loadProject(projectId))
        val copyAfter = verify.getCurrentLayers()[1]
        val copyBmp = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = verify.getCurrentScene()!!,
            frameIndex = 0,
            project = verify.project,
            backgroundColor = Color.WHITE
        )
        // Composite includes both layers: original blue + copy red. Copy must still exist.
        WorkspaceCompositor.ensureLayerRaster(copyAfter, verify.project)
        val copySnap = copyAfter.raster!!.snapshot(stage)
        assertEquals(Color.RED, copySnap.getPixel(0, 0))
        copySnap.recycle()
        copyBmp?.recycle()
    }
}
