package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.animation.libelulart.data.brush.BrushTextureReferenceLoader
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.theme.CanvasBorder
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Jetpack Compose wrapper for the native DrawingView.
 * Bridges ViewModel state to the custom View.
 */
@Composable
fun DrawingCanvas(
    viewModel: AnimationViewModel,
    timelineHeight: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val drawingView = remember { DrawingView(context) }
    val onionMaskLeaseHolder = remember { OnionSkinMaskLeaseHolder() }
    val brushTextureLoader = remember { BrushTextureReferenceLoader(context) }
    var brushTextureBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val density = LocalDensity.current
    val isDebugBuild = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    DisposableEffect(Unit) {
        onDispose {
            drawingView.setOnionSkinMasks(emptyList(), emptyList())
            releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
            onionMaskLeaseHolder.bundle = OnionSkinMaskBundle()
            OnionSkinMaskCache.clear()
        }
    }

    // Update touch exclusion zone when timeline height changes
    LaunchedEffect(timelineHeight) {
        drawingView.excludeBottomPx = with(density) { timelineHeight.toPx() }
    }

    // Keep canvas size global/consistent across all frames (prevents per-frame zoom feel)
    LaunchedEffect(
        viewModel.canvasWidth,
        viewModel.canvasHeight,
        viewModel.project.workspaceWidth,
        viewModel.project.workspaceHeight,
        viewModel.project.stageLeft,
        viewModel.project.stageTop
    ) {
        drawingView.setWorkspaceConfig(
            stageWidth = viewModel.canvasWidth,
            stageHeight = viewModel.canvasHeight,
            workspaceWidth = viewModel.project.workspaceWidth,
            workspaceHeight = viewModel.project.workspaceHeight,
            stageLeft = viewModel.project.stageLeft,
            stageTop = viewModel.project.stageTop
        )
    }

    // New/opened projects should start centered horizontally and anchored near the top,
    // staying above the timeline grip instead of preserving the previous viewport.
    LaunchedEffect(viewModel.currentProjectId) {
        drawingView.setWorkspaceConfig(
            stageWidth = viewModel.canvasWidth,
            stageHeight = viewModel.canvasHeight,
            workspaceWidth = viewModel.project.workspaceWidth,
            workspaceHeight = viewModel.project.workspaceHeight,
            stageLeft = viewModel.project.stageLeft,
            stageTop = viewModel.project.stageTop
        )
        drawingView.positionCanvasAtHome()
    }

    LaunchedEffect(viewModel.project.canvasColor) {
        drawingView.setCanvasBackgroundColor(viewModel.project.canvasColor)
    }

    // Stamp lasso selection when switching away from the lasso tool
    LaunchedEffect(viewModel.currentTool) {
        if (viewModel.currentTool != DrawingTool.LASSO) {
            drawingView.stampSelection()
        }
    }

    // Sync visible layers + current frame when timeline/layer visibility changes.
    LaunchedEffect(
        viewModel.currentFrameIndex,
        viewModel.currentBlockId,
        viewModel.currentLayerIndex,
        viewModel.frameVersion,
        viewModel.contentVersion
    ) {
        drawingView.setWorkspaceConfig(
            stageWidth = viewModel.canvasWidth,
            stageHeight = viewModel.canvasHeight,
            workspaceWidth = viewModel.project.workspaceWidth,
            workspaceHeight = viewModel.project.workspaceHeight,
            stageLeft = viewModel.project.stageLeft,
            stageTop = viewModel.project.stageTop
        )
        viewModel.ensureVisibleFrameLayersRasters(viewModel.currentFrameIndex)
        viewModel.ensureCurrentFrameBitmap()

        val currentBlock = viewModel.getCurrentBlock()
        val composite = viewModel.getCurrentCanvasComposite()

        drawingView.setVisibleLayerRasters(
            layersBelowCurrent = composite.layersBelowCurrent,
            layersAboveCurrent = composite.layersAboveCurrent,
            showCurrentLayer = composite.showCurrentLayer
        )
        drawingView.setLayerLocked(
            (viewModel.getCurrentLayer()?.isLocked == true) ||
                (viewModel.getCurrentLayer()?.isVisible == false) ||
                (currentBlock == null)
        )

        if (currentBlock == null) {
            drawingView.setVisibleLayerRasters(
                layersBelowCurrent = emptyList(),
                layersAboveCurrent = emptyList(),
                showCurrentLayer = false
            )
            drawingView.setCurrentLayerRaster(null)
            drawingView.setCurrentLayerOpacity(1f)
        } else {
            drawingView.setCurrentLayerRaster(composite.currentLayerRaster)
            drawingView.setCurrentLayerOpacity(composite.currentLayerOpacity)
        }

    }

    LaunchedEffect(
        viewModel.currentFrameIndex,
        viewModel.currentBlockId,
        viewModel.frameVersion,
        viewModel.contentVersion,
        viewModel.canvasWidth,
        viewModel.canvasHeight,
        viewModel.activeTimelineInteraction,
        viewModel.onionSkinSettings.enabled,
        viewModel.onionSkinSettings.previousFrames,
        viewModel.onionSkinSettings.nextFrames
    ) {
        if (!viewModel.onionSkinSettings.enabled) {
            drawingView.setOnionSkinMasks(emptyList(), emptyList())
            releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
            onionMaskLeaseHolder.bundle = OnionSkinMaskBundle()
            onionMaskLeaseHolder.signature = null
            return@LaunchedEffect
        }
        if (viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE ||
            viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_DRAG) {
            return@LaunchedEffect
        }

        val projectCacheKey = viewModel.currentProjectId.ifBlank { viewModel.project.id.toString() }
        val currentFrameIndex = viewModel.currentFrameIndex
        val previousRequests = viewModel.getOnionSkinPreviousFrames().mapIndexed { index, _ ->
            val frameIndex = currentFrameIndex - index - 1
            OnionSkinMaskRequest(
                frameIndex = frameIndex,
                frameSignature = viewModel.getSceneFrameVisualSignature(frameIndex)
            )
        }
        val nextRequests = viewModel.getOnionSkinNextFrames().mapIndexed { index, _ ->
            val frameIndex = currentFrameIndex + index + 1
            OnionSkinMaskRequest(
                frameIndex = frameIndex,
                frameSignature = viewModel.getSceneFrameVisualSignature(frameIndex)
            )
        }
        val requestSignature = OnionSkinMaskBundleSignature(
            previousTokens = previousRequests.map { it.frameSignature.cacheToken },
            nextTokens = nextRequests.map { it.frameSignature.cacheToken }
        )
        val cachedBundle = acquireCachedOnionSkinMaskBundle(
            projectCacheKey = projectCacheKey,
            width = viewModel.canvasWidth,
            height = viewModel.canvasHeight,
            previousRequests = previousRequests,
            nextRequests = nextRequests
        )
        val cachedBundleIsComplete =
            cachedBundle.previous.size == previousRequests.size &&
                cachedBundle.next.size == nextRequests.size
        val hasVisibleBundle =
            onionMaskLeaseHolder.bundle.previous.isNotEmpty() ||
                onionMaskLeaseHolder.bundle.next.isNotEmpty()

        var cachedBundleConsumed = false
        if (requestSignature != onionMaskLeaseHolder.signature) {
            if (cachedBundleIsComplete) {
                drawingView.setOnionSkinMasks(
                    previous = cachedBundle.previous.map { it.bitmap },
                    next = cachedBundle.next.map { it.bitmap }
                )
                releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
                onionMaskLeaseHolder.bundle = cachedBundle
                onionMaskLeaseHolder.signature = requestSignature
                cachedBundleConsumed = true
            } else if (!hasVisibleBundle && (cachedBundle.previous.isNotEmpty() || cachedBundle.next.isNotEmpty())) {
                drawingView.setOnionSkinMasks(
                    previous = cachedBundle.previous.map { it.bitmap },
                    next = cachedBundle.next.map { it.bitmap }
                )
                releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
                onionMaskLeaseHolder.bundle = cachedBundle
                onionMaskLeaseHolder.signature = requestSignature
                cachedBundleConsumed = true
            }
        } else {
            cachedBundleConsumed = true
            releaseOnionSkinMaskBundle(cachedBundle)
        }

        if (!cachedBundleIsComplete) {
            val newBundle = buildOnionSkinMaskBundle(
                viewModel = viewModel,
                projectCacheKey = projectCacheKey,
                width = viewModel.canvasWidth,
                height = viewModel.canvasHeight,
                previousRequests = previousRequests,
                nextRequests = nextRequests
            )
            val newBundleIsComplete =
                newBundle.previous.size == previousRequests.size &&
                    newBundle.next.size == nextRequests.size
            if (newBundleIsComplete) {
                drawingView.setOnionSkinMasks(
                    previous = newBundle.previous.map { it.bitmap },
                    next = newBundle.next.map { it.bitmap }
                )
                releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
                onionMaskLeaseHolder.bundle = newBundle
                onionMaskLeaseHolder.signature = requestSignature
            } else {
                releaseOnionSkinMaskBundle(newBundle)
            }
            if (!cachedBundleConsumed) {
                releaseOnionSkinMaskBundle(cachedBundle)
            }
        } else if (!cachedBundleConsumed) {
            releaseOnionSkinMaskBundle(cachedBundle)
        }

        warmOnionSkinMaskCache(
            viewModel = viewModel,
            projectCacheKey = projectCacheKey,
            width = viewModel.canvasWidth,
            height = viewModel.canvasHeight,
            frameRequests = buildOnionSkinPrefetchRequests(
                viewModel = viewModel,
                currentFrameIndex = currentFrameIndex,
                frameCount = viewModel.getFrameCount(),
                previousFrames = viewModel.onionSkinSettings.previousFrames,
                nextFrames = viewModel.onionSkinSettings.nextFrames
            )
        )
    }

    LaunchedEffect(
        viewModel.currentProjectId,
        viewModel.canvasWidth,
        viewModel.canvasHeight
    ) {
        val projectCacheKey = viewModel.currentProjectId.ifBlank { viewModel.project.id.toString() }
        OnionSkinMaskCache.pruneToProject(
            projectKey = projectCacheKey,
            width = viewModel.canvasWidth,
            height = viewModel.canvasHeight
        )
    }

    LaunchedEffect(
        viewModel.currentFrameIndex,
        viewModel.onionSkinSettings
    ) {
        drawingView.setOnionSkinStyle(
            enabled = viewModel.onionSkinSettings.enabled,
            previousOpacities = viewModel.getOnionSkinPreviousFrames().map { (_, opacity) -> opacity },
            nextOpacities = viewModel.getOnionSkinNextFrames().map { (_, opacity) -> opacity },
            previousColor = viewModel.onionSkinSettings.previousColor,
            nextColor = viewModel.onionSkinSettings.nextColor
        )
    }

    LaunchedEffect(viewModel.brushSettings.customTexturePath) {
        val texturePath = viewModel.brushSettings.customTexturePath
        if (texturePath.isNullOrBlank()) {
            brushTextureBitmap = null
            return@LaunchedEffect
        }

        val bitmap = withContext(Dispatchers.IO) {
            brushTextureLoader.load(texturePath)
        }
        if (bitmap != null) {
            brushTextureBitmap = bitmap
        } else {
            brushTextureBitmap = null
            viewModel.onBrushTextureLoadFailed(texturePath)
        }
    }

    // Sync tool configuration
    LaunchedEffect(
        viewModel.currentTool,
        viewModel.brushSettings,
        viewModel.brushSize,
        viewModel.brushOpacity,
        brushTextureBitmap
    ) {
        drawingView.setToolConfig(
            tool = viewModel.currentTool,
            color = viewModel.brushSettings.color,
            size = viewModel.brushSize,
            opacity = viewModel.brushOpacity,
            pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
            pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
            stabilization = viewModel.brushSettings.stabilization,
            smoothing = viewModel.brushSettings.smoothing,
            brushShape = viewModel.brushSettings.shape,
            spacing = viewModel.brushSettings.spacing,
            textureBitmap = brushTextureBitmap
        )
    }

    // Set drawing and undo/redo callbacks
    DisposableEffect(Unit) {
        var strokeLayerId: Long? = null

        drawingView.onDrawingFinished = {
            val targetId = strokeLayerId
            if (targetId != null) {
                viewModel.commitLayerRasterChange(targetId)
            } else {
                viewModel.commitCurrentLayerRasterChange()
            }
        }
        drawingView.onStrokeStarting = {
            strokeLayerId = viewModel.getCurrentLayer()?.id
            viewModel.pushUndoSnapshot()
        }
        drawingView.onUndoRequested = {
            val restored = viewModel.undo()
            if (restored != null) {
                drawingView.setCurrentLayerRaster(restored.raster)
            }
        }
        drawingView.onRedoRequested = {
            val restored = viewModel.redo()
            if (restored != null) {
                drawingView.setCurrentLayerRaster(restored.raster)
            }
        }
        onDispose {
            strokeLayerId = null
            drawingView.onDrawingFinished = null
            drawingView.onStrokeStarting = null
            drawingView.onUndoRequested = null
            drawingView.onRedoRequested = null
        }
    }

    Box(
        modifier = modifier
            .background(DarkSurface, RoundedCornerShape(12.dp))
            .padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { drawingView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("drawingCanvas")
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, CanvasBorder, RoundedCornerShape(8.dp))
        )

        if (isDebugBuild) {
            val layer = viewModel.getCurrentLayer()
            val bmpW = layer?.bitmap?.width ?: -1
            val bmpH = layer?.bitmap?.height ?: -1
            val projectW = viewModel.canvasWidth
            val projectH = viewModel.canvasHeight
            val mismatch = bmpW > 0 && bmpH > 0 && (bmpW != projectW || bmpH != projectH)

            val debugText = buildString {
                append("Canvas: ")
                append(projectW)
                append("x")
                append(projectH)
                append("  |  Frame: ")
                if (bmpW > 0 && bmpH > 0) {
                    append(bmpW)
                    append("x")
                    append(bmpH)
                } else {
                    append("empty")
                }
                if (mismatch) append("  ⚠ mismatch")
            }

            Text(
                text = debugText,
                color = if (mismatch) Color(0xFFD0D0D0) else Color(0xFFBDBDBD),
                fontSize = 8.sp,
                fontWeight = FontWeight.Normal,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 1.dp, top = 1.dp)
                    .wrapContentSize()
                    .background(Color(0x66444444), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }
    }
}

