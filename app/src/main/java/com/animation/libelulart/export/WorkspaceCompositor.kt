package com.animation.libelulart.export

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import com.animation.libelulart.model.AnimationProject
import com.animation.libelulart.model.AnimationClip
import com.animation.libelulart.model.ClipInstanceTransform
import com.animation.libelulart.model.Frame
import com.animation.libelulart.model.Layer
import com.animation.libelulart.model.LayerBitmapSource
import com.animation.libelulart.model.LayerTileSource
import com.animation.libelulart.model.Scene
import com.animation.libelulart.model.TiledLayerRaster
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.clipInternalDurationUnits
import com.animation.libelulart.model.durationUnits
import com.animation.libelulart.model.isClipBlock

internal data class SceneCompositeLayerRef(
    val blockId: Long,
    val laneIndex: Int,
    val zOrder: Int,
    val layerIndex: Int,
    val opacity: Float,
    val raster: TiledLayerRaster
)

internal data class SceneCompositeSlice(
    val layersBelowCurrent: List<Pair<TiledLayerRaster, Float>> = emptyList(),
    val currentLayerRaster: TiledLayerRaster? = null,
    val currentLayerOpacity: Float = 1f,
    val showCurrentLayer: Boolean = false,
    val layersAboveCurrent: List<Pair<TiledLayerRaster, Float>> = emptyList()
)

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
        var hasVisibleContent = false

        visibleLayers.forEach { layer ->
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255).toInt()
            hasVisibleContent = drawLayerStage(layer, project, canvas, stageRect, paint) || hasVisibleContent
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
        project: AnimationProject,
        parentFrameIndex: Int = block.timeIndex,
        sceneId: Long? = null,
        projectCacheKey: String? = null,
        clipPreviewVersionProvider: ((Long) -> Int)? = null,
        blockVisualTokenProvider: ((Long) -> String)? = null,
        clipContentTokenProvider: ((Long) -> String)? = null
    ): Bitmap? {
        if (block.isClipBlock()) {
            return if (
                sceneId != null &&
                projectCacheKey != null &&
                clipPreviewVersionProvider != null &&
                blockVisualTokenProvider != null &&
                clipContentTokenProvider != null
            ) {
                getOrRenderClipStageBitmap(
                    block = block,
                    sceneId = sceneId,
                    project = project,
                    parentFrameIndex = parentFrameIndex,
                    projectCacheKey = projectCacheKey,
                    clipPreviewVersionProvider = clipPreviewVersionProvider,
                    blockVisualTokenProvider = blockVisualTokenProvider,
                    clipContentTokenProvider = clipContentTokenProvider
                )
            } else {
                renderClipBlockStageBitmap(
                    block = block,
                    project = project,
                    parentFrameIndex = parentFrameIndex
                )
            }
        }
        return renderFrameStageBitmap(block.frame, project)
    }

    fun renderSceneFrameStageBitmap(
        scene: Scene,
        frameIndex: Int,
        project: AnimationProject,
        backgroundMode: ExportBackgroundMode = ExportBackgroundMode.TRANSPARENT,
        backgroundColor: Int = DEFAULT_EXPORT_BACKGROUND_COLOR,
        outputWidth: Int = project.canvasWidth,
        outputHeight: Int = project.canvasHeight,
        projectCacheKey: String? = null,
        clipPreviewVersionProvider: ((Long) -> Int)? = null,
        blockVisualTokenProvider: ((Long) -> String)? = null,
        clipContentTokenProvider: ((Long) -> String)? = null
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
            output = output,
            projectCacheKey = projectCacheKey,
            clipPreviewVersionProvider = clipPreviewVersionProvider,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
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
        output: Bitmap,
        projectCacheKey: String? = null,
        clipPreviewVersionProvider: ((Long) -> Int)? = null,
        blockVisualTokenProvider: ((Long) -> String)? = null,
        clipContentTokenProvider: ((Long) -> String)? = null
    ): Boolean {
        val clearCanvas = Canvas(output)
        val compositeLayers = buildSceneCompositeLayers(
            scene = scene,
            frameIndex = frameIndex,
            project = project,
            projectCacheKey = projectCacheKey,
            clipPreviewVersionProvider = clipPreviewVersionProvider,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
        )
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
        canvas.save()
        if (scaleX != 1f || scaleY != 1f) {
            canvas.scale(scaleX, scaleY)
        }
        var hasVisibleContent = false
        compositeLayers.forEach { layerRef ->
            if (layerRef.raster.isEmpty()) {
                return@forEach
            }
            paint.alpha = (layerRef.opacity.coerceIn(0f, 1f) * 255).toInt()
            canvas.save()
            canvas.translate(-stageRect.left.toFloat(), -stageRect.top.toFloat())
            layerRef.raster.renderOnto(canvas, paint = paint, clipRect = stageRect)
            canvas.restore()
            hasVisibleContent = true
        }
        canvas.restore()

        paint.alpha = 255
        return hasVisibleContent || backgroundMode == ExportBackgroundMode.SOLID_COLOR
    }

    internal fun buildSceneCompositeLayers(
        scene: Scene,
        frameIndex: Int,
        project: AnimationProject,
        projectCacheKey: String? = null,
        clipPreviewVersionProvider: ((Long) -> Int)? = null,
        blockVisualTokenProvider: ((Long) -> String)? = null,
        clipContentTokenProvider: ((Long) -> String)? = null
    ): List<SceneCompositeLayerRef> {
        return visibleBlocksInRenderOrder(scene, frameIndex).flatMap { block ->
            if (block.isClipBlock()) {
                val raster = if (
                    projectCacheKey != null &&
                    clipPreviewVersionProvider != null &&
                    blockVisualTokenProvider != null &&
                    clipContentTokenProvider != null
                ) {
                    getOrRenderClipWorkspaceRaster(
                        block = block,
                        sceneId = scene.id,
                        project = project,
                        parentFrameIndex = frameIndex,
                        projectCacheKey = projectCacheKey,
                        clipPreviewVersionProvider = clipPreviewVersionProvider,
                        blockVisualTokenProvider = blockVisualTokenProvider,
                        clipContentTokenProvider = clipContentTokenProvider
                    )
                } else {
                    renderClipBlockWorkspaceRaster(
                        block = block,
                        project = project,
                        parentFrameIndex = frameIndex
                    )
                }
                if (raster == null) {
                    emptyList()
                } else {
                    listOf(
                        SceneCompositeLayerRef(
                            blockId = block.id,
                            laneIndex = block.laneIndex,
                            zOrder = block.zOrder,
                            layerIndex = 0,
                            opacity = 1f,
                            raster = raster
                        )
                    )
                }
            } else {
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
                    raster = raster
                )
            }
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
                layersBelowCurrent = compositeLayers.map { it.raster to it.opacity }
            )
        }

        val currentIndex = compositeLayers.indexOfFirst { layer ->
            layer.blockId == currentBlockId && layer.layerIndex == currentLayerIndex
        }
        if (currentIndex == -1) {
            return SceneCompositeSlice(
                layersBelowCurrent = compositeLayers.map { it.raster to it.opacity }
            )
        }

        val current = compositeLayers[currentIndex]
        return SceneCompositeSlice(
            layersBelowCurrent = compositeLayers
                .subList(0, currentIndex)
                .map { it.raster to it.opacity },
            currentLayerRaster = current.raster,
            currentLayerOpacity = current.opacity,
            showCurrentLayer = true,
            layersAboveCurrent = compositeLayers
                .subList(currentIndex + 1, compositeLayers.size)
                .map { it.raster to it.opacity }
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
            } else {
                val scaled = Bitmap.createScaledBitmap(bitmap, project.canvasWidth, project.canvasHeight, true)
                canvas.drawBitmap(scaled, 0f, 0f, paint)
                if (!scaled.isRecycled) {
                    scaled.recycle()
                }
            }
            return true
        }

        return false
    }

    private fun visibleBlocksInRenderOrder(
        scene: Scene,
        frameIndex: Int
    ): List<TimelineBlock> {
        return scene.blocks
            .filter { block ->
                val durationUnits = block.durationUnits()
                frameIndex >= block.timeIndex && frameIndex < block.timeIndex + durationUnits
            }
            .sortedWith(
                compareByDescending<TimelineBlock> { it.laneIndex }
                    .thenByDescending { it.zOrder }
            )
    }

    private fun renderClipBlockStageBitmap(
        block: TimelineBlock,
        project: AnimationProject,
        parentFrameIndex: Int
    ): Bitmap? {
        val clip = block.clip ?: return renderFrameStageBitmap(block.frame, project)
        val source = renderClipBlockSourceStageBitmap(block, project, parentFrameIndex) ?: return null
        val transformed = applyClipInstanceTransform(
            bitmap = source,
            transform = block.instanceTransform,
            project = project,
            outputWorkspaceBitmap = false
        )
        refreshLayerBitmapSafe(source)
        return transformed
    }

    internal fun renderClipBlockSourceStageBitmap(
        block: TimelineBlock,
        project: AnimationProject,
        parentFrameIndex: Int,
        projectCacheKey: String? = null,
        clipPreviewVersionProvider: ((Long) -> Int)? = null,
        blockVisualTokenProvider: ((Long) -> String)? = null,
        clipContentTokenProvider: ((Long) -> String)? = null
    ): Bitmap? {
        val clip = block.clip ?: return renderFrameStageBitmap(block.frame, project)
        val localFrameIndex = resolveClipLocalFrameIndex(block, parentFrameIndex)
        val clipScene = Scene(
            id = clip.id,
            name = clip.name,
            blocks = clip.blocks
        )
        val source = renderSceneFrameStageBitmap(
            scene = clipScene,
            frameIndex = localFrameIndex,
            project = project,
            backgroundMode = ExportBackgroundMode.TRANSPARENT,
            backgroundColor = DEFAULT_EXPORT_BACKGROUND_COLOR,
            projectCacheKey = projectCacheKey,
            clipPreviewVersionProvider = clipPreviewVersionProvider,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
        )
        return source
    }

    private fun renderClipBlockWorkspaceRaster(
        block: TimelineBlock,
        project: AnimationProject,
        parentFrameIndex: Int
    ): TiledLayerRaster? {
        val source = renderClipBlockSourceStageBitmap(block, project, parentFrameIndex) ?: return null
        val transformed = applyClipInstanceTransform(
            bitmap = source,
            transform = block.instanceTransform,
            project = project,
            outputWorkspaceBitmap = true
        )
        refreshLayerBitmapSafe(source)
        return try {
            TiledLayerRaster(
                width = project.workspaceWidth,
                height = project.workspaceHeight,
                tileSize = TiledLayerRaster.DEFAULT_TILE_SIZE
            ).also { raster ->
                raster.drawBitmapAt(transformed, 0f, 0f)
            }
        } finally {
            refreshLayerBitmapSafe(transformed)
        }
    }

    internal fun getOrRenderClipStageBitmap(
        block: TimelineBlock,
        sceneId: Long,
        project: AnimationProject,
        parentFrameIndex: Int,
        projectCacheKey: String,
        clipPreviewVersionProvider: (Long) -> Int,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): Bitmap? {
        if (!block.isClipBlock()) {
            return renderFrameStageBitmap(block.frame, project)
        }
        val sourceKey = buildClipSourceCacheKey(
            projectCacheKey = projectCacheKey,
            block = block,
            localFrameIndex = resolveClipLocalFrameIndex(block, parentFrameIndex),
            project = project,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
        )
        val cacheKey = buildClipRenderCacheKey(
            projectCacheKey = projectCacheKey,
            outputMode = ClipRenderOutputMode.STAGE_BITMAP,
            outputWidth = project.canvasWidth,
            outputHeight = project.canvasHeight,
            sourceSignature = sourceKey.sourceSignature,
            localFrameIndex = sourceKey.localFrameIndex,
            transformSignature = buildClipTransformSignature(block.instanceTransform)
        )
        return ClipRenderCache.getOrRenderClipStageBitmap(cacheKey) {
            val source = getOrRenderClipSourceBitmap(
                block = block,
                sceneId = sceneId,
                project = project,
                parentFrameIndex = parentFrameIndex,
                projectCacheKey = projectCacheKey,
                clipPreviewVersionProvider = clipPreviewVersionProvider,
                blockVisualTokenProvider = blockVisualTokenProvider,
                clipContentTokenProvider = clipContentTokenProvider
            ) ?: return@getOrRenderClipStageBitmap null
            applyClipInstanceTransform(
                bitmap = source,
                transform = block.instanceTransform,
                project = project,
                outputWorkspaceBitmap = false
            )
        }
    }

    internal fun getOrRenderClipWorkspaceRaster(
        block: TimelineBlock,
        sceneId: Long,
        project: AnimationProject,
        parentFrameIndex: Int,
        projectCacheKey: String,
        clipPreviewVersionProvider: (Long) -> Int,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): TiledLayerRaster? {
        if (!block.isClipBlock()) {
            return renderClipBlockWorkspaceRaster(block, project, parentFrameIndex)
        }
        val sourceKey = buildClipSourceCacheKey(
            projectCacheKey = projectCacheKey,
            block = block,
            localFrameIndex = resolveClipLocalFrameIndex(block, parentFrameIndex),
            project = project,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
        )
        val cacheKey = buildClipRenderCacheKey(
            projectCacheKey = projectCacheKey,
            outputMode = ClipRenderOutputMode.WORKSPACE_RASTER,
            outputWidth = project.workspaceWidth,
            outputHeight = project.workspaceHeight,
            sourceSignature = sourceKey.sourceSignature,
            localFrameIndex = sourceKey.localFrameIndex,
            transformSignature = buildClipTransformSignature(block.instanceTransform)
        )
        return ClipRenderCache.getOrRenderClipWorkspaceRaster(cacheKey) {
            val source = getOrRenderClipSourceBitmap(
                block = block,
                sceneId = sceneId,
                project = project,
                parentFrameIndex = parentFrameIndex,
                projectCacheKey = projectCacheKey,
                clipPreviewVersionProvider = clipPreviewVersionProvider,
                blockVisualTokenProvider = blockVisualTokenProvider,
                clipContentTokenProvider = clipContentTokenProvider
            ) ?: return@getOrRenderClipWorkspaceRaster null
            val transformed = applyClipInstanceTransform(
                bitmap = source,
                transform = block.instanceTransform,
                project = project,
                outputWorkspaceBitmap = true
            )
            try {
                TiledLayerRaster(
                    width = project.workspaceWidth,
                    height = project.workspaceHeight,
                    tileSize = TiledLayerRaster.DEFAULT_TILE_SIZE
                ).also { raster ->
                    raster.drawBitmapAt(transformed, 0f, 0f)
                }
            } finally {
                refreshLayerBitmapSafe(transformed)
            }
        }
    }

    private fun applyClipInstanceTransform(
        bitmap: Bitmap,
        transform: ClipInstanceTransform,
        project: AnimationProject,
        outputWorkspaceBitmap: Boolean
    ): Bitmap {
        if (transform.isIdentity) {
            if (!outputWorkspaceBitmap) {
                return bitmap.copy(Bitmap.Config.ARGB_8888, false)
            }
            return Bitmap.createBitmap(
                project.workspaceWidth.coerceAtLeast(1),
                project.workspaceHeight.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            ).also { output ->
                Canvas(output).drawBitmap(bitmap, project.stageLeft.toFloat(), project.stageTop.toFloat(), null)
            }
        }
        val output = Bitmap.createBitmap(
            if (outputWorkspaceBitmap) project.workspaceWidth.coerceAtLeast(1) else project.canvasWidth.coerceAtLeast(1),
            if (outputWorkspaceBitmap) project.workspaceHeight.coerceAtLeast(1) else project.canvasHeight.coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(output)
        val stageLeft = if (outputWorkspaceBitmap) project.stageLeft.toFloat() else 0f
        val stageTop = if (outputWorkspaceBitmap) project.stageTop.toFloat() else 0f
        if (transform.deformQuad.size == 8) {
            val verts = transform.deformQuad.toFloatArray()
            if (!outputWorkspaceBitmap) {
                for (index in verts.indices step 2) {
                    verts[index] -= project.stageLeft.toFloat()
                    verts[index + 1] -= project.stageTop.toFloat()
                }
            }
            canvas.drawBitmapMesh(
                bitmap,
                1,
                1,
                verts,
                0,
                null,
                0,
                null
            )
            return output
        }
        val pivotX = stageLeft + (project.canvasWidth * transform.pivotX)
        val pivotY = stageTop + (project.canvasHeight * transform.pivotY)
        val matrix = Matrix().apply {
            postScale(transform.scaleX, transform.scaleY, pivotX, pivotY)
            postRotate(transform.rotationDegrees, pivotX, pivotY)
            postTranslate(transform.translationX, transform.translationY)
        }
        matrix.preTranslate(stageLeft, stageTop)
        canvas.drawBitmap(bitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG))
        return output
    }

    private fun refreshLayerBitmapSafe(bitmap: Bitmap?) {
        if (bitmap != null && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    private fun resolveClipLocalFrameIndex(
        block: TimelineBlock,
        parentFrameIndex: Int
    ): Int {
        val innerDuration = block.clipInternalDurationUnits().coerceAtLeast(1)
        return (parentFrameIndex - block.timeIndex).mod(innerDuration)
    }

    internal fun buildClipSourceCacheKey(
        projectCacheKey: String,
        block: TimelineBlock,
        localFrameIndex: Int,
        project: AnimationProject,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): ClipSourceCacheKey {
        return ClipSourceCacheKey(
            projectKey = projectCacheKey,
            sourceSignature = buildClipSourceSignature(
                block = block,
                blockVisualTokenProvider = blockVisualTokenProvider,
                clipContentTokenProvider = clipContentTokenProvider
            ),
            localFrameIndex = localFrameIndex,
            sourceWidth = project.canvasWidth.coerceAtLeast(1),
            sourceHeight = project.canvasHeight.coerceAtLeast(1)
        )
    }

    internal fun buildClipRenderCacheKey(
        projectCacheKey: String,
        sourceSignature: String,
        localFrameIndex: Int,
        transformSignature: String,
        outputMode: ClipRenderOutputMode,
        outputWidth: Int,
        outputHeight: Int
    ): ClipRenderCacheKey {
        return ClipRenderCacheKey(
            projectKey = projectCacheKey,
            sourceSignature = sourceSignature,
            transformSignature = transformSignature,
            localFrameIndex = localFrameIndex,
            outputMode = outputMode,
            outputWidth = outputWidth.coerceAtLeast(1),
            outputHeight = outputHeight.coerceAtLeast(1)
        )
    }

    private fun getOrRenderClipSourceBitmap(
        block: TimelineBlock,
        sceneId: Long,
        project: AnimationProject,
        parentFrameIndex: Int,
        projectCacheKey: String,
        clipPreviewVersionProvider: (Long) -> Int,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): Bitmap? {
        val sourceKey = buildClipSourceCacheKey(
            projectCacheKey = projectCacheKey,
            block = block,
            localFrameIndex = resolveClipLocalFrameIndex(block, parentFrameIndex),
            project = project,
            blockVisualTokenProvider = blockVisualTokenProvider,
            clipContentTokenProvider = clipContentTokenProvider
        )
        return ClipRenderCache.getOrRenderClipSourceBitmap(sourceKey) {
            renderClipBlockSourceStageBitmap(
                block = block,
                project = project,
                parentFrameIndex = parentFrameIndex,
                projectCacheKey = projectCacheKey,
                clipPreviewVersionProvider = clipPreviewVersionProvider,
                blockVisualTokenProvider = blockVisualTokenProvider,
                clipContentTokenProvider = clipContentTokenProvider
            )
        }
    }

    private fun buildClipSourceSignature(
        block: TimelineBlock,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): String {
        val clip = block.clip ?: return "frame:${blockVisualTokenProvider(block.id)}"
        return buildString {
            append("clip[")
            clip.blocks
                .sortedWith(
                    compareBy<TimelineBlock> { it.timeIndex }
                        .thenBy { it.laneIndex }
                        .thenBy { it.zOrder }
                        .thenBy { it.name }
                )
                .forEach { nestedBlock ->
                    append(
                        buildNestedClipBlockSignature(
                            block = nestedBlock,
                            blockVisualTokenProvider = blockVisualTokenProvider,
                            clipContentTokenProvider = clipContentTokenProvider
                        )
                    )
                    append('|')
                }
            append(']')
        }
    }

    private fun buildNestedClipBlockSignature(
        block: TimelineBlock,
        blockVisualTokenProvider: (Long) -> String,
        clipContentTokenProvider: (Long) -> String
    ): String {
        return buildString {
            append(block.timeIndex)
            append(':')
            append(block.laneIndex)
            append(':')
            append(block.zOrder)
            append(':')
            append(block.durationUnits())
            append(':')
            append(
                if (block.isClipBlock()) {
                    clipContentTokenProvider(block.id)
                } else {
                    blockVisualTokenProvider(block.id)
                }
            )
            append(':')
            append(buildClipTransformSignature(block.instanceTransform))
        }
    }

    internal fun buildClipTransformSignature(transform: ClipInstanceTransform): String {
        return buildString {
            append(transform.translationX)
            append(':')
            append(transform.translationY)
            append(':')
            append(transform.scaleX)
            append(':')
            append(transform.scaleY)
            append(':')
            append(transform.rotationDegrees)
            append(':')
            append(transform.pivotX)
            append(':')
            append(transform.pivotY)
            append(':')
            transform.deformQuad.forEach { value ->
                append(value)
                append(',')
            }
        }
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
