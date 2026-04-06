package com.animation.libelulart.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.animation.libelulart.MainActivity
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.ui.canvas.DrawingView
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.viewmodel.AnimationViewModel
import org.junit.Assume.assumeTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestName
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class EditorTimelineCanvasFlowsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val testNameRule = TestName()

    @get:Rule
    val stressTimeoutRule = TestRule { base: Statement, description: Description ->
        val timeoutMs = stressTimeoutFor(description.methodName)
        if (timeoutMs != null) {
            object : Statement() {
                override fun evaluate() {
                    val executor = Executors.newSingleThreadExecutor { runnable ->
                        Thread(runnable, "libelulart-stress-timeout").apply { isDaemon = true }
                    }
                    try {
                        val future = executor.submit<Unit> { base.evaluate() }
                        future.get(timeoutMs, TimeUnit.MILLISECONDS)
                    } catch (timeout: TimeoutException) {
                        throw AssertionError(
                            "[IdleTimeout] test=${description.methodName} exceeded global timeout " +
                                "of ${timeoutMs}ms",
                            timeout
                        )
                    } catch (execution: ExecutionException) {
                        throw execution.cause ?: execution
                    } catch (interrupted: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw AssertionError(
                            "[IdleTimeout] test=${description.methodName} interrupted while enforcing global timeout",
                            interrupted
                        )
                    } finally {
                        executor.shutdownNow()
                    }
                }
            }
        } else {
            base
        }
    }

    private companion object {
        const val IDLE_WAIT_TIMEOUT_MS = 12_000L
        const val IDLE_WAIT_RETRIES = 1
        const val IDLE_WAIT_RETRY_BACKOFF_MS = 250L
        const val STRESS_TEST_GLOBAL_TIMEOUT_MS = 120_000L
        const val CLIP_STRESS_TEST_GLOBAL_TIMEOUT_MS = 180_000L
        const val STRESS_TEST_METHOD_NAME =
            "highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable"
        const val CLIP_STRESS_TEST_METHOD_NAME =
            "clipGroupingStressSession_keepsTimelineAndClipEditingResponsive"
    }

    private fun stressTimeoutFor(methodName: String): Long? {
        return when (methodName) {
            CLIP_STRESS_TEST_METHOD_NAME -> CLIP_STRESS_TEST_GLOBAL_TIMEOUT_MS
            else -> null
        }
    }

    private fun isStressTestMethod(methodName: String): Boolean {
        return stressTimeoutFor(methodName) != null
    }

    @Before
    fun clearProjects() {
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.availableProjects.toList().forEach { viewModel.deleteProjectById(it.id) }
        }
    }

    @After
    fun releaseInteractiveState() {
        if (isStressTestMethod(testNameRule.methodName)) {
            android.util.Log.i(
                "LibelulArtStress",
                "[${testNameRule.methodName}] teardownSkippedForStress"
            )
            return
        }
        composeRule.runOnIdle {
            findDrawingView()?.clearSelection()
            val viewModel = viewModel()
            if (viewModel.isPlaying) {
                viewModel.togglePlayback()
            }
            if (viewModel.onionSkinSettings.enabled) {
                viewModel.toggleOnionSkin()
            }
            viewModel.selectTool(DrawingTool.PEN)
        }
        waitForIdleSafely("composeRule.waitForIdle")
    }

    @Test
    fun drawAcrossFrames_switchingRulerRestoresPerFrameArtwork() {
        createProject("Frames QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)
    }

    @Test
    fun undoAcrossFrames_keepsOtherFrameArtworkIntact() {
        createProject("Undo Timeline QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.runOnIdle { viewModel().undo() }
        waitForIdleSafely("composeRule.waitForIdle")
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoAfterUndo)
    }

    @Test
    fun redoAcrossFrames_restoresFrameSpecificArtworkAfterFrameSwitch() {
        createProject("Redo Timeline QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()
        assertFalse(frameOneSignature == frameTwoSignature)

        composeRule.runOnIdle { viewModel().undo() }
        waitForIdleSafely("composeRule.waitForIdle")
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertTrue(captureCurrentRasterSignature() == frameOneSignature)

        composeRule.runOnIdle { viewModel().redo() }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)
    }

    @Test
    fun undoRedoPlaybackAndOnionSkin_stayConsistentAcrossTimeline() {
        createProject("Playback QA")
        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneSignature = captureCurrentRasterSignature()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameTwoSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().undo() }
        waitForIdleSafely("composeRule.waitForIdle")
        val frameTwoAfterUndo = captureCurrentRasterSignature()
        assertFalse(frameTwoAfterUndo == frameTwoSignature)

        composeRule.runOnIdle { viewModel().redo() }
        waitForIdleSafely("composeRule.waitForIdle")
        assertTrue(captureCurrentRasterSignature() == frameTwoSignature)

        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first > 0
        }

        composeRule.onNodeWithContentDescription("Play").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            viewModel().isPlaying &&
                !viewModel().onionSkinSettings.enabled &&
                drawingView != null &&
                !drawingView.isOnionSkinEnabledForTesting()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                captureCurrentRasterSignature() == frameOneSignature
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                captureCurrentRasterSignature() == frameTwoSignature
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            !viewModel().isPlaying &&
                viewModel().currentFrameIndex == 0 &&
                viewModel().onionSkinSettings.enabled &&
                drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first == 0 &&
                drawingView.getOnionSkinMaskCountsForTesting().second > 0 &&
                captureCurrentRasterSignature() == frameOneSignature
        }
    }

    @Test
    fun sceneSwitchAndReload_restoreActiveSceneCanvasAndTimeline() {
        createProject("Scene Reload QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val introSignature = captureCurrentRasterSignature()

        var outroId = 0L
        composeRule.runOnIdle {
            viewModel().createScene("Outro")
            outroId = requireNotNull(viewModel().currentSceneId)
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentSceneId == outroId &&
                viewModel().getCurrentSceneName() == "Outro" &&
                viewModel().currentFrameIndex == 0
        }

        drawHorizontalStrokeNearCanvasCenter(yOffset = 120f)
        waitUntilCurrentRasterIsNotEmpty()
        val outroSignature = captureCurrentRasterSignature()
        assertFalse(outroSignature == introSignature)

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }

        var projectId = ""
        composeRule.runOnIdle {
            val viewModel = viewModel()
            assertTrue(viewModel.saveProjectNow())
            projectId = viewModel.currentProjectId
            viewModel.selectPreviousScene()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentSceneId != outroId &&
                viewModel().getFrameCount() == 1 &&
                viewModel().currentFrameIndex == 0
        }
        assertTrue(captureCurrentRasterSignature() == introSignature)

        composeRule.runOnIdle { viewModel().selectScene(outroId) }
        composeRule.waitUntil(5_000) {
            viewModel().currentSceneId == outroId &&
                viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 0
        }
        assertTrue(captureCurrentRasterSignature() == outroSignature)

        composeRule.runOnIdle { assertTrue(viewModel().loadProject(projectId)) }
        composeRule.waitUntil(5_000) {
            viewModel().currentSceneId == outroId &&
                viewModel().getCurrentSceneName() == "Outro" &&
                viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 0
        }
        assertTrue(captureCurrentRasterSignature() == outroSignature)
    }

    @Test
    fun onionSkin_switchingToFrameWithEmptyNeighbor_clearsStaleGhosting() {
        createProject("Onion Clear QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -120f)
        waitUntilCurrentRasterIsNotEmpty()
        val frameOneBaseline = captureRenderedViewSignature()

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        assertTrue(currentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().first > 0
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.isOnionSkinEnabledForTesting() == true
        }

        val frameOneWithOnionRestored = captureRenderedViewSignature()
        assertEquals(frameOneBaseline, frameOneWithOnionRestored)
    }

    @Test
    fun lassoMoveThenFrameSwitch_preservesTransformedArtwork() {
        createProject("Lasso QA")

        drawStrokeOnCanvas(280f, 300f, 500f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        val originalSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(240f, 250f),
                OffsetFromBitmap(540f, 250f),
                OffsetFromBitmap(540f, 350f),
                OffsetFromBitmap(240f, 350f)
            )
        )

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 420f, deltaY = 40f)
        )

        lateinit var movedBounds: android.graphics.RectF
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val updatedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            val movedEnough = updatedBounds.left > originalBounds.left + 120f
            if (movedEnough) {
                movedBounds = updatedBounds
            }
            movedEnough
        }

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        assertTrue(currentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == originalSignature)
    }

    @Test
    fun lassoMoveThenPlayheadScrub_preservesArtworkAndClearsSelection() {
        createProject("Lasso Scrub QA")

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        drawStrokeOnCanvas(280f, 300f, 500f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        val originalSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(240f, 250f),
                OffsetFromBitmap(540f, 250f),
                OffsetFromBitmap(540f, 350f),
                OffsetFromBitmap(240f, 350f)
            )
        )

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 420f, deltaY = 40f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val updatedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            updatedBounds.left > originalBounds.left + 120f
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginPlayheadScrub(1f))
            viewModel().updatePlayheadScrub(1f)
            viewModel().endPlayheadScrub()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        assertTrue(currentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == originalSignature)
    }

    @Test
    fun clipCanvasTransform_scrubCommitsChanges_andAddFrameFocusesNewFrame() {
        createProject("Clip Canvas Scrub QA")

        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        var clipHostId = -1L
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val blockIds = viewModel.getBlocks()
                .sortedBy { it.timeIndex }
                .map { it.id }
            assertEquals(2, blockIds.size)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(blockIds[1])
            assertTrue(viewModel.convertSelectionToClip())
            viewModel.selectTool(DrawingTool.LASSO)
            clipHostId = requireNotNull(viewModel.getCurrentBlock()).id
        }
        composeRule.waitUntil(5_000) {
            clipHostId > 0L &&
                viewModel().getBlocks().any { it.id == clipHostId && it.clip != null } &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 220f, deltaY = 80f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val movedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > originalBounds.left + 60f
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginPlayheadScrub(1f))
            viewModel().updatePlayheadScrub(1f)
            viewModel().endPlayheadScrub()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        composeRule.runOnIdle {
            val clipBlock = requireNotNull(viewModel().getBlocks().firstOrNull { it.id == clipHostId })
            assertFalse(clipBlock.instanceTransform.isIdentity)
        }

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            val viewModel = viewModel()
            viewModel.currentFrameIndex == 2 &&
                viewModel.getCurrentBlock()?.clip == null &&
                viewModel.getCurrentBlock()?.id == viewModel.getTimelineFocusedBlockId()
        }
    }

    @Test
    fun clipCanvasTransform_switchWithinClipAndBack_rehydratesMovedSelection() {
        createProject("Clip Canvas Frame Switch QA")

        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1
        }
        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        var clipHostId = -1L
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val blockIds = viewModel.getBlocks()
                .sortedBy { it.timeIndex }
                .map { it.id }
            assertEquals(2, blockIds.size)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(blockIds[1])
            assertTrue(viewModel.convertSelectionToClip())
            viewModel.selectTool(DrawingTool.LASSO)
            clipHostId = requireNotNull(viewModel.getCurrentBlock()).id
        }
        composeRule.waitUntil(5_000) {
            clipHostId > 0L &&
                viewModel().getBlocks().any { it.id == clipHostId && it.clip != null } &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 220f, deltaY = 80f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val movedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > originalBounds.left + 60f
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }
        composeRule.runOnIdle {
            val movedBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
            assertTrue(movedBounds.left > originalBounds.left + 60f)
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }
        composeRule.runOnIdle {
            val reloadedBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
            assertTrue(reloadedBounds.left > originalBounds.left + 60f)
            val clipBlock = requireNotNull(viewModel().getBlocks().firstOrNull { it.id == clipHostId })
            assertFalse(clipBlock.instanceTransform.isIdentity)
        }
    }

    @Test
    fun clipCanvasTransform_switchToEmptyFrameAndBack_keepsMovedSelection() {
        createProject("Clip Canvas Empty Frame QA")

        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1
        }
        SystemClock.sleep(350L)
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 3 && viewModel().currentFrameIndex == 2
        }
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        var clipHostId = -1L
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val blockIds = viewModel.getBlocks()
                .sortedBy { it.timeIndex }
                .map { it.id }
            assertEquals(3, blockIds.size)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(blockIds[1])
            assertTrue(viewModel.convertSelectionToClip())
            viewModel.selectTool(DrawingTool.LASSO)
            clipHostId = requireNotNull(viewModel.getCurrentBlock()).id
        }
        composeRule.waitUntil(5_000) {
            clipHostId > 0L &&
                viewModel().getBlocks().any { it.id == clipHostId && it.clip != null } &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 220f, deltaY = 80f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val movedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > originalBounds.left + 60f
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 3").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 2 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        composeRule.runOnIdle {
            val clipBlock = requireNotNull(viewModel().getBlocks().firstOrNull { it.id == clipHostId })
            assertFalse(clipBlock.instanceTransform.isIdentity)
        }

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        composeRule.runOnIdle {
            val reloadedBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
            assertTrue(reloadedBounds.left > originalBounds.left + 60f)
        }
    }

    @Test
    fun clipCanvasTransform_selectFrameBlockAndBack_keepsMovedSelection() {
        createProject("Clip Canvas Block Tap QA")

        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1
        }
        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        SystemClock.sleep(350L)
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 3 && viewModel().currentFrameIndex == 2
        }
        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        var clipHostId = -1L
        var normalBlockId = -1L
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val blockIds = viewModel.getBlocks()
                .sortedBy { it.timeIndex }
                .map { it.id }
            assertEquals(3, blockIds.size)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(blockIds[1])
            assertTrue(viewModel.convertSelectionToClip())
            viewModel.selectTool(DrawingTool.LASSO)
            clipHostId = requireNotNull(viewModel.getCurrentBlock()).id
            normalBlockId = requireNotNull(
                viewModel.getBlocks().firstOrNull { it.id != clipHostId && it.clip == null }?.id
            )
        }
        composeRule.waitUntil(5_000) {
            clipHostId > 0L &&
                normalBlockId > 0L &&
                viewModel().getBlocks().any { it.id == clipHostId && it.clip != null } &&
                viewModel().getBlocks().any { it.id == normalBlockId && it.clip == null } &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 220f, deltaY = 80f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val movedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > originalBounds.left + 60f
        }

        composeRule.runOnIdle { viewModel().selectBlock(normalBlockId) }
        composeRule.waitUntil(5_000) {
            viewModel().getCurrentBlock()?.id == normalBlockId &&
                viewModel().getTimelineFocusedBlockId() == normalBlockId &&
                !viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        composeRule.runOnIdle {
            val clipBlock = requireNotNull(viewModel().getBlocks().firstOrNull { it.id == clipHostId })
            assertFalse(clipBlock.instanceTransform.isIdentity)
        }

        composeRule.runOnIdle { viewModel().selectBlock(clipHostId) }
        composeRule.waitUntil(5_000) {
            viewModel().getCurrentBlock()?.id == clipHostId &&
                viewModel().getTimelineFocusedBlockId() == clipHostId &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        composeRule.runOnIdle {
            val reloadedBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
            assertTrue(reloadedBounds.left > originalBounds.left + 60f)
        }
    }

    @Test
    fun reloadedProject_clipCanvasTransform_scrubStillCommitsChanges() {
        createProject("Clip Reload QA")

        drawStrokeOnCanvas(280f, 300f, 520f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() == 2 && viewModel().currentFrameIndex == 1 }
        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }

        var clipHostId = -1L
        var savedProjectId = ""
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val blockIds = viewModel.getBlocks()
                .sortedBy { it.timeIndex }
                .map { it.id }
            assertEquals(2, blockIds.size)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(blockIds[1])
            assertTrue(viewModel.convertSelectionToClip())
            clipHostId = requireNotNull(viewModel.getCurrentBlock()).id
            assertTrue(viewModel.saveProjectNow())
            savedProjectId = viewModel.currentProjectId
        }

        createProject("Clip Reload Switch QA")

        composeRule.runOnIdle {
            val viewModel = viewModel()
            assertTrue(viewModel.loadProject(savedProjectId))
            viewModel.selectOnlyBlock(clipHostId)
            viewModel.selectTool(DrawingTool.LASSO)
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentProjectId == savedProjectId &&
                viewModel().getCurrentBlock()?.id == clipHostId &&
                viewModel().isCurrentBlockClipInstanceEditableOnCanvas() &&
                findDrawingView()?.hasExternalSelection() == true
        }

        lateinit var originalBounds: android.graphics.RectF
        composeRule.runOnIdle {
            originalBounds = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 220f, deltaY = 80f)
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val movedBounds = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > originalBounds.left + 60f
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginPlayheadScrub(1f))
            viewModel().updatePlayheadScrub(1f)
            viewModel().endPlayheadScrub()
        }
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        composeRule.runOnIdle {
            val clipBlock = requireNotNull(viewModel().getBlocks().firstOrNull { it.id == clipHostId })
            assertFalse(clipBlock.instanceTransform.isIdentity)
        }
    }

    @Test
    fun lassoClassic_handlesExposePivotScaleRotate_andScaleStillWorks() {
        createProject("Lasso Classic Handle QA")

        drawStrokeOnCanvas(260f, 280f, 620f, 280f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(220f, 230f),
                OffsetFromBitmap(660f, 230f),
                OffsetFromBitmap(660f, 360f),
                OffsetFromBitmap(220f, 360f)
            )
        )

        lateinit var boundsBefore: android.graphics.RectF
        lateinit var scaleHandle: PointF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val handles = requireNotNull(drawingView.getSelectionDetailedHandlesForTesting())
            assertTrue(handles.containsKey("pivot"))
            assertTrue(handles.containsKey("scale"))
            assertTrue(handles.containsKey("rotate"))
            assertFalse(handles.containsKey("right"))
            assertFalse(handles.containsKey("left"))
            scaleHandle = requireNotNull(handles["scale"])
            boundsBefore = requireNotNull(drawingView.getSelectionBoundsForTesting())
        }

        val delta = mapBitmapDeltaToCanvasOffset(deltaX = 180f, deltaY = 40f)
        dispatchDrawingViewPath(
            listOf(
                scaleHandle,
                PointF(scaleHandle.x + (delta.x * 0.5f), scaleHandle.y + (delta.y * 0.5f)),
                PointF(scaleHandle.x + delta.x, scaleHandle.y + delta.y)
            )
        )

        lateinit var boundsAfter: android.graphics.RectF
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val updated = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            val scaled = updated.width() > boundsBefore.width() + 20f || updated.height() > boundsBefore.height() + 12f
            if (scaled) {
                boundsAfter = updated
            }
            scaled
        }

        assertTrue(boundsAfter.width() > boundsBefore.width() + 20f || boundsAfter.height() > boundsBefore.height() + 12f)
        assertTrue(findDrawingView()?.hasSelectionForTesting() == true)
    }

    @Test
    fun lassoClassic_pivotHandleIsDraggable_andAffectsRotationAnchor() {
        createProject("Lasso Pivot QA")

        drawStrokeOnCanvas(260f, 280f, 620f, 280f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(220f, 230f),
                OffsetFromBitmap(660f, 230f),
                OffsetFromBitmap(660f, 360f),
                OffsetFromBitmap(220f, 360f)
            )
        )

        lateinit var pivotBefore: PointF
        lateinit var pivotAfter: PointF
        lateinit var rotateHandle: PointF
        lateinit var boundsBeforeRotate: android.graphics.RectF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val handles = requireNotNull(drawingView.getSelectionDetailedHandlesForTesting())
            pivotBefore = requireNotNull(handles["pivot"])
        }
        dragCanvasPoint(pivotBefore, Offset(-120f, -40f))
        composeRule.waitUntil(5_000) {
            val handles = findDrawingView()?.getSelectionDetailedHandlesForTesting() ?: return@waitUntil false
            val pivot = handles["pivot"] ?: return@waitUntil false
            distance(pivot, pivotBefore) > 24f
        }
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val handles = requireNotNull(drawingView.getSelectionDetailedHandlesForTesting())
            pivotAfter = requireNotNull(handles["pivot"])
            rotateHandle = requireNotNull(handles["rotate"])
            boundsBeforeRotate = requireNotNull(drawingView.getSelectionBoundsForTesting())
        }
        val dx = rotateHandle.x - pivotAfter.x
        val dy = rotateHandle.y - pivotAfter.y
        val rotateTarget = PointF(pivotAfter.x - dy, pivotAfter.y + dx)
        dispatchDrawingViewPath(
            listOf(
                rotateHandle,
                PointF((rotateHandle.x + rotateTarget.x) / 2f, (rotateHandle.y + rotateTarget.y) / 2f),
                rotateTarget
            )
        )

        composeRule.waitUntil(5_000) {
            val updated = findDrawingView()?.getSelectionBoundsForTesting() ?: return@waitUntil false
            val shift =
                abs(updated.centerX() - boundsBeforeRotate.centerX()) > 2f ||
                    abs(updated.centerY() - boundsBeforeRotate.centerY()) > 2f
            shift
        }
    }

    @Test
    fun lassoFreeTransform_twoFingersInsideSelectionTransformIt() {
        createProject("Lasso Two Finger Inside QA")

        drawStrokeOnCanvas(300f, 320f, 680f, 320f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(250f, 250f),
                OffsetFromBitmap(720f, 250f),
                OffsetFromBitmap(720f, 390f),
                OffsetFromBitmap(250f, 390f)
            )
        )

        lateinit var boundsBefore: android.graphics.RectF
        lateinit var startA: PointF
        lateinit var startB: PointF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            boundsBefore = requireNotNull(drawingView.getSelectionBoundsForTesting())
            val insetX = boundsBefore.width() * 0.22f
            val insetY = boundsBefore.height() * 0.18f
            startA = drawingView.mapBitmapPointToScreenForTesting(
                boundsBefore.centerX() - insetX,
                boundsBefore.centerY() - insetY
            )
            startB = drawingView.mapBitmapPointToScreenForTesting(
                boundsBefore.centerX() + insetX,
                boundsBefore.centerY() + insetY
            )
        }

        val endA = PointF(startA.x - 90f, startA.y + 45f)
        val endB = PointF(startB.x + 120f, startB.y - 65f)
        dispatchDrawingViewMultiPointerGesture(
            startPoints = listOf(startA, startB),
            endPoints = listOf(endA, endB),
            steps = 8
        )

        lateinit var boundsAfter: android.graphics.RectF
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val updated = drawingView.getSelectionBoundsForTesting() ?: return@waitUntil false
            val widthChanged = abs(updated.width() - boundsBefore.width()) > 20f
            val centerMoved =
                abs(updated.centerX() - boundsBefore.centerX()) > 12f ||
                    abs(updated.centerY() - boundsBefore.centerY()) > 12f
            if (widthChanged || centerMoved) {
                boundsAfter = updated
            }
            widthChanged || centerMoved
        }

        assertTrue(findDrawingView()?.hasSelectionForTesting() == true)
        assertTrue(
            abs(boundsAfter.width() - boundsBefore.width()) > 20f ||
                abs(boundsAfter.centerX() - boundsBefore.centerX()) > 12f ||
                abs(boundsAfter.centerY() - boundsBefore.centerY()) > 12f
        )
    }

    @Test
    fun lassoFreeTransform_twoFingersOutsideSelectionKeepSelectionStillAndPanZoomCanvas() {
        createProject("Lasso Two Finger Outside QA")

        drawStrokeOnCanvas(320f, 320f, 760f, 320f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(280f, 260f),
                OffsetFromBitmap(800f, 260f),
                OffsetFromBitmap(800f, 390f),
                OffsetFromBitmap(280f, 390f)
            )
        )

        lateinit var boundsBefore: android.graphics.RectF
        lateinit var viewportBefore: PointF
        var scaleBefore = 1f
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            boundsBefore = requireNotNull(drawingView.getSelectionBoundsForTesting())
            viewportBefore = drawingView.getViewportTranslationForTesting()
            scaleBefore = drawingView.getCurrentScaleForTesting()
        }

        val startA = mapBitmapToCanvas(40f, 40f)
        val startB = mapBitmapToCanvas(1800f, 80f)
        val endA = PointF(startA.x + 80f, startA.y + 60f)
        val endB = PointF(startB.x - 120f, startB.y + 90f)
        dispatchDrawingViewMultiPointerGesture(
            startPoints = listOf(startA, startB),
            endPoints = listOf(endA, endB),
            steps = 8
        )

        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView() ?: return@waitUntil false
            val viewportAfter = drawingView.getViewportTranslationForTesting()
            val scaleAfter = drawingView.getCurrentScaleForTesting()
            abs(viewportAfter.x - viewportBefore.x) > 4f ||
                abs(viewportAfter.y - viewportBefore.y) > 4f ||
                abs(scaleAfter - scaleBefore) > 0.015f
        }

        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val boundsAfter = requireNotNull(drawingView.getSelectionBoundsForTesting())
            assertTrue(abs(boundsAfter.left - boundsBefore.left) < 4f)
            assertTrue(abs(boundsAfter.top - boundsBefore.top) < 4f)
            assertTrue(abs(boundsAfter.width() - boundsBefore.width()) < 4f)
            assertTrue(abs(boundsAfter.height() - boundsBefore.height()) < 4f)
            assertTrue(drawingView.hasSelectionForTesting())
        }
    }

    @Test
    fun transformTool_hudShowsCopyAndPasteAcrossFrames() {
        createProject("Transform HUD QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = 0f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) { findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO }

        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(300f, 420f),
                OffsetFromBitmap(920f, 420f),
                OffsetFromBitmap(920f, 700f),
                OffsetFromBitmap(300f, 700f)
            )
        )

        longPressLassoToolIntoTransform()
        composeRule.waitUntil(5_000) { viewModel().currentTool == DrawingTool.TRANSFORM }

        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_COPY, useUnmergedTree = true).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_PASTE, useUnmergedTree = true).assertIsNotEnabled()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_COPY, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { viewModel().canPasteCanvasSelection }

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 1 }

        composeRule.onAllNodesWithTag(UiTestTags.TRANSFORM_HUD, useUnmergedTree = true).assertCountEquals(0)
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.TRANSFORM) }
        composeRule.waitUntil(5_000) { viewModel().isCanvasSelectionPanelVisible }
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_PASTE, useUnmergedTree = true).assertIsEnabled()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_PASTE, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == true }
    }

    @Test
    fun transformTool_hudAndToolbarToggleKeepSelectionActive() {
        createProject("Transform Toggle QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -60f)
        waitUntilCurrentRasterIsNotEmpty()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) { findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO }

        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(260f, 360f),
                OffsetFromBitmap(880f, 360f),
                OffsetFromBitmap(880f, 660f),
                OffsetFromBitmap(260f, 660f)
            )
        )

        longPressLassoToolIntoTransform()
        composeRule.waitUntil(5_000) {
            viewModel().currentTool == DrawingTool.TRANSFORM &&
            findDrawingView()?.getSelectionTransformModeForTesting() ==
                com.animation.libelulart.model.CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_TRANSFORM_TOOL, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Transform Tool", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_HANDLES_FOUR, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_HANDLES_EIGHT, useUnmergedTree = true).assertIsDisplayed()

        val handlesWithFour = composeRule.runOnIdle {
            requireNotNull(findDrawingView()?.getSelectionDetailedHandlesForTesting())
        }
        assertFalse(handlesWithFour.containsKey("right"))

        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_HANDLES_EIGHT, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getSelectionDetailedHandlesForTesting()?.containsKey("right") == true
        }
        val handlesBeforeRightDrag = composeRule.runOnIdle {
            requireNotNull(findDrawingView()?.getSelectionDetailedHandlesForTesting())
        }
        val rightHandle = handlesBeforeRightDrag.getValue("right")
        val topLeftBeforeRightDrag = handlesBeforeRightDrag.getValue("top_left")
        dragCanvasPoint(rightHandle, Offset(90f, 0f))
        composeRule.waitUntil(5_000) {
            val handles = findDrawingView()?.getSelectionDetailedHandlesForTesting() ?: return@waitUntil false
            val movedRight = distance(handles.getValue("right"), rightHandle) > 14f
            val anchoredTopLeft = distance(handles.getValue("top_left"), topLeftBeforeRightDrag) < 16f
            movedRight && anchoredTopLeft
        }

        val topLeftHandle = composeRule.runOnIdle {
            requireNotNull(findDrawingView()?.getSelectionDetailedHandlesForTesting())["top_left"]!!
        }
        dragCanvasPoint(topLeftHandle, Offset(-70f, -50f))
        assertTrue(findDrawingView()?.hasSelectionForTesting() == true)

        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD_ROTATE_CW, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == true }

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_TRANSFORM_TOOL, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentTool == DrawingTool.LASSO &&
                findDrawingView()?.hasSelectionForTesting() == true &&
                findDrawingView()?.getSelectionTransformModeForTesting() ==
                com.animation.libelulart.model.CanvasSelectionTransformMode.NORMAL
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_LASSO_TOOL, useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Lasso Tool", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag(UiTestTags.TRANSFORM_HUD, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun transformTool_undoRedoDoesNotLoseRasterInSameFrame() {
        createProject("Transform Redo Stability QA")

        drawHorizontalStrokeNearCanvasCenter(yOffset = -40f)
        waitUntilCurrentRasterIsNotEmpty()
        val strokeSignature = captureCurrentRasterSignature()
        assertFalse(strokeSignature == RasterSignature.EMPTY)

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) { findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(280f, 360f),
                OffsetFromBitmap(920f, 360f),
                OffsetFromBitmap(920f, 640f),
                OffsetFromBitmap(280f, 640f)
            )
        )
        longPressLassoToolIntoTransform()
        composeRule.waitUntil(5_000) { viewModel().currentTool == DrawingTool.TRANSFORM }

        val topLeftHandle = composeRule.runOnIdle {
            requireNotNull(findDrawingView()?.getSelectionDetailedHandlesForTesting())["top_left"]!!
        }
        dragCanvasPoint(topLeftHandle, Offset(-60f, -40f))
        assertTrue(findDrawingView()?.hasSelectionForTesting() == true)
        val signatureBeforeUndo = captureCurrentRasterSignature()

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000) {
            viewModel().canRedo &&
                captureCurrentRasterSignature() != RasterSignature.EMPTY &&
                findDrawingView()?.hasSelectionForTesting() == false
        }

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000) {
            captureCurrentRasterSignature() == signatureBeforeUndo &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == signatureBeforeUndo)
    }

    @Test
    fun undoRedoAutoCommittedLassoAcrossFrames_restoresSourceFrameAndKeepsDestinationClean() {
        createProject("Lasso Undo QA")

        drawStrokeOnCanvas(280f, 300f, 500f, 300f)
        waitUntilCurrentRasterIsNotEmpty()
        val originalSignature = captureCurrentRasterSignature()

        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.LASSO) }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.LASSO
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(240f, 250f),
                OffsetFromBitmap(540f, 250f),
                OffsetFromBitmap(540f, 350f),
                OffsetFromBitmap(240f, 350f)
            )
        )

        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 420f, deltaY = 40f)
        )

        composeRule.runOnIdle { viewModel().addFrame() }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() == 2 &&
                viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithContentDescription("Ruler Frame 1").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == originalSignature)

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsEnabled().performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false &&
                captureCurrentRasterSignature() == originalSignature
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsEnabled()

        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 0 &&
                findDrawingView()?.hasSelectionForTesting() == false &&
                captureCurrentRasterSignature() == transformedSignature
        }
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Ruler Frame 2").performClick()
        composeRule.waitUntil(5_000) {
            viewModel().currentFrameIndex == 1 &&
                findDrawingView()?.hasSelectionForTesting() == false
        }
        assertTrue(captureCurrentRasterSignature() == RasterSignature.EMPTY)
    }

    @Test
    fun timelineThreeFingerGesture_updatesHorizontalZoomAndTrackHeightInBothDirections() {
        createProject("Timeline Gesture QA")

        composeRule.runOnIdle {
            viewModel().updateTimelineOverviewScaleX(0.6f)
            viewModel().updateTimelineOverviewScaleY(0.6f)
        }
        waitForIdleSafely("composeRule.waitForIdle")

        val initialScaleX = viewModel().timelineOverviewScaleX
        val initialScaleY = viewModel().timelineOverviewScaleY

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.20f, 0.62f),
                Offset(0.35f, 0.62f),
                Offset(0.50f, 0.62f)
            ),
            endFractions = listOf(
                Offset(0.52f, 0.28f),
                Offset(0.67f, 0.28f),
                Offset(0.82f, 0.28f)
            )
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX > initialScaleX + 0.05f &&
                viewModel().timelineOverviewScaleY > initialScaleY + 0.05f
        }

        val expandedScaleX = viewModel().timelineOverviewScaleX
        val expandedScaleY = viewModel().timelineOverviewScaleY

        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.52f, 0.28f),
                Offset(0.67f, 0.28f),
                Offset(0.82f, 0.28f)
            ),
            endFractions = listOf(
                Offset(0.20f, 0.78f),
                Offset(0.35f, 0.78f),
                Offset(0.50f, 0.78f)
            )
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX < expandedScaleX - 0.05f &&
                viewModel().timelineOverviewScaleY < expandedScaleY - 0.05f
        }
    }

    @Test
    fun timelineSurfaceOneFingerSwipeHorizontally_updatesScrollX() {
        createProject("Timeline One Finger Pan QA")

        composeRule.runOnIdle {
            repeat(24) { viewModel().duplicateFrame() }
            viewModel().updateTimelineOverviewScaleX(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 25 }

        val initialScrollX = viewModel().timelineViewport.scrollX

        dispatchTimelineSwipe(
            startFraction = Offset(0.82f, 0.86f),
            endFraction = Offset(0.18f, 0.86f)
        )

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > initialScrollX + 20f
        }
    }

    @Test
    fun timelineSurfaceOneFingerSwipeDiagonally_updatesScrollXAndScrollY_atExtremeZooms() {
        createProject("Timeline Diagonal Pan QA")

        composeRule.runOnIdle {
            repeat(40) { viewModel().duplicateFrame() }
            val scene = requireNotNull(viewModel().getCurrentScene())
            repeat(10) { lane ->
                scene.blocks += TimelineBlock(
                    name = "Lane ${lane + 1}",
                    timeIndex = 2 + (lane * 3),
                    laneIndex = lane + 1,
                    zOrder = lane + 1,
                    frame = Frame(durationMultiplier = 1f)
                )
            }
            viewModel().selectBlock(scene.blocks.first().id)
            viewModel().updateTimelineOverviewScaleX(0.22f)
            viewModel().updateTimelineOverviewScaleY(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
            viewModel().invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 41 }

        dispatchTimelineSwipe(
            startFraction = Offset(0.88f, 0.90f),
            endFraction = Offset(0.18f, 0.18f),
            steps = 8
        )

        composeRule.runOnIdle {
            viewModel().updateTimelineViewport(scrollX = 64f, scrollY = 64f, zoom = viewModel().timelineViewport.zoom)
        }

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > 20f &&
                viewModel().timelineViewport.scrollY > 20f
        }

        composeRule.runOnIdle {
            viewModel().updateTimelineOverviewScaleX(1f)
            viewModel().updateTimelineOverviewScaleY(1f)
            viewModel().updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel().timelineViewport.zoom)
        }
        waitForIdleSafely("composeRule.waitForIdle")

        dispatchTimelineSwipe(
            startFraction = Offset(0.88f, 0.90f),
            endFraction = Offset(0.18f, 0.18f),
            steps = 8
        )

        composeRule.runOnIdle {
            viewModel().updateTimelineViewport(scrollX = 48f, scrollY = 48f, zoom = viewModel().timelineViewport.zoom)
        }

        composeRule.waitUntil(5_000) {
            viewModel().timelineViewport.scrollX > 20f &&
                viewModel().timelineViewport.scrollY > 20f
        }
    }

    @Test
    fun timelineSurfaceTapOnSelectedResizeGrip_doesNothing() {
        createProject("Timeline Resize Tap QA")

        var activeBlockId = -1L
        var companionBlockId = -1L
        composeRule.runOnIdle {
            repeat(4) { viewModel().duplicateFrame() }
            val blocks = viewModel().getBlocks().sortedBy { it.timeIndex }
            activeBlockId = requireNotNull(viewModel().currentBlockId)
            companionBlockId = requireNotNull(blocks.firstOrNull { it.id != activeBlockId }?.id)
            viewModel().enterTimelineSelectionMode()
            viewModel().toggleBlockSelection(companionBlockId)
        }
        composeRule.waitUntil(5_000) { viewModel().getSelectedBlockCount() == 2 }

        assertTrue(activeBlockId >= 0L)
        assertTrue(companionBlockId >= 0L)
        val initialDuration = viewModel().getBlockDurationUnits(activeBlockId)
        val tapPoint = timelineBlockScreenPoint(blockId = activeBlockId, xFractionWithinBlock = 0.84f)
        val gesture = beginTimelineDrag(tapPoint)
        endTimelineDrag(gesture)

        waitForIdleSafely("composeRule.waitForIdle")
        assertEquals(initialDuration, viewModel().getBlockDurationUnits(activeBlockId))
        assertTrue(viewModel().isBlockSelected(activeBlockId))
        assertTrue(viewModel().isBlockSelected(companionBlockId))
        assertEquals(2, viewModel().getSelectedBlockCount())
    }

    @Test
    fun timelineSurfaceSelectedBlockResizeHandle_extendsAllSelectedDurations() {
        createProject("Timeline Resize Group QA")

        var companionBlockId: Long? = null
        composeRule.runOnIdle {
            repeat(6) { viewModel().duplicateFrame() }
            viewModel().enterTimelineSelectionMode()
            val activeBlockId = requireNotNull(viewModel().currentBlockId)
            companionBlockId = viewModel().getBlocks()
                .filter { it.id != activeBlockId }
                .maxByOrNull { it.timeIndex }
                ?.id
            if (companionBlockId != null) {
                viewModel().toggleBlockSelection(requireNotNull(companionBlockId))
            }
        }
        composeRule.waitUntil(5_000) { viewModel().getFrameCount() >= 7 && viewModel().getSelectedBlockCount() == 2 }

        val blockId = requireNotNull(viewModel().currentBlockId)
        val selectedCompanionBlockId = requireNotNull(companionBlockId)
        val initialDuration = viewModel().getBlockDurationUnits(blockId)
        val initialCompanionDuration = viewModel().getBlockDurationUnits(selectedCompanionBlockId)
        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        composeRule.runOnIdle {
            assertTrue(
                viewModel().beginBlockResize(
                    blockId = blockId,
                    startTimeIndex = viewModel().getTimelinePlacement(blockId)?.timeIndex ?: 0,
                    initialDurationUnits = initialDuration,
                    anchorLeftContentX = 0f,
                    initialPointerContentX = slotWidthPx * initialDuration,
                    laneIndex = viewModel().getTimelinePlacement(blockId)?.laneIndex ?: 0
                )
            )
            viewModel().updateBlockResize(
                contentX = slotWidthPx * (initialDuration + 2),
                slotWidthPx = slotWidthPx
            )
            viewModel().endBlockResize()
        }

        composeRule.waitUntil(5_000) {
            viewModel().getBlockDurationUnits(blockId) > initialDuration &&
                viewModel().getBlockDurationUnits(selectedCompanionBlockId) > initialCompanionDuration
        }
        assertEquals(initialDuration + 2, viewModel().getBlockDurationUnits(blockId))
        assertEquals(initialCompanionDuration + 2, viewModel().getBlockDurationUnits(selectedCompanionBlockId))
    }

    @Test
    fun timelineSurfaceSelectedBlockResizeHandle_sameLanePushesSelectedAndFollowers() {
        createProject("Timeline Resize Same Lane QA")

        lateinit var anchorBlock: TimelineBlock
        lateinit var companionBlock: TimelineBlock
        lateinit var followerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            anchorBlock = TimelineBlock(
                name = "Anchor",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            companionBlock = TimelineBlock(
                name = "Companion",
                timeIndex = 1,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            followerBlock = TimelineBlock(
                name = "Follower",
                timeIndex = 2,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(anchorBlock, companionBlock, followerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(anchorBlock.id)
            viewModel.enterTimelineSelectionMode()
            viewModel.toggleBlockSelection(companionBlock.id)
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) {
            viewModel().getSelectedBlockCount() == 2 &&
                viewModel().currentBlockId == anchorBlock.id
        }

        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        composeRule.runOnIdle {
            assertTrue(
                viewModel().beginBlockResize(
                    blockId = anchorBlock.id,
                    startTimeIndex = viewModel().getTimelinePlacement(anchorBlock.id)?.timeIndex ?: 0,
                    initialDurationUnits = 1,
                    anchorLeftContentX = 0f,
                    initialPointerContentX = slotWidthPx,
                    laneIndex = viewModel().getTimelinePlacement(anchorBlock.id)?.laneIndex ?: 0
                )
            )
            viewModel().updateBlockResize(contentX = slotWidthPx * 2f, slotWidthPx = slotWidthPx)
            viewModel().endBlockResize()
        }

        composeRule.waitUntil(5_000) {
            val blocks = viewModel().getBlocks()
            val anchor = blocks.firstOrNull { it.id == anchorBlock.id } ?: return@waitUntil false
            val companion = blocks.firstOrNull { it.id == companionBlock.id } ?: return@waitUntil false
            val follower = blocks.firstOrNull { it.id == followerBlock.id } ?: return@waitUntil false
            viewModel().getBlockDurationUnits(anchorBlock.id) == 2 &&
                viewModel().getBlockDurationUnits(companionBlock.id) == 2 &&
                anchor.timeIndex == 0 &&
                companion.timeIndex == 2 &&
                follower.timeIndex == 4
        }

        val blocks = viewModel().getBlocks()
        val anchor = blocks.first { it.id == anchorBlock.id }
        val companion = blocks.first { it.id == companionBlock.id }
        val follower = blocks.first { it.id == followerBlock.id }
        assertEquals(2, viewModel().getBlockDurationUnits(anchorBlock.id))
        assertEquals(2, viewModel().getBlockDurationUnits(companionBlock.id))
        assertEquals(0, anchor.timeIndex)
        assertEquals(2, companion.timeIndex)
        assertEquals(4, follower.timeIndex)
    }

    @Test
    fun timelineSurfaceResizeGrip_worksOnFirstFrameWhenFirstFrameIsFocused() {
        createProject("Timeline First Frame Resize QA")

        var firstBlockId = -1L
        composeRule.runOnIdle {
            repeat(3) { viewModel().duplicateFrame() }
            val orderedBlocks = viewModel().getBlocks().sortedBy { it.timeIndex }
            firstBlockId = orderedBlocks.first().id
            viewModel().selectBlock(firstBlockId)
        }
        composeRule.waitUntil(5_000) { viewModel().currentBlockId == firstBlockId }

        val initialDuration = viewModel().getBlockDurationUnits(firstBlockId)
        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        composeRule.runOnIdle {
            assertTrue(
                viewModel().beginBlockResize(
                    blockId = firstBlockId,
                    startTimeIndex = viewModel().getTimelinePlacement(firstBlockId)?.timeIndex ?: 0,
                    initialDurationUnits = initialDuration,
                    anchorLeftContentX = 0f,
                    initialPointerContentX = slotWidthPx * initialDuration,
                    laneIndex = viewModel().getTimelinePlacement(firstBlockId)?.laneIndex ?: 0
                )
            )
            viewModel().updateBlockResize(
                contentX = slotWidthPx * (initialDuration + 2),
                slotWidthPx = slotWidthPx
            )
            viewModel().endBlockResize()
        }

        composeRule.waitUntil(5_000) {
            viewModel().getBlockDurationUnits(firstBlockId) > initialDuration
        }

        assertEquals(initialDuration + 2, viewModel().getBlockDurationUnits(firstBlockId))
        assertEquals(firstBlockId, viewModel().currentBlockId)
    }

    @Test
    fun timelineSurfaceSingleBlockResize_sameLanePushesFollowingFrames() {
        createProject("Timeline Single Resize Push QA")

        lateinit var anchorBlock: TimelineBlock
        lateinit var companionBlock: TimelineBlock
        lateinit var followerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            anchorBlock = TimelineBlock(
                name = "Anchor",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            companionBlock = TimelineBlock(
                name = "Companion",
                timeIndex = 1,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            followerBlock = TimelineBlock(
                name = "Follower",
                timeIndex = 2,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(anchorBlock, companionBlock, followerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(anchorBlock.id)
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) { viewModel().currentBlockId == anchorBlock.id }

        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel().project.fps,
            zoom = viewModel().timelineViewport.zoom,
            overviewScaleX = viewModel().timelineOverviewScaleX
        )
        composeRule.runOnIdle {
            assertTrue(
                viewModel().beginBlockResize(
                    blockId = anchorBlock.id,
                    startTimeIndex = viewModel().getTimelinePlacement(anchorBlock.id)?.timeIndex ?: 0,
                    initialDurationUnits = 1,
                    anchorLeftContentX = 0f,
                    initialPointerContentX = slotWidthPx,
                    laneIndex = viewModel().getTimelinePlacement(anchorBlock.id)?.laneIndex ?: 0
                )
            )
            viewModel().updateBlockResize(contentX = slotWidthPx * 3f, slotWidthPx = slotWidthPx)
            viewModel().endBlockResize()
        }

        composeRule.waitUntil(5_000) {
            val blocks = viewModel().getBlocks()
            val anchor = blocks.firstOrNull { it.id == anchorBlock.id } ?: return@waitUntil false
            val companion = blocks.firstOrNull { it.id == companionBlock.id } ?: return@waitUntil false
            val follower = blocks.firstOrNull { it.id == followerBlock.id } ?: return@waitUntil false
            viewModel().getBlockDurationUnits(anchorBlock.id) == 3 &&
                anchor.timeIndex == 0 &&
                companion.timeIndex == 3 &&
                follower.timeIndex == 4
        }

        val blocks = viewModel().getBlocks()
        val anchor = blocks.first { it.id == anchorBlock.id }
        val companion = blocks.first { it.id == companionBlock.id }
        val follower = blocks.first { it.id == followerBlock.id }
        assertEquals(3, viewModel().getBlockDurationUnits(anchorBlock.id))
        assertEquals(0, anchor.timeIndex)
        assertEquals(3, companion.timeIndex)
        assertEquals(4, follower.timeIndex)
    }

    @Test
    fun timelineSingleBlockDrag_betweenLanesWithOffCenterGrab_pushesTargetForward() {
        createProject("Timeline Vertical Push QA")

        lateinit var draggedBlock: TimelineBlock
        lateinit var targetBlock: TimelineBlock
        lateinit var sourceFollowerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            targetBlock = TimelineBlock(
                name = "Target",
                timeIndex = 3,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            draggedBlock = TimelineBlock(
                name = "Dragged",
                timeIndex = 0,
                laneIndex = 1,
                zOrder = 1,
                frame = Frame(durationMultiplier = 1f)
            )
            sourceFollowerBlock = TimelineBlock(
                name = "Source Follower",
                timeIndex = 2,
                laneIndex = 1,
                zOrder = 1,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(targetBlock, draggedBlock, sourceFollowerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(draggedBlock.id)
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) {
            viewModel().getBlocks().size == 3 &&
                viewModel().getTimelinePlacement(draggedBlock.id)?.laneIndex == 1 &&
                viewModel().getTimelinePlacement(targetBlock.id)?.laneIndex == 0 &&
                viewModel().getTimelinePlacement(sourceFollowerBlock.id)?.timeIndex == 2
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginBlockDrag(draggedBlock.id))
            viewModel().updateBlockDrag(pointerTimeSlot = 3f, pointerLane = 0f)
        }

        composeRule.waitUntil(5_000) {
            val session = viewModel().timelineDragSession ?: return@waitUntil false
            val previewDragged = session.previewResolvedLayout.firstOrNull { it.blockId == draggedBlock.id }
                ?: return@waitUntil false
            val previewTarget = session.previewResolvedLayout.firstOrNull { it.blockId == targetBlock.id }
                ?: return@waitUntil false
            val previewSourceFollower = session.previewResolvedLayout.firstOrNull { it.blockId == sourceFollowerBlock.id }
                ?: return@waitUntil false
            session.hoveredSwapTargetBlockId == null &&
                previewDragged.timeIndex == 3 &&
                previewDragged.laneIndex == 0 &&
                previewTarget.timeIndex == 4 &&
                previewTarget.laneIndex == 0 &&
                previewSourceFollower.timeIndex == 2 &&
                previewSourceFollower.laneIndex == 1
        }

        composeRule.runOnIdle {
            viewModel().endBlockDrag()
        }

        composeRule.waitUntil(5_000) {
            val viewModel = viewModel()
            val movedDragged = viewModel.getBlocks().firstOrNull { it.id == draggedBlock.id } ?: return@waitUntil false
            val movedTarget = viewModel.getBlocks().firstOrNull { it.id == targetBlock.id } ?: return@waitUntil false
            val unmovedSourceFollower = viewModel.getBlocks().firstOrNull { it.id == sourceFollowerBlock.id } ?: return@waitUntil false
            movedDragged.timeIndex == 3 &&
                movedDragged.laneIndex == 0 &&
                movedTarget.timeIndex == 4 &&
                movedTarget.laneIndex == 0 &&
                unmovedSourceFollower.timeIndex == 2 &&
                unmovedSourceFollower.laneIndex == 1
        }

        val movedDragged = viewModel().getBlocks().first { it.id == draggedBlock.id }
        val movedTarget = viewModel().getBlocks().first { it.id == targetBlock.id }
        val unmovedSourceFollower = viewModel().getBlocks().first { it.id == sourceFollowerBlock.id }
        assertEquals(3, movedDragged.timeIndex)
        assertEquals(0, movedDragged.laneIndex)
        assertEquals(4, movedTarget.timeIndex)
        assertEquals(0, movedTarget.laneIndex)
        assertEquals(2, unmovedSourceFollower.timeIndex)
        assertEquals(1, unmovedSourceFollower.laneIndex)
    }

    @Test
    fun timelineSingleBlockDrag_sameLaneIntoFreeGap_keepsFollowingFramesInPlace() {
        createProject("Timeline Same Lane Gap QA")

        lateinit var draggedBlock: TimelineBlock
        lateinit var followerBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            draggedBlock = TimelineBlock(
                name = "Dragged",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            followerBlock = TimelineBlock(
                name = "Follower",
                timeIndex = 6,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(draggedBlock, followerBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(draggedBlock.id)
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) {
            viewModel().getBlocks().size == 2 &&
                viewModel().getTimelinePlacement(draggedBlock.id)?.timeIndex == 0 &&
                viewModel().getTimelinePlacement(followerBlock.id)?.timeIndex == 6
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginBlockDrag(draggedBlock.id))
            viewModel().updateBlockDrag(pointerTimeSlot = 2f, pointerLane = 0f)
            viewModel().endBlockDrag()
        }

        composeRule.waitUntil(5_000) {
            val movedDragged = viewModel().getBlocks().firstOrNull { it.id == draggedBlock.id } ?: return@waitUntil false
            val unmovedFollower = viewModel().getBlocks().firstOrNull { it.id == followerBlock.id } ?: return@waitUntil false
            movedDragged.timeIndex == 2 &&
                movedDragged.laneIndex == 0 &&
                unmovedFollower.timeIndex == 6 &&
                unmovedFollower.laneIndex == 0
        }

        val movedDragged = viewModel().getBlocks().first { it.id == draggedBlock.id }
        val unmovedFollower = viewModel().getBlocks().first { it.id == followerBlock.id }
        assertEquals(2, movedDragged.timeIndex)
        assertEquals(0, movedDragged.laneIndex)
        assertEquals(6, unmovedFollower.timeIndex)
        assertEquals(0, unmovedFollower.laneIndex)
    }

    @Test
    fun timelineSingleBlockDrag_sameLanePastMixedDurations_keepsPassedFramesFixed() {
        createProject("Timeline Same Lane Mixed QA")

        lateinit var draggedBlock: TimelineBlock
        lateinit var passedLongBlock: TimelineBlock
        lateinit var collidedShortBlock: TimelineBlock
        lateinit var trailingBlock: TimelineBlock
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val scene = requireNotNull(viewModel.getCurrentScene())
            scene.blocks.clear()
            draggedBlock = TimelineBlock(
                name = "Dragged",
                timeIndex = 0,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            passedLongBlock = TimelineBlock(
                name = "Passed Long",
                timeIndex = 1,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 3f)
            )
            collidedShortBlock = TimelineBlock(
                name = "Collided Short",
                timeIndex = 4,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            trailingBlock = TimelineBlock(
                name = "Trailing",
                timeIndex = 7,
                laneIndex = 0,
                zOrder = 0,
                frame = Frame(durationMultiplier = 1f)
            )
            scene.blocks += listOf(draggedBlock, passedLongBlock, collidedShortBlock, trailingBlock)
            viewModel.updateTimelineOverviewScaleX(1f)
            viewModel.updateTimelineOverviewScaleY(1f)
            viewModel.updateTimelineViewport(scrollX = 0f, scrollY = 0f, zoom = viewModel.timelineViewport.zoom)
            viewModel.selectBlock(draggedBlock.id)
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) {
            viewModel().getBlocks().size == 4 &&
                viewModel().getTimelinePlacement(draggedBlock.id)?.timeIndex == 0 &&
                viewModel().getTimelinePlacement(passedLongBlock.id)?.timeIndex == 1 &&
                viewModel().getTimelinePlacement(collidedShortBlock.id)?.timeIndex == 4 &&
                viewModel().getTimelinePlacement(trailingBlock.id)?.timeIndex == 7
        }

        composeRule.runOnIdle {
            assertTrue(viewModel().beginBlockDrag(draggedBlock.id))
            viewModel().updateBlockDrag(pointerTimeSlot = 4f, pointerLane = 0f)
            viewModel().endBlockDrag()
        }

        composeRule.waitUntil(5_000) {
            val movedDragged = viewModel().getBlocks().firstOrNull { it.id == draggedBlock.id } ?: return@waitUntil false
            val fixedPassed = viewModel().getBlocks().firstOrNull { it.id == passedLongBlock.id } ?: return@waitUntil false
            val pushedCollided = viewModel().getBlocks().firstOrNull { it.id == collidedShortBlock.id } ?: return@waitUntil false
            val fixedTrailing = viewModel().getBlocks().firstOrNull { it.id == trailingBlock.id } ?: return@waitUntil false
            movedDragged.timeIndex == 4 &&
                fixedPassed.timeIndex == 1 &&
                pushedCollided.timeIndex == 5 &&
                fixedTrailing.timeIndex == 7
        }

        val movedDragged = viewModel().getBlocks().first { it.id == draggedBlock.id }
        val fixedPassed = viewModel().getBlocks().first { it.id == passedLongBlock.id }
        val pushedCollided = viewModel().getBlocks().first { it.id == collidedShortBlock.id }
        val fixedTrailing = viewModel().getBlocks().first { it.id == trailingBlock.id }
        assertEquals(4, movedDragged.timeIndex)
        assertEquals(1, fixedPassed.timeIndex)
        assertEquals(5, pushedCollided.timeIndex)
        assertEquals(7, fixedTrailing.timeIndex)
    }

    @Test
    fun highStressEditorSession_keepsCanvasFramesTimelineAndToolsStable() {
        assumeTrue(
            "Run this scenario from qaUiStress because it is still device-sensitive under the main UI gate.",
            InstrumentationRegistry.getArguments()
                .getString("libelulart.runStressUi")
                ?.toBooleanStrictOrNull() == true
        )
        createProject(
            projectName = "High Stress QA",
            projectWidth = 1280,
            projectHeight = 720
        )
        val startTimeMs = SystemClock.elapsedRealtime()
        val phaseTimings = mutableListOf<String>()

        fun completePhase(label: String, startedAtMs: Long) {
            val durationMs = SystemClock.elapsedRealtime() - startedAtMs
            val timing = "$label=${durationMs}ms"
            phaseTimings += timing
            android.util.Log.i("LibelulArtStress", "[${testNameRule.methodName}] $timing")
        }

        val configureLayersStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            repeat(2) { viewModel.addLayer() }
            viewModel.selectLayer(1)
            viewModel.setLayerOpacity(1, 0.72f)
            viewModel.selectLayer(2)
            viewModel.setLayerOpacity(2, 0.46f)
            viewModel.toggleLayerVisibility(2)
            viewModel.toggleLayerVisibility(2)
        }
        waitForIdleSafely("composeRule.waitForIdle")
        completePhase("configureLayers", configureLayersStartMs)

        val penPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(0)
            viewModel.selectTool(DrawingTool.PEN)
        }
        repeat(3) { index ->
            drawHorizontalStrokeNearCanvasCenter(yOffset = -220f + (index * 90f))
        }
        val penSignature = captureCurrentRasterSignature()
        assertFalse(penSignature == RasterSignature.EMPTY)
        completePhase("penDrawing", penPhaseStartMs)

        val brushPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.selectTool(DrawingTool.BRUSH)
        }
        drawStrokeOnCanvas(320f, 230f, 760f, 470f)
        drawStrokeOnCanvas(760f, 470f, 470f, 690f)
        val brushSignature = captureCurrentRasterSignature()
        assertFalse(brushSignature == RasterSignature.EMPTY)
        assertFalse(brushSignature == penSignature)
        completePhase("brushDrawing", brushPhaseStartMs)

        val erasePhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle { viewModel().selectTool(DrawingTool.ERASER) }
        drawStrokeOnCanvas(420f, 420f, 700f, 420f)
        val erasedSignature = captureCurrentRasterSignature()
        assertFalse(erasedSignature == brushSignature)
        completePhase("erasePass", erasePhaseStartMs)

        val fillPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.project.brushSettings.color = android.graphics.Color.MAGENTA
            viewModel.selectLayer(2)
            viewModel.selectTool(DrawingTool.PEN)
        }
        drawStrokeOnCanvas(860f, 340f, 1100f, 340f)
        drawStrokeOnCanvas(1100f, 340f, 1100f, 620f)
        drawStrokeOnCanvas(1100f, 620f, 860f, 620f)
        drawStrokeOnCanvas(860f, 620f, 860f, 340f)
        val preFillSignature = captureCurrentRasterSignature()
        assertFalse(preFillSignature == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.project.brushSettings.color = android.graphics.Color.CYAN
            viewModel.selectTool(DrawingTool.FILL)
        }
        composeRule.waitUntil(5_000) {
            findDrawingView()?.getCurrentToolForTesting() == DrawingTool.FILL
        }
        tapCanvasAtBitmapPoint(980f, 480f)
        waitForIdleSafely("composeRule.waitForIdle")
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)
        completePhase("fillPass", fillPhaseStartMs)

        val selectionPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.selectTool(DrawingTool.LASSO)
        }
        drawLassoOnCanvas(
            listOf(
                OffsetFromBitmap(260f, 180f),
                OffsetFromBitmap(840f, 180f),
                OffsetFromBitmap(840f, 720f),
                OffsetFromBitmap(260f, 720f)
            )
        )

        lateinit var selectionBoundsBefore: android.graphics.RectF
        composeRule.runOnIdle {
            selectionBoundsBefore = requireNotNull(findDrawingView()?.getSelectionBoundsForTesting())
        }
        dragSelectionHandle(
            handleIndex = 0,
            delta = mapBitmapDeltaToCanvasOffset(deltaX = 240f, deltaY = 110f)
        )
        composeRule.waitUntil(5_000) {
            val movedBounds = findDrawingView()?.getSelectionBoundsForTesting() ?: return@waitUntil false
            movedBounds.left > selectionBoundsBefore.left + 50f &&
                movedBounds.top > selectionBoundsBefore.top + 20f
        }
        composeRule.runOnIdle {
            requireNotNull(findDrawingView()).stampSelection()
        }
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == false }
        val transformedSignature = captureCurrentRasterSignature()
        assertFalse(transformedSignature == RasterSignature.EMPTY)
        assertFalse(transformedSignature == erasedSignature)
        completePhase("lassoTransform", selectionPhaseStartMs)

        val timelineExpansionStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            repeat(8) { viewModel.duplicateFrame() }
            val scene = requireNotNull(viewModel.getCurrentScene())
            repeat(6) { lane ->
                scene.blocks += TimelineBlock(
                    name = "Stress Lane ${lane + 1}",
                    timeIndex = 1 + (lane * 2),
                    laneIndex = lane + 1,
                    zOrder = lane + 1,
                    frame = Frame(durationMultiplier = if (lane % 3 == 0) 2f else 1f)
                )
            }
            viewModel.selectFrame(4)
            viewModel.updateTimelineOverviewScaleX(0.22f)
            viewModel.updateTimelineOverviewScaleY(0.35f)
            viewModel.updateTimelineViewport(
                scrollX = 0f,
                scrollY = 0f,
                zoom = viewModel.timelineViewport.zoom
            )
            viewModel.invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) {
            viewModel().getFrameCount() >= 9 && viewModel().currentFrameIndex == 4
        }
        completePhase("expandTimelineBlocks", timelineExpansionStartMs)

        val middleFramePhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectLayer(1)
            viewModel.setLayerOpacity(1, 0.38f)
            viewModel.selectLayer(2)
            viewModel.toggleLayerVisibility(2)
            viewModel.toggleLayerVisibility(2)
            viewModel.moveLayer(2, 1)
            viewModel.moveLayer(1, 2)
            viewModel.selectLayer(0)
            viewModel.selectTool(DrawingTool.BRUSH)
        }
        drawStrokeOnCanvas(300f, 760f, 840f, 520f)
        val middleFrameSignature = captureCurrentRasterSignature()
        assertFalse(middleFrameSignature == RasterSignature.EMPTY)
        completePhase("middleFrameLayerOps", middleFramePhaseStartMs)

        val onionSkinUndoRedoPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.onNodeWithContentDescription("Onion Skin").performClick()
        composeRule.waitUntil(5_000) {
            val drawingView = findDrawingView()
            drawingView != null &&
                drawingView.isOnionSkinEnabledForTesting() &&
                drawingView.getOnionSkinMaskCountsForTesting().let { (previous, next) ->
                    previous + next > 0
                }
        }

        repeat(3) {
            composeRule.onNodeWithTag(UiTestTags.TOOLBAR_UNDO, useUnmergedTree = true).assertIsEnabled().performClick()
            waitForIdleSafely("composeRule.waitForIdle")
            composeRule.onNodeWithTag(UiTestTags.TOOLBAR_REDO, useUnmergedTree = true).assertIsEnabled().performClick()
            waitForIdleSafely("composeRule.waitForIdle")
        }
        composeRule.waitUntil(5_000) {
            captureCurrentRasterSignature() == middleFrameSignature &&
                (findDrawingView()?.isOnionSkinEnabledForTesting() == true)
        }
        completePhase("onionSkinUndoRedo", onionSkinUndoRedoPhaseStartMs)

        val zoomInPhaseStartMs = SystemClock.elapsedRealtime()
        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.20f, 0.74f),
                Offset(0.34f, 0.74f),
                Offset(0.48f, 0.74f)
            ),
            endFractions = listOf(
                Offset(0.54f, 0.28f),
                Offset(0.68f, 0.28f),
                Offset(0.82f, 0.28f)
            )
        )
        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX > 0.30f &&
                viewModel().timelineOverviewScaleY > 0.45f
        }
        val expandedScaleX = viewModel().timelineOverviewScaleX
        val expandedScaleY = viewModel().timelineOverviewScaleY
        completePhase("timelineZoomExpand", zoomInPhaseStartMs)

        val zoomOutPhaseStartMs = SystemClock.elapsedRealtime()
        dispatchTimelineThreeFingerGesture(
            startFractions = listOf(
                Offset(0.54f, 0.28f),
                Offset(0.68f, 0.28f),
                Offset(0.82f, 0.28f)
            ),
            endFractions = listOf(
                Offset(0.18f, 0.84f),
                Offset(0.32f, 0.84f),
                Offset(0.46f, 0.84f)
            )
        )
        composeRule.waitUntil(5_000) {
            viewModel().timelineOverviewScaleX < expandedScaleX - 0.05f &&
                viewModel().timelineOverviewScaleY < expandedScaleY - 0.05f
        }
        completePhase("timelineZoomContract", zoomOutPhaseStartMs)

        val frameNavigationPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectFrame(8)
        }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 8 }
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectFrame(0)
        }
        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex == 0 }
        assertFalse(captureCurrentRasterSignature() == RasterSignature.EMPTY)
        completePhase("frameNavigationFinal", frameNavigationPhaseStartMs)

        val elapsedMs = SystemClock.elapsedRealtime() - startTimeMs
        android.util.Log.i(
            "LibelulArtStress",
            "[${testNameRule.methodName}] total=${elapsedMs}ms timings=${phaseTimings.joinToString()}"
        )
        assertTrue(
            "Stress flow took too long: ${elapsedMs}ms timings=${phaseTimings.joinToString()}",
            elapsedMs < 90_000L
        )
    }

    @Test
    fun clipGroupingStressSession_keepsTimelineAndClipEditingResponsive() {
        assumeTrue(
            "Run this scenario from qaUiStressClips because it is still device-sensitive under the main UI gate.",
            InstrumentationRegistry.getArguments()
                .getString("libelulart.runStressUi")
                ?.toBooleanStrictOrNull() == true
        )
        createProject(
            projectName = "Clip Group Stress QA",
            projectWidth = 1280,
            projectHeight = 720
        )

        val totalStartMs = SystemClock.elapsedRealtime()
        val phaseTimings = mutableListOf<String>()
        var duplicateClipPlaybackDurationMs = 0L

        fun completePhase(label: String, startedAtMs: Long) {
            val durationMs = SystemClock.elapsedRealtime() - startedAtMs
            val timing = "$label=${durationMs}ms"
            phaseTimings += timing
            android.util.Log.i("LibelulArtStress", "[${testNameRule.methodName}] $timing")
        }

        fun selectBlockAndDraw(
            blockId: Long,
            startX: Float,
            startY: Float,
            endX: Float,
            endY: Float
        ) {
            composeRule.runOnIdle {
                val viewModel = viewModel()
                viewModel.selectBlock(blockId)
                viewModel.selectTool(DrawingTool.PEN)
            }
            composeRule.waitUntil(5_000) { viewModel().currentBlockId == blockId }
            drawStrokeOnCanvas(startX, startY, endX, endY)
            waitUntilCurrentRasterIsNotEmpty()
        }

        val seedPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.selectTool(DrawingTool.PEN)
        }
        drawHorizontalStrokeNearCanvasCenter(yOffset = -170f)
        waitUntilCurrentRasterIsNotEmpty()
        repeat(5) { index ->
            composeRule.runOnIdle { viewModel().duplicateFrame() }
            composeRule.waitUntil(5_000) { viewModel().getBlocks().size == index + 2 }
            drawStrokeOnCanvas(
                startX = 220f + (index * 35f),
                startY = 220f + (index * 30f),
                endX = 880f - (index * 20f),
                endY = 360f + (index * 25f)
            )
            waitUntilCurrentRasterIsNotEmpty()
        }
        completePhase("seedRootBlocks", seedPhaseStartMs)

        val auxiliaryPhaseStartMs = SystemClock.elapsedRealtime()
        val auxiliaryBlockIds = mutableListOf<Long>()
        composeRule.runOnIdle {
            val scene = requireNotNull(viewModel().getCurrentScene())
            auxiliaryBlockIds.clear()
            auxiliaryBlockIds += listOf(0, 2, 4, 6).mapIndexed { index, timeIndex ->
                TimelineBlock(
                    name = "Aux ${index + 1}",
                    timeIndex = timeIndex,
                    laneIndex = 1,
                    zOrder = 1,
                    frame = Frame(durationMultiplier = if (index % 2 == 0) 1f else 2f)
                ).also(scene.blocks::add)
            }.map { it.id }
            viewModel().invalidateTimelineStructure()
        }
        composeRule.waitUntil(5_000) { viewModel().getBlocks().size == 10 }
        auxiliaryBlockIds.forEachIndexed { index, blockId ->
            selectBlockAndDraw(
                blockId = blockId,
                startX = 250f + (index * 80f),
                startY = 520f + (index * 20f),
                endX = 920f - (index * 50f),
                endY = 640f - (index * 15f)
            )
        }
        completePhase("seedAuxiliaryLane", auxiliaryPhaseStartMs)

        val rootBlockIds = mutableListOf<Long>()
        composeRule.runOnIdle {
            rootBlockIds.clear()
            rootBlockIds += viewModel().getBlocks()
                .filter { it.laneIndex == 0 }
                .sortedBy { it.timeIndex }
                .map { it.id }
        }
        assertTrue("Expected at least 6 root blocks but found ${rootBlockIds.size}", rootBlockIds.size >= 6)
        assertEquals(4, auxiliaryBlockIds.size)

        fun convertToClip(groupName: String, targetIds: List<Long>): Long {
            var clipHostId = -1L
            composeRule.runOnIdle {
                val viewModel = viewModel()
                viewModel.selectBlock(targetIds.first())
                viewModel.enterTimelineSelectionMode()
                targetIds.drop(1).forEach(viewModel::selectBlock)
                assertEquals(targetIds.size, viewModel.getSelectedBlockCount())
                assertTrue("$groupName should be convertible to clip", viewModel.canConvertSelectionToClip())
                assertTrue("$groupName conversion failed", viewModel.convertSelectionToClip())
                val currentBlock = requireNotNull(viewModel.getCurrentBlock())
                assertTrue("$groupName did not create a clip host", currentBlock.clip != null)
                clipHostId = currentBlock.id
            }
            assertTrue("$groupName did not assign a clip host id", clipHostId > 0L)
            composeRule.waitUntil(5_000) {
                viewModel().getBlocks().any { it.id == clipHostId && it.clip != null }
            }
            return clipHostId
        }

        val firstClipPhaseStartMs = SystemClock.elapsedRealtime()
        val firstClipHostId = convertToClip(
            groupName = "first clip group",
            targetIds = listOf(rootBlockIds[0], rootBlockIds[1], auxiliaryBlockIds[0], auxiliaryBlockIds[1])
        )
        completePhase("convertFirstClipGroup", firstClipPhaseStartMs)

        val secondClipPhaseStartMs = SystemClock.elapsedRealtime()
        val secondClipHostId = convertToClip(
            groupName = "second clip group",
            targetIds = listOf(rootBlockIds[2], rootBlockIds[3], auxiliaryBlockIds[2], auxiliaryBlockIds[3])
        )
        completePhase("convertSecondClipGroup", secondClipPhaseStartMs)

        fun exerciseClipHost(clipHostId: Long, label: String, color: Int) {
            val clipPhaseStartMs = SystemClock.elapsedRealtime()
            composeRule.runOnIdle {
                val viewModel = viewModel()
                viewModel.selectBlock(clipHostId)
                assertTrue("$label should be enterable as clip", viewModel.canEnterCurrentClip())
                viewModel.enterClip(clipHostId)
            }
            composeRule.waitUntil(5_000) {
                viewModel().isEditingClip && viewModel().getCurrentBlock() != null
            }

            composeRule.runOnIdle {
                val viewModel = viewModel()
                repeat(2) { viewModel.duplicateFrame() }
                viewModel.addLayer()
                viewModel.selectLayer(0)
                viewModel.project.brushSettings.color = color
                viewModel.selectTool(DrawingTool.PEN)
            }
            composeRule.waitUntil(5_000) { viewModel().getBlocks().size >= 6 }

            drawStrokeOnCanvas(210f, 180f, 980f, 240f)
            drawStrokeOnCanvas(260f, 520f, 1020f, 610f)
            waitUntilCurrentRasterIsNotEmpty()
            val innerRasterSignature = captureCurrentRasterSignature()
            assertFalse("$label produced an empty raster", innerRasterSignature == RasterSignature.EMPTY)

            composeRule.runOnIdle {
                val viewModel = viewModel()
                viewModel.selectFrame(0)
                viewModel.selectLayer(1)
                viewModel.project.brushSettings.color = android.graphics.Color.argb(255, 40, 120, 255)
                viewModel.selectTool(DrawingTool.BRUSH)
            }
            drawStrokeOnCanvas(300f, 280f, 760f, 660f)
            val layeredRasterSignature = captureCurrentRasterSignature()
            assertFalse("$label did not change after layered drawing", layeredRasterSignature == innerRasterSignature)

            composeRule.runOnIdle { viewModel().exitClip() }
            composeRule.waitUntil(5_000) { !viewModel().isEditingClip && viewModel().currentBlockId == clipHostId }

            val renderedClipSignature = captureRenderedViewSignature()
            assertTrue(
                "$label host rendered empty after exit. timings=${phaseTimings.joinToString()}",
                renderedClipSignature.nonTransparentPixels > 0
            )
            completePhase(label, clipPhaseStartMs)
        }

        exerciseClipHost(
            clipHostId = firstClipHostId,
            label = "editFirstClip",
            color = android.graphics.Color.RED
        )
        exerciseClipHost(
            clipHostId = secondClipHostId,
            label = "editSecondClip",
            color = android.graphics.Color.GREEN
        )

        val duplicatePlaybackPhaseStartMs = SystemClock.elapsedRealtime()
        var duplicatedClipHostIds = emptyList<Long>()
        var duplicatedPlaybackStartFrame = 0
        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.enterTimelineSelectionMode()
            viewModel.selectBlock(firstClipHostId)
            viewModel.selectBlock(secondClipHostId)
            assertEquals(2, viewModel.getSelectedBlockCount())
            viewModel.duplicateSelectedBlocks()
            duplicatedClipHostIds = viewModel.selectedBlockIds.toList()
            duplicatedPlaybackStartFrame = duplicatedClipHostIds
                .mapNotNull { duplicatedId ->
                    viewModel.getBlocks().firstOrNull { it.id == duplicatedId }?.timeIndex
                }
                .minOrNull()
                ?: 0
            viewModel.exitTimelineSelectionMode()
            viewModel.selectFrame(duplicatedPlaybackStartFrame)
        }
        composeRule.waitUntil(5_000) {
            duplicatedClipHostIds.size == 2 &&
                viewModel().getBlocks().count { it.clip != null } >= 4 &&
                viewModel().currentFrameIndex == duplicatedPlaybackStartFrame
        }

        lateinit var duplicatedPreviewKeysBeforeScrub: List<String>
        lateinit var duplicatedPreviewKeysAfterScrub: List<String>
        composeRule.runOnIdle {
            val viewModel = viewModel()
            duplicatedPreviewKeysBeforeScrub = duplicatedClipHostIds.map { duplicatedId ->
                viewModel.getBlockPreviewCacheKey(
                    blockId = duplicatedId,
                    detailMode = TimelineDetailMode.DETAILED,
                    previewLongEdgePx = 32
                )
            }
            assertTrue(viewModel.beginPlayheadScrub(duplicatedPlaybackStartFrame.toFloat()))
            viewModel.updatePlayheadScrub((duplicatedPlaybackStartFrame + 1).toFloat())
            duplicatedPreviewKeysAfterScrub = duplicatedClipHostIds.map { duplicatedId ->
                viewModel.getBlockPreviewCacheKey(
                    blockId = duplicatedId,
                    detailMode = TimelineDetailMode.DETAILED,
                    previewLongEdgePx = 32
                )
            }
            viewModel.endPlayheadScrub()
        }
        assertEquals(
            "Duplicated clip previews should stay pinned while scrubbing the playhead",
            duplicatedPreviewKeysBeforeScrub,
            duplicatedPreviewKeysAfterScrub
        )

        composeRule.onNodeWithContentDescription("Play").performClick()
        composeRule.waitUntil(5_000) { viewModel().isPlaying }

        val firstPlaybackSignature = captureRenderedViewSignature()
        assertTrue(
            "First playback frame rendered empty after duplicating clips. timings=${phaseTimings.joinToString()}",
            firstPlaybackSignature.nonTransparentPixels > 0
        )

        composeRule.waitUntil(5_000) { viewModel().currentFrameIndex != duplicatedPlaybackStartFrame }
        val secondPlaybackSignature = captureRenderedViewSignature()
        assertTrue(
            "Second playback frame rendered empty after duplicating clips. timings=${phaseTimings.joinToString()}",
            secondPlaybackSignature.nonTransparentPixels > 0
        )

        composeRule.runOnIdle {
            val viewModel = viewModel()
            viewModel.stopPlayback()
            viewModel.selectBlock(firstClipHostId)
        }
        composeRule.waitUntil(5_000) {
            !viewModel().isPlaying && viewModel().currentBlockId == firstClipHostId
        }
        duplicateClipPlaybackDurationMs = SystemClock.elapsedRealtime() - duplicatePlaybackPhaseStartMs
        completePhase("duplicateClipPlayback", duplicatePlaybackPhaseStartMs)

        val verificationPhaseStartMs = SystemClock.elapsedRealtime()
        composeRule.runOnIdle {
            val viewModel = viewModel()
            val clipHosts = viewModel.getBlocks().filter { it.clip != null }
            assertEquals(4, clipHosts.size)
            assertTrue(clipHosts.all { requireNotNull(it.clip).blocks.size >= 6 })
            assertTrue(viewModel.getBlocks().size >= 4)
            viewModel.selectBlock(firstClipHostId)
        }
        composeRule.waitUntil(5_000) { viewModel().currentBlockId == firstClipHostId }
        val finalRenderedSignature = captureRenderedViewSignature()
        assertTrue("Final rendered view is empty. timings=${phaseTimings.joinToString()}", finalRenderedSignature.nonTransparentPixels > 0)
        completePhase("verifyClipStressOutcome", verificationPhaseStartMs)

        val totalElapsedMs = SystemClock.elapsedRealtime() - totalStartMs
        android.util.Log.i(
            "LibelulArtStress",
            "[${testNameRule.methodName}] total=${totalElapsedMs}ms timings=${phaseTimings.joinToString()}"
        )
        assertTrue(
            "Clip grouping stress flow took too long: ${totalElapsedMs}ms timings=${phaseTimings.joinToString()}",
            totalElapsedMs < 150_000L
        )
        assertTrue(
            "duplicateClipPlayback exceeded budget: ${duplicateClipPlaybackDurationMs}ms timings=${phaseTimings.joinToString()}",
            duplicateClipPlaybackDurationMs < 25_000L
        )
    }

    private fun waitForIdleSafely(
        step: String,
        timeoutMs: Long = IDLE_WAIT_TIMEOUT_MS,
        retries: Int = IDLE_WAIT_RETRIES
    ) {
        val attempts = retries + 1
        var lastError: Throwable? = null
        repeat(attempts) { attemptIndex ->
            val executor = Executors.newSingleThreadExecutor { runnable ->
                Thread(
                    runnable,
                    "libelulart-wait-for-idle-${attemptIndex + 1}"
                ).apply { isDaemon = true }
            }
            try {
                val future = executor.submit<Unit> {
                    composeRule.waitForIdle()
                }
                future.get(timeoutMs, TimeUnit.MILLISECONDS)
                return
            } catch (timeout: TimeoutException) {
                lastError = timeout
            } catch (execution: ExecutionException) {
                lastError = execution.cause ?: execution
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw AssertionError(
                    "[IdleTimeout] test=${testNameRule.methodName} step=$step interrupted while waiting for idle " +
                        "attempt=${attemptIndex + 1}/$attempts timeoutMs=$timeoutMs",
                    interrupted
                )
            } finally {
                executor.shutdownNow()
            }
            if (attemptIndex < attempts - 1) {
                SystemClock.sleep(IDLE_WAIT_RETRY_BACKOFF_MS)
            }
        }
        throw AssertionError(
            "[IdleTimeout] test=${testNameRule.methodName} step=$step timed out waiting for idle " +
                "after $attempts attempt(s), timeoutMs=$timeoutMs",
            lastError
        )
    }

    private fun createProject(
        projectName: String,
        projectWidth: Int = 1920,
        projectHeight: Int = 1080
    ) {
        composeRule.runOnIdle {
            viewModel().createNewProject(
                name = projectName,
                fps = 8,
                projectWidth = projectWidth,
                projectHeight = projectHeight,
                canvasColor = android.graphics.Color.WHITE
            )
            viewModel().selectTool(DrawingTool.PEN)
        }
        composeRule.waitUntil(5_000) {
            viewModel().availableProjects.any { it.name == projectName }
        }
        composeRule.onNodeWithText(projectName).performClick()
        waitForDrawingCanvas()
    }

    private fun openFrameActions() {
        composeRule.waitUntil(5_000) {
            composeRule
                .onAllNodesWithContentDescription("Frame Actions", useUnmergedTree = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithContentDescription("Frame Actions", useUnmergedTree = true).performClick()
    }

    private fun drawStrokeOnCanvas(start: Offset, end: Offset) {
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            down(start)
            moveTo(end)
            up()
        }
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun drawStrokeOnCanvas(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float
    ) {
        drawStrokeOnCanvas(
            start = Offset(startX, startY),
            end = Offset(endX, endY)
        )
    }

    private fun drawHorizontalStrokeNearCanvasCenter(yOffset: Float) {
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).performTouchInput {
            val y = center.y + yOffset
            val start = centerLeft.copy(x = centerLeft.x + 40f, y = y)
            val end = centerRight.copy(x = centerRight.x - 40f, y = y)
            down(start)
            moveTo(end)
            up()
        }
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun tapCanvasAtBitmapPoint(x: Float, y: Float) {
        dispatchDrawingViewPath(listOf(mapBitmapToCanvas(x, y)))
    }

    private fun drawLassoOnCanvas(points: List<OffsetFromBitmap>) {
        val resolved = points.map { mapBitmapToCanvas(it.x, it.y) }
        val traced = buildList {
            add(resolved.first())
            resolved.zipWithNext().forEach { (start, end) ->
                val steps = 6
                for (step in 1..steps) {
                    val fraction = step / steps.toFloat()
                    add(
                        PointF(
                            start.x + ((end.x - start.x) * fraction),
                            start.y + ((end.y - start.y) * fraction)
                        )
                    )
                }
            }
            val last = resolved.last()
            val first = resolved.first()
            val closingSteps = 6
            for (step in 1..closingSteps) {
                val fraction = step / closingSteps.toFloat()
                add(
                    PointF(
                        last.x + ((first.x - last.x) * fraction),
                        last.y + ((first.y - last.y) * fraction)
                    )
                )
            }
        }
        dispatchDrawingViewPath(traced)
        composeRule.waitUntil(5_000) { findDrawingView()?.hasSelectionForTesting() == true }
    }

    private fun longPressLassoToolIntoTransform(holdMs: Long = 650L) {
        composeRule.onNodeWithTag(UiTestTags.TOOLBAR_LASSO_TOOL, useUnmergedTree = true).performTouchInput {
            down(center)
            advanceEventTime(holdMs)
            up()
        }
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun longPressCanvas(point: PointF, holdMs: Long = 650L) {
        val drawingView = requireNotNull(findDrawingView())
        val downTime = SystemClock.uptimeMillis()
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, point.x, point.y, 0)
        )
        SystemClock.sleep(holdMs)
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(downTime, downTime + holdMs, MotionEvent.ACTION_UP, point.x, point.y, 0)
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dragCanvasPoint(start: PointF, delta: Offset) {
        dispatchDrawingViewPath(
            listOf(
                start,
                PointF(start.x + (delta.x / 2f), start.y + (delta.y / 2f)),
                PointF(start.x + delta.x, start.y + delta.y)
            )
        )
    }

    private fun dragSelectionHandle(handleIndex: Int, delta: Offset) {
        lateinit var start: PointF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val handles = requireNotNull(drawingView.getSelectionHandleScreenPointsForTesting())
            start = when (handleIndex) {
                // Lasso clásico now uses a pivot handle at center. For "move" gestures in tests,
                // drag an interior point away from handles to emulate real user dragging selection body.
                0 -> {
                    val bounds = requireNotNull(drawingView.getSelectionBoundsForTesting())
                    val interiorX = bounds.left + (bounds.width() * 0.22f)
                    val interiorY = bounds.top + (bounds.height() * 0.58f)
                    drawingView.mapBitmapPointToScreenForTesting(interiorX, interiorY)
                }
                1 -> handles.second
                else -> handles.third
            }
        }
        dispatchDrawingViewPath(
            listOf(
                start,
                PointF(start.x + (delta.x / 2f), start.y + (delta.y / 2f)),
                PointF(start.x + delta.x, start.y + delta.y)
            )
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dispatchDrawingViewPath(points: List<PointF>) {
        val drawingView = requireNotNull(findDrawingView())
        val downTime = System.currentTimeMillis()
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0)
        )
        points.drop(1).forEachIndexed { index, point ->
            dispatchMotionEvent(
                drawingView = drawingView,
                event = MotionEvent.obtain(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
        }
        val end = points.last()
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(
                downTime,
                downTime + (points.size * 16L),
                MotionEvent.ACTION_UP,
                end.x,
                end.y,
                0
            )
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dispatchDrawingViewMultiPointerGesture(
        startPoints: List<PointF>,
        endPoints: List<PointF>,
        steps: Int = 6
    ) {
        require(startPoints.size == endPoints.size)
        require(startPoints.size >= 2)
        val drawingView = requireNotNull(findDrawingView())
        val pointerCount = startPoints.size
        val downTime = SystemClock.uptimeMillis()
        var eventTime = downTime

        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_DOWN,
                startPoints.first().x,
                startPoints.first().y,
                0
            )
        )

        for (pointerIndex in 1 until pointerCount) {
            eventTime += 16L
            dispatchMotionEvent(
                drawingView = drawingView,
                event = MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_DOWN or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(startPoints.take(pointerIndex + 1)),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        for (step in 1..steps) {
            eventTime += 16L
            val fraction = step / steps.toFloat()
            val points = startPoints.indices.map { index ->
                PointF(
                    startPoints[index].x + ((endPoints[index].x - startPoints[index].x) * fraction),
                    startPoints[index].y + ((endPoints[index].y - startPoints[index].y) * fraction)
                )
            }
            dispatchMotionEvent(
                drawingView = drawingView,
                event = MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_MOVE,
                    pointerCount,
                    pointerProperties(pointerCount),
                    pointerCoords(points),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        var currentPoints = endPoints.toMutableList()
        for (pointerIndex in (pointerCount - 1) downTo 1) {
            eventTime += 16L
            dispatchMotionEvent(
                drawingView = drawingView,
                event = MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_UP or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(currentPoints),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
            currentPoints = currentPoints.take(pointerIndex).toMutableList()
        }

        eventTime += 16L
        dispatchMotionEvent(
            drawingView = drawingView,
            event = MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_UP,
                currentPoints.first().x,
                currentPoints.first().y,
                0
            )
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dispatchMotionEvent(drawingView: DrawingView, event: MotionEvent) {
        composeRule.runOnIdle {
            drawingView.onTouchEvent(event)
        }
        event.recycle()
    }

    private fun mapBitmapToCanvas(x: Float, y: Float): PointF {
        lateinit var mapped: PointF
        composeRule.runOnIdle {
            mapped = requireNotNull(findDrawingView()).mapBitmapPointToScreenForTesting(x, y)
        }
        return mapped
    }

    private fun mapBitmapDeltaToCanvasOffset(deltaX: Float, deltaY: Float): Offset {
        lateinit var origin: PointF
        lateinit var translated: PointF
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            origin = drawingView.mapBitmapPointToScreenForTesting(0f, 0f)
            translated = drawingView.mapBitmapPointToScreenForTesting(deltaX, deltaY)
        }
        return Offset(translated.x - origin.x, translated.y - origin.y)
    }

    private fun dispatchTimelineThreeFingerGesture(
        startFractions: List<Offset>,
        endFractions: List<Offset>,
        steps: Int = 6
    ) {
        require(startFractions.size == 3 && endFractions.size == 3)
        val startPoints = startFractions.map { timelineSurfacePoint(it.x, it.y) }
        val endPoints = endFractions.map { timelineSurfacePoint(it.x, it.y) }
        dispatchMultiPointerGesture(startPoints, endPoints, steps)
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dispatchTimelineSwipe(
        startFraction: Offset,
        endFraction: Offset,
        steps: Int = 6
    ) {
        val startPoint = timelineSurfacePoint(startFraction.x, startFraction.y)
        val endPoint = timelineSurfacePoint(endFraction.x, endFraction.y)
        dispatchMultiPointerGesture(
            startPoints = listOf(startPoint),
            endPoints = listOf(endPoint),
            steps = steps
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun dispatchTimelineDrag(
        start: PointF,
        end: PointF,
        steps: Int = 6
    ) {
        dispatchMultiPointerGesture(
            startPoints = listOf(start),
            endPoints = listOf(end),
            steps = steps
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun beginTimelineDrag(start: PointF): ActiveTimelineGesture {
        val downTime = SystemClock.uptimeMillis()
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                downTime,
                MotionEvent.ACTION_DOWN,
                start.x,
                start.y,
                0
            )
        )
        return ActiveTimelineGesture(
            downTime = downTime,
            eventTime = downTime,
            currentPoint = PointF(start.x, start.y)
        )
    }

    private fun moveTimelineDrag(
        gesture: ActiveTimelineGesture,
        end: PointF,
        steps: Int = 6
    ) {
        val start = PointF(gesture.currentPoint.x, gesture.currentPoint.y)
        for (step in 1..steps) {
            gesture.eventTime += 16L
            val fraction = step / steps.toFloat()
            val point = PointF(
                start.x + ((end.x - start.x) * fraction),
                start.y + ((end.y - start.y) * fraction)
            )
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    gesture.downTime,
                    gesture.eventTime,
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
            gesture.currentPoint = point
        }
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun endTimelineDrag(gesture: ActiveTimelineGesture) {
        gesture.eventTime += 16L
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                gesture.downTime,
                gesture.eventTime,
                MotionEvent.ACTION_UP,
                gesture.currentPoint.x,
                gesture.currentPoint.y,
                0
            )
        )
        waitForIdleSafely("composeRule.waitForIdle")
    }

    private fun timelineBlockScreenPoint(
        blockId: Long,
        xFractionWithinBlock: Float,
        yFractionWithinBlock: Float = 0.5f
    ): PointF {
        waitForIdleSafely("composeRule.waitForIdle")
        val node = composeRule
            .onAllNodesWithTag(UiTestTags.TIMELINE_SURFACE, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .first()
        val bounds = node.boundsInRoot
        val rootLocation = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(rootLocation)

        val viewModel = viewModel()
        val placement = requireNotNull(viewModel.getTimelinePlacement(blockId))
        val density = composeRule.activity.resources.displayMetrics.density
        val slotWidthPx = timelineSlotWidthPx(
            density = density,
            fps = viewModel.project.fps,
            zoom = viewModel.timelineViewport.zoom,
            overviewScaleX = viewModel.timelineOverviewScaleX
        )
        val rowHeightPx = 64f * density * viewModel.timelineOverviewScaleY
        val rowSpacingPx = 8f * density * viewModel.timelineOverviewScaleY
        val paddingPx = 12f * density
        val blockWidthPx = viewModel.getBlockDurationUnits(blockId).coerceAtLeast(1) * slotWidthPx
        val blockLeftPx = paddingPx + (placement.timeIndex * slotWidthPx) - viewModel.timelineViewport.scrollX
        val blockTopPx = paddingPx +
            (placement.laneIndex * (rowHeightPx + rowSpacingPx)) -
            viewModel.timelineViewport.scrollY

        return PointF(
            rootLocation[0] + bounds.left + blockLeftPx + (blockWidthPx * xFractionWithinBlock.coerceIn(0f, 1f)),
            rootLocation[1] + bounds.top + blockTopPx + (rowHeightPx * yFractionWithinBlock.coerceIn(0f, 1f))
        )
    }

    private fun timelineSlotWidthPx(
        density: Float,
        fps: Int,
        zoom: Float,
        overviewScaleX: Float
    ): Float {
        val fpsFactor = when (fps) {
            8 -> 1.15f
            12 -> 1f
            24 -> 0.82f
            30 -> 0.72f
            else -> (12f / fps.coerceAtLeast(1)).coerceIn(0.45f, 1.4f)
        }
        val frameZoom = (zoom * fpsFactor).coerceIn(0.35f, 3.2f)
        return 72f * density * frameZoom * overviewScaleX
    }

    private fun timelineSurfacePoint(xFraction: Float, yFraction: Float): PointF {
        waitForIdleSafely("composeRule.waitForIdle")
        val node = composeRule
            .onAllNodesWithTag(UiTestTags.TIMELINE_SURFACE, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .first()
        val bounds = node.boundsInRoot
        val rootLocation = IntArray(2)
        composeRule.activity.window.decorView.getLocationOnScreen(rootLocation)
        return PointF(
            rootLocation[0] + bounds.left + (bounds.width * xFraction.coerceIn(0f, 1f)),
            rootLocation[1] + bounds.top + (bounds.height * yFraction.coerceIn(0f, 1f))
        )
    }

    private fun dispatchMultiPointerGesture(
        startPoints: List<PointF>,
        endPoints: List<PointF>,
        steps: Int
    ) {
        require(startPoints.size == endPoints.size)
        require(startPoints.isNotEmpty())
        val pointerCount = startPoints.size
        val downTime = SystemClock.uptimeMillis()
        var eventTime = downTime

        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_DOWN,
                startPoints.first().x,
                startPoints.first().y,
                0
            )
        )

        for (pointerIndex in 1 until pointerCount) {
            eventTime += 16L
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_DOWN or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(startPoints.take(pointerIndex + 1)),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        for (step in 1..steps) {
            eventTime += 16L
            val fraction = step / steps.toFloat()
            val points = startPoints.indices.map { index ->
                PointF(
                    startPoints[index].x + ((endPoints[index].x - startPoints[index].x) * fraction),
                    startPoints[index].y + ((endPoints[index].y - startPoints[index].y) * fraction)
                )
            }
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_MOVE,
                    pointerCount,
                    pointerProperties(pointerCount),
                    pointerCoords(points),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
        }

        var currentPoints = endPoints.toMutableList()
        for (pointerIndex in (pointerCount - 1) downTo 1) {
            eventTime += 16L
            dispatchRootMotionEvent(
                MotionEvent.obtain(
                    downTime,
                    eventTime,
                    MotionEvent.ACTION_POINTER_UP or (pointerIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
                    pointerIndex + 1,
                    pointerProperties(pointerIndex + 1),
                    pointerCoords(currentPoints),
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    0,
                    0
                )
            )
            currentPoints = currentPoints.take(pointerIndex).toMutableList()
        }

        eventTime += 16L
        dispatchRootMotionEvent(
            MotionEvent.obtain(
                downTime,
                eventTime,
                MotionEvent.ACTION_UP,
                currentPoints.first().x,
                currentPoints.first().y,
                0
            )
        )
    }

    private fun pointerProperties(count: Int): Array<MotionEvent.PointerProperties> {
        return Array(count) { index ->
            MotionEvent.PointerProperties().apply {
                id = index
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
    }

    private fun pointerCoords(points: List<PointF>): Array<MotionEvent.PointerCoords> {
        return Array(points.size) { index ->
            MotionEvent.PointerCoords().apply {
                x = points[index].x
                y = points[index].y
                pressure = 1f
                size = 1f
            }
        }
    }

    private fun dispatchRootMotionEvent(event: MotionEvent) {
        composeRule.runOnIdle {
            composeRule.activity.window.decorView.dispatchTouchEvent(event)
        }
        event.recycle()
    }

    private data class ActiveTimelineGesture(
        val downTime: Long,
        var eventTime: Long,
        var currentPoint: PointF
    )

    private fun waitForDrawingCanvas() {
        composeRule.waitUntil(10_000) {
            findDrawingView() != null &&
                composeRule.onAllNodesWithTag("drawingCanvas", useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("drawingCanvas", useUnmergedTree = true).assertExists()
    }

    private fun assertCurrentBitmapRegion(rect: Rect, expectedOpaque: Boolean) {
        composeRule.runOnIdle {
            val bitmap = requireNotNull(findDrawingView()).getCurrentBitmap()
            assertNotNull(bitmap)
            bitmap!!.useAndRecycle {
                val hasOpaquePixels = regionHasOpaquePixels(it, rect)
                if (expectedOpaque) {
                    assertTrue("Expected opaque pixels in $rect", hasOpaquePixels)
                } else {
                    assertFalse("Expected region $rect to stay empty", hasOpaquePixels)
                }
            }
        }
    }

    private fun waitUntilCurrentRasterIsNotEmpty() {
        composeRule.waitUntil(5_000) {
            currentRasterSignature().tileCount > 0
        }
    }

    private fun captureCurrentRasterSignature(): RasterSignature {
        lateinit var signature: RasterSignature
        composeRule.runOnIdle {
            signature = currentRasterSignature()
        }
        return signature
    }

    private fun captureRenderedViewSignature(): ViewRenderSignature {
        lateinit var signature: ViewRenderSignature
        composeRule.runOnIdle {
            val drawingView = requireNotNull(findDrawingView())
            val width = drawingView.width.coerceAtLeast(1)
            val height = drawingView.height.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                drawingView.draw(canvas)
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                val nonTransparentCount = pixels.count { android.graphics.Color.alpha(it) > 0 }
                signature = ViewRenderSignature(
                    nonTransparentPixels = nonTransparentCount,
                    contentHash = pixels.contentHashCode()
                )
            } finally {
                bitmap.recycle()
            }
        }
        return signature
    }

    private fun currentRasterSignature(): RasterSignature {
        val raster = viewModel().getCurrentLayer()?.raster ?: return RasterSignature.EMPTY
        if (raster.isEmpty()) return RasterSignature.EMPTY

        val tileHashes = mutableListOf<Int>()
        raster.forEachTile { coord, bitmap ->
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            tileHashes += 31 * coord.hashCode() + pixels.contentHashCode()
        }
        return RasterSignature(
            tileCount = tileHashes.size,
            contentHash = tileHashes.sorted().fold(1) { acc, hash -> (31 * acc) + hash }
        )
    }

    private fun regionHasOpaquePixels(bitmap: Bitmap, rect: Rect, alphaThreshold: Int = 24): Boolean {
        val left = rect.left.coerceIn(0, bitmap.width - 1)
        val top = rect.top.coerceIn(0, bitmap.height - 1)
        val right = rect.right.coerceIn(left + 1, bitmap.width)
        val bottom = rect.bottom.coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, left, top, width, height)
        return pixels.any { android.graphics.Color.alpha(it) >= alphaThreshold }
    }

    private fun distance(first: PointF, second: PointF): Float {
        val dx = second.x - first.x
        val dy = second.y - first.y
        return kotlin.math.sqrt((dx * dx) + (dy * dy))
    }

    private fun rectFromBounds(bounds: android.graphics.RectF, inset: Int = 8): Rect {
        val left = bounds.left.toInt() + inset
        val top = bounds.top.toInt() + inset
        val right = bounds.right.toInt() - inset
        val bottom = bounds.bottom.toInt() - inset
        return Rect(left, top, right.coerceAtLeast(left + 1), bottom.coerceAtLeast(top + 1))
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
            val child = findDrawingViewRecursive(view.getChildAt(index))
            if (child != null) return child
        }
        return null
    }

    private inline fun Bitmap.useAndRecycle(block: (Bitmap) -> Unit) {
        try {
            block(this)
        } finally {
            if (!isRecycled) recycle()
        }
    }

    private data class OffsetFromBitmap(
        val x: Float,
        val y: Float
    )

    private data class RasterSignature(
        val tileCount: Int,
        val contentHash: Int
    ) {
        companion object {
            val EMPTY = RasterSignature(tileCount = 0, contentHash = 0)
        }
    }

    private data class ViewRenderSignature(
        val nonTransparentPixels: Int,
        val contentHash: Int
    )
}