private suspend fun buildOnionSkinMaskBundle(
    viewModel: AnimationViewModel,
    projectCacheKey: String,
    width: Int,
    height: Int,
    previousRequests: List<OnionSkinMaskRequest>,
    nextRequests: List<OnionSkinMaskRequest>
): OnionSkinMaskBundle = withContext(Dispatchers.Default) {
    val previousLeases = mutableListOf<OnionSkinMaskLease>()
    val nextLeases = mutableListOf<OnionSkinMaskLease>()
    val coroutineContext = currentCoroutineContext()

    try {
        previousRequests.forEach { request ->
            coroutineContext.ensureActive()
            val lease = obtainOnionSkinMaskLease(
                viewModel = viewModel,
                projectCacheKey = projectCacheKey,
                width = width,
                height = height,
                request = request
            ) ?: return@forEach
            previousLeases.add(lease)
        }

        nextRequests.forEach { request ->
            coroutineContext.ensureActive()
            val lease = obtainOnionSkinMaskLease(
                viewModel = viewModel,
                projectCacheKey = projectCacheKey,
                width = width,
                height = height,
                request = request
            ) ?: return@forEach
            nextLeases.add(lease)
        }

        OnionSkinMaskBundle(previous = previousLeases, next = nextLeases)
    } catch (error: Throwable) {
        previousLeases.forEach(OnionSkinMaskCache::release)
        nextLeases.forEach(OnionSkinMaskCache::release)
        throw error
    }
}

