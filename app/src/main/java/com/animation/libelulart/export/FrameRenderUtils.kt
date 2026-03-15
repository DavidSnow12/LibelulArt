package com.animation.libelulart.export

import android.graphics.Bitmap
import com.animation.libelulart.model.AnimationProject
import kotlin.math.max
import kotlin.math.roundToInt

object FrameRenderUtils {

    /**
     * Renderiza la animación en una lista de bitmaps compuestos por capas visibles.
     * Repite frames según durationMultiplier para aproximar timing variable.
     */
    fun renderCompositedFrames(project: AnimationProject): List<Bitmap> {
        val scene = project.scenes.firstOrNull() ?: return emptyList()
        val blocks = scene.blocks
        if (blocks.isEmpty()) return emptyList()
        val totalSlots = blocks.maxOfOrNull { block ->
            block.timeIndex + block.frame.durationMultiplier.roundToInt().coerceAtLeast(1)
        } ?: 0
        if (totalSlots <= 0) return emptyList()

        val result = mutableListOf<Bitmap>()

        for (frameIndex in 0 until totalSlots) {
            val out = WorkspaceCompositor.renderSceneFrameStageBitmap(scene, frameIndex, project)
                ?: Bitmap.createBitmap(project.canvasWidth, project.canvasHeight, Bitmap.Config.ARGB_8888)

            result.add(out.copy(Bitmap.Config.ARGB_8888, false))
            out.recycle()
        }

        return result
    }
}
