package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProjectFileRepositoryRoundTripTest {

    private lateinit var context: Context
    private lateinit var repository: ProjectFileRepository
    private val createdProjectIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repository = ProjectFileRepository(context)
    }

    @After
    fun tearDown() {
        createdProjectIds.forEach(repository::deleteProject)
    }

    @Test
    fun saveAndLoad_roundTripsScenesLayersAndProjectSettings() {
        val introProject = TestProjectFactory.project(
            name = "Round Trip",
            canvasColor = Color.WHITE,
            fps = 12,
            canvasWidth = 4,
            canvasHeight = 4
        )
        val introScene = TestProjectFactory.scene(
            name = "Intro",
            blocks = mutableListOf(
                TestProjectFactory.block(
                    name = "Ink Block",
                    timeIndex = 0,
                    laneIndex = 0,
                    frame = TestProjectFactory.frame(
                        durationMs = 90,
                        durationMultiplier = 2f,
                        layers = mutableListOf(
                            TestProjectFactory.solidStageLayer(introProject, Color.RED, rect = android.graphics.Rect(0, 0, 2, 2))
                                .apply { name = "Ink"; opacity = 1f },
                            TestProjectFactory.solidStageLayer(introProject, Color.BLUE, rect = android.graphics.Rect(2, 0, 4, 2))
                                .apply { name = "Highlights"; opacity = 0.5f; isVisible = true }
                        )
                    )
                )
            )
        )
        val outroScene = TestProjectFactory.scene(
            name = "Outro",
            blocks = mutableListOf(
                TestProjectFactory.block(
                    name = "Outro Block",
                    timeIndex = 1,
                    laneIndex = 1,
                    frame = TestProjectFactory.frame(
                        durationMs = 110,
                        durationMultiplier = 1f,
                        layers = mutableListOf(
                            TestProjectFactory.solidStageLayer(introProject, Color.GREEN).apply {
                                name = "Final"
                                opacity = 0.75f
                                isLocked = true
                            }
                        )
                    )
                )
            )
        )
        val project = introProject.copy(
            scenes = mutableListOf(introScene, outroScene),
            activeSceneId = outroScene.id,
            brushSettings = BrushSettings(size = 11f, opacity = 0.62f, tool = DrawingTool.BRUSH),
            penToolSettings = BrushSettings(size = 4f, opacity = 0.91f, tool = DrawingTool.PEN),
            brushToolSettings = BrushSettings(size = 19f, opacity = 0.47f, tool = DrawingTool.BRUSH),
            eraserToolSettings = BrushSettings(size = 31f, opacity = 1f, tool = DrawingTool.ERASER)
        )
        introScene.blocks[0].frame.activeLayerId = introScene.blocks[0].frame.layers[1].id

        val projectId = repository.generateProjectId()
        createdProjectIds += projectId

        assertTrue(repository.saveProject(projectId, project))

        val loaded = repository.loadProject(projectId)

        assertNotNull(loaded)
        loaded!!
        assertEquals(project.name, loaded.name)
        assertEquals(project.fps, loaded.fps)
        assertEquals(project.canvasColor, loaded.canvasColor)
        assertEquals(project.canvasWidth, loaded.canvasWidth)
        assertEquals(project.canvasHeight, loaded.canvasHeight)
        assertEquals(project.activeSceneId, loaded.activeSceneId)
        assertEquals(2, loaded.scenes.size)
        assertEquals("Intro", loaded.scenes[0].name)
        assertEquals("Outro", loaded.scenes[1].name)
        assertEquals(2f, loaded.scenes[0].blocks[0].frame.durationMultiplier)
        assertEquals(2, loaded.scenes[0].blocks[0].frame.layers.size)
        assertEquals("Highlights", loaded.scenes[0].blocks[0].frame.layers[1].name)
        assertEquals(0.5f, loaded.scenes[0].blocks[0].frame.layers[1].opacity)
        assertEquals(
            loaded.scenes[0].blocks[0].frame.layers[1].id,
            loaded.scenes[0].blocks[0].frame.activeLayerId
        )
        assertTrue(loaded.scenes[1].blocks[0].frame.layers[0].isLocked)
        assertNull(loaded.scenes[0].blocks[0].frame.layers[0].bitmap)
        assertNull(loaded.scenes[0].blocks[0].frame.layers[0].raster)
        assertNotNull(loaded.scenes[0].blocks[0].frame.layers[0].sourceRef)
        assertEquals(4f, loaded.penToolSettings.size)
        assertEquals(0.91f, loaded.penToolSettings.opacity)
        assertEquals(DrawingTool.PEN, loaded.penToolSettings.tool)
        assertEquals(19f, loaded.brushToolSettings.size)
        assertEquals(0.47f, loaded.brushToolSettings.opacity)
        assertEquals(DrawingTool.BRUSH, loaded.brushToolSettings.tool)
        assertEquals(31f, loaded.eraserToolSettings.size)
        assertEquals(1f, loaded.eraserToolSettings.opacity)
        assertEquals(DrawingTool.ERASER, loaded.eraserToolSettings.tool)
        assertEquals(11f, loaded.brushSettings.size)
        assertEquals(DrawingTool.BRUSH, loaded.brushSettings.tool)

        val loadedIntroBitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = loaded.scenes[0],
            frameIndex = 0,
            project = loaded,
            backgroundColor = Color.WHITE
        )

        assertNotNull(loadedIntroBitmap)
        loadedIntroBitmap!!
        assertEquals(Color.RED, loadedIntroBitmap.getPixel(0, 0))
        assertTrue(Color.blue(loadedIntroBitmap.getPixel(3, 0)) > 0)
        loadedIntroBitmap.recycle()
    }

    @Test
    fun loadAndList_coerceZeroFpsToOne() {
        val project = TestProjectFactory.project(
            name = "Zero FPS",
            fps = 8,
            canvasWidth = 4,
            canvasHeight = 4
        )
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        assertTrue(repository.saveProject(projectId, project))
        val jsonFile = File(context.filesDir, "projects/$projectId/project.json")
        jsonFile.writeText(jsonFile.readText().replace("\"fps\":8", "\"fps\":0"))

        val loaded = repository.loadProject(projectId)
        assertNotNull(loaded)
        assertEquals(1, loaded!!.fps)
        val summary = repository.listProjects().first { it.id == projectId }
        assertEquals(1, summary.fps)
    }

    @Test
    fun loadProject_fallsBackToBakWhenLiveManifestIsMissing() {
        val project = TestProjectFactory.project(
            name = "Bak Recovery",
            canvasWidth = 4,
            canvasHeight = 4
        )
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        assertTrue(repository.saveProject(projectId, project))

        val projectDir = File(context.filesDir, "projects/$projectId")
        val live = File(projectDir, "project.json")
        val bak = File(projectDir, "project.json.bak")
        assertTrue(live.exists())
        live.copyTo(bak, overwrite = true)
        assertTrue(live.delete())

        val listed = repository.listProjects().firstOrNull { it.id == projectId }
        assertNotNull(listed)
        assertEquals("Bak Recovery", listed!!.name)

        val loaded = repository.loadProject(projectId)
        assertNotNull(loaded)
        assertEquals("Bak Recovery", loaded!!.name)
    }

    @Test
    fun loadProject_fallsBackToBakWhenLiveManifestIsCorrupt() {
        val project = TestProjectFactory.project(
            name = "Corrupt Live",
            canvasWidth = 4,
            canvasHeight = 4
        )
        val projectId = repository.generateProjectId()
        createdProjectIds += projectId
        assertTrue(repository.saveProject(projectId, project))
        assertTrue(repository.saveProject(projectId, project))

        val projectDir = File(context.filesDir, "projects/$projectId")
        val live = File(projectDir, "project.json")
        assertTrue(File(projectDir, "project.json.bak").exists())
        live.writeText("{not-json")

        val loaded = repository.loadProject(projectId)
        assertNotNull(loaded)
        assertEquals("Corrupt Live", loaded!!.name)
    }
}