private fun acquireCachedOnionSkinMaskBundle(
    projectCacheKey: String,
    width: Int,
    height: Int,
    previousRequests: List<OnionSkinMaskRequest>,
    nextRequests: List<OnionSkinMaskRequest>
): OnionSkinMaskBundle {
    val previousLeases = previousRequests.mapNotNull { request ->
        acquireOnionSkinMaskLease(
            projectCacheKey = projectCacheKey,
            width = width,
            height = height,
            request = request
        )
    }
    val nextLeases = nextRequests.mapNotNull { request ->
        acquireOnionSkinMaskLease(
            projectCacheKey = projectCacheKey,
            width = width,
            height = height,
            request = request
        )
    }
    return OnionSkinMaskBundle(previous = previousLeases, next = nextLeases)
}

private suspend fun warmOnionSkinMaskCache(
    viewModel: AnimationViewModel,
    projectCacheKey: String,
    width: Int,
    height: Int,
    frameRequests: List<OnionSkinMaskRequest>
) = withContext(Dispatchers.Default) {
    val acquiredLeases = mutableListOf<OnionSkinMaskLease>()
    val coroutineContext = currentCoroutineContext()

    try {
        frameRequests.distinctBy { it.frameSignature.cacheToken }.forEach { request ->
            coroutineContext.ensureActive()
            val lease = obtainOnionSkinMaskLease(
                viewModel = viewModel,
                projectCacheKey = projectCacheKey,
                width = width,
                height = height,
                request = request
            ) ?: return@forEach
            acquiredLeases.add(lease)
        }
    } finally {
        acquiredLeases.forEach(OnionSkinMaskCache::release)
    }
}

