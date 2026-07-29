package com.animation.libelulart.model

/**
 * D-22: serializable sampled stroke for re-edit / re-rasterization.
 * Raster remains the live drawing surface; vectors are a parallel log of
 * the last stroke(s) so color/size can be reapplied without re-drawing.
 */
data class VectorStrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 1f
)

data class VectorStroke(
    val id: Long = System.nanoTime(),
    val points: List<VectorStrokePoint>,
    val color: Int,
    val size: Float,
    val opacity: Float,
    val tool: DrawingTool,
    val shape: BrushShape = BrushShape.ROUND,
    val spacing: Float = 0f,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val pressureSizeEnabled: Boolean = true,
    val pressureOpacityEnabled: Boolean = true,
    val sizeCurveX: Float = 0.5f,
    val sizeCurveY: Float = 0.5f,
    val opacityCurveX: Float = 0.5f,
    val opacityCurveY: Float = 0.5f
) {
    val isReplayable: Boolean
        get() = points.size >= 2 &&
            (tool == DrawingTool.PEN || tool == DrawingTool.BRUSH)
}
