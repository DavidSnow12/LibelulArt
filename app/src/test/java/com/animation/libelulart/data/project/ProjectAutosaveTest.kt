package com.animation.libelulart.data.project

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.export.WorkspaceCompositor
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
    fun hasAutosaveBackup_ignoresHistoryOnlySnapshots() {
        val projectId = repository.generateProjectId()
        createdProjectIds.add(projectId)
        val project = TestProjectFactory.project(name = "History only", canvasWidth = 8, canvasHeight = 8)
        assertTrue(repository.saveProject(projectId, project))
        assertTrue(repository.saveProjectAutosave(projectId, project))
        assertTrue(repository.hasAutosaveBackup(projectId))
        File(context.filesDir, "projects/$projectId/project_autosave.json").delete()
        assertFalse(
            "history slots must not count as a crash autosave",
            repository.hasAutosaveBackup(projectId)
        )
    }

    @Test
    fun editorSessionLock_survivesDirtyFlagAlone() {
        val projectId = "session_lock_project"
        repository.setEditorSessionOpen(projectId, true)
        assertTrue(repository.isEditorSessionOpen(projectId))
        repository.setProjectDirty(projectId, true)
        repository.setEditorSessionOpen(projectId, false)
        assertFalse(repository.isEditorSessionOpen(projectId))
        assertTrue(repository.isProjectDirty(projectId))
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
    fun restoreAutosave_thenDeleteBackup_keepsPaintedPixels() {
        val projectId = repository.generateProjectId()
        createdProjectIds.add(projectId)

        val primary = TestProjectFactory.project(
            name = "Primary empty",
            canvasWidth = 8,
            canvasHeight = 8,
            canvasColor = Color.WHITE
        )
        assertTrue(repository.saveProject(projectId, primary))

        val autosave = TestProjectFactory.project(
            name = "Autosave painted",
            canvasWidth = 8,
            canvasHeight = 8,
            canvasColor = Color.WHITE
        )
        val painted = TestProjectFactory.solidStageLayer(autosave, Color.RED)
        autosave.scenes.first().blocks.first().frame.layers.clear()
        autosave.scenes.first().blocks.first().frame.layers.add(painted)
        assertTrue(repository.saveProjectAutosave(projectId, autosave))

        val restored = repository.loadProjectAutosave(projectId)
        assertNotNull(restored)
        restored!!

        assertTrue(repository.saveProject(projectId, restored))
        repository.deleteAutosaveBackup(projectId)

        val reloaded = repository.loadProject(projectId)
        assertNotNull(reloaded)
        reloaded!!
        val frameBitmap = WorkspaceCompositor.renderSceneFrameStageBitmap(
            scene = reloaded.scenes.first(),
            frameIndex = 0,
            project = reloaded,
            backgroundColor = Color.WHITE
        )
        assertNotNull(frameBitmap)
        assertEquals(Color.RED, frameBitmap!!.getPixel(0, 0))
        frameBitmap.recycle()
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