private fun buildOnionSkinPrefetchRequests(
    viewModel: AnimationViewModel,
    currentFrameIndex: Int,
    frameCount: Int,
    previousFrames: Int,
    nextFrames: Int
): List<OnionSkinMaskRequest> {
    if (frameCount <= 0) return emptyList()
    val start = (currentFrameIndex - previousFrames - 1).coerceAtLeast(0)
    val end = (currentFrameIndex + nextFrames + 1).coerceAtMost(frameCount - 1)
    return (start..end).map { frameIndex ->
        OnionSkinMaskRequest(
            frameIndex = frameIndex,
            frameSignature = viewModel.getSceneFrameVisualSignature(frameIndex)
        )
    }
}

private fun obtainOnionSkinMaskLease(
    viewModel: AnimationViewModel,
    projectCacheKey: String,
    width: Int,
    height: Int,
    request: OnionSkinMaskRequest
): OnionSkinMaskLease? {
    val key = OnionSkinMaskCacheKey(
        projectKey = projectCacheKey,
        frameIndex = request.frameIndex,
        frameSignature = request.frameSignature.cacheToken,
        width = width,
        height = height
    )

    val cachedMaskLease = OnionSkinMaskCache.acquire(key)
    if (cachedMaskLease != null) {
        return cachedMaskLease
    }

    val source = viewModel.renderFrameComposite(request.frameIndex)
    return try {
        val mask = source?.let(OnionSkinRenderer::createReadableMask)
            ?: Bitmap.createBitmap(
                width.coerceAtLeast(1),
                height.coerceAtLeast(1),
                Bitmap.Config.ARGB_8888
            )
        OnionSkinMaskCache.putAndAcquire(key, mask)
    } finally {
        if (source != null && !source.isRecycled) {
            source.recycle()
        }
    }
}

