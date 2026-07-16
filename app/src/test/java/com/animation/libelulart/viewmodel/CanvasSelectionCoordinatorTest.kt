package com.animation.libelulart.viewmodel

import android.graphics.Bitmap
import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool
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
    private var lastSelectedTool: DrawingTool? = null
    private lateinit var coordinator: CanvasSelectionCoordinator

    @Before
    fun setUp() {
        currentTool = DrawingTool.PEN
        lastSelectedTool = null
        coordinator = CanvasSelectionCoordinator(
            getCurrentTool = { currentTool },
            selectTool = { lastSelectedTool = it; currentTool = it }
        )
    }

    @Test
    fun initialState_isAllFalse() {
        assertFalse(coordinator.hasCanvasSelection)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
        assertFalse(coordinator.canPasteCanvasSelection)
        assertNull(coordinator.pendingCanvasSelectionAction)
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
        assertEquals(CanvasSelectionHandleLayout.FOUR, coordinator.canvasSelectionHandleLayout)
    }

    @Test
    fun selectTool_transform_showsPanelAndSetsFreeDeform() {
        coordinator.selectTool(DrawingTool.TRANSFORM)
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun selectTool_nonTransform_hidesPanelAndResetsMode() {
        coordinator.selectTool(DrawingTool.TRANSFORM)
        coordinator.selectTool(DrawingTool.PEN)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun setCanvasSelectionActive_true_setsFlag() {
        coordinator.setCanvasSelectionActive(true)
        assertTrue(coordinator.hasCanvasSelection)
    }

    @Test
    fun setCanvasSelectionActive_false_nonTransform_hidesPanel() {
        coordinator.selectTool(DrawingTool.TRANSFORM)
        coordinator.setCanvasSelectionActive(true)
        coordinator.setCanvasSelectionActive(false)
        assertFalse(coordinator.hasCanvasSelection)
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun setCanvasSelectionActive_false_transform_keepsPanel() {
        currentTool = DrawingTool.TRANSFORM
        coordinator.selectTool(DrawingTool.TRANSFORM)
        coordinator.setCanvasSelectionActive(true)
        coordinator.setCanvasSelectionActive(false)
        assertFalse(coordinator.hasCanvasSelection)
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun enterCanvasFreeDeformMode_setsMode() {
        coordinator.enterCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun exitCanvasFreeDeformMode_resetsToNormal() {
        coordinator.enterCanvasFreeDeformMode()
        coordinator.exitCanvasFreeDeformMode()
        assertEquals(CanvasSelectionTransformMode.NORMAL, coordinator.canvasSelectionTransformMode)
    }

    @Test
    fun updateCanvasSelectionHandleLayout_changesLayout() {
        coordinator.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.EIGHT)
        assertEquals(CanvasSelectionHandleLayout.EIGHT, coordinator.canvasSelectionHandleLayout)
    }

    @Test
    fun copyCanvasSelection_withoutSelection_isNoOp() {
        coordinator.copyCanvasSelection()
        assertNull(coordinator.pendingCanvasSelectionAction)
    }

    @Test
    fun copyCanvasSelection_withSelection_createsAction() {
        coordinator.setCanvasSelectionActive(true)
        coordinator.copyCanvasSelection()
        val action = coordinator.pendingCanvasSelectionAction
        assertNotNull(action)
        assertEquals(CanvasSelectionAction.COPY, action!!.action)
    }

    @Test
    fun requestPasteCanvasSelection_withoutClipboard_isNoOp() {
        coordinator.requestPasteCanvasSelection()
        assertNull(coordinator.pendingCanvasSelectionAction)
    }

    @Test
    fun requestPasteCanvasSelection_withClipboard_createsAction() {
        val bmp = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(CanvasSelectionClipboard(bmp, 0f, 0f))
        coordinator.requestPasteCanvasSelection()
        val action = coordinator.pendingCanvasSelectionAction
        assertNotNull(action)
        assertEquals(CanvasSelectionAction.PASTE, action!!.action)
        bmp.recycle()
    }

    @Test
    fun requestCanvasSelectionAction_incrementsNonce() {
        coordinator.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CW_90)
        val nonce1 = coordinator.pendingCanvasSelectionAction!!.nonce
        coordinator.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CCW_90)
        val nonce2 = coordinator.pendingCanvasSelectionAction!!.nonce
        assertTrue(nonce2 > nonce1)
    }

    @Test
    fun onCanvasFrameContextChanged_transformTool_hidesPanel() {
        currentTool = DrawingTool.TRANSFORM
        coordinator.selectTool(DrawingTool.TRANSFORM)
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
        coordinator.onCanvasFrameContextChanged()
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun onCanvasFrameContextChanged_nonTransform_doesNotHidePanel() {
        coordinator.showCanvasSelectionPanel()
        coordinator.onCanvasFrameContextChanged()
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
    }

    @Test
    fun updateCanvasSelectionClipboard_setsCanPaste() {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(CanvasSelectionClipboard(bmp, 1f, 2f))
        assertTrue(coordinator.canPasteCanvasSelection)
        bmp.recycle()
    }

    @Test
    fun updateCanvasSelectionClipboard_null_clearsCanPaste() {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(CanvasSelectionClipboard(bmp, 0f, 0f))
        coordinator.updateCanvasSelectionClipboard(null)
        assertFalse(coordinator.canPasteCanvasSelection)
    }

    @Test
    fun clearClipboard_clearsCanPaste() {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        coordinator.updateCanvasSelectionClipboard(CanvasSelectionClipboard(bmp, 0f, 0f))
        coordinator.clearClipboard()
        assertFalse(coordinator.canPasteCanvasSelection)
        assertNull(coordinator.peekCanvasSelectionClipboard())
    }

    @Test
    fun peekCanvasSelectionClipboard_returnsCurrent() {
        val bmp = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val clipboard = CanvasSelectionClipboard(bmp, 5f, 10f)
        coordinator.updateCanvasSelectionClipboard(clipboard)
        val peeked = coordinator.peekCanvasSelectionClipboard()
        assertNotNull(peeked)
        assertEquals(5f, peeked!!.originLeft, 0.001f)
        assertEquals(10f, peeked.originTop, 0.001f)
        bmp.recycle()
    }

    @Test
    fun showHidePanel_directControl() {
        coordinator.showCanvasSelectionPanel()
        assertTrue(coordinator.isCanvasSelectionPanelVisible)
        coordinator.hideCanvasSelectionPanel()
        assertFalse(coordinator.isCanvasSelectionPanelVisible)
    }
}
