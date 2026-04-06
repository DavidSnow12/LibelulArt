package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.animation.libelulart.data.brush.BrushTextureReferenceLoader
import com.animation.libelulart.model.CanvasSelectionAction
import com.animation.libelulart.model.CanvasSelectionHandleLayout
import com.animation.libelulart.model.CanvasSelectionTransformMode
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.effectiveBrushTipReference
import com.animation.libelulart.model.effectivePaperTextureReference
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.CanvasBorder
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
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
    var brushPaperTextureBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastRasterContextKey by remember { mutableStateOf<String?>(null) }
    var lastExternalClipSelectionLoadKey by remember { mutableStateOf<String?>(null) }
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
        lastRasterContextKey = null
        lastExternalClipSelectionLoadKey = null
        drawingView.clearTransientBitmapStateForDetach()
        drawingView.setPlaybackCompositeBitmap(null)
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

    LaunchedEffect(
        viewModel.currentFrameIndex,
        viewModel.currentBlockId,
        viewModel.currentLayerIndex
    ) {
        val contextKey = "${viewModel.currentFrameIndex}:${viewModel.currentBlockId}:${viewModel.currentLayerIndex}"
        if (
            lastRasterContextKey != null &&
            lastRasterContextKey != contextKey &&
            !drawingView.hasExternalSelection() &&
            (viewModel.currentTool == DrawingTool.LASSO || viewModel.currentTool == DrawingTool.TRANSFORM)
        ) {
            drawingView.stampSelection()
        }
        lastRasterContextKey = contextKey
    }

    // Keep selection alive while switching between Lazo and Transform.
    LaunchedEffect(viewModel.currentTool) {
        if (viewModel.currentTool != DrawingTool.LASSO && viewModel.currentTool != DrawingTool.TRANSFORM) {
            drawingView.stampSelection()
        }
    }

    LaunchedEffect(
        viewModel.getTimelineFocusedBlockId(),
        viewModel.currentBlockId,
        viewModel.getExternalClipSelectionRequestToken(),
        viewModel.currentTool,
        viewModel.isEditingClip,
        viewModel.isPlaying,
        viewModel.hasCanvasSelection,
        viewModel.timelineScrubSession,
        viewModel.currentFrameIndex
    ) {
        if (viewModel.isPlaying || viewModel.timelineScrubSession != null) {
            return@LaunchedEffect
        }
        if (!viewModel.isCurrentBlockClipInstanceEditableOnCanvas()) {
            if (drawingView.hasExternalSelection()) {
                // When the clip falls out of the editable canvas context, commit any pending
                // instance transform instead of discarding it while the playhead moves away.
                drawingView.stampSelection()
            }
            lastExternalClipSelectionLoadKey = null
            return@LaunchedEffect
        }
        val loadKey = buildString {
            append(viewModel.getTimelineFocusedBlockId() ?: -1L)
            append(':')
            append(viewModel.currentTool.name)
            append(':')
            append(if (viewModel.isEditingClip) '1' else '0')
            append(':')
            append(viewModel.getExternalClipSelectionRequestToken())
            append(':')
            append(viewModel.currentFrameIndex)
        }
        if (drawingView.hasExternalSelection()) {
            if (lastExternalClipSelectionLoadKey == loadKey) {
                lastExternalClipSelectionLoadKey = loadKey
                return@LaunchedEffect
            }
            // Any clip/frame transition first commits the live transform, then reloads if
            // the new canvas context still exposes an editable clip host.
            drawingView.stampSelection()
        }
        if (lastExternalClipSelectionLoadKey == loadKey) {
            return@LaunchedEffect
        }
        val clipboard = viewModel.buildCurrentClipInstanceClipboard() ?: run {
            lastExternalClipSelectionLoadKey = loadKey
            return@LaunchedEffect
        }
        try {
            drawingView.loadExternalSelectionSnapshot(
                clipboard = clipboard,
                initialCorners = viewModel.getCurrentClipInstanceInitialCorners()
            )
            lastExternalClipSelectionLoadKey = loadKey
        } finally {
            clipboard.bitmap.takeIf { !it.isRecycled }?.recycle()
        }
    }

    // Sync visible layers + current frame when timeline/layer visibility changes.
    LaunchedEffect(viewModel.currentFrameIndex, viewModel.currentBlockId) {
        viewModel.onCanvasFrameContextChanged()
    }

    LaunchedEffect(
        viewModel.currentFrameIndex,
        viewModel.currentBlockId,
        viewModel.getTimelineFocusedBlockId(),
        viewModel.currentLayerIndex,
        viewModel.frameVersion,
        viewModel.contentVersion,
        viewModel.hasCanvasSelection,
        viewModel.isPlaying,
        viewModel.timelineScrubSession
    ) {
        drawingView.setWorkspaceConfig(
            stageWidth = viewModel.canvasWidth,
            stageHeight = viewModel.canvasHeight,
            workspaceWidth = viewModel.project.workspaceWidth,
            workspaceHeight = viewModel.project.workspaceHeight,
            stageLeft = viewModel.project.stageLeft,
            stageTop = viewModel.project.stageTop
        )
        val isScrubbing = viewModel.timelineScrubSession != null
        val shouldBypassPlaybackComposite =
            isScrubbing &&
                (viewModel.hasCanvasSelection || viewModel.isCurrentBlockClipInstanceEditableOnCanvas())
        val usePlaybackComposite = (viewModel.isPlaying || isScrubbing) && !shouldBypassPlaybackComposite
        if (usePlaybackComposite) {
            drawingView.setPlaybackCompositeBitmap(viewModel.getPlaybackCompositeBitmapForCurrentFrame())
            drawingView.setVisibleLayerRasters(
                layersBelowCurrent = emptyList(),
                layersAboveCurrent = emptyList(),
                showCurrentLayer = false
            )
            drawingView.setCurrentLayerRaster(null, commitPendingSelection = false)
            drawingView.setCurrentLayerOpacity(1f)
            drawingView.setLayerLocked(true)
            return@LaunchedEffect
        }

        drawingView.setPlaybackCompositeBitmap(null)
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
            drawingView.setCurrentLayerRaster(null, commitPendingSelection = false)
            drawingView.setCurrentLayerOpacity(1f)
        } else {
            drawingView.setCurrentLayerRaster(composite.currentLayerRaster, commitPendingSelection = false)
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
        val previousReferences = viewModel.getOnionSkinPreviousFrameReferences()
        val nextReferences = viewModel.getOnionSkinNextFrameReferences()
        val previousRequests = previousReferences.map { reference ->
            OnionSkinMaskRequest(
                frameIndex = reference.frameIndex,
                frameSignature = viewModel.getSceneFrameVisualSignature(reference.frameIndex)
            )
        }
        val nextRequests = nextReferences.map { reference ->
            OnionSkinMaskRequest(
                frameIndex = reference.frameIndex,
                frameSignature = viewModel.getSceneFrameVisualSignature(reference.frameIndex)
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
            frameRequests = buildOnionSkinPrefetchRequests(previousRequests, nextRequests)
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
        val previousReferences = viewModel.getOnionSkinPreviousFrameReferences()
        val nextReferences = viewModel.getOnionSkinNextFrameReferences()
        drawingView.setOnionSkinStyle(
            enabled = viewModel.onionSkinSettings.enabled,
            previousOpacities = previousReferences.map { it.opacity },
            nextOpacities = nextReferences.map { it.opacity },
            previousColor = viewModel.onionSkinSettings.previousColor,
            nextColor = viewModel.onionSkinSettings.nextColor
        )
    }

    LaunchedEffect(
        viewModel.brushSettings.effectiveBrushTipReference(),
        viewModel.brushSettings.effectivePaperTextureReference()
    ) {
        val tipReference = viewModel.brushSettings.effectiveBrushTipReference()
        val paperReference = viewModel.brushSettings.effectivePaperTextureReference()

        if (tipReference.isNullOrBlank()) {
            brushTextureBitmap = null
        } else {
            val bitmap = withContext(Dispatchers.IO) {
                brushTextureLoader.load(tipReference)
            }
            if (bitmap != null) {
                brushTextureBitmap = bitmap
            } else {
                brushTextureBitmap = null
                if (tipReference == viewModel.brushSettings.customTexturePath) {
                    viewModel.onBrushTextureLoadFailed(tipReference)
                }
            }
        }

        if (paperReference.isNullOrBlank()) {
            brushPaperTextureBitmap = null
        } else {
            brushPaperTextureBitmap = withContext(Dispatchers.IO) {
                brushTextureLoader.load(paperReference)
            }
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
            flow = viewModel.brushSettings.flow,
            hardness = viewModel.brushSettings.hardness,
            textureStrength = viewModel.brushSettings.textureStrength,
            pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
            pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
            stabilization = viewModel.brushSettings.stabilization,
            smoothing = viewModel.brushSettings.smoothing,
            brushShape = viewModel.brushSettings.shape,
            spacing = viewModel.brushSettings.spacing,
            engineProfile = viewModel.brushSettings.engineProfile,
            textureBitmap = brushTextureBitmap,
            paperTextureBitmap = brushPaperTextureBitmap,
            textureApplicationMode = viewModel.brushSettings.textureApplicationMode,
            textureBlendMode = viewModel.brushSettings.textureBlendMode,
            tipDensity = viewModel.brushSettings.tipDensity,
            tiltResponseProfile = viewModel.brushSettings.tiltResponseProfile,
            adjustDensityByGap = viewModel.brushSettings.adjustDensityByGap,
            textureDensity = viewModel.brushSettings.textureDensity,
            textureEmphasizeDensity = viewModel.brushSettings.textureEmphasizeDensity,
            textureBrightness = viewModel.brushSettings.textureBrightness,
            textureContrast = viewModel.brushSettings.textureContrast,
            textureScaleRatio = viewModel.brushSettings.textureScaleRatio,
            textureRotationAngle = viewModel.brushSettings.textureRotationAngle,
            strokeIntervalMode = viewModel.brushSettings.strokeIntervalMode,
            fixedStrokeInterval = viewModel.brushSettings.fixedStrokeInterval,
            continuousSpraying = viewModel.brushSettings.continuousSpraying,
            tipAngleMode = viewModel.brushSettings.tipAngleMode,
            tipRepeatMethod = viewModel.brushSettings.tipRepeatMethod
        )
    }

    LaunchedEffect(viewModel.currentTool, viewModel.hasCanvasSelection, viewModel.canvasSelectionTransformMode) {
        val targetMode = if (
            viewModel.currentTool == DrawingTool.TRANSFORM &&
            viewModel.canvasSelectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT &&
            viewModel.hasCanvasSelection &&
            !viewModel.isCurrentBlockClipInstanceEditableOnCanvas()
        ) {
            CanvasSelectionTransformMode.FREE_DEFORM_4_POINT
        } else {
            CanvasSelectionTransformMode.NORMAL
        }
        drawingView.setSelectionTransformMode(targetMode)
    }

    LaunchedEffect(viewModel.canvasSelectionHandleLayout) {
        drawingView.setTransformHandleLayout(viewModel.canvasSelectionHandleLayout)
    }

    LaunchedEffect(viewModel.pendingCanvasSelectionAction?.nonce) {
        val request = viewModel.pendingCanvasSelectionAction ?: return@LaunchedEffect
        when (request.action) {
            CanvasSelectionAction.FREE_DEFORM -> {
                if (
                    viewModel.currentTool == DrawingTool.TRANSFORM &&
                    viewModel.hasCanvasSelection &&
                    !viewModel.isCurrentBlockClipInstanceEditableOnCanvas()
                ) {
                    drawingView.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
                }
            }
            CanvasSelectionAction.COMMIT -> {
                drawingView.stampSelection()
            }
            CanvasSelectionAction.ROTATE_CCW_90 -> {
                drawingView.rotateSelectionBy(-90f)
            }
            CanvasSelectionAction.ROTATE_CW_90 -> {
                drawingView.rotateSelectionBy(90f)
            }
            CanvasSelectionAction.FLIP_HORIZONTAL -> {
                drawingView.flipSelection(horizontal = true)
            }
            CanvasSelectionAction.FLIP_VERTICAL -> {
                drawingView.flipSelection(horizontal = false)
            }
            CanvasSelectionAction.COPY -> {
                viewModel.updateCanvasSelectionClipboard(drawingView.copySelectionSnapshot())
            }
            CanvasSelectionAction.PASTE -> {
                val clipboard = viewModel.peekCanvasSelectionClipboard()
                if (clipboard != null && drawingView.pasteSelectionSnapshot(clipboard)) {
                    viewModel.setCanvasSelectionActive(true)
                }
            }
            CanvasSelectionAction.CANCEL -> {
                drawingView.setSelectionTransformMode(CanvasSelectionTransformMode.NORMAL)
                viewModel.exitCanvasFreeDeformMode()
                viewModel.selectTool(DrawingTool.LASSO)
            }
        }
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
                drawingView.setCurrentLayerRaster(restored.raster, commitPendingSelection = false)
            }
        }
        drawingView.onRedoRequested = {
            val restored = viewModel.redo()
            if (restored != null) {
                drawingView.setCurrentLayerRaster(restored.raster, commitPendingSelection = false)
            }
        }
        drawingView.onSelectionStateChanged = { active ->
            if (!active) {
                lastExternalClipSelectionLoadKey = null
            }
            viewModel.setCanvasSelectionActive(active)
        }
        drawingView.onExternalSelectionCommitted = { corners ->
            viewModel.commitCurrentClipInstanceTransform(corners)
        }
        drawingView.onCanvasTapOutsideSelection = { workspaceX, workspaceY ->
            viewModel.selectClipBlockByCanvasTap(workspaceX, workspaceY)
        }
        onDispose {
            strokeLayerId = null
            drawingView.onDrawingFinished = null
            drawingView.onStrokeStarting = null
            drawingView.onUndoRequested = null
            drawingView.onRedoRequested = null
            drawingView.onSelectionStateChanged = null
            drawingView.onExternalSelectionCommitted = null
            drawingView.onCanvasTapOutsideSelection = null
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

        if (
            viewModel.currentTool == DrawingTool.TRANSFORM &&
            viewModel.isCanvasSelectionPanelVisible &&
            !viewModel.isCurrentBlockClipInstanceEditableOnCanvas()
        ) {
            TransformHud(
                hasSelection = viewModel.hasCanvasSelection,
                isPasteEnabled = viewModel.canPasteCanvasSelection,
                selectedHandleLayout = viewModel.canvasSelectionHandleLayout,
                onSelectFourHandles = { viewModel.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.FOUR) },
                onSelectEightHandles = { viewModel.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.EIGHT) },
                onRotateCcw = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CCW_90) },
                onRotateCw = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CW_90) },
                onFlipHorizontal = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.FLIP_HORIZONTAL) },
                onFlipVertical = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.FLIP_VERTICAL) },
                onCopy = viewModel::copyCanvasSelection,
                onPaste = viewModel::requestPasteCanvasSelection,
                onCancel = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.CANCEL) }
            )
        }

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