private fun acquireOnionSkinMaskLease(
    projectCacheKey: String,
    width: Int,
    height: Int,
    request: OnionSkinMaskRequest
): OnionSkinMaskLease? {
    val key = OnionSkinMaskCacheKey(
        projectKey = projectCacheKey,
        frameIndex = request.frameIndex,
        frameSignature = request.frameSignature.cacheToken,
        width = width,
        height = height
    )
    return OnionSkinMaskCache.acquire(key)
}

private fun releaseOnionSkinMaskBundle(bundle: OnionSkinMaskBundle) {
    bundle.previous.forEach(OnionSkinMaskCache::release)
    bundle.next.forEach(OnionSkinMaskCache::release)
}

private data class OnionSkinMaskCacheKey(
    val projectKey: String,
    val frameIndex: Int,
    val frameSignature: String,
    val width: Int,
    val height: Int
)

private data class OnionSkinMaskRequest(
    val frameIndex: Int,
    val frameSignature: AnimationViewModel.SceneFrameVisualSignature
)

private data class OnionSkinMaskLease(
    val key: OnionSkinMaskCacheKey,
    val bitmap: android.graphics.Bitmap
)

private data class OnionSkinMaskBundle(
    val previous: List<OnionSkinMaskLease> = emptyList(),
    val next: List<OnionSkinMaskLease> = emptyList()
)

