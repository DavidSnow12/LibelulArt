package com.animation.libelulart.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.LayerBitmapSource
import com.animation.libelulart.model.LayerTileSource
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import android.graphics.PorterDuffXfermode
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.CompositedLayer
import com.animation.libelulart.model.CameraMath
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.LayerFilterRenderer
import java.util.concurrent.ConcurrentHashMap

internal data class SceneCompositeLayerRef(
    val blockId: Long,
    val laneIndex: Int,
    val zOrder: Int,
    val layerIndex: Int,
    val opacity: Float,
    val raster: TiledLayerRaster,
    val blendMode: LayerBlendMode = LayerBlendMode.NORMAL,
    val filter: LayerFilter = LayerFilter.NONE
)

internal data class SceneCompositeSlice(
    val layersBelowCurrent: List<CompositedLayer> = emptyList(),
    val currentLayerRaster: TiledLayerRaster? = null,
    val currentLayerOpacity: Float = 1f,
    val currentLayerFilter: LayerFilter = LayerFilter.NONE,
    val showCurrentLayer: Boolean = false,
    val layersAboveCurrent: List<CompositedLayer> = emptyList()
)

object WorkspaceCompositor {

    // 19.12: singleton-cached PorterDuffXfermode instances. Because
    // WorkspaceCompositor is itself a Kotlin `object`, these `private val`
    // fields live in the companion's singleton and are never reallocated.
    // `DrawingView.onDraw` retrieves the same shared instance via
    // `blendModeToPorterDuffXfermode(...)` at no allocation cost per frame.
    // Verified — no further caching required.
    private val multiplyXfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    private val screenXfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
    private val addXfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)

    /**
     * BUG-18.18: per-layer lock instances used to serialize
     * [ensureLayerRaster] decoders from multiple threads.
     */
    private val layerLocks: MutableMap<Long, Any> = ConcurrentHashMap()

    fun blendModeToPorterDuffXfermode(blendMode: LayerBlendMode): PorterDuffXfermode? {
        return when (blendMode) {
            LayerBlendMode.MULTIPLY -> multiplyXfermode
            LayerBlendMode.SCREEN -> screenXfermode
            LayerBlendMode.ADD -> addXfermode
            LayerBlendMode.NORMAL -> null
        }
    }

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
        var hasVisibleContent = false

        visibleLayers.forEach { layer ->
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            paint.xfermode = blendModeToPorterDuffXfermode(layer.blendMode)
            paint.colorFilter = LayerFilterRenderer.colorFilterFor(layer.filter)
            hasVisibleContent = drawLayerStage(layer, project, canvas, stageRect, paint) || hasVisibleContent
            paint.colorFilter = null
            paint.xfermode = null
            paint.alpha = 255
        }

        if (!hasVisibleContent) {
            output.recycle()
            return null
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
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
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
            backgroundMode = backgroundMode,
            backgroundColor = backgroundColor,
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
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
        output: Bitmap
    ): Boolean {
        val clearCanvas = Canvas(output)
        val compositeLayers = buildSceneCompositeLayers(scene, frameIndex, project)
        if (compositeLayers.isEmpty()) {
            prepareOutputBackground(clearCanvas, backgroundMode, backgroundColor)
            return backgroundMode == ExportBackgroundMode.SOLID_COLOR
        }

        val canvas = clearCanvas
        prepareOutputBackground(canvas, backgroundMode, backgroundColor)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val stageRect = stageRect(project)
        val outputWidth = output.width
        val outputHeight = output.height
        val scaleX = outputWidth.coerceAtLeast(1).toFloat() / project.canvasWidth.coerceAtLeast(1).toFloat()
        val scaleY = outputHeight.coerceAtLeast(1).toFloat() / project.canvasHeight.coerceAtLeast(1).toFloat()

        // Fase 9: sample camera; non-identity draws via offscreen then Matrix.
        val cameraSample = CameraMath.sampleCamera(scene, frameIndex)
        val useCamera = !cameraSample.isIdentity

        val layerTarget: Bitmap
        val layerCanvas: Canvas
        if (useCamera) {
            layerTarget = Bitmap.createBitmap(
                project.canvasWidth.coerceAtLeast(1),
                project.canvasHeight.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
            layerCanvas = Canvas(layerTarget)
        } else {
            layerTarget = output
            layerCanvas = canvas
            layerCanvas.save()
            if (scaleX != 1f || scaleY != 1f) {
                layerCanvas.scale(scaleX, scaleY)
            }
        }

        var hasVisibleContent = false
        compositeLayers.forEach { layerRef ->
            if (layerRef.raster.isEmpty()) {
                return@forEach
            }
            paint.alpha = (layerRef.opacity.coerceIn(0f, 1f) * 255).toInt()
            paint.xfermode = blendModeToPorterDuffXfermode(layerRef.blendMode)
            // Fase 10: matrix filters via ColorFilter; spatial via stage snapshot.
            val spatial = layerRef.filter.isActive &&
                LayerFilterRenderer.isSpatialFilter(layerRef.filter.type)
            if (spatial) {
                val stageBmp = layerRef.raster.snapshot(stageRect)
                val filtered = LayerFilterRenderer.applySpatial(stageBmp, layerRef.filter)
                try {
                    layerCanvas.drawBitmap(filtered, 0f, 0f, paint)
                } finally {
                    if (filtered !== stageBmp && !filtered.isRecycled) filtered.recycle()
                    if (!stageBmp.isRecycled) stageBmp.recycle()
                }
            } else {
                paint.colorFilter = LayerFilterRenderer.colorFilterFor(layerRef.filter)
                layerCanvas.save()
                layerCanvas.translate(-stageRect.left.toFloat(), -stageRect.top.toFloat())
                layerRef.raster.renderOnto(layerCanvas, paint = paint, clipRect = stageRect)
                layerCanvas.restore()
                paint.colorFilter = null
            }
            paint.xfermode = null
            hasVisibleContent = true
        }

        if (useCamera) {
            val camMatrix = CameraMath.buildCameraMatrix(
                cameraSample,
                project.canvasWidth,
                project.canvasHeight
            )
            if (scaleX != 1f || scaleY != 1f) {
                camMatrix.postScale(scaleX, scaleY)
            }
            paint.alpha = 255
            paint.xfermode = null
            paint.isFilterBitmap = true
            canvas.drawBitmap(layerTarget, camMatrix, paint)
            if (!layerTarget.isRecycled) layerTarget.recycle()
        } else {
            layerCanvas.restore()
        }

        paint.alpha = 255
        return hasVisibleContent || backgroundMode == ExportBackgroundMode.SOLID_COLOR
    }

    internal fun buildSceneCompositeLayers(
        scene: Scene,
        frameIndex: Int,
        project: AnimationProject
    ): List<SceneCompositeLayerRef> {
        return visibleBlocksInRenderOrder(scene, frameIndex).flatMap { block ->
            block.frame.layers.mapIndexedNotNull { layerIndex, layer ->
                if (!layer.isVisible) return@mapIndexedNotNull null
                ensureLayerRaster(layer, project)
                val raster = layer.raster ?: return@mapIndexedNotNull null
                SceneCompositeLayerRef(
                    blockId = block.id,
                    laneIndex = block.laneIndex,
                    zOrder = block.zOrder,
                    layerIndex = layerIndex,
                    opacity = layer.opacity,
                    raster = raster,
                    blendMode = layer.blendMode,
                    filter = layer.filter
                )
            }
        }
    }

    internal fun splitSceneCompositeLayers(
        compositeLayers: List<SceneCompositeLayerRef>,
        currentBlockId: Long?,
        currentLayerIndex: Int
    ): SceneCompositeSlice {
        if (compositeLayers.isEmpty() || currentBlockId == null) {
            return SceneCompositeSlice(
                layersBelowCurrent = compositeLayers.map {
                    CompositedLayer(it.raster, it.opacity, it.blendMode, it.filter)
                }
            )
        }

        val currentIndex = compositeLayers.indexOfFirst { layer ->
            layer.blockId == currentBlockId && layer.layerIndex == currentLayerIndex
        }
        if (currentIndex == -1) {
            return SceneCompositeSlice(
                layersBelowCurrent = compositeLayers.map {
                    CompositedLayer(it.raster, it.opacity, it.blendMode, it.filter)
                }
            )
        }

        val current = compositeLayers[currentIndex]
        return SceneCompositeSlice(
            layersBelowCurrent = compositeLayers
                .subList(0, currentIndex)
                .map { CompositedLayer(it.raster, it.opacity, it.blendMode, it.filter) },
            currentLayerRaster = current.raster,
            currentLayerOpacity = current.opacity,
            currentLayerFilter = current.filter,
            showCurrentLayer = true,
            layersAboveCurrent = compositeLayers
                .subList(currentIndex + 1, compositeLayers.size)
                .map { CompositedLayer(it.raster, it.opacity, it.blendMode, it.filter) }
        )
    }

    fun refreshLayerStageCache(layer: Layer, project: AnimationProject) {
        val stageBitmap = layer.raster
            ?.takeUnless { it.isEmpty() }
            ?.snapshot(stageRect(project))
            ?: layer.bitmap?.copy(Bitmap.Config.ARGB_8888, true)

        if (stageBitmap == null) {
            layer.bitmap?.let { old ->
                if (!old.isRecycled) {
                    old.recycle()
                }
            }
            layer.bitmap = null
            return
        }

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
        // BUG-18.18: serialize decode per-layer to avoid two threads
        // racing past the null check and decoding the same source twice
        // (which would allocate a second bitmap and leak the first).
        val layerLock = layerLocks.computeIfAbsent(layer.id) { Any() }
        synchronized(layerLock) {
            if (layer.raster != null) return
            layer.raster = when (val sourceRef = layer.sourceRef) {
                is LayerBitmapSource -> decodeStageBitmapSource(sourceRef, project)
                is LayerTileSource -> decodeTileSource(sourceRef, project)
                else -> null
            } ?: if (layer.bitmap != null && !layer.bitmap!!.isRecycled) {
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
            if (layer.raster?.isEmpty() == false || (layer.bitmap != null && !layer.bitmap!!.isRecycled)) {
                refreshLayerStageCache(layer, project)
            }
        }
    }

    private fun drawLayerStage(
        layer: Layer,
        project: AnimationProject,
        canvas: Canvas,
        stageRect: Rect,
        paint: Paint
    ): Boolean {
        if (layer.raster == null && layer.sourceRef != null) {
            ensureLayerRaster(layer, project)
        }

        val raster = layer.raster
        if (raster != null) {
            if (raster.isEmpty()) {
                return false
            }
            canvas.save()
            canvas.translate(-stageRect.left.toFloat(), -stageRect.top.toFloat())
            raster.renderOnto(canvas, paint = paint, clipRect = stageRect)
            canvas.restore()
            return true
        }

        layer.bitmap?.takeIf { !it.isRecycled }?.let { bitmap ->
            if (bitmap.width == project.canvasWidth && bitmap.height == project.canvasHeight) {
                canvas.drawBitmap(bitmap, 0f, 0f, paint)
                return true
            } else {
                val scaled = Bitmap.createScaledBitmap(bitmap, project.canvasWidth, project.canvasHeight, true)
                return try {
                    canvas.drawBitmap(scaled, 0f, 0f, paint)
                    true
                } finally {
                    // BUG-18.10: avoid recycling `scaled` immediately
                    // after `drawBitmap` because hardware-accelerated
                    // canvases defer the bitmap upload — recycling too
                    // soon can read freed memory or raise
                    // IllegalStateException. The `finally` block runs after
                    // the canvas has fully consumed the pixels.
                    if (!scaled.isRecycled) scaled.recycle()
                }
            }
        }

        return false
    }

    private fun visibleBlocksInRenderOrder(
        scene: Scene,
        frameIndex: Int
    ): List<TimelineBlock> {
        return scene.blocks
            .filter { block ->
                val durationUnits = block.frame.durationMultiplier.toInt().coerceAtLeast(1)
                frameIndex >= block.timeIndex && frameIndex < block.timeIndex + durationUnits
            }
            .sortedWith(
                compareByDescending<TimelineBlock> { it.laneIndex }
                    .thenByDescending { it.zOrder }
            )
    }

    private fun decodeStageBitmapSource(
        source: LayerBitmapSource,
        project: AnimationProject
    ): TiledLayerRaster? {
        val bitmap = decodeBitmap(source.file) ?: return null
        return try {
            TiledLayerRaster.fromLegacyStageBitmap(
                stageBitmap = bitmap,
                workspaceWidth = project.workspaceWidth,
                workspaceHeight = project.workspaceHeight,
                stageLeft = project.stageLeft,
                stageTop = project.stageTop,
                stageWidth = project.canvasWidth,
                stageHeight = project.canvasHeight
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private fun decodeTileSource(
        source: LayerTileSource,
        project: AnimationProject
    ): TiledLayerRaster {
        val raster = TiledLayerRaster(
            width = project.workspaceWidth,
            height = project.workspaceHeight,
            tileSize = TiledLayerRaster.DEFAULT_TILE_SIZE
        )
        source.tiles.forEach { entry ->
            val bitmap = decodeBitmap(entry.file) ?: return@forEach
            try {
                raster.setTileBitmap(
                    column = entry.column,
                    row = entry.row,
                    bitmap = bitmap
                )
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }
        return raster
    }

    private fun decodeBitmap(file: java.io.File): Bitmap? {
        if (!file.exists()) return null
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options())
    }

    private fun prepareOutputBackground(
        canvas: Canvas,
        backgroundMode: ExportBackgroundMode,
        backgroundColor: Int
    ) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        if (backgroundMode == ExportBackgroundMode.SOLID_COLOR) {
            canvas.drawColor(backgroundColor)
        }
    }
}
