package com.animation.libelulart.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionActionRequest
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionClipboard
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.model.DrawingTool

class CanvasSelectionCoordinator(
    private val getCurrentTool: () -> DrawingTool,
    private val selectTool: (DrawingTool) -> Unit
) {
    var hasCanvasSelection by mutableStateOf(false)
        private set

    var isCanvasSelectionPanelVisible by mutableStateOf(false)
        private set

    var canvasSelectionTransformMode by mutableStateOf(CanvasSelectionTransformMode.NORMAL)
        private set

    var canvasSelectionHandleLayout by mutableStateOf(CanvasSelectionHandleLayout.FOUR)
        private set

    var pendingCanvasSelectionAction by mutableStateOf<CanvasSelectionActionRequest?>(null)
        private set

    var canPasteCanvasSelection by mutableStateOf(false)
        private set

    private var canvasSelectionActionNonce = 0L
    private var canvasSelectionClipboard: CanvasSelectionClipboard? = null

    fun selectTool(tool: DrawingTool) {
        isCanvasSelectionPanelVisible = tool == DrawingTool.TRANSFORM
        canvasSelectionTransformMode = if (tool == DrawingTool.TRANSFORM) {
            CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        } else {
            CanvasSelectionTransformMode.NORMAL
        }
    }

    fun showCanvasSelectionPanel() {
        isCanvasSelectionPanelVisible = true
    }

    fun hideCanvasSelectionPanel() {
        isCanvasSelectionPanelVisible = false
    }

    fun setCanvasSelectionActive(active: Boolean) {
        hasCanvasSelection = active
        if (!active) {
            val currentTool = getCurrentTool()
            if (currentTool != DrawingTool.TRANSFORM) {
                hideCanvasSelectionPanel()
            }
            if (currentTool != DrawingTool.TRANSFORM) {
                canvasSelectionTransformMode = CanvasSelectionTransformMode.NORMAL
            }
        }
    }

    fun enterCanvasFreeDeformMode() {
        canvasSelectionTransformMode = CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        if (getCurrentTool() != DrawingTool.TRANSFORM) {
            selectTool(DrawingTool.TRANSFORM)
        }
    }

    fun exitCanvasFreeDeformMode() {
        canvasSelectionTransformMode = CanvasSelectionTransformMode.NORMAL
    }

    fun updateCanvasSelectionHandleLayout(layout: CanvasSelectionHandleLayout) {
        canvasSelectionHandleLayout = layout
    }

    fun copyCanvasSelection() {
        if (!hasCanvasSelection) return
        requestCanvasSelectionAction(CanvasSelectionAction.COPY)
    }

    fun requestPasteCanvasSelection() {
        if (!canPasteCanvasSelection) return
        requestCanvasSelectionAction(CanvasSelectionAction.PASTE)
    }

    fun requestCanvasSelectionAction(action: CanvasSelectionAction) {
        pendingCanvasSelectionAction = CanvasSelectionActionRequest(
            action = action,
            nonce = ++canvasSelectionActionNonce
        )
    }

    fun onCanvasFrameContextChanged() {
        if (getCurrentTool() == DrawingTool.TRANSFORM && isCanvasSelectionPanelVisible) {
            hideCanvasSelectionPanel()
        }
    }

    fun updateCanvasSelectionClipboard(clipboard: CanvasSelectionClipboard?) {
        if (canvasSelectionClipboard === clipboard) {
            canPasteCanvasSelection = clipboard != null
            return
        }
        canvasSelectionClipboard?.bitmap?.takeIf { it !== clipboard?.bitmap && !it.isRecycled }?.recycle()
        canvasSelectionClipboard = clipboard
        canPasteCanvasSelection = clipboard != null
    }

    fun peekCanvasSelectionClipboard(): CanvasSelectionClipboard? = canvasSelectionClipboard

    fun clearClipboard() {
        canvasSelectionClipboard?.bitmap?.takeIf { !it.isRecycled }?.recycle()
        canvasSelectionClipboard = null
        canPasteCanvasSelection = false
    }
}