private data class OnionSkinMaskBundleSignature(
    val previousTokens: List<String> = emptyList(),
    val nextTokens: List<String> = emptyList()
)

private class OnionSkinMaskLeaseHolder(
    var bundle: OnionSkinMaskBundle = OnionSkinMaskBundle(),
    var signature: OnionSkinMaskBundleSignature? = null
)

private data class OnionSkinMaskCacheEntry(
    val bitmap: android.graphics.Bitmap,
    var refCount: Int = 0
)

private object OnionSkinMaskCache {
    private const val MAX_ENTRIES = 20
    private val cache = LinkedHashMap<OnionSkinMaskCacheKey, OnionSkinMaskCacheEntry>(MAX_ENTRIES, 0.75f, true)

    @Synchronized
    fun acquire(key: OnionSkinMaskCacheKey): OnionSkinMaskLease? {
        val entry = cache[key] ?: return null
        if (entry.bitmap.isRecycled) {
            cache.remove(key)
            return null
        }
        entry.refCount += 1
        return OnionSkinMaskLease(key = key, bitmap = entry.bitmap)
    }

    @Synchronized
    fun putAndAcquire(key: OnionSkinMaskCacheKey, bitmap: android.graphics.Bitmap): OnionSkinMaskLease {
        val existing = cache[key]
        if (existing != null && !existing.bitmap.isRecycled) {
            existing.refCount += 1
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
            return OnionSkinMaskLease(key = key, bitmap = existing.bitmap)
        }

        val entry = OnionSkinMaskCacheEntry(bitmap = bitmap, refCount = 1)
        cache[key] = entry
        trimLocked()
        return OnionSkinMaskLease(key = key, bitmap = bitmap)
    }

    @Synchronized
    fun release(lease: OnionSkinMaskLease) {
        val entry = cache[lease.key]
        if (entry != null && entry.bitmap === lease.bitmap) {
            entry.refCount = (entry.refCount - 1).coerceAtLeast(0)
            trimLocked()
            return
        }
        if (!lease.bitmap.isRecycled) {
            lease.bitmap.recycle()
        }
    }

    @Synchronized
    fun pruneToProject(
        projectKey: String,
        width: Int,
        height: Int
    ) {
        val iterator = cache.entries.iterator()
        while (iterator.hasNext()) {
            val (key, entry) = iterator.next()
            val sameSignature =
                key.projectKey == projectKey &&
                    key.width == width &&
                    key.height == height
            if (sameSignature || entry.refCount > 0) continue
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
            iterator.remove()
        }
        trimLocked()
    }

    @Synchronized
    fun clear() {
        cache.values.forEach { entry ->
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
        }
        cache.clear()
    }

    private fun trimLocked() {
        if (cache.size <= MAX_ENTRIES) return
        val iterator = cache.entries.iterator()
        while (cache.size > MAX_ENTRIES && iterator.hasNext()) {
            val entry = iterator.next().value
            if (entry.refCount > 0) continue
            if (!entry.bitmap.isRecycled) {
                entry.bitmap.recycle()
            }
            iterator.remove()
        }
    }
}
