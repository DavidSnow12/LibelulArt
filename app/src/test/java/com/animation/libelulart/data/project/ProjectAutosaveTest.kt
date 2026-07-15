package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.test.TestProjectFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class ProjectAutosaveTest {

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
        createdProjectIds.forEach { projectId ->
            repository.deleteProject(projectId)
            repository.deleteAutosaveBackup(projectId)
        }
    }

    @Test
    fun dirtyFlag_isPersistent() {
        val projectId = "test_dirty_project"
        assertFalse(repository.isProjectDirty(projectId))

        repository.setProjectDirty(projectId, true)
        assertTrue(repository.isProjectDirty(projectId))

        repository.setProjectDirty(projectId, false)
        assertFalse(repository.isProjectDirty(projectId))
    }

    @Test
    fun saveAndLoadAutosave_roundTripsCorrectly() {
        val projectId = repository.generateProjectId()
        createdProjectIds.add(projectId)

        val project = TestProjectFactory.project(
            name = "Autosave test",
            canvasColor = Color.GREEN,
            fps = 15,
            canvasWidth = 10,
            canvasHeight = 10
        )
        // Add a layer with actual bitmap content
        val layer = TestProjectFactory.solidStageLayer(project, Color.RED)
        project.scenes.first().blocks.first().frame.layers.clear()
        project.scenes.first().blocks.first().frame.layers.add(layer)

        // Verify there is no autosave backup initially
        assertFalse(repository.hasAutosaveBackup(projectId))

        // Save autosave
        val saveSuccess = repository.saveProjectAutosave(projectId, project)
        assertTrue(saveSuccess)
        assertTrue(repository.hasAutosaveBackup(projectId))

        // Load autosave
        val loaded = repository.loadProjectAutosave(projectId)
        assertNotNull(loaded)
        loaded!!

        assertEquals(project.name, loaded.name)
        assertEquals(project.fps, loaded.fps)
        assertEquals(project.canvasColor, loaded.canvasColor)
        assertEquals(project.canvasWidth, loaded.canvasWidth)
        assertEquals(project.canvasHeight, loaded.canvasHeight)
        
        val loadedLayers = loaded.scenes.first().blocks.first().frame.layers
        assertEquals(1, loadedLayers.size)
        assertEquals("Layer", loadedLayers.first().name)
    }

    @Test
    fun deleteAutosaveBackup_clearsFilesCorrectly() {
        val projectId = repository.generateProjectId()
        createdProjectIds.add(projectId)

        val project = TestProjectFactory.project(name = "Delete autosave project")
        
        assertTrue(repository.saveProjectAutosave(projectId, project))
        assertTrue(repository.hasAutosaveBackup(projectId))

        repository.deleteAutosaveBackup(projectId)
        assertFalse(repository.hasAutosaveBackup(projectId))
        assertNull(repository.loadProjectAutosave(projectId))
    }
}
