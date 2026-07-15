package com.animation.libelulart.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AnimationViewModelStoryboardTest {

    private lateinit var application: Application
    private lateinit var viewModel: AnimationViewModel

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        viewModel = AnimationViewModel(application)
        viewModel.createNewProject(
            name = "Storyboard QA",
            fps = 12,
            projectWidth = 1920,
            projectHeight = 1080
        )
    }

    @Test
    fun moveScene_reordersCorrectlyAndUpdatesIndices() {
        // Initially 1 scene is created by default. Let's add 2 more so we have 3.
        viewModel.createScene() // index 1
        viewModel.createScene() // index 2
        
        val scenes = viewModel.getScenes()
        assertEquals(3, scenes.size)
        
        val firstId = scenes[0].id
        val secondId = scenes[1].id
        val thirdId = scenes[2].id
        
        // Move scene from 0 to 2
        viewModel.moveScene(0, 2)
        
        val newScenes = viewModel.getScenes()
        assertEquals(3, newScenes.size)
        assertEquals(secondId, newScenes[0].id)
        assertEquals(thirdId, newScenes[1].id)
        assertEquals(firstId, newScenes[2].id)
    }

    @Test
    fun moveScene_activeSceneSelectionMaintained() {
        viewModel.createScene()
        viewModel.createScene()
        
        val scenes = viewModel.getScenes()
        val secondId = scenes[1].id
        
        // Select second scene
        viewModel.selectScene(secondId)
        assertEquals(secondId, viewModel.currentSceneId)
        
        // Move second scene (index 1) to first (index 0)
        viewModel.moveScene(1, 0)
        
        // The selection should still be the second scene ID
        assertEquals(secondId, viewModel.currentSceneId)
    }

    @Test
    fun moveScene_outOfBoundsNoOp() {
        viewModel.createScene()
        
        val scenesBefore = viewModel.getScenes().map { it.id }
        
        // Move invalid indices
        viewModel.moveScene(-1, 1)
        viewModel.moveScene(0, 5)
        
        val scenesAfter = viewModel.getScenes().map { it.id }
        assertEquals(scenesBefore, scenesAfter)
    }

    @Test
    fun createMultipleScenes_reorderAll_persistAndReload() {
        // Create a project with 5 scenes total
        for (i in 1..4) {
            viewModel.createScene()
        }
        
        val initialOrder = viewModel.getScenes().map { it.id }
        assertEquals(5, initialOrder.size)
        
        // Reorder scenes
        // 0, 1, 2, 3, 4 -> 4, 3, 2, 1, 0
        viewModel.moveScene(4, 0) // 4 moves to index 0. Order: 4, 0, 1, 2, 3
        viewModel.moveScene(4, 1) // 3 moves to index 1. Order: 4, 3, 0, 1, 2
        viewModel.moveScene(4, 2) // 2 moves to index 2. Order: 4, 3, 2, 0, 1
        viewModel.moveScene(4, 3) // 1 moves to index 3. Order: 4, 3, 2, 1, 0
        
        val reorderedOrder = viewModel.getScenes().map { it.id }
        assertEquals(initialOrder[4], reorderedOrder[0])
        assertEquals(initialOrder[3], reorderedOrder[1])
        assertEquals(initialOrder[2], reorderedOrder[2])
        assertEquals(initialOrder[1], reorderedOrder[3])
        assertEquals(initialOrder[0], reorderedOrder[4])
        
        // Save project
        viewModel.saveProjectNow()
        
        // Create new VM and load the same project to test persistence
        val loadedViewModel = AnimationViewModel(application)
        loadedViewModel.loadProject(viewModel.currentProjectId)
        
        val loadedOrder = loadedViewModel.getScenes().map { it.id }
        assertEquals(reorderedOrder, loadedOrder)
    }
}