@Composable
private fun BoxScope.TransformHud(
    hasSelection: Boolean,
    isPasteEnabled: Boolean,
    selectedHandleLayout: CanvasSelectionHandleLayout,
    onSelectFourHandles: () -> Unit,
    onSelectEightHandles: () -> Unit,
    onRotateCcw: () -> Unit,
    onRotateCw: () -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 12.dp, top = 12.dp)
            .testTag(UiTestTags.TRANSFORM_HUD)
            .semantics { contentDescription = "Transform HUD" }
            .clip(RoundedCornerShape(14.dp))
            .background(DarkBackground.copy(alpha = 0.95f))
            .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(14.dp))
            .clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            ) {},
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (!hasSelection) {
            Text(
                text = "Haz una selección con Lazo",
                color = TextSecondary,
                fontSize = 11.sp,
                modifier = Modifier.padding(start = 12.dp, top = 10.dp, end = 12.dp)
            )
        }
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TransformHandleLayoutChip(
                label = "4",
                icon = "\u2196\u2198",
                testTag = UiTestTags.TRANSFORM_HUD_HANDLES_FOUR,
                selected = selectedHandleLayout == CanvasSelectionHandleLayout.FOUR,
                onClick = onSelectFourHandles
            )
            TransformHandleLayoutChip(
                label = "8",
                icon = "\u2194 \u2195",
                testTag = UiTestTags.TRANSFORM_HUD_HANDLES_EIGHT,
                selected = selectedHandleLayout == CanvasSelectionHandleLayout.EIGHT,
                onClick = onSelectEightHandles
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (hasSelection) 10.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CanvasSelectionActionChip(
                label = "Girar -90",
                icon = "↺",
                testTag = UiTestTags.TRANSFORM_HUD_ROTATE_CCW,
                enabled = hasSelection,
                onClick = onRotateCcw
            )
            CanvasSelectionActionChip(
                label = "Girar +90",
                icon = "↻",
                testTag = UiTestTags.TRANSFORM_HUD_ROTATE_CW,
                enabled = hasSelection,
                onClick = onRotateCw
            )
            CanvasSelectionActionChip(
                label = "Voltear H",
                icon = "⇋",
                testTag = UiTestTags.TRANSFORM_HUD_FLIP_HORIZONTAL,
                enabled = hasSelection,
                onClick = onFlipHorizontal
            )
        }
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CanvasSelectionActionChip(
                label = "Voltear V",
                icon = "⇅",
                testTag = UiTestTags.TRANSFORM_HUD_FLIP_VERTICAL,
                enabled = hasSelection,
                onClick = onFlipVertical
            )
            CanvasSelectionActionChip(
                label = "Copiar",
                icon = "⧉",
                testTag = UiTestTags.TRANSFORM_HUD_COPY,
                enabled = hasSelection,
                onClick = onCopy
            )
            CanvasSelectionActionChip(
                label = "Pegar",
                icon = "⎘",
                testTag = UiTestTags.TRANSFORM_HUD_PASTE,
                enabled = isPasteEnabled,
                onClick = onPaste
            )
            CanvasSelectionActionChip(
                label = "Volver",
                icon = "✕",
                testTag = UiTestTags.TRANSFORM_HUD_CANCEL,
                enabled = true,
                onClick = onCancel
            )
        }
    }
}

@Composable
private fun TransformHandleLayoutChip(
    label: String,
    icon: String,
    testTag: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) DarkSurfaceVariant else DarkSurface.copy(alpha = 0.75f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) TextPrimary else DarkSurfaceVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .testTag(testTag)
            .semantics { contentDescription = "Transform handles $label" }
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = icon,
            color = if (selected) TextPrimary else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            color = if (selected) TextPrimary else TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CanvasSelectionActionChip(
    label: String,
    icon: String,
    testTag: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) DarkSurface else DarkSurface.copy(alpha = 0.55f))
            .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(10.dp))
            .testTag(testTag)
            .semantics {
                contentDescription = label
                if (!enabled) disabled()
            }
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = icon,
            color = if (enabled) TextPrimary else TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = label,
            color = if (enabled) TextPrimary else TextSecondary,
            fontSize = 11.sp
        )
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
    previousRequests: List<OnionSkinMaskRequest>,
    nextRequests: List<OnionSkinMaskRequest>
): List<OnionSkinMaskRequest> =
    (previousRequests + nextRequests)
        .distinctBy { it.frameSignature.cacheToken }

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
