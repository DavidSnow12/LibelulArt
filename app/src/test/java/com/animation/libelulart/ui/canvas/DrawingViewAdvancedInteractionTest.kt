package com.animation.libelulart.ui.canvas

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PointF
import android.graphics.Rect
import android.os.Looper
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.test.assertBitmapHasVisiblePixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingViewAdvancedInteractionTest {

    private lateinit var context: Context
    private lateinit var view: DrawingView
    private lateinit var raster: TiledLayerRaster

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = DrawingView(context)
        raster = TiledLayerRaster(24, 24)
        view.setWorkspaceConfig(
            stageWidth = 24,
            stageHeight = 24,
            workspaceWidth = 24,
            workspaceHeight = 24,
            stageLeft = 0,
            stageTop = 0
        )
        view.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(600, android.view.View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, 600, 600)
        view.setCurrentLayerRaster(raster)
        view.positionCanvasAtHome()
    }

    @Test
    fun fillTool_runsAsyncAndCommitsClosedRegion() {
        view.setToolConfig(
            tool = DrawingTool.FILL,
            color = Color.RED,
            size = 1f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        val fillPoint = view.mapBitmapPointToScreenForTesting(12f, 12f)
        dispatchTap(fillPoint)

        assertTrue(waitForFillResult())
        assertFalse(view.isFillInProgressForTesting())

        val bitmap = requireNotNull(view.getCurrentBitmap())
        try {
            assertTrue(Color.red(bitmap.getPixel(12, 12)) > 200)
            assertTrue(Color.alpha(bitmap.getPixel(12, 12)) > 200)
            assertTrue(Color.red(bitmap.getPixel(2, 2)) > 200)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun lassoSelection_canScaleRotateAndStampBackIntoRaster() {
        val source = Bitmap.createBitmap(8, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 6f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 14f),
                view.mapBitmapPointToScreenForTesting(5f, 14f)
            )
        )

        val selectionBefore = requireNotNull(view.getSelectionBoundsForTesting())
        val handlesBefore = requireNotNull(view.getSelectionHandleScreenPointsForTesting())

        dispatchDrag(
            start = handlesBefore.second,
            points = listOf(
                PointF(handlesBefore.second.x + 90f, handlesBefore.second.y + 70f),
                PointF(handlesBefore.second.x + 170f, handlesBefore.second.y + 150f)
            )
        )

        val handlesAfterScale = requireNotNull(view.getSelectionHandleScreenPointsForTesting())
        assertTrue(distance(handlesBefore.second, handlesAfterScale.second) > 18f)

        val center = handlesAfterScale.first
        val rotateHandle = handlesAfterScale.third
        val dx = rotateHandle.x - center.x
        val dy = rotateHandle.y - center.y
        val rotatedTarget = PointF(center.x - dy, center.y + dx)

        dispatchDrag(
            start = rotateHandle,
            points = listOf(
                PointF((rotateHandle.x + rotatedTarget.x) / 2f, (rotateHandle.y + rotatedTarget.y) / 2f),
                rotatedTarget
            )
        )
        val handlesAfterRotate = requireNotNull(view.getSelectionHandleScreenPointsForTesting())
        assertTrue(distance(handlesAfterScale.third, handlesAfterRotate.third) > 18f)
        view.stampSelection()

        assertFalse(view.hasSelectionForTesting())
        val occupied = raster.occupiedBounds()
        assertNotNull(occupied)
        assertTrue(occupied!!.width() > 0)
        assertTrue(occupied.height() > 0)
    }

    @Test
    fun lassoMode_exposesPivotScaleRotateHandlesAndCenterReference() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 15f),
                view.mapBitmapPointToScreenForTesting(5f, 15f)
            )
        )

        val handles = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        assertTrue(handles.containsKey("pivot"))
        assertTrue(handles.containsKey("scale"))
        assertTrue(handles.containsKey("rotate"))
        assertTrue(handles.containsKey("center"))
        assertFalse(handles.containsKey("move"))
        assertFalse(handles.containsKey("top_left"))
        assertFalse(handles.containsKey("top_right"))
        assertFalse(handles.containsKey("bottom_right"))
        assertFalse(handles.containsKey("bottom_left"))
        assertTrue(distance(handles.getValue("pivot"), handles.getValue("center")) < 8f)
        assertTrue(handles.getValue("rotate").x > handles.getValue("center").x)
        assertTrue(handles.getValue("rotate").y < handles.getValue("center").y)
        assertTrue(handles.getValue("scale").x >= handles.getValue("center").x)
        assertTrue(handles.getValue("scale").y >= handles.getValue("center").y)
    }

    @Test
    fun switchingCurrentRaster_autoCommitsPendingLassoTransformIntoOriginalRaster() {
        val source = Bitmap.createBitmap(8, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        val snapshotBefore = raster.snapshot(Rect(0, 0, 24, 24))
        val hashBefore = bitmapHash(snapshotBefore)
        snapshotBefore.recycle()

        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 6f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 14f),
                view.mapBitmapPointToScreenForTesting(5f, 14f)
            )
        )

        val originalBounds = requireNotNull(view.getSelectionBoundsForTesting()).toInsetRect()
        val handlesBefore = requireNotNull(view.getSelectionHandleScreenPointsForTesting())

        dispatchDrag(
            start = handlesBefore.second,
            points = listOf(
                PointF(handlesBefore.second.x + 60f, handlesBefore.second.y + 12f),
                PointF(handlesBefore.second.x + 100f, handlesBefore.second.y + 20f)
            )
        )

        val movedBounds = requireNotNull(view.getSelectionBoundsForTesting()).toInsetRect()
        assertTrue(
            movedBounds.right > originalBounds.right ||
                movedBounds.bottom > originalBounds.bottom ||
                movedBounds.width() != originalBounds.width() ||
                movedBounds.height() != originalBounds.height()
        )

        val otherRaster = TiledLayerRaster(24, 24)
        view.setCurrentLayerRaster(otherRaster)

        assertFalse(view.hasSelectionForTesting())

        val originalBitmap = raster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertFalse(bitmapHash(originalBitmap) == hashBefore)
            assertBitmapHasVisiblePixels(originalBitmap)
        } finally {
            originalBitmap.recycle()
        }

        assertTrue(otherRaster.isEmpty())
    }

    @Test
    fun switchingCurrentRaster_withoutCommit_clearsFloatingSelectionWithoutStamping() {
        val source = Bitmap.createBitmap(8, 3, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.BLUE)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 14f),
                view.mapBitmapPointToScreenForTesting(5f, 14f)
            )
        )
        assertTrue(view.hasSelectionForTesting())

        val sourceBeforeRebind = raster.snapshot(Rect(0, 0, 24, 24))
        val sourceHashBeforeRebind = bitmapHash(sourceBeforeRebind)
        sourceBeforeRebind.recycle()

        val otherRaster = TiledLayerRaster(24, 24)
        val marker = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        otherRaster.drawBitmapAt(marker, 1f, 1f)
        marker.recycle()
        val otherBeforeRebind = otherRaster.snapshot(Rect(0, 0, 24, 24))
        val otherHashBeforeRebind = bitmapHash(otherBeforeRebind)
        otherBeforeRebind.recycle()

        view.setCurrentLayerRaster(otherRaster, commitPendingSelection = false)

        assertFalse(view.hasSelectionForTesting())

        val sourceAfterRebind = raster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertEquals(sourceHashBeforeRebind, bitmapHash(sourceAfterRebind))
        } finally {
            sourceAfterRebind.recycle()
        }
        val otherAfterRebind = otherRaster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertEquals(otherHashBeforeRebind, bitmapHash(otherAfterRebind))
        } finally {
            otherAfterRebind.recycle()
        }
    }

    @Test
    fun externalSelection_stampCommitsCornersWithoutPaintingRaster() {
        val original = Bitmap.createBitmap(10, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        val clipboard = CanvasSelectionClipboard(
            bitmap = original,
            originLeft = 6f,
            originTop = 10f
        )
        val before = raster.snapshot(Rect(0, 0, 24, 24))
        val beforeHash = bitmapHash(before)
        before.recycle()

        var committedCorners: FloatArray? = null
        val eventOrder = mutableListOf<String>()
        view.onExternalSelectionCommitted = { corners ->
            committedCorners = corners
            eventOrder += "commit"
        }
        view.onSelectionStateChanged = { active ->
            eventOrder += "selection:$active"
        }
        configureLassoTool()

        assertTrue(view.loadExternalSelectionSnapshot(clipboard))
        original.recycle()
        assertTrue(view.hasExternalSelection())

        val selectionBounds = requireNotNull(view.getSelectionPanelAnchorForTesting())
        val moveStartX = selectionBounds.left + selectionBounds.width() * 0.22f
        val moveStartY = selectionBounds.top + selectionBounds.height() * 0.34f
        dispatchDrag(
            start = PointF(moveStartX, moveStartY),
            points = listOf(
                PointF(moveStartX + 24f, moveStartY + 12f),
                PointF(moveStartX + 50f, moveStartY + 30f)
            )
        )

        view.stampSelection()

        assertFalse(view.hasSelectionForTesting())
        assertNotNull(committedCorners)
        val commitIndex = eventOrder.indexOf("commit")
        val selectionClearedIndex = eventOrder.lastIndexOf("selection:false")
        assertTrue(commitIndex >= 0)
        assertTrue(selectionClearedIndex > commitIndex)
        val after = raster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertEquals(beforeHash, bitmapHash(after))
        } finally {
            after.recycle()
        }
    }

    @Test
    fun externalSelection_stampWithoutChangesClearsSelectionWithoutCommit() {
        val original = Bitmap.createBitmap(10, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        val clipboard = CanvasSelectionClipboard(
            bitmap = original,
            originLeft = 8f,
            originTop = 12f
        )

        var committedCorners: FloatArray? = null
        val eventOrder = mutableListOf<String>()
        view.onExternalSelectionCommitted = { corners ->
            committedCorners = corners
            eventOrder += "commit"
        }
        view.onSelectionStateChanged = { active ->
            eventOrder += "selection:$active"
        }
        configureLassoTool()

        assertTrue(view.loadExternalSelectionSnapshot(clipboard))
        original.recycle()
        assertTrue(view.hasExternalSelection())

        view.stampSelection()

        assertFalse(view.hasSelectionForTesting())
        assertNull(committedCorners)
        assertFalse(eventOrder.contains("commit"))
        assertTrue(eventOrder.lastOrNull() == "selection:false")
    }

    @Test
    fun lassoPivotDrag_movesAnchorWithoutMovingSelection() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 15f),
                view.mapBitmapPointToScreenForTesting(5f, 15f)
            )
        )

        val boundsBeforeMove = requireNotNull(view.getSelectionBoundsForTesting())
        val handlesBeforeMove = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val pivotStart = handlesBeforeMove.getValue("pivot")
        dispatchDrag(
            start = pivotStart,
            points = listOf(PointF(pivotStart.x - 70f, pivotStart.y - 30f))
        )

        val boundsAfterMove = requireNotNull(view.getSelectionBoundsForTesting())
        val centerShift = distance(
            PointF(boundsBeforeMove.centerX(), boundsBeforeMove.centerY()),
            PointF(boundsAfterMove.centerX(), boundsAfterMove.centerY())
        )
        assertTrue(centerShift < 4f)
        val handlesAfterMove = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        assertTrue(distance(pivotStart, handlesAfterMove.getValue("pivot")) > 24f)
        assertTrue(distance(handlesAfterMove.getValue("pivot"), handlesAfterMove.getValue("center")) > 18f)
    }

    @Test
    fun lassoRotateAndScale_useMovedPivotAsAnchor() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.CYAN)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 15f),
                view.mapBitmapPointToScreenForTesting(5f, 15f)
            )
        )

        val handlesBeforePivot = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val pivotStart = handlesBeforePivot.getValue("pivot")
        dispatchDrag(
            start = pivotStart,
            points = listOf(PointF(pivotStart.x - 60f, pivotStart.y - 35f))
        )

        val handlesAfterPivot = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val pivotAfter = handlesAfterPivot.getValue("pivot")
        val centerAfterPivot = handlesAfterPivot.getValue("center")
        val boundsBeforeRotate = requireNotNull(view.getSelectionBoundsForTesting())
        val rotateHandle = handlesAfterPivot.getValue("rotate")
        val dx = rotateHandle.x - pivotAfter.x
        val dy = rotateHandle.y - pivotAfter.y
        val rotateTarget = PointF(pivotAfter.x - dy, pivotAfter.y + dx)
        dispatchDrag(
            start = rotateHandle,
            points = listOf(
                PointF((rotateHandle.x + rotateTarget.x) / 2f, (rotateHandle.y + rotateTarget.y) / 2f),
                rotateTarget
            )
        )

        val boundsAfterRotate = requireNotNull(view.getSelectionBoundsForTesting())
        val centerAfterRotate = PointF(boundsAfterRotate.centerX(), boundsAfterRotate.centerY())
        assertTrue(distance(PointF(boundsBeforeRotate.centerX(), boundsBeforeRotate.centerY()), centerAfterRotate) > 2f)
        assertTrue(distance(pivotAfter, centerAfterRotate) >= distance(pivotAfter, centerAfterPivot))

        val handlesAfterRotate = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val scaleHandle = handlesAfterRotate.getValue("scale")
        val pivotForScale = handlesAfterRotate.getValue("pivot")
        dispatchDrag(
            start = scaleHandle,
            points = listOf(PointF(scaleHandle.x + 70f, scaleHandle.y + 55f))
        )

        val boundsAfterScale = requireNotNull(view.getSelectionBoundsForTesting())
        val centerAfterScale = PointF(boundsAfterScale.centerX(), boundsAfterScale.centerY())
        assertTrue(
            distance(centerAfterRotate, centerAfterScale) > 1f ||
                boundsAfterScale.width() > boundsAfterRotate.width() + 1f ||
                boundsAfterScale.height() > boundsAfterRotate.height() + 1f
        )
        assertTrue(distance(pivotForScale, centerAfterScale) > 10f)
    }

    @Test
    fun freeDeform_canMoveCornerAndNormalizeBackToRegularSelection() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 15f),
                view.mapBitmapPointToScreenForTesting(5f, 15f)
            )
        )

        configureTransformTool()
        view.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, view.getSelectionTransformModeForTesting())

        val beforeHandles = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val topLeft = beforeHandles["top_left"]!!
        dispatchDrag(
            start = topLeft,
            points = listOf(PointF(topLeft.x - 40f, topLeft.y - 30f))
        )

        val afterHandles = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        assertTrue(distance(beforeHandles.getValue("top_left"), afterHandles.getValue("top_left")) > 18f)

        view.setSelectionTransformMode(CanvasSelectionTransformMode.NORMAL)
        assertEquals(CanvasSelectionTransformMode.NORMAL, view.getSelectionTransformModeForTesting())
        assertTrue(view.hasSelectionForTesting())
    }

    @Test
    fun transformHandleLayout_switchesBetweenFourAndEightHandleSets() {
        val source = Bitmap.createBitmap(10, 6, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.GREEN)
        }
        raster.drawBitmapAt(source, 6f, 9f)
        source.recycle()
        configureLassoTool()
        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 8f),
                view.mapBitmapPointToScreenForTesting(18f, 8f),
                view.mapBitmapPointToScreenForTesting(18f, 16f),
                view.mapBitmapPointToScreenForTesting(5f, 16f)
            )
        )

        configureTransformTool()
        view.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
        view.setTransformHandleLayout(CanvasSelectionHandleLayout.FOUR)

        val handlesFour = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        assertTrue(handlesFour.containsKey("top_left"))
        assertTrue(handlesFour.containsKey("top_right"))
        assertTrue(handlesFour.containsKey("bottom_right"))
        assertTrue(handlesFour.containsKey("bottom_left"))
        assertFalse(handlesFour.containsKey("top"))
        assertFalse(handlesFour.containsKey("right"))
        assertFalse(handlesFour.containsKey("bottom"))
        assertFalse(handlesFour.containsKey("left"))

        view.setTransformHandleLayout(CanvasSelectionHandleLayout.EIGHT)
        val handlesEight = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        assertTrue(handlesEight.containsKey("top_left"))
        assertTrue(handlesEight.containsKey("top_right"))
        assertTrue(handlesEight.containsKey("bottom_right"))
        assertTrue(handlesEight.containsKey("bottom_left"))
        assertTrue(handlesEight.containsKey("top"))
        assertTrue(handlesEight.containsKey("right"))
        assertTrue(handlesEight.containsKey("bottom"))
        assertTrue(handlesEight.containsKey("left"))
    }

    @Test
    fun transformHandleLayout_eightSideHandlesScaleByAxisWithOppositeSideAnchored() {
        val source = Bitmap.createBitmap(10, 6, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.YELLOW)
        }
        raster.drawBitmapAt(source, 6f, 9f)
        source.recycle()
        configureLassoTool()
        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 8f),
                view.mapBitmapPointToScreenForTesting(18f, 8f),
                view.mapBitmapPointToScreenForTesting(18f, 16f),
                view.mapBitmapPointToScreenForTesting(5f, 16f)
            )
        )

        configureTransformTool()
        view.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
        view.setTransformHandleLayout(CanvasSelectionHandleLayout.EIGHT)

        val handlesBeforeRight = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val rightStart = handlesBeforeRight.getValue("right")
        val topLeftStart = handlesBeforeRight.getValue("top_left")
        val bottomLeftStart = handlesBeforeRight.getValue("bottom_left")

        dispatchDrag(
            start = rightStart,
            points = listOf(PointF(rightStart.x + 120f, rightStart.y))
        )

        val handlesAfterRight = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val rightAfter = handlesAfterRight.getValue("right")
        assertTrue(rightAfter.x > rightStart.x + 24f)
        assertTrue(distance(handlesAfterRight.getValue("top_left"), topLeftStart) < 12f)
        assertTrue(distance(handlesAfterRight.getValue("bottom_left"), bottomLeftStart) < 12f)

        val topStart = handlesAfterRight.getValue("top")
        val bottomLeftAnchor = handlesAfterRight.getValue("bottom_left")
        val bottomRightAnchor = handlesAfterRight.getValue("bottom_right")
        dispatchDrag(
            start = topStart,
            points = listOf(PointF(topStart.x, topStart.y - 100f))
        )

        val handlesAfterTop = requireNotNull(view.getSelectionDetailedHandlesForTesting())
        val topAfter = handlesAfterTop.getValue("top")
        assertTrue(topAfter.y < topStart.y - 24f)
        assertTrue(distance(handlesAfterTop.getValue("bottom_left"), bottomLeftAnchor) < 12f)
        assertTrue(distance(handlesAfterTop.getValue("bottom_right"), bottomRightAnchor) < 12f)
        assertTrue(view.hasSelectionForTesting())
    }

    @Test
    fun freeDeform_cornerDragWarpsWholeSelectionBoundsBeforeStamp() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.YELLOW)
        }
        raster.drawBitmapAt(source, 6f, 10f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(5f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 9f),
                view.mapBitmapPointToScreenForTesting(15f, 15f),
                view.mapBitmapPointToScreenForTesting(5f, 15f)
            )
        )
        val before = requireNotNull(view.getSelectionBoundsForTesting())

        configureTransformTool()
        view.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
        val topLeft = requireNotNull(view.getSelectionDetailedHandlesForTesting())["top_left"]!!
        dispatchDrag(
            start = topLeft,
            points = listOf(PointF(topLeft.x - 70f, topLeft.y - 50f))
        )

        view.stampSelection()
        assertFalse(view.hasSelectionForTesting())
        val after = requireNotNull(raster.occupiedBounds())
        assertTrue(after.left < before.left - 1f)
        assertTrue(after.right >= before.right - 1f)
        assertTrue(after.bottom >= before.bottom - 1f)
    }

    @Test
    fun copyRotateFlipAndPasteSelection_restoresIntoCurrentRasterAsNewFloatingSelection() {
        val source = Bitmap.createBitmap(6, 4, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.MAGENTA)
        }
        raster.drawBitmapAt(source, 7f, 8f)
        source.recycle()
        configureLassoTool()

        dispatchLasso(
            listOf(
                view.mapBitmapPointToScreenForTesting(6f, 7f),
                view.mapBitmapPointToScreenForTesting(14f, 7f),
                view.mapBitmapPointToScreenForTesting(14f, 13f),
                view.mapBitmapPointToScreenForTesting(6f, 13f)
            )
        )

        configureTransformTool()
        view.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
        val clipboard = requireNotNull(view.copySelectionSnapshot())
        view.rotateSelectionBy(90f)
        view.flipSelection(horizontal = true)
        view.stampSelection()
        assertFalse(view.hasSelectionForTesting())

        val destinationRaster = TiledLayerRaster(24, 24)
        view.setCurrentLayerRaster(destinationRaster)
        assertTrue(view.pasteSelectionSnapshot(clipboard))
        assertTrue(view.hasSelectionForTesting())

        view.stampSelection()
        val pastedBitmap = destinationRaster.snapshot(Rect(0, 0, 24, 24))
        try {
            assertBitmapHasVisiblePixels(pastedBitmap)
        } finally {
            pastedBitmap.recycle()
        }
    }

    private fun configureLassoTool() {
        view.setToolConfig(
            tool = DrawingTool.LASSO,
            color = Color.WHITE,
            size = 6f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
    }

    private fun configureTransformTool() {
        view.setToolConfig(
            tool = DrawingTool.TRANSFORM,
            color = Color.WHITE,
            size = 6f,
            opacity = 1f,
            pressureSizeEnabled = false,
            pressureOpacityEnabled = false,
            stabilization = 0f,
            smoothing = 0f,
            brushShape = BrushShape.ROUND,
            spacing = 0f
        )
    }

    private fun waitForFillResult(): Boolean {
        repeat(60) {
            shadowOf(Looper.getMainLooper()).idle()
            val bitmap = view.getCurrentBitmap()
            if (bitmap != null) {
                try {
                    val center = bitmap.getPixel(12, 12)
                    if (Color.alpha(center) > 200 && Color.red(center) > 200) {
                        shadowOf(Looper.getMainLooper()).idle()
                        return true
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            Thread.sleep(25)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return false
    }

    private fun distance(first: PointF, second: PointF): Float {
        val dx = second.x - first.x
        val dy = second.y - first.y
        return kotlin.math.sqrt((dx * dx) + (dy * dy))
    }

    private fun android.graphics.RectF.toInsetRect(inset: Int = 1): Rect {
        val left = left.toInt() + inset
        val top = top.toInt() + inset
        val right = right.toInt() - inset
        val bottom = bottom.toInt() - inset
        return Rect(left, top, right.coerceAtLeast(left + 1), bottom.coerceAtLeast(top + 1))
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
        return pixels.any { Color.alpha(it) >= alphaThreshold }
    }

    private fun bitmapHash(bitmap: Bitmap): Int {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.contentHashCode()
    }

    private fun dispatchTap(point: PointF) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, point.x, point.y, 0))
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 24, MotionEvent.ACTION_UP, point.x, point.y, 0))
    }

    private fun dispatchDrag(start: PointF, points: List<PointF>) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, start.x, start.y, 0))
        points.forEachIndexed { index, point ->
            view.onTouchEvent(
                MotionEvent.obtain(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
        }
        val end = points.lastOrNull() ?: start
        view.onTouchEvent(
            MotionEvent.obtain(
                downTime,
                downTime + ((points.size + 1) * 16L),
                MotionEvent.ACTION_UP,
                end.x,
                end.y,
                0
            )
        )
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun dispatchLasso(points: List<PointF>) {
        val downTime = System.currentTimeMillis()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, points.first().x, points.first().y, 0))
        points.drop(1).forEachIndexed { index, point ->
            view.onTouchEvent(
                MotionEvent.obtain(
                    downTime,
                    downTime + ((index + 1) * 16L),
                    MotionEvent.ACTION_MOVE,
                    point.x,
                    point.y,
                    0
                )
            )
        }
        val last = points.last()
        view.onTouchEvent(MotionEvent.obtain(downTime, downTime + 96, MotionEvent.ACTION_UP, last.x, last.y, 0))
        shadowOf(Looper.getMainLooper()).idle()
    }
}
