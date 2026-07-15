package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.Scene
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
 * Regression tests for SceneCoordinator.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SceneCoordinatorTest {

    private val application: Application = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        val cleanup = AnimationViewModel(application)
        cleanup.availableProjects.toList().forEach { cleanup.deleteProjectById(it.id) }
    }

    @Test
    fun testSceneCRUD() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Scene CRUD Test")
        
        // Initial state should have exactly 1 scene
        assertEquals(1, viewModel.getSceneCount())
        val initialScene = viewModel.getScenes().first()
        assertEquals("Scene 1", initialScene.name)

        // Create scene
        viewModel.createScene("Second Scene")
        assertEquals(2, viewModel.getSceneCount())
        assertEquals("Second Scene", viewModel.getScenes()[1].name)

        // Rename scene
        val secondSceneId = viewModel.getScenes()[1].id
        viewModel.renameScene(secondSceneId, "Renamed Second")
        assertEquals("Renamed Second", viewModel.getScenes()[1].name)

        // Duplicate scene
        viewModel.selectScene(secondSceneId)
        viewModel.duplicateScene()
        assertEquals(3, viewModel.getSceneCount())
        assertEquals("Renamed Second Copy", viewModel.getScenes()[2].name)

        // Delete scene
        val duplicateSceneId = viewModel.getScenes()[2].id
        val deleted = viewModel.deleteScene(duplicateSceneId)
        assertTrue(deleted)
        assertEquals(2, viewModel.getSceneCount())
    }

    @Test
    fun testMoveScene() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Scene Move Test")
        viewModel.createScene("Scene A")
        viewModel.createScene("Scene B")

        // Order: Scene 1, Scene A, Scene B
        assertEquals("Scene 1", viewModel.getScenes()[0].name)
        assertEquals("Scene A", viewModel.getScenes()[1].name)
        assertEquals("Scene B", viewModel.getScenes()[2].name)

        // Move Scene 1 to index 2
        viewModel.moveScene(0, 2)

        // Order should now be: Scene A, Scene B, Scene 1
        assertEquals("Scene A", viewModel.getScenes()[0].name)
        assertEquals("Scene B", viewModel.getScenes()[1].name)
        assertEquals("Scene 1", viewModel.getScenes()[2].name)
    }

    @Test
    fun testSelectSceneDuringPlayback() {
        val viewModel = AnimationViewModel(application)
        viewModel.createNewProject(name = "Playback Cross-Scene Test")
        viewModel.createScene("Scene A")

        val scenes = viewModel.getScenes()
        val originalSceneId = scenes[0].id
        val sceneAId = scenes[1].id

        // The default project ships with a single frame; playback bails out when
        // totalFrames <= 1, so add a second frame so playback can actually start.
        viewModel.addFrame()

        // Simulate playback start
        viewModel.togglePlayback()
        assertTrue(viewModel.isPlaying)

        // selectSceneDuringPlayback must NOT stop playback: it exists precisely to
        // allow switching the active scene while playback keeps running.
        viewModel.selectSceneDuringPlayback(sceneAId)
        assertTrue(viewModel.isPlaying)
        assertEquals(sceneAId, viewModel.getCurrentScene()?.id)

        // Switching back through the regular selectScene path (different scene)
        // must stop playback, so the user's manual selection takes precedence.
        viewModel.selectScene(originalSceneId)
        assertFalse(viewModel.isPlaying)
        assertEquals(originalSceneId, viewModel.getCurrentScene()?.id)
    }
}
