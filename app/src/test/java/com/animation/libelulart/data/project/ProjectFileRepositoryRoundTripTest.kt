package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
import com.animation.libelulart.model.AnimationClip
import com.animation.libelulart.model.BrushSettings
import com.animation.libelulart.model.BrushStrokeIntervalMode
import com.animation.libelulart.model.BrushTipAngleMode
import com.animation.libelulart.model.BrushTextureApplicationMode
import com.animation.libelulart.model.BrushTextureBlendMode
import com.animation.libelulart.model.BrushTiltResponseProfile
import com.animation.libelulart.model.ClipInstanceTransform
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.durationUnits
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
            brushSettings = BrushSettings(
                size = 11f,
                opacity = 0.62f,
                tool = DrawingTool.BRUSH,
                brushTipReference = "asset://brushes/internal/graphite_sharp_tip.png",
                paperTextureReference = "asset://brushes/internal/paper_tooth_fine.png",
                textureApplicationMode = BrushTextureApplicationMode.PER_STAMP,
                textureBlendMode = BrushTextureBlendMode.MULTIPLY,
                tipDensity = 0.57f,
                tiltResponseProfile = BrushTiltResponseProfile.GRAPHITE_SHADE,
                adjustDensityByGap = true,
                textureDensity = 0.74f,
                strokeIntervalMode = BrushStrokeIntervalMode.FIXED,
                fixedStrokeInterval = 0.049f,
                tipAngleMode = BrushTipAngleMode.STROKE_DIRECTION
            ),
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
        assertEquals("asset://brushes/internal/graphite_sharp_tip.png", loaded.brushSettings.brushTipReference)
        assertEquals("asset://brushes/internal/paper_tooth_fine.png", loaded.brushSettings.paperTextureReference)
        assertEquals(BrushTextureApplicationMode.PER_STAMP, loaded.brushSettings.textureApplicationMode)
        assertEquals(BrushTextureBlendMode.MULTIPLY, loaded.brushSettings.textureBlendMode)
        assertEquals(0.57f, loaded.brushSettings.tipDensity)
        assertEquals(BrushTiltResponseProfile.GRAPHITE_SHADE, loaded.brushSettings.tiltResponseProfile)
        assertTrue(loaded.brushSettings.adjustDensityByGap)
        assertEquals(0.74f, loaded.brushSettings.textureDensity)
        assertEquals(BrushStrokeIntervalMode.FIXED, loaded.brushSettings.strokeIntervalMode)
        assertEquals(0.049f, loaded.brushSettings.fixedStrokeInterval)
        assertEquals(BrushTipAngleMode.STROKE_DIRECTION, loaded.brushSettings.tipAngleMode)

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
    fun saveAndLoad_roundTripsEmbeddedClipAndInstanceTransform() {
        val project = TestProjectFactory.project(
            name = "Clip Round Trip",
            canvasColor = Color.WHITE,
            fps = 12,
            canvasWidth = 4,
            canvasHeight = 4
        )
        val innerA = TimelineBlock(
            name = "Inner A",
            timeIndex = 1,
            laneIndex = 2,
            zOrder = 2,
            frame = Frame(
                durationMultiplier = 2f,
                layers = mutableListOf(
                    TestProjectFactory.solidStageLayer(project, Color.RED)
                )
            )
        )
        val innerB = TimelineBlock(
            name = "Inner B",
            timeIndex = 3,
            laneIndex = 3,
            zOrder = 3,
            frame = Frame(
                durationMultiplier = 1f,
                layers = mutableListOf(
                    TestProjectFactory.solidStageLayer(project, Color.BLUE)
                )
            )
        )
        val hostBlock = TimelineBlock(
            name = "Clip 1",
            timeIndex = 5,
            laneIndex = 1,
            zOrder = 1,
            frame = Frame(durationMultiplier = 1f),
            clip = AnimationClip(
                name = "Clip 1",
                blocks = mutableListOf(innerA, innerB)
            ),
            clipDurationUnitsOverride = 7,
            instanceTransform = ClipInstanceTransform(
                translationX = 8f,
                translationY = -4f,
                scaleX = 1.2f,
                scaleY = 0.9f,
                rotationDegrees = 12f
            )
        )
        project.scenes.clear()
        project.scenes += TestProjectFactory.scene(
            name = "Main",
            blocks = mutableListOf(hostBlock)
        )
        project.activeSceneId = project.scenes.first().id

        val projectId = repository.generateProjectId()
        createdProjectIds += projectId

        assertTrue(repository.saveProject(projectId, project))
        val loaded = repository.loadProject(projectId)

        assertNotNull(loaded)
        loaded!!
        val loadedHost = loaded.scenes.first().blocks.first()
        assertNotNull(loadedHost.clip)
        assertEquals("Clip 1", loadedHost.clip!!.name)
        assertEquals(2, loadedHost.clip!!.blocks.size)
        assertEquals(7, loadedHost.clipDurationUnitsOverride)
        assertEquals(7, loadedHost.durationUnits())
        assertEquals(0.9f, loadedHost.instanceTransform.scaleY)
        assertEquals(12f, loadedHost.instanceTransform.rotationDegrees)
        assertEquals(4, loadedHost.clip!!.blocks.maxOf { it.timeIndex + it.durationUnits() })
    }
}
