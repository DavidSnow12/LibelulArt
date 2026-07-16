package com.animation.libelulart.viewmodel

import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool
import android.graphics.Bitmap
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CanvasSelectionCoordinatorTest {

    private var currentTool: DrawingTool = DrawingTool.PEN
    private var selectedTool: DrawingTool? = null
    private lateinit var coordinator: CanvasSelectionCoordinator

    @Before
    fun setUp() {
        currentTool = DrawingTool.PEN
        selectedTool = null
        coordinator = CanvasSelectionCoordinator(
            getCurrentTool = { currentTool },
            selectTool = { selectedTool = it; currentTool = it }
        )
    }

    @Test
    fun initialState_isAllFalse() {
        assertFalse(coordinator.hasCanvasSelection)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
        assertFalse(coordinator.canPasteCanvasSelection)
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
        assertEquals(CanvasSelectionHandleLayout.FOUR, coordinator.canvasSelectionHandleLayout)
        assertNull(coordinator.pendingCanvasSelectionAction)
    }

    @Test
    fun selectTool_transform_showsPanelAndSetsDeformMode() {
        coordinator.selectTool(DrawingTool.TRANSFORM)
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun selectTool_pen_hidesPanelAndResetsMode() {
        coordinator.selectTool(DrawingTool.TRANSFORM)
        coordinator.selectTool(DrawingTool.PEN)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun showCanvasSelectionPanel_setsVisible() {
        coordinator.showCanvasSelectionPanel()
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun hideCanvasSelectionPanel_setsHidden() {
        coordinator.showCanvasSelectionPanel()
        coordinator.hideCanvasSelectionPanel()
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun setCanvasSelectionActive_true_setsActive() {
        coordinator.setCanvasSelectionActive(true)
        assertTrue(coordinator.hasCanvasSelection)
    }

    @Test
    fun setCanvasSelectionActive_false_hidesPanelWhenNotTransformTool() {
        currentTool = DrawingTool.PEN
        coordinator.setCanvasSelectionActive(true)
        coordinator.showCanvasSelectionPanel()
        coordinator.setCanvasSelectionActive(false)
        assertFalse(coordinator.hasCanvasSelection)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun setCanvasSelectionActive_false_keepsPanelWhenTransformTool() {
        currentTool = DrawingTool.TRANSFORM
        coordinator.setCanvasSelectionActive(true)
        coordinator.showCanvasSelectionPanel()
        coordinator.setCanvasSelectionActive(false)
        assertFalse(coordinator.hasCanvasSelection)
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun enterCanvasFreeDeformMode_setsMode() {
        currentTool = DrawingTool.PEN
        coordinator.enterCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun exitCanvasFreeDeformMode_resetsMode() {
        coordinator.enterCanvasFreeDeformMode()
        coordinator.exitCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun updateCanvasSelectionHandleLayout_setsLayout() {
        coordinator.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.EIGHT)
        assertEquals(CanvasSelectionHandleLayout.EIGHT, coordinator.canvasSelectionHandleLayout)
    }

    @Test
    fun copyCanvasSelection_withoutSelection_isNoOp() {
        coordinator.copyCanvasSelection()
        assertNull(coordinator.pendingCanvasSelectionAction)
    }

    @Test
    fun copyCanvasSelection_withSelection_requestsAction() {
        coordinator.setCanvasSelectionActive(true)
        coordinator.copyCanvasSelection()
        assertNotNull(coordinator.pendingCanvasSelectionAction)
        assertEquals(CanvasSelectionAction.COPY, coordinator.pendingCanvasSelectionAction!!.action)
    }

    @Test
    fun requestPasteCanvasSelection_withoutClipboard_isNoOp() {
        coordinator.requestPasteCanvasSelection()
        assertNull(coordinator.pendingCanvasSelectionAction)
    }

    @Test
    fun requestPasteCanvasSelection_withClipboard_requestsAction() {
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(
            CanvasSelectionClipboard(bitmap = bmp, originLeft = 0f, originTop = 0f)
        )
        coordinator.requestPasteCanvasSelection()
        assertNotNull(coordinator.pendingCanvasSelectionAction)
        assertEquals(CanvasSelectionAction.PASTE, coordinator.pendingCanvasSelectionAction!!.action)
    }

    @Test
    fun requestCanvasSelectionAction_setsPendingWithNonce() {
        coordinator.requestCanvasSelectionAction(CanvasSelectionAction.COPY)
        val first = coordinator.pendingCanvasSelectionAction!!
        coordinator.requestCanvasSelectionAction(CanvasSelectionAction.COPY)
        val second = coordinator.pendingCanvasSelectionAction!!
        assertTrue("Nonce should increment", second.nonce > first.nonce)
    }

    @Test
    fun onCanvasFrameContextChanged_hidesPanelWhenTransformTool() {
        currentTool = DrawingTool.TRANSFORM
        coordinator.showCanvasSelectionPanel()
        coordinator.onCanvasFrameContextChanged()
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun onCanvasFrameContextChanged_keepsPanelWhenNotTransformTool() {
        currentTool = DrawingTool.PEN
        coordinator.showCanvasSelectionPanel()
        coordinator.onCanvasFrameContextChanged()
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun clearClipboard_resetsCanPaste() {
        val bmp = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(
            CanvasSelectionClipboard(bitmap = bmp, originLeft = 0f, originTop = 0f)
        )
        assertTrue(coordinator.canPasteCanvasSelection)
        coordinator.clearClipboard()
        assertFalse(coordinator.canPasteCanvasSelection)
        assertNull(coordinator.peekCanvasSelectionClipboard())
    }
}
