package com.animation.libelulart.export

import android.graphics.Bitmap
import com.animation.libelulart.model.AnimationProject

object FrameRenderUtils {

    /**
     * Renderiza la animación en una lista de bitmaps compuestos por capas visibles.
     * Repite frames según durationMultiplier para aproximar timing variable.
     */
    fun renderCompositedFrames(
        project: AnimationProject,
        rangeStart: Int = 0,
        rangeEnd: Int = getTotalSlots(project) - 1
    ): List<Bitmap> {
        val scene = project.scenes.firstOrNull() ?: return emptyList()
        val totalSlots = getTotalSlots(project)
        if (totalSlots <= 0) return emptyList()
        val safeStart = rangeStart.coerceIn(0, totalSlots - 1)
        val safeEnd = rangeEnd.coerceIn(safeStart, totalSlots - 1)

        val result = mutableListOf<Bitmap>()

        for (frameIndex in safeStart..safeEnd) {
            val out = WorkspaceCompositor.renderSceneFrameStageBitmap(scene, frameIndex, project)
                ?: Bitmap.createBitmap(project.canvasWidth, project.canvasHeight, Bitmap.Config.ARGB_8888)

            result.add(out.copy(Bitmap.Config.ARGB_8888, false))
            out.recycle()
        }

        return result
    }

    fun getTotalSlots(project: AnimationProject): Int {
        val scene = project.scenes.firstOrNull() ?: return 0
        val blocks = scene.blocks
        if (blocks.isEmpty()) return 0
        return blocks.maxOfOrNull { block ->
            block.timeIndex + block.frame.durationMultiplier.toInt().coerceAtLeast(1)
        } ?: 0
    }
}
