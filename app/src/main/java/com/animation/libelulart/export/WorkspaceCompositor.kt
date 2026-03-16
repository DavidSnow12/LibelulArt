package com.animation.libelulart.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock

object WorkspaceCompositor {

    fun stageRect(project: AnimationProject): Rect {
        return Rect(
            project.stageLeft,
            project.stageTop,
            project.stageLeft + project.canvasWidth,
            project.stageTop + project.canvasHeight
        )
    }

    fun renderFrameStageBitmap(
        frame: Frame,
        project: AnimationProject
    ): Bitmap? {
        val visibleLayers = frame.layers.filter { it.isVisible }
        if (visibleLayers.isEmpty()) return null

        val output = Bitmap.createBitmap(
            project.canvasWidth.coerceAtLeast(1),
            project.canvasHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stageRect = stageRect(project)

        visibleLayers.forEach { layer ->
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            drawLayerStage(layer, project, canvas, stageRect, paint)
            paint.alpha = 255
        }

        return output
    }

    fun renderBlockStageBitmap(
        block: TimelineBlock,
        project: AnimationProject
    ): Bitmap? {
        return renderFrameStageBitmap(block.frame, project)
    }

    fun renderSceneFrameStageBitmap(
        scene: Scene,
        frameIndex: Int,
        project: AnimationProject,
        outputWidth: Int = project.canvasWidth,
        outputHeight: Int = project.canvasHeight
    ): Bitmap? {
        val output = Bitmap.createBitmap(
            outputWidth.coerceAtLeast(1),
            outputHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val hasVisibleContent = renderSceneFrameStageBitmapInto(
            scene = scene,
            frameIndex = frameIndex,
            project = project,
            output = output
        )
        if (!hasVisibleContent) {
            output.recycle()
            return null
        }
        return output
    }

    fun renderSceneFrameStageBitmapInto(
        scene: Scene,
        frameIndex: Int,
        project: AnimationProject,
        output: Bitmap
    ): Boolean {
        val visibleBlocks = scene.blocks
            .filter { block ->
                val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                frameIndex >= block.timeIndex && frameIndex < block.timeIndex + durationUnits
            }
            .sortedWith(compareByDescending<TimelineBlock> { it.laneIndex }.thenByDescending { it.zOrder })
        if (visibleBlocks.isEmpty()) {
            val clearCanvas = Canvas(output)
            clearCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            return false
        }

        val canvas = Canvas(output)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stageRect = stageRect(project)
        val outputWidth = output.width
        val outputHeight = output.height
        val scaleX = outputWidth.coerceAtLeast(1).toFloat() / project.canvasWidth.coerceAtLeast(1).toFloat()
        val scaleY = outputHeight.coerceAtLeast(1).toFloat() / project.canvasHeight.coerceAtLeast(1).toFloat()
        canvas.save()
        if (scaleX != 1f || scaleY != 1f) {
            canvas.scale(scaleX, scaleY)
        }
        var hasVisibleContent = false
        visibleBlocks.forEach { block ->
            block.frame.layers.forEach { layer ->
                if (!layer.isVisible) return@forEach
                hasVisibleContent = true
                paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
                drawLayerStage(layer, project, canvas, stageRect, paint)
            }
        }
        canvas.restore()

        paint.alpha = 255
        return hasVisibleContent
    }

    fun refreshLayerStageCache(layer: Layer, project: AnimationProject) {
        val stageBitmap = layer.raster?.snapshot(stageRect(project))
            ?: layer.bitmap?.copy(Bitmap.Config.ARGB_8888, true)
            ?: Bitmap.createBitmap(
                project.canvasWidth.coerceAtLeast(1),
                project.canvasHeight.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )

        if (layer.bitmap !== stageBitmap) {
            layer.bitmap?.let { old ->
                if (old !== stageBitmap && !old.isRecycled) {
                    old.recycle()
                }
            }
            layer.bitmap = stageBitmap
        }
    }

    fun ensureLayerRaster(layer: Layer, project: AnimationProject) {
        if (layer.raster != null) return
        layer.raster = if (layer.bitmap != null && !layer.bitmap!!.isRecycled) {
            TiledLayerRaster.fromLegacyStageBitmap(
                stageBitmap = layer.bitmap!!,
                workspaceWidth = project.workspaceWidth,
                workspaceHeight = project.workspaceHeight,
                stageLeft = project.stageLeft,
                stageTop = project.stageTop,
                stageWidth = project.canvasWidth,
                stageHeight = project.canvasHeight
            )
        } else {
            TiledLayerRaster(
                width = project.workspaceWidth,
                height = project.workspaceHeight,
                tileSize = TiledLayerRaster.DEFAULT_TILE_SIZE
            )
        }
        refreshLayerStageCache(layer, project)
    }

    private fun drawLayerStage(
        layer: Layer,
        project: AnimationProject,
        canvas: Canvas,
        stageRect: Rect,
        paint: Paint
    ) {
        val raster = layer.raster
        if (raster != null) {
            canvas.save()
            canvas.translate(-stageRect.left.toFloat(), -stageRect.top.toFloat())
            raster.renderOnto(canvas, paint = paint, clipRect = stageRect)
            canvas.restore()
            return
        }

        layer.bitmap?.takeIf { !it.isRecycled }?.let { bitmap ->
            if (bitmap.width == project.canvasWidth && bitmap.height == project.canvasHeight) {
                canvas.drawBitmap(bitmap, 0f, 0f, paint)
            } else {
                val scaled = Bitmap.createScaledBitmap(bitmap, project.canvasWidth, project.canvasHeight, true)
                canvas.drawBitmap(scaled, 0f, 0f, paint)
                if (!scaled.isRecycled) {
                    scaled.recycle()
                }
            }
        }
    }
}
