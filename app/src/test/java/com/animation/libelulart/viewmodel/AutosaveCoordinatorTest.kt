package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests for the AutosaveCoordinator extraction.
 *
 * These tests validate that the autosave / recovery flows still work correctly
 * after the extraction from AnimationViewModel into AutosaveCoordinator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AutosaveCoordinatorTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
    }

    @Test
    fun exitProjectCleanly_savesAndClearsDirtyFlag() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Autosave QA", fps = 12, projectWidth = 6, projectHeight = 4)
        val projectId = viewModel.currentProjectId

        // Drawing something to mark dirty state
        viewModel.addFrame()
        viewModel.requestAutosave()

        // Exit cleanly
        viewModel.exitProjectCleanly()

        // Re-open: should NOT show restore dialog because exit was clean
        val reloaded = AnimationViewModel(application)
        assertTrue(reloaded.loadProject(projectId))
        assertNull(reloaded.pendingRestoreProjectInfo)
    }

    @Test
    fun saveProjectNow_afterExtractionStillWorksCorrectly() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Save QA", fps = 10, projectWidth = 8, projectHeight = 6)

        viewModel.addFrame()
        viewModel.addFrame()

        assertTrue(viewModel.saveProjectNow())
        val projectId = viewModel.currentProjectId

        val reader = AnimationViewModel(application)
        assertTrue(reader.loadProject(projectId))
        assertEquals("Save QA", reader.project.name)
        assertEquals(10, reader.project.fps)
        assertTrue(reader.getFrameCount() >= 1)
    }

    @Test
    fun pendingRestoreProjectInfo_delegatesToCoordinator() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Delegate QA", fps = 8, projectWidth = 4, projectHeight = 4)

        // Initially no pending restore
        assertNull(viewModel.pendingRestoreProjectInfo)
    }

    @Test
    fun discardProjectAutosave_clearsRestore() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Discard QA", fps = 8, projectWidth = 4, projectHeight = 4)
        val projectId = viewModel.currentProjectId

        viewModel.discardProjectAutosave(projectId)

        assertNull(viewModel.pendingRestoreProjectInfo)
    }

    @Test
    fun saveAndReload_preservesProjectState() {
        val writer = AnimationViewModel(application)
        writer.createNewProject(
            name = "Coordinator Persistence QA",
            fps = 12,
            projectWidth = 6,
            projectHeight = 4,
            canvasColor = 0xFF334455.toInt()
        )
        writer.addFrame()
        writer.addLayer()

        assertTrue(writer.saveProjectNow())
        val projectId = writer.currentProjectId

        val reader = AnimationViewModel(application)
        assertTrue(reader.loadProject(projectId))
        assertEquals("Coordinator Persistence QA", reader.project.name)
        assertEquals(12, reader.project.fps)
        assertEquals(0xFF334455.toInt(), reader.project.canvasColor)
        assertEquals(2, reader.getFrameCount())
    }

    @Test
    fun requestAutosave_doesNotCrash() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Autosave Trigger QA", fps = 8, projectWidth = 4, projectHeight = 4)
        // Just verify calling requestAutosave (which delegates to coordinator) doesn't throw
        viewModel.requestAutosave()
        viewModel.requestAutosave()
        viewModel.requestAutosave()
    }

    @Test
    fun createNewProject_afterExtractionStillWorks() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "New Project QA", fps = 15, projectWidth = 10, projectHeight = 8)

        assertEquals("New Project QA", viewModel.project.name)
        assertEquals(15, viewModel.project.fps)
        assertTrue(viewModel.currentProjectId.isNotBlank())
    }
}
