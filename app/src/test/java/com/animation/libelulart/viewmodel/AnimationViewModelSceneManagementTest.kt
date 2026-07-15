package com.animation.libelulart.viewmodel

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.TimelineBlock
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
class AnimationViewModelSceneManagementTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel
    private lateinit var introBlockA: TimelineBlock
    private lateinit var introBlockB: TimelineBlock
    private lateinit var outroBlockA: TimelineBlock
    private lateinit var outroBlockB: TimelineBlock
    private var introSceneId: Long = 0L
    private var outroSceneId: Long = 0L

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Scenes QA",
            fps = 10,
            projectWidth = 6,
            projectHeight = 4
        )

        val introScene = requireNotNull(viewModel.getCurrentScene())
        introSceneId = introScene.id
        introScene.blocks.clear()
        introBlockA = TimelineBlock(
            name = "Intro A",
            timeIndex = 0,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    Layer(name = "Intro Ink"),
                    Layer(name = "Intro Color")
                )
            )
        )
        introBlockB = TimelineBlock(
            name = "Intro B",
            timeIndex = 1,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    Layer(name = "Intro Tail")
                )
            )
        )
        introScene.blocks += listOf(introBlockA, introBlockB)
        viewModel.selectBlock(introBlockA.id)

        viewModel.createScene("Outro")
        val outroScene = requireNotNull(viewModel.getCurrentScene())
        outroSceneId = outroScene.id
        outroScene.blocks.clear()
        outroBlockA = TimelineBlock(
            name = "Outro A",
            timeIndex = 3,
            laneIndex = 1,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    Layer(name = "Outro Ink"),
                    Layer(name = "Outro Shade"),
                    Layer(name = "Outro FX")
                )
            )
        )
        outroBlockB = TimelineBlock(
            name = "Outro B",
            timeIndex = 5,
            laneIndex = 0,
            zOrder = 0,
            frame = Frame(
                layers = mutableListOf(
                    Layer(name = "Outro Tail")
                )
            )
        )
        outroScene.blocks += listOf(outroBlockA, outroBlockB)
        viewModel.selectScene(introSceneId)
    }

    @After
    fun tearDown() {
        viewModel.availableProjects.forEach { viewModel.deleteProjectById(it.id) }
    }

    @Test
    fun switchingScene_updatesTimelineLayersAndStopsPlayback() {
        viewModel.togglePlayback()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(180))
        assertTrue(viewModel.isPlaying)

        viewModel.selectScene(outroSceneId)

        assertFalse(viewModel.isPlaying)
        assertEquals(outroSceneId, viewModel.currentSceneId)
        assertEquals("Outro", viewModel.getCurrentSceneName())
        assertEquals(outroBlockA.id, requireNotNull(viewModel.getCurrentBlock()).id)
        assertEquals(3, viewModel.currentFrameIndex)
        assertEquals(0, viewModel.currentLayerIndex)
        assertEquals(3, viewModel.getLayerCount())
        assertEquals(6, viewModel.getFrameCount())
        assertEquals(
            setOf(outroBlockA.id, outroBlockB.id),
            viewModel.getTimelineRenderPlacements().map { it.blockId }.toSet()
        )

        viewModel.selectScene(introSceneId)
        assertEquals(introSceneId, viewModel.currentSceneId)
        assertEquals(introBlockA.id, requireNotNull(viewModel.getCurrentBlock()).id)
        assertEquals(0, viewModel.currentFrameIndex)
        assertEquals(2, viewModel.getLayerCount())
        assertEquals(
            setOf(introBlockA.id, introBlockB.id),
            viewModel.getTimelineRenderPlacements().map { it.blockId }.toSet()
        )
    }

    @Test
    fun sceneCrud_keepsAtLeastOneSceneAndFallsBackSafely() {
        viewModel.renameScene(introSceneId, "Intro Final")
        assertEquals("Intro Final", viewModel.getScenes().first { it.id == introSceneId }.name)

        viewModel.duplicateScene(introSceneId)
        val duplicatedScene = requireNotNull(viewModel.getCurrentScene())
        assertNotEquals(introSceneId, duplicatedScene.id)
        assertEquals("Intro Final Copy", duplicatedScene.name)
        assertEquals(3, viewModel.getSceneCount())

        assertTrue(viewModel.deleteScene(duplicatedScene.id))
        assertEquals(2, viewModel.getSceneCount())
        assertEquals(outroSceneId, viewModel.currentSceneId)

        assertTrue(viewModel.deleteScene(outroSceneId))
        assertEquals(1, viewModel.getSceneCount())
        assertEquals(introSceneId, viewModel.currentSceneId)

        assertFalse(viewModel.deleteScene(introSceneId))
        assertEquals(1, viewModel.getSceneCount())
        assertEquals(introSceneId, viewModel.currentSceneId)
    }

    @Test
    fun currentSceneExportCount_tracksResolvedActiveScene() {
        assertEquals(2, viewModel.getExportFrameCount(ExportSceneScope.CURRENT_SCENE))
        assertEquals(8, viewModel.getExportFrameCount(ExportSceneScope.ALL_SCENES))

        viewModel.selectScene(outroSceneId)

        assertEquals(outroSceneId, viewModel.currentSceneId)
        assertEquals(6, viewModel.getExportFrameCount(ExportSceneScope.CURRENT_SCENE))
        assertEquals(8, viewModel.getExportFrameCount(ExportSceneScope.ALL_SCENES))
    }

    @Test
    fun moveScene_reordersScenesAndAutosaves() {
        val initialScenes = viewModel.getScenes()
        assertEquals(2, initialScenes.size)
        assertEquals(introSceneId, initialScenes[0].id)
        assertEquals(outroSceneId, initialScenes[1].id)

        // Move scene 0 (intro) to position 1
        viewModel.moveScene(0, 1)

        val updatedScenes = viewModel.getScenes()
        assertEquals(2, updatedScenes.size)
        assertEquals(outroSceneId, updatedScenes[0].id)
        assertEquals(introSceneId, updatedScenes[1].id)

        // Move back
        viewModel.moveScene(1, 0)
        val revertedScenes = viewModel.getScenes()
        assertEquals(introSceneId, revertedScenes[0].id)
        assertEquals(outroSceneId, revertedScenes[1].id)
    }
}
