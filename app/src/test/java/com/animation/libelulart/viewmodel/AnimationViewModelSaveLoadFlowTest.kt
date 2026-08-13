package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.data.project.ProjectFileRepository
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import java.io.File
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelSaveLoadFlowTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
    }

    @Test
    fun saveAndReload_preservesActiveSceneAndProjectSettings() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(
            name = "Persistence QA",
            fps = 12,
            projectWidth = 6,
            projectHeight = 4,
            canvasColor = 0xFF223344.toInt()
        )
        writer.createScene("Outro")
        val outroId = requireNotNull(writer.currentSceneId)
        writer.updateCurrentProjectSettings(
            name = "Persistence Final",
            fps = 14,
            canvasColor = 0xFF445566.toInt()
        )

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId

        val reader = AnimationViewModel(application)

        assertEquals(projectId, reader.currentProjectId)
        assertTrue(reader.loadProject(projectId))
        assertEquals("Persistence Final", reader.project.name)
        assertEquals(14, reader.project.fps)
        assertEquals(0xFF445566.toInt(), reader.project.canvasColor)
        assertEquals(outroId, reader.currentSceneId)
        assertEquals("Outro", reader.getCurrentSceneName())
    }

    @Test
    fun loadLegacyProject_opensMigratedSceneThroughViewModelWithSafeFallbackSelection() {
        val repository = ProjectFileRepository(application)
        val projectId = repository.generateProjectId()
        val projectDir = File(application.filesDir, "projects/$projectId").apply { mkdirs() }
        val jsonText = checkNotNull(javaClass.classLoader?.getResource("fixtures/project_legacy_layers.json")) {
            "Missing legacy fixture"
        }.readText()
        File(projectDir, "project.json").writeText(jsonText)

        val viewModel = AnimationViewModel(application)

        assertTrue(viewModel.loadProject(projectId))
        assertEquals(projectId, viewModel.currentProjectId)
        assertEquals(1, viewModel.getSceneCount())
        assertEquals("Legacy Scene", viewModel.getCurrentSceneName())
        assertEquals(requireNotNull(viewModel.getCurrentScene()).id, viewModel.currentSceneId)
        assertEquals(0, viewModel.currentFrameIndex)
        assertEquals(3, viewModel.getFrameCount())
        assertTrue(viewModel.getLayerCount() >= 1)
    }

    @Test
    fun saveAndReload_preservesTimelineBlocksWithoutCloningFrames() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(name = "Timeline Persistence QA", fps = 12, projectWidth = 6, projectHeight = 4)
        val scene = requireNotNull(writer.getCurrentScene())
        scene.blocks.clear()
        scene.blocks += listOf(
            TimelineBlock(
                name = "Lead",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 2f)
            ),
            TimelineBlock(
                name = "Gap",
                timeIndex = 4,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            ),
            TimelineBlock(
                name = "Other Lane",
                timeIndex = 2,
                laneIndex = 1,
                zOrder = 1,
                frame = Frame(durationMultiplier = 3f)
            )
        )
        val expectedBlocks = writer.getBlocks()
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
            .map { block ->
                listOf(
                    block.id.toString(),
                    block.name,
                    block.timeIndex.toString(),
                    block.laneIndex.toString(),
                    writer.getBlockDurationUnits(block.id).toString()
                )
            }

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId

        val reader = AnimationViewModel(application)

        assertTrue(reader.loadProject(projectId))
        val actualBlocks = reader.getBlocks()
            .sortedWith(compareBy<TimelineBlock> { it.timeIndex }.thenBy { it.laneIndex }.thenBy { it.id })
            .map { block ->
                listOf(
                    block.id.toString(),
                    block.name,
                    block.timeIndex.toString(),
                    block.laneIndex.toString(),
                    reader.getBlockDurationUnits(block.id).toString()
                )
            }

        assertEquals(expectedBlocks, actualBlocks)
    }

    @Test
    fun loadProject_withMissingActiveSceneId_fallsBackToFirstSceneAndResyncsSelection() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(name = "Fallback Scene QA", fps = 12, projectWidth = 6, projectHeight = 4)
        val introId = requireNotNull(writer.getCurrentScene()).id
        writer.createScene("Outro")
        assertEquals("Outro", writer.getCurrentSceneName())

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId
        val projectJson = File(application.filesDir, "projects/$projectId/project.json")
        val mutated = JSONObject(projectJson.readText()).apply {
            put("activeSceneId", Long.MAX_VALUE)
        }
        projectJson.writeText(mutated.toString())

        val reader = AnimationViewModel(application)

        assertTrue(reader.loadProject(projectId))
        assertEquals(introId, reader.currentSceneId)
        assertEquals("Scene 1", reader.getCurrentSceneName())
        assertEquals(introId, requireNotNull(reader.getCurrentScene()).id)
        assertEquals(0, reader.currentFrameIndex)
        assertEquals(0, reader.currentLayerIndex)
        assertEquals(
            requireNotNull(reader.getCurrentScene()).blocks.minBy { it.timeIndex }.id,
            reader.currentBlockId
        )
    }

    @Test
    fun frameSelection_restoresActiveLayerPerFrameAndPersistsAcrossReload() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(name = "Layer Memory QA", fps = 12, projectWidth = 6, projectHeight = 4)

        writer.addLayer()
        writer.addLayer()
        assertEquals(3, writer.getLayerCount())

        writer.selectLayer(2)
        val firstFrameLayerId = requireNotNull(writer.getCurrentFrame()).layers[2].id

        writer.addFrame()
        assertEquals(1, writer.currentFrameIndex)
        assertEquals(0, writer.currentLayerIndex)

        writer.selectLayer(0)
        val secondFrame = requireNotNull(writer.getCurrentFrame())
        val secondFrameLayerId = secondFrame.layers[0].id
        assertEquals(secondFrameLayerId, secondFrame.activeLayerId)

        writer.selectFrame(0)
        assertEquals(2, writer.currentLayerIndex)
        assertEquals(firstFrameLayerId, requireNotNull(writer.getCurrentFrame()).activeLayerId)
        assertEquals("L3", writer.getRememberedLayerLabelForBlock(requireNotNull(writer.currentBlockId)))

        writer.selectFrame(1)
        assertEquals(0, writer.currentLayerIndex)
        assertEquals(secondFrameLayerId, requireNotNull(writer.getCurrentFrame()).activeLayerId)
        assertEquals("L1", writer.getRememberedLayerLabelForBlock(requireNotNull(writer.currentBlockId)))

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId

        val reader = AnimationViewModel(application)
        assertEquals(projectId, reader.currentProjectId)
        assertTrue(reader.loadProject(projectId))

        reader.selectFrame(0)
        assertEquals(2, reader.currentLayerIndex)
        assertEquals(
            reader.getCurrentFrame()?.layers?.get(2)?.id,
            reader.getCurrentFrame()?.activeLayerId
        )
        assertEquals("L3", reader.getRememberedLayerLabelForBlock(requireNotNull(reader.currentBlockId)))

        reader.selectFrame(1)
        assertEquals(0, reader.currentLayerIndex)
        assertEquals(
            reader.getCurrentFrame()?.layers?.get(0)?.id,
            reader.getCurrentFrame()?.activeLayerId
        )
        assertEquals("L1", reader.getRememberedLayerLabelForBlock(requireNotNull(reader.currentBlockId)))
    }

    @Test
    fun addFrame_startsWithSingleIndependentLayerAndDoesNotInheritVisibilityOrOpacity() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(name = "Independent Layers QA", fps = 12, projectWidth = 6, projectHeight = 4)

        writer.addLayer()
        writer.addLayer()
        writer.selectLayer(1)
        writer.toggleLayerVisibility(1)
        writer.setLayerOpacity(1, 0.34f)
        assertEquals(3, writer.getLayerCount())

        writer.addFrame()

        assertEquals(1, writer.currentFrameIndex)
        assertEquals(1, writer.getLayerCount())
        assertEquals(0, writer.currentLayerIndex)
        assertTrue(writer.getCurrentLayers().single().isVisible)
        assertEquals(1f, writer.getCurrentLayers().single().opacity)

        writer.selectFrame(0)
        assertEquals(3, writer.getLayerCount())
        assertEquals(false, writer.getCurrentLayers()[1].isVisible)
        assertEquals(0.34f, writer.getCurrentLayers()[1].opacity)

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId
        val reader = AnimationViewModel(application)
        assertEquals(projectId, reader.currentProjectId)
        assertTrue(reader.loadProject(projectId))

        reader.selectFrame(1)
        assertEquals(1, reader.getLayerCount())
        assertTrue(reader.getCurrentLayers().single().isVisible)
        assertEquals(1f, reader.getCurrentLayers().single().opacity)

        reader.selectFrame(0)
        assertEquals(3, reader.getLayerCount())
        assertEquals(false, reader.getCurrentLayers()[1].isVisible)
        assertEquals(0.34f, reader.getCurrentLayers()[1].opacity)
    }
}
