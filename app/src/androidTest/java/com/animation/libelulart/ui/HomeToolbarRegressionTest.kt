package com.animation.libelulart.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.animation.libelulart.MainActivity
import android.graphics.Color
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportQualityPreset
import com.animation.libelulart.export.ExportSceneScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeToolbarRegressionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun clearProjects() {
        composeRule.clearAllProjects()
    }

    @Test
    fun homeFlow_createEditRefreshOpenAndDeleteProject_fromStableTags() {
        val initialProjectName = "Casa QA"
        val renamedProjectName = "Casa QA Renombrada"

        composeRule.provisionProject(projectName = initialProjectName, fps = 12)

        val projectId = composeRule.projectIdByName(initialProjectName)
        composeRule.onNodeWithTag(UiTestTags.homeProjectCard(projectId), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.homeProjectActiveScene(projectId), useUnmergedTree = true)
            .assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.HOME_REFRESH_BUTTON, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.homeProjectCard(projectId), useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.homeProjectMenuButton(projectId), useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.homeProjectEditAction(projectId), useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_NAME_INPUT, useUnmergedTree = true)
            .performTextReplacement(renamedProjectName)
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_FPS_INPUT, useUnmergedTree = true)
            .performTextReplacement("24")
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_CONFIRM, useUnmergedTree = true).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_CANCEL, useUnmergedTree = true).performClick()
        composeRule.runOnIdle {
            composeRule.viewModel().updateProjectSettingsById(
                projectId = projectId,
                name = renamedProjectName,
                fps = 24,
                canvasColor = composeRule.viewModel().project.canvasColor
            )
        }

        composeRule.waitUntil(5_000) {
            composeRule.viewModel().availableProjects.any { it.name == renamedProjectName && it.fps == 24 }
        }

        composeRule.openProjectFromHome(renamedProjectName)
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_HOME, useUnmergedTree = true).performClick()

        val renamedProjectId = composeRule.projectIdByName(renamedProjectName)
        composeRule.onNodeWithTag(UiTestTags.homeProjectMenuButton(renamedProjectId), useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.homeProjectDeleteAction(renamedProjectId), useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.HOME_DELETE_CONFIRM, useUnmergedTree = true).performClick()

        composeRule.waitUntil(5_000) { composeRule.viewModel().availableProjects.none { it.name == renamedProjectName } }
        composeRule.onNodeWithTag(UiTestTags.HOME_ROOT, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun projectSheet_validatesInvalidFps_andSupportsCustomResolutionCreation() {
        val customProjectName = "Resolucion QA"

        composeRule.onNodeWithTag(UiTestTags.HOME_CREATE_BUTTON, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_NAME_INPUT, useUnmergedTree = true)
            .performTextReplacement(customProjectName)
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_FPS_INPUT, useUnmergedTree = true)
            .performTextReplacement("61")
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_CONFIRM, useUnmergedTree = true).assertIsNotEnabled()

        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_WIDTH_INPUT, useUnmergedTree = true)
            .performTextReplacement("1440")
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_HEIGHT_INPUT, useUnmergedTree = true)
            .performTextReplacement("900")
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_FPS_INPUT, useUnmergedTree = true)
            .performTextReplacement("15")
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_CONFIRM, useUnmergedTree = true)
            .assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.PROJECT_SHEET_CANCEL, useUnmergedTree = true).performClick()

        composeRule.provisionProject(
            projectName = customProjectName,
            fps = 15,
            width = 1440,
            height = 900,
            canvasColor = Color.WHITE
        )
        composeRule.openProjectFromHome(customProjectName)
        composeRule.waitUntil(10_000) {
            composeRule.viewModel().project.name == customProjectName &&
                composeRule.viewModel().project.canvasWidth == 1440 &&
                composeRule.viewModel().project.canvasHeight == 900 &&
                composeRule.viewModel().project.fps == 15
        }
    }

    @Test
    fun toolbarScenesDialog_supportsCrudAndSceneNavigation() {
        composeRule.provisionProject("Escenas QA")
        composeRule.openProjectFromHome("Escenas QA")

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SETTINGS, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SCENES, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_ROOT, useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_CREATE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getSceneCount() == 2 }
        val outroId = composeRule.viewModel().currentSceneId ?: error("Current scene id expected")

        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_NAME_INPUT, useUnmergedTree = true)
            .performTextReplacement("Outro")
        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_CONFIRM, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getCurrentSceneName() == "Outro" }
        composeRule.onNodeWithTag(UiTestTags.sceneDialogItem(outroId), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.sceneDialogActiveBadge(outroId), useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_DUPLICATE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getSceneCount() == 3 }
        assertTrue(composeRule.viewModel().getCurrentSceneName().contains("Copy"))

        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_DELETE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.viewModel().getSceneCount() == 2 && composeRule.viewModel().getCurrentSceneName() == "Outro"
        }

        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_CLOSE, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SCENE_PREVIOUS, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getCurrentSceneIndex() == 0 }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SCENE_NEXT, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getCurrentSceneName() == "Outro" }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SCENE_STATUS, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun timelineUi_controlsCoverFrameActionsSelectionRangeAndRipple() {
        composeRule.provisionProject("Timeline UI QA")
        composeRule.openProjectFromHome("Timeline UI QA")

        assertEquals(1, composeRule.viewModel().getFrameCount())
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_ADD_FRAME, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getFrameCount() == 2 }

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_DUPLICATE_FRAME, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getFrameCount() == 3 }

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_DELETE_FRAME, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().getFrameCount() == 2 }

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_SELECTION, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().isTimelineSelectionMode }
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_RANGE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().isTimelineRangeMode }
        val initialRippleMode = composeRule.viewModel().isTimelineRippleMode
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_RIPPLE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().isTimelineRippleMode != initialRippleMode }
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_CLEAR_RANGE, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_CANCEL_SELECTION, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            !composeRule.viewModel().isTimelineSelectionMode &&
                !composeRule.viewModel().isTimelineRangeMode
        }

        composeRule.onNodeWithTag(UiTestTags.TIMELINE_ONION, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().onionSkinSettings.enabled }
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_PLAY, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { composeRule.viewModel().isPlaying }
        composeRule.onNodeWithTag(UiTestTags.TIMELINE_PLAY, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { !composeRule.viewModel().isPlaying }
    }

    @Test
    fun exportDialog_validatesRangeAndFormatSpecificBackgroundRules() {
        composeRule.provisionProject("Export UI QA", extraFrames = 2)
        composeRule.openProjectFromHome("Export UI QA")

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SETTINGS, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_EXPORT, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_ROOT, useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag(
            UiTestTags.exportDialogBackground(ExportBackgroundMode.TRANSPARENT.label),
            useUnmergedTree = true
        ).assertIsNotEnabled()

        composeRule.onNodeWithTag(
            UiTestTags.exportDialogFormat(ExportFormat.GIF.name),
            useUnmergedTree = true
        ).performClick()
        composeRule.onNodeWithTag(
            UiTestTags.exportDialogBackground(ExportBackgroundMode.TRANSPARENT.label),
            useUnmergedTree = true
        ).assertIsEnabled().performClick()

        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_FPS_INPUT, useUnmergedTree = true)
            .performTextClearance()
        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_CONFIRM, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_ROOT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_CANCEL, useUnmergedTree = true).performClick()
    }

    @Test
    fun scenesDialog_keepsDeleteDisabledWhenOnlyOneSceneExists() {
        composeRule.provisionProject("Escena unica QA")
        composeRule.openProjectFromHome("Escena unica QA")

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SETTINGS, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SCENES, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_ROOT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.SCENE_DIALOG_DELETE, useUnmergedTree = true).assertIsNotEnabled()
        assertEquals(1, composeRule.viewModel().getSceneCount())
    }

    @Test
    fun exportDialog_switchingFormatAndSceneScope_updatesVisibleControls() {
        composeRule.provisionProject("Export Visibility QA", extraFrames = 1)
        composeRule.openProjectFromHome("Export Visibility QA")

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_SETTINGS, useUnmergedTree = true).performClick()
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_EXPORT, useUnmergedTree = true).performClick()
        assertTrue(
            composeRule.onAllNodesWithTag(
                UiTestTags.exportDialogQuality(ExportQualityPreset.MEDIUM.label),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isNotEmpty()
        )
        assertTrue(
            composeRule.onAllNodesWithTag(UiTestTags.EXPORT_DIALOG_MANUAL_RANGE, useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        )

        composeRule.onNodeWithTag(
            UiTestTags.exportDialogFormat("png"),
            useUnmergedTree = true
        ).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag(
                UiTestTags.exportDialogQuality(ExportQualityPreset.MEDIUM.label),
                useUnmergedTree = true
            ).fetchSemanticsNodes().isEmpty()
        }

        composeRule.onNodeWithTag(
            UiTestTags.exportDialogSceneScope(ExportSceneScope.ALL_SCENES.label),
            useUnmergedTree = true
        ).performClick()
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag(UiTestTags.EXPORT_DIALOG_MANUAL_RANGE, useUnmergedTree = true)
                .fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag(UiTestTags.EXPORT_DIALOG_CANCEL, useUnmergedTree = true).performClick()
    }
}
