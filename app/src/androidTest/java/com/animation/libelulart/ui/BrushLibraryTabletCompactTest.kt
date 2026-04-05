package com.animation.libelulart.ui

import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.animation.libelulart.model.BrushLibraryLayoutMode
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.toolbar.TopToolbar
import com.animation.libelulart.viewmodel.AnimationViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrushLibraryTabletCompactTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tabletCompactBrushLibrary_showsCompactListAndTuningPanelWithoutRail() {
        val viewModel = AnimationViewModel(composeRule.activity.application)
        val tabletConfiguration = Configuration(composeRule.activity.resources.configuration).apply {
            screenWidthDp = 900
            screenHeightDp = 1200
        }
        val presetIds = mutableListOf<String>()

        composeRule.runOnIdle {
            viewModel.selectTool(DrawingTool.PEN)
            presetIds += viewModel.visibleBrushLibraryPresets.map { it.id }
        }

        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides tabletConfiguration) {
                TopToolbar(viewModel = viewModel)
            }
        }

        composeRule.waitUntil(5_000) {
            viewModel.brushLibraryLayoutMode == BrushLibraryLayoutMode.TABLET_COMPACT
        }

        composeRule.onNodeWithTag("toolButton:Pen Tool", useUnmergedTree = true)
            .performTouchInput {
                down(center)
                advanceEventTime(650L)
                up()
            }

        composeRule.onNodeWithTag(UiTestTags.BRUSH_LIBRARY_ROOT, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.BRUSH_LIBRARY_LIST, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.BRUSH_LIBRARY_TUNING, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onAllNodesWithTag(UiTestTags.BRUSH_LIBRARY_RAIL, useUnmergedTree = true).assertCountEquals(0)

        presetIds.forEach { presetId ->
            composeRule.onNodeWithTag(UiTestTags.brushLibraryPresetCard(presetId), useUnmergedTree = true)
                .assertIsDisplayed()
        }
    }
}
