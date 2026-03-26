package com.animation.libelulart.ui

import android.graphics.Color
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.animation.libelulart.MainActivity
import com.animation.libelulart.ui.canvas.DrawingView
import com.animation.libelulart.viewmodel.AnimationViewModel

internal fun AndroidComposeTestRule<*, MainActivity>.viewModel(): AnimationViewModel {
    return ViewModelProvider(activity)[AnimationViewModel::class.java]
}

internal fun AndroidComposeTestRule<*, MainActivity>.clearAllProjects() {
    runOnIdle {
        val viewModel = viewModel()
        viewModel.availableProjects.toList().forEach { viewModel.deleteProjectById(it.id) }
    }
}

internal fun AndroidComposeTestRule<*, MainActivity>.provisionProject(
    projectName: String,
    extraFrames: Int = 0,
    fps: Int = 8,
    width: Int = 1920,
    height: Int = 1080,
    canvasColor: Int = Color.WHITE
) {
    runOnIdle {
        viewModel().createNewProject(
            name = projectName,
            fps = fps,
            projectWidth = width,
            projectHeight = height,
            canvasColor = canvasColor
        )
        repeat(extraFrames) { viewModel().addFrame() }
    }
    waitUntil(5_000) {
        viewModel().availableProjects.any { it.name == projectName }
    }
}

internal fun AndroidComposeTestRule<*, MainActivity>.projectIdByName(projectName: String): String {
    return viewModel().availableProjects.first { it.name == projectName }.id
}

internal fun AndroidComposeTestRule<*, MainActivity>.openProjectFromHome(projectName: String) {
    val projectId = projectIdByName(projectName)
    onNodeWithTag(UiTestTags.homeProjectCard(projectId), useUnmergedTree = true)
        .assertIsDisplayed()
        .performClick()
    waitForEditor(projectId = projectId)
}

internal fun AndroidComposeTestRule<*, MainActivity>.waitForDrawingCanvas() {
    waitUntil(15_000) {
        findDrawingView() != null &&
            onAllNodesWithTag("drawingCanvas", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
    }
    onNodeWithTag("drawingCanvas", useUnmergedTree = true).assertIsDisplayed()
}

internal fun AndroidComposeTestRule<*, MainActivity>.waitForEditor(projectId: String? = null) {
    waitUntil(15_000) {
        val toolbarReady = onAllNodesWithTag(UiTestTags.TOOLBAR_ROOT, useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
        val canvasReady = findDrawingView() != null &&
            onAllNodesWithTag("drawingCanvas", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        val projectReady = projectId == null || viewModel().currentProjectId == projectId
        toolbarReady && canvasReady && projectReady
    }
    onNodeWithTag(UiTestTags.TOOLBAR_ROOT, useUnmergedTree = true).assertIsDisplayed()
    onNodeWithTag("drawingCanvas", useUnmergedTree = true).assertIsDisplayed()
}

internal fun AndroidComposeTestRule<*, MainActivity>.findDrawingView(): DrawingView? {
    return findDrawingViewRecursive(activity.window.decorView)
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
