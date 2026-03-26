package com.animation.libelulart.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.animation.libelulart.MainActivity
import com.animation.libelulart.model.DrawingTool
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorComposeFlowsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearProjects() {
        composeRule.clearAllProjects()
    }

    @Test
    fun createProject_drawUndoRedoAndSaveFromRealControls() {
        val projectName = "QA UI Project"

        composeRule.provisionProject(projectName)
        composeRule.openProjectFromHome(projectName)

        composeRule.runOnIdle { composeRule.viewModel().selectTool(DrawingTool.PEN) }

        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            val start = centerLeft.copy(x = centerLeft.x + 40f)
            val end = centerRight.copy(x = centerRight.x - 40f)
            down(start)
            moveTo(end)
            up()
        }

        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val drawingView = requireNotNull(composeRule.findDrawingView())
            val bitmap = drawingView.getCurrentBitmap()
            assertNotNull(bitmap)
            assertTrue(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val bitmap = requireNotNull(composeRule.findDrawingView()).getCurrentBitmap()
            assertFalse(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            val bitmap = requireNotNull(composeRule.findDrawingView()).getCurrentBitmap()
            assertTrue(bitmapHasVisiblePixels(bitmap!!))
            bitmap.recycle()
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsNotEnabled()

        composeRule.runOnIdle { composeRule.viewModel().saveProjectNow() }
        composeRule.runOnIdle {
            assertTrue(composeRule.viewModel().availableProjects.any { it.name == projectName })
        }
    }

    @Test
    fun playbackButton_workThroughRealEditorUi() {
        val projectName = "Playback UI"
        composeRule.provisionProject(projectName)
        composeRule.openProjectFromHome(projectName)

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_ADD_FRAME, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getFrameCount() == 2 }

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_PLAY, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().isPlaying }
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_PLAY, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { !composeRule.viewModel().isPlaying }
    }

    @Test
    fun saveNow_thenHomeReopen_preservesFrameCountFromRealUiFlow() {
        val projectName = "Reopen UI"
        composeRule.provisionProject(projectName)
        composeRule.openProjectFromHome(projectName)

        val projectId = composeRule.viewModel().currentProjectId ?: error("Project id expected")
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_ADD_FRAME, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getFrameCount() == 2 }

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SETTINGS, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SAVE_NOW, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_HOME, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.HOME_ROOT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.openProjectFromHome(projectName)
        composeRule.waitUntil(10_000) {
            composeRule.viewModel().currentProjectId == projectId &&
                composeRule.viewModel().getFrameCount() >= 2
        }
    }

    private fun bitmapHasVisiblePixels(bitmap: android.graphics.Bitmap): Boolean {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.any { android.graphics.Color.alpha(it) > 0 }
    }
}
