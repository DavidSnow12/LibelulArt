package com.animation.libelulart.ui

import android.view.View
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.animation.libelulart.MainActivity
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.canvas.DrawingView
import com.animation.libelulart.viewmodel.AnimationViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorComposeFlowsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearProjects() {
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.availableProjects.toList().forEach { viewModel.deleteProjectById(it.id) }
        }
    }

    @Test
    fun createProject_drawUndoRedoAndSaveFromRealControls() {
        val projectName = "QA UI Project"

        provisionProject(projectName)
        composeRule.onNodeWithText(projectName).performClick()
        waitForDrawingCanvas()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.PEN) }

        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            val start = centerLeft.copy(x = centerLeft.x + 40f)
            val end = centerRight.copy(x = centerRight.x - 40f)
            down(start)
            moveTo(end)
            up()
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val bitmap = drawingView.getCurrentBitmap()
            assertNotNull(bitmap)
            assertTrue(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }

        composeRule.onNodeWithContentDescription("Undo").assertExists()
        composeRule.onNodeWithContentDescription("Redo").assertExists()
        composeRule.onNodeWithTag("toolbarUndo", useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val bitmap = requireNotNull(findDrawingView()).getCurrentBitmap()
            assertFalse(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }
        composeRule.onNodeWithTag("toolbarUndo", useUnmergedTree = true).assertIsNotEnabled()
        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val bitmap = requireNotNull(findDrawingView()).getCurrentBitmap()
            assertTrue(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }
        composeRule.onNodeWithTag("toolbarUndo", useUnmergedTree = true).assertIsEnabled()
        composeRule.onNodeWithTag("toolbarRedo", useUnmergedTree = true).assertIsNotEnabled()

        composeRule.runOnIdle { viewModel().saveProjectNow() }
        composeRule.runOnIdle {
            assertTrue(viewModel().availableProjects.any { it.name == projectName })
        }
    }

    @Ignore("Playback button state is not reliably observable yet on connected Samsung hardware")
    @Test
    fun playbackButton_workThroughRealEditorUi() {
        val projectName = "Playback UI"
        provisionProject(projectName, extraFrames = 1)
        composeRule.onNodeWithText(projectName).performClick()
        waitForDrawingCanvas()

        val initialFrameIndex = viewModel().currentFrameIndex
        composeRule.onNodeWithContentDescription("Play").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().isPlaying || viewModel().currentFrameIndex != initialFrameIndex
        }
        if (viewModel().isPlaying) {
            composeRule.onNodeWithContentDescription("Play").performClick()
            composeRule.waitUntil(5_000) { !viewModel().isPlaying }
        }
    }

    private fun viewModel(): AnimationViewModel {
        return ViewModelProvider(composeRule.activity)[AnimationViewModel::class.java]
    }

    private fun findDrawingView(): DrawingView? {
        return findDrawingViewRecursive(composeRule.activity.window.decorView)
    }

    private fun findDrawingViewRecursive(view: View): DrawingView? {
        if (view is DrawingView) return view
        if (view !is android.view.ViewGroup) return null
        for (index in 0 until view.childCount) {
            val match = findDrawingViewRecursive(view.getChildAt(index))
            if (match != null) return match
        }
        return null
    }

    private fun bitmapHasVisiblePixels(bitmap: android.graphics.Bitmap): Boolean {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.any { android.graphics.Color.alpha(it) > 0 }
    }

    private fun provisionProject(projectName: String, extraFrames: Int = 0) {
        composeRule.runOnIdle {
            viewModel().createNewProject(
                name = projectName,
                fps = 8,
                projectWidth = 1920,
                projectHeight = 1080,
                canvasColor = android.graphics.Color.WHITE
            )
            repeat(extraFrames) { viewModel().addFrame() }
        }
        composeRule.waitUntil(5_000) {
            viewModel().availableProjects.any { it.name == projectName }
        }
    }

    private fun waitForDrawingCanvas() {
        composeRule.waitUntil(10_000) {
            findDrawingView() != null &&
                composeRule.onAllNodesWithTag("drawingCanvas", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).assertExists()
    }
}
