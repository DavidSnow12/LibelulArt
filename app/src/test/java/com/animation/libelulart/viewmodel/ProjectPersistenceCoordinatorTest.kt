package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Regression tests for ProjectPersistenceCoordinator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProjectPersistenceCoordinatorTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
    }

    @Test
    fun testProjectSettingsAndPersistenceLifecycle() {
        val viewModel = AnimationViewModel(application)
        
        // 1. Create a project
        viewModel.createNewProject(
            name = "Initial Name",
            fps = 12,
            projectWidth = 1920,
            projectHeight = 1080,
            canvasColor = 0xFF112233.toInt()
        )
        val projectId = viewModel.currentProjectId
        assertTrue(projectId.isNotBlank())
        assertEquals("Initial Name", viewModel.project.name)
        assertEquals(12, viewModel.project.fps)
        assertEquals(0xFF112233.toInt(), viewModel.project.canvasColor)

        // 2. Rename project
        viewModel.renameProject("Renamed Project")
        assertEquals("Renamed Project", viewModel.project.name)

        // 3. Update canvas color
        viewModel.updateCurrentProjectCanvasColor(0xFF445566.toInt())
        assertEquals(0xFF445566.toInt(), viewModel.project.canvasColor)

        // 4. Update settings
        viewModel.updateCurrentProjectSettings(
            name = "Settings Updated",
            fps = 24,
            canvasColor = 0xFF778899.toInt()
        )
        assertEquals("Settings Updated", viewModel.project.name)
        assertEquals(24, viewModel.project.fps)
        assertEquals(0xFF778899.toInt(), viewModel.project.canvasColor)

        // 5. Update settings by ID
        viewModel.updateProjectSettingsById(
            projectId = projectId,
            name = "Updated by ID",
            fps = 30,
            canvasColor = 0xFFAABBCC.toInt()
        )
        assertEquals("Updated by ID", viewModel.project.name)
        assertEquals(30, viewModel.project.fps)
        assertEquals(0xFFAABBCC.toInt(), viewModel.project.canvasColor)

        // 6. Update FPS by ID
        viewModel.updateProjectFpsById(projectId, 15)
        assertEquals(15, viewModel.project.fps)

        // 7. Save and reload
        assertTrue(viewModel.saveProjectNow())
        
        val newViewModel = AnimationViewModel(application)
        assertTrue(newViewModel.loadProject(projectId))
        assertEquals("Updated by ID", newViewModel.project.name)
        assertEquals(15, newViewModel.project.fps)
        assertEquals(0xFFAABBCC.toInt(), newViewModel.project.canvasColor)

        // 8. Delete project
        assertTrue(newViewModel.deleteProjectById(projectId))
    }

    @Test
    fun testAutosaveMarkDirtyAndExit() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Autosave Dirty Test")
        val projectId = viewModel.currentProjectId

        // Verify requestAutosave doesn't fail
        viewModel.requestAutosave()
        viewModel.exitProjectCleanly()
    }
}
