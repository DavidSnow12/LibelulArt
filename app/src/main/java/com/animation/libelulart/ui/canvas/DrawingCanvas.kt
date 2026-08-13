package com.animation.libelulart.ui.canvas

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.animation.libelulart.model.SelectionNumericTransform
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.LassoShape
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.LayerFilter
import com.animation.libelulart.model.ReferenceDisplayMode
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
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
import java.io.File
import kotlin.math.roundToInt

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
    var referenceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var lastRasterContextKey by remember { mutableStateOf<String?>(null) }
    // U-12: radial quick menu (two-finger hold or toolbar).
    var quickRadialVisible by remember { mutableStateOf(false) }
    var quickRadialCenter by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // D-23: live numeric readout for Transform HUD
    var selectionNumeric by remember { mutableStateOf<SelectionNumericTransform?>(null) }
    val density = LocalDensity.current
    val isDebugBuild = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0

    fun refreshSelectionNumeric() {
        selectionNumeric = drawingView.getSelectionNumericTransform()
    }

    // Toolbar / external open: center of the canvas when no finger position.
    LaunchedEffect(viewModel.quickRadialMenuRequestToken) {
        if (viewModel.quickRadialMenuRequestToken == 0) return@LaunchedEffect
        // Wait one frame so AndroidView has a non-zero size after first open.
        kotlinx.coroutines.delay(16)
        val w = drawingView.width.coerceAtLeast(1)
        val h = drawingView.height.coerceAtLeast(1)
        quickRadialCenter = androidx.compose.ui.geometry.Offset(w * 0.5f, h * 0.45f)
        quickRadialVisible = true
    }

    DisposableEffect(Unit) {
        drawingView.onColorPicked = { color ->
            viewModel.setBrushColor(color)
        }
        drawingView.onEyedropperActivated = {
            viewModel.eyedropperActive(true)
        }
        drawingView.onEyedropperFinished = {
            viewModel.eyedropperActive(false)
        }
        drawingView.onQuickMenuRequested = { x, y ->
            quickRadialCenter = androidx.compose.ui.geometry.Offset(x, y)
            quickRadialVisible = true
        }
        drawingView.onVectorStrokeCompleted = { stroke ->
            viewModel.onVectorStrokeCompleted(stroke)
        }
        onDispose {
            drawingView.onColorPicked = null
            drawingView.onEyedropperActivated = null
            drawingView.onEyedropperFinished = null
            drawingView.onQuickMenuRequested = null
            drawingView.onVectorStrokeCompleted = null
            drawingView.setOnionSkinMasks(emptyList(), emptyList())
            drawingView.setReferenceOverlay(null, enabled = false, opacity = 0f, onTop = false, canvasMode = false)
            drawingView.onReferenceCanvasTransformChanged = null
            val previousReference = referenceBitmap
            referenceBitmap = null
            recycleReferenceLater(drawingView, previousReference)
            releaseOnionSkinMaskBundle(onionMaskLeaseHolder.bundle)
            onionMaskLeaseHolder.bundle = OnionSkinMaskBundle()
            OnionSkinMaskCache.clear()
        }
    }

    LaunchedEffect(viewModel.isEyedropperActive, viewModel.eyedropperSampleSize) {
        drawingView.isEyedropperActive = viewModel.isEyedropperActive
        drawingView.setEyedropperSampleSize(viewModel.eyedropperSampleSize)
    }

    // U-11: decode tracing reference only when path/canvas size change.
    LaunchedEffect(
        viewModel.referenceImagePath,
        viewModel.canvasWidth,
        viewModel.canvasHeight
    ) {
        val path = viewModel.referenceImagePath
        if (path.isNullOrBlank()) {
            drawingView.setReferenceOverlay(
                bitmap = null,
                enabled = false,
                opacity = viewModel.referenceImageOpacity,
                onTop = viewModel.referenceImageOnTop,
                canvasMode = false
            )
            val previous = referenceBitmap
            referenceBitmap = null
            recycleReferenceLater(drawingView, previous)
            return@LaunchedEffect
        }
        val decoded = withContext(Dispatchers.IO) {
            decodeReferenceBitmap(
                path = path,
                maxWidth = (viewModel.canvasWidth * 2).coerceAtLeast(512),
                maxHeight = (viewModel.canvasHeight * 2).coerceAtLeast(512)
            )
        }
        val previous = referenceBitmap
        referenceBitmap = decoded
        recycleReferenceLater(drawingView, previous, keepIf = decoded)
    }

    // U-11: push reference state to DrawingView (canvas mode) + floating window (compose).
    LaunchedEffect(
        viewModel.referenceImageEnabled,
        viewModel.referenceImageOpacity,
        viewModel.referenceImageOnTop,
        viewModel.referenceDisplayMode,
        viewModel.referenceLayerSelected,
        viewModel.referenceCanvasOffsetX,
        viewModel.referenceCanvasOffsetY,
        viewModel.referenceCanvasScale,
        referenceBitmap
    ) {
        val canvasMode = viewModel.referenceDisplayMode == ReferenceDisplayMode.CANVAS
        val showOnCanvas = viewModel.referenceImageEnabled &&
            canvasMode &&
            referenceBitmap != null
        drawingView.setReferenceOverlay(
            bitmap = referenceBitmap,
            enabled = showOnCanvas,
            opacity = viewModel.referenceImageOpacity,
            onTop = viewModel.referenceImageOnTop,
            canvasMode = canvasMode,
            canvasOffsetX = viewModel.referenceCanvasOffsetX,
            canvasOffsetY = viewModel.referenceCanvasOffsetY,
            canvasScale = viewModel.referenceCanvasScale,
            interactive = viewModel.referenceLayerSelected && canvasMode
        )
        drawingView.onReferenceCanvasTransformChanged = { ox, oy, scale ->
            viewModel.updateReferenceCanvasTransform(ox, oy, scale)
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
        val contextKey = "${viewModel.currentFrameIndex}:${viewModel.currentBlockId}:${viewModel.currentLayerIndex}"
        if (lastRasterContextKey != null &&
            lastRasterContextKey != contextKey &&
            (viewModel.currentTool == DrawingTool.LASSO || viewModel.currentTool == DrawingTool.TRANSFORM)
        ) {
            drawingView.stampSelection()
        }
        lastRasterContextKey = contextKey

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

    // D-22: undo last stamp then re-rasterize vector stroke with edits.
    LaunchedEffect(viewModel.vectorReplayNonce) {
        if (viewModel.vectorReplayNonce == 0) return@LaunchedEffect
        val stroke = viewModel.lastVectorStroke ?: return@LaunchedEffect
        val restored = viewModel.undo()
        if (restored != null) {
            drawingView.setCurrentLayerRaster(restored.raster, commitPendingSelection = false)
        }
        viewModel.pushUndoSnapshot()
        drawingView.replayVectorStroke(stroke)
        viewModel.commitCurrentLayerRasterChange()
    }

    // Keep selection alive while switching between Lazo and Transform.
    LaunchedEffect(viewModel.currentTool) {
        if (viewModel.currentTool != DrawingTool.LASSO && viewModel.currentTool != DrawingTool.TRANSFORM) {
            drawingView.stampSelection()
        }
    }

    // Before editing text, quietly stamp a pure-position float so the editor
    // sees the current placement. Skip crisp re-bake here — that would clear
    // the selection mid-dialog and cause the window to flicker.
    LaunchedEffect(viewModel.showTextLayerDialog) {
        if (viewModel.showTextLayerDialog) {
            if (drawingView.hasActiveSelection()) {
                drawingView.stampSelection(forceTextCrispRebake = false)
                viewModel.commitCurrentLayerRasterChange()
            }
        }
    }

    // After baking / selecting a text layer, float its pixels into the
    // selection so the user can drag / scale. Never re-lift if already floating
    // (that cleared the selection and jumped the text left).
    LaunchedEffect(viewModel.textSelectionLiftNonce) {
        if (viewModel.textSelectionLiftNonce == 0) return@LaunchedEffect
        val layer = viewModel.getCurrentLayer()
        if (layer?.textContent == null) return@LaunchedEffect
        // Already floating this text — keep matrix/position intact.
        if (drawingView.isTextSelectionMode && drawingView.hasActiveSelection()) {
            viewModel.setCanvasSelectionActive(true)
            refreshSelectionNumeric()
            return@LaunchedEffect
        }
        // Wait a frame so Compose has pushed the baked raster to DrawingView.
        kotlinx.coroutines.delay(16)
        val raster = layer.raster
        if (raster != null) {
            // Stamp any non-text float first; never discard without stamp.
            drawingView.setCurrentLayerRaster(raster, commitPendingSelection = true)
        }
        drawingView.isTextSelectionMode = true
        val lifted = drawingView.liftOpaqueContentToSelection()
        if (lifted) {
            drawingView.liftedLayerId = layer.id
            viewModel.setCanvasSelectionActive(true)
            if (viewModel.currentTool != DrawingTool.TRANSFORM &&
                viewModel.currentTool != DrawingTool.LASSO
            ) {
                // Avoid selectTool path that might re-bump lift nonce.
                drawingView.isTextSelectionMode = true
            }
            refreshSelectionNumeric()
        } else {
            drawingView.isTextSelectionMode = false
        }
    }

    // Sync visible layers + current frame when timeline/layer visibility changes.
    // Fase 9 + Dreams Camera Perform: framing overlay + stage gestures.
    LaunchedEffect(viewModel.isCameraPerformMode, viewModel.isCameraDimOutsideEnabled) {
        drawingView.isCameraPerformMode = viewModel.isCameraPerformMode
        drawingView.cameraDimOutsideEnabled = viewModel.isCameraDimOutsideEnabled
        if (viewModel.isCameraPerformMode) {
            // Live preview is applied synchronously inside DrawingView
            // (applyCameraPerformDeltaLocal) so the finger has no Compose lag;
            // this callback only keeps ViewModel/keyframe state in sync.
            drawingView.onCameraPerformDelta = { dPanX, dPanY, zoomFactor, dRot ->
                viewModel.applyLiveCameraDelta(
                    dPanX = dPanX,
                    dPanY = dPanY,
                    zoomFactor = zoomFactor,
                    dRotationDeg = dRot
                )
            }
            drawingView.onCameraPerformCommit = {
                viewModel.commitLiveCameraToKeyframe()
            }
            drawingView.onCameraPerformGestureActive = { active ->
                viewModel.notifyCameraPerformGestureActive(active)
            }
        } else {
            drawingView.onCameraPerformDelta = null
            drawingView.onCameraPerformCommit = null
            drawingView.onCameraPerformGestureActive = null
        }
    }

    // Playhead / keyframe → camera silhouette. Skip while a Perform gesture
    // owns the live preview matrix inside DrawingView.
    val playheadSlot = viewModel.getEffectivePlayheadSlot()
    LaunchedEffect(
        viewModel.currentFrameIndex,
        playheadSlot,
        viewModel.timelineVersion,
        viewModel.contentVersion,
        viewModel.isCameraPerformMode,
        viewModel.isCameraPerformGestureActive,
        viewModel.liveCameraSample,
        viewModel.timelineScrubSession,
        viewModel.onionSkinSettings.showCameraSilhouette,
        viewModel.isCameraDimOutsideEnabled
    ) {
        val silhouetteOn = viewModel.onionSkinSettings.showCameraSilhouette
        val dimOn = silhouetteOn && viewModel.isCameraDimOutsideEnabled
        drawingView.cameraShowPerformChrome = viewModel.isCameraPerformMode
        drawingView.cameraDimOutsideEnabled = dimOn

        if (viewModel.isCameraPerformMode && viewModel.isCameraPerformGestureActive) {
            // Live gesture already drives setCameraPreview via DrawingView.
            return@LaunchedEffect
        }
        val sample = viewModel.sampleCameraAtCurrentFrame()
        val hasKeys = viewModel.getCameraKeyframesForCurrentScene().isNotEmpty()
        // Show silhouette whenever keys exist (scrub/play) or while performing.
        // Silhouette toggle hides dim; perform still keeps thin edge/grips.
        val showOverlay = viewModel.isCameraPerformMode || (silhouetteOn && hasKeys)
        drawingView.setCameraPreview(
            enabled = showOverlay,
            panX = sample.panX,
            panY = sample.panY,
            zoom = sample.zoom,
            rotationDeg = sample.rotationDeg
        )
    }

    LaunchedEffect(viewModel.currentFrameIndex, viewModel.currentBlockId) {
        viewModel.onCanvasFrameContextChanged()
    }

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
        val currentLayer = viewModel.getCurrentLayer()
        val isTextLayer = currentLayer?.textContent != null
        drawingView.textLayerPaintLocked = isTextLayer
        drawingView.setLayerLocked(
            (viewModel.getCurrentLayer()?.isLocked == true) ||
                (viewModel.getCurrentLayer()?.isGroupFolder == true) ||
                (viewModel.getCurrentLayer()?.isVisible == false) ||
                (currentBlock == null)
        )
        drawingView.setLayerAlphaLocked(viewModel.getCurrentLayer()?.isAlphaLocked == true)
        // Text layers stay in transform with stretch handles (re-bake on release).
        if (isTextLayer && !viewModel.showTextLayerDialog) {
            drawingView.setSelectionTransformMode(CanvasSelectionTransformMode.NORMAL)
            drawingView.setTransformHandleLayout(CanvasSelectionHandleLayout.EIGHT)
            if (viewModel.currentTool != DrawingTool.TRANSFORM &&
                viewModel.currentTool != DrawingTool.LASSO
            ) {
                viewModel.selectTool(DrawingTool.TRANSFORM)
            }
        }

        if (currentBlock == null) {
            drawingView.setVisibleLayerRasters(
                layersBelowCurrent = emptyList(),
                layersAboveCurrent = emptyList(),
                showCurrentLayer = false
            )
            drawingView.setCurrentLayerRaster(null, commitPendingSelection = false)
            drawingView.setCurrentLayerOpacity(1f)
            drawingView.setCurrentLayerBlendMode(LayerBlendMode.NORMAL)
            drawingView.setCurrentLayerFilter(LayerFilter.NONE)
        } else {
            // Keep floating text only while it still belongs to this layer.
            val keepTextFloat = isTextLayer &&
                drawingView.isTextSelectionMode &&
                drawingView.hasActiveSelection() &&
                drawingView.liftedLayerId == currentLayer?.id
            if (!keepTextFloat) {
                drawingView.setCurrentLayerRaster(
                    composite.currentLayerRaster,
                    commitPendingSelection = drawingView.hasActiveSelection()
                )
            }
            drawingView.setCurrentLayerOpacity(composite.currentLayerOpacity)
            drawingView.setCurrentLayerBlendMode(viewModel.getCurrentLayer()?.blendMode ?: LayerBlendMode.NORMAL)
            drawingView.setCurrentLayerFilter(
                composite.currentLayerFilter.takeIf { it.isActive }
                    ?: viewModel.getCurrentLayer()?.filter
                    ?: LayerFilter.NONE
            )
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
            nextColor = viewModel.onionSkinSettings.nextColor,
            alwaysOnTop = viewModel.onionSkinSettings.alwaysOnTop,
            colorMatchLine = viewModel.onionSkinSettings.colorMatchLine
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
        viewModel.brushSettings.pressureCurveX,
        viewModel.brushSettings.pressureCurveY,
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
            textureBitmap = brushTextureBitmap,
            pressureCurveX = viewModel.brushSettings.pressureCurveX,
            pressureCurveY = viewModel.brushSettings.pressureCurveY,
            sizeCurveX = viewModel.brushSettings.sizeCurveX,
            sizeCurveY = viewModel.brushSettings.sizeCurveY,
            opacityCurveX = viewModel.brushSettings.opacityCurveX,
            opacityCurveY = viewModel.brushSettings.opacityCurveY,
            flowCurveX = viewModel.brushSettings.flowCurveX,
            flowCurveY = viewModel.brushSettings.flowCurveY,
            scatterCurveX = viewModel.brushSettings.scatterCurveX,
            scatterCurveY = viewModel.brushSettings.scatterCurveY,
            rotationCurveX = viewModel.brushSettings.rotationCurveX,
            rotationCurveY = viewModel.brushSettings.rotationCurveY,
            velocitySizeAmount = viewModel.brushSettings.velocitySizeAmount,
            tiltSizeAmount = viewModel.brushSettings.tiltSizeAmount,
            scatterAmount = viewModel.brushSettings.scatterAmount,
            sizeJitter = viewModel.brushSettings.sizeJitter,
            rotationJitter = viewModel.brushSettings.rotationJitter,
            stampCount = viewModel.brushSettings.stampCount,
            hueJitter = viewModel.brushSettings.hueJitter,
            satJitter = viewModel.brushSettings.satJitter,
            lumJitter = viewModel.brushSettings.lumJitter,
            dualBrushAmount = viewModel.brushSettings.dualBrushAmount,
            wetEdge = viewModel.brushSettings.wetEdge,
            bezierPenMode = viewModel.brushSettings.bezierPenMode,
            pathSmoothAmount = viewModel.brushSettings.pathSmoothAmount,
            strokeBlendMode = viewModel.brushSettings.strokeBlendMode,
            smudgeStrength = viewModel.brushSettings.smudgeStrength,
            // Sprint1 D-2/D-3/D-5/D-7: forward fill/lasso/eraser knobs.
            fillTolerance = viewModel.brushSettings.fillTolerance,
            fillSampleMerged = viewModel.brushSettings.fillSampleMerged,
            fillEightConnected = viewModel.brushSettings.fillEightConnected,
            eraserHardness = viewModel.brushSettings.eraserHardness,
            lassoShape = viewModel.brushSettings.lassoShape,
            selectionCombineMode = viewModel.brushSettings.selectionCombineMode,
            fillStyle = viewModel.brushSettings.fillStyle,
            gradientColorEnd = viewModel.brushSettings.gradientColorEnd
        )
    }

    LaunchedEffect(viewModel.currentTool, viewModel.hasCanvasSelection, viewModel.canvasSelectionTransformMode) {
        // Text uses axis-aligned stretch + crisp re-bake, not free-deform mesh.
        val isText = viewModel.isCurrentLayerText()
        val targetMode = if (
            !isText &&
            viewModel.currentTool == DrawingTool.TRANSFORM &&
            viewModel.canvasSelectionTransformMode == CanvasSelectionTransformMode.FREE_DEFORM_4_POINT &&
            viewModel.hasCanvasSelection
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
                // Text must stay uniformly scalable (re-bake); skip free deform.
                if (!viewModel.isCurrentLayerText() &&
                    viewModel.currentTool == DrawingTool.TRANSFORM &&
                    viewModel.hasCanvasSelection
                ) {
                    drawingView.setSelectionTransformMode(CanvasSelectionTransformMode.FREE_DEFORM_4_POINT)
                }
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
            viewModel.setCanvasSelectionActive(active)
            if (!active) {
                drawingView.isTextSelectionMode = false
            }
            refreshSelectionNumeric()
        }
        drawingView.onSelectionBoundsChanged = {
            refreshSelectionNumeric()
        }
        drawingView.onTextEditRequested = {
            // Dialog open stamps a quiet position-only float, then shows editor.
            viewModel.openTextLayerDialog()
        }
        drawingView.onTextSelectionCommitted = { cx, cy, scaleXPercent, scaleYPercent, rotationDeg ->
            viewModel.commitTextSelectionTransform(
                centerX = cx,
                centerY = cy,
                scaleXPercent = scaleXPercent,
                scaleYPercent = scaleYPercent,
                rotationDeg = rotationDeg
            )
        }
        onDispose {
            strokeLayerId = null
            drawingView.onDrawingFinished = null
            drawingView.onStrokeStarting = null
            drawingView.onTextEditRequested = null
            drawingView.onTextSelectionCommitted = null
            drawingView.isTextSelectionMode = false
            drawingView.onUndoRequested = null
            drawingView.onRedoRequested = null
            drawingView.onSelectionStateChanged = null
            drawingView.onSelectionBoundsChanged = null
        }
    }

    LaunchedEffect(viewModel.hasCanvasSelection, viewModel.currentTool) {
        refreshSelectionNumeric()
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

        if (viewModel.currentTool == DrawingTool.TRANSFORM && viewModel.isCanvasSelectionPanelVisible) {
            TransformHud(
                hasSelection = viewModel.hasCanvasSelection,
                isPasteEnabled = viewModel.canPasteCanvasSelection,
                selectedHandleLayout = viewModel.canvasSelectionHandleLayout,
                numeric = selectionNumeric,
                onSelectFourHandles = { viewModel.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.FOUR) },
                onSelectEightHandles = { viewModel.updateCanvasSelectionHandleLayout(CanvasSelectionHandleLayout.EIGHT) },
                onRotateCcw = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CCW_90) },
                onRotateCw = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.ROTATE_CW_90) },
                onFlipHorizontal = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.FLIP_HORIZONTAL) },
                onFlipVertical = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.FLIP_VERTICAL) },
                onCopy = viewModel::copyCanvasSelection,
                onPaste = viewModel::requestPasteCanvasSelection,
                onCancel = { viewModel.requestCanvasSelectionAction(CanvasSelectionAction.CANCEL) },
                onNudgeX = { dx ->
                    drawingView.translateSelectionBy(dx, 0f)
                    refreshSelectionNumeric()
                },
                onNudgeY = { dy ->
                    drawingView.translateSelectionBy(0f, dy)
                    refreshSelectionNumeric()
                },
                onNudgeRotation = { deg ->
                    drawingView.rotateSelectionBy(deg)
                    refreshSelectionNumeric()
                },
                onNudgeScalePercent = { delta ->
                    val current = drawingView.getSelectionNumericTransform()?.scalePercent ?: 100f
                    drawingView.setSelectionScalePercent(current + delta)
                    refreshSelectionNumeric()
                },
                onApplyX = { x ->
                    val cur = drawingView.getSelectionNumericTransform() ?: return@TransformHud
                    drawingView.setSelectionTopLeft(x, cur.y)
                    refreshSelectionNumeric()
                },
                onApplyY = { y ->
                    val cur = drawingView.getSelectionNumericTransform() ?: return@TransformHud
                    drawingView.setSelectionTopLeft(cur.x, y)
                    refreshSelectionNumeric()
                },
                onApplyRotation = { deg ->
                    drawingView.setSelectionRotationDeg(deg)
                    refreshSelectionNumeric()
                },
                onApplyScalePercent = { pct ->
                    drawingView.setSelectionScalePercent(pct)
                    refreshSelectionNumeric()
                },
                onExpandMask = { px ->
                    drawingView.expandSelectionMask(px)
                    refreshSelectionNumeric()
                },
                onContractMask = { px ->
                    drawingView.contractSelectionMask(px)
                    refreshSelectionNumeric()
                },
                onFitSelection = {
                    drawingView.fitSelectionInView()
                    refreshSelectionNumeric()
                },
                onResetViewport = {
                    drawingView.positionCanvasAtHome()
                    refreshSelectionNumeric()
                }
            )
        }

        if (quickRadialVisible) {
            QuickRadialMenu(
                centerPx = quickRadialCenter,
                currentTool = viewModel.currentTool,
                onSelect = { action ->
                    quickRadialVisible = false
                    when (action) {
                        QuickRadialAction.PEN,
                        QuickRadialAction.BRUSH,
                        QuickRadialAction.ERASER,
                        QuickRadialAction.SMUDGE,
                        QuickRadialAction.FILL,
                        QuickRadialAction.LASSO -> {
                            action.toDrawingToolOrNull()?.let { viewModel.selectTool(it) }
                            viewModel.eyedropperActive(false)
                        }
                        QuickRadialAction.EYEDROPPER -> {
                            viewModel.eyedropperActive(true)
                        }
                        QuickRadialAction.UNDO -> {
                            val restored = viewModel.undo()
                            if (restored != null) {
                                drawingView.setCurrentLayerRaster(
                                    restored.raster,
                                    commitPendingSelection = false
                                )
                            }
                        }
                        QuickRadialAction.REDO -> {
                            val restored = viewModel.redo()
                            if (restored != null) {
                                drawingView.setCurrentLayerRaster(
                                    restored.raster,
                                    commitPendingSelection = false
                                )
                            }
                        }
                    }
                },
                onDismiss = { quickRadialVisible = false }
            )
        }

        // U-11: floating reference window (pan/zoom/resize) — not drawn into export.
        val refBmp = referenceBitmap
        if (viewModel.referenceImageEnabled &&
            viewModel.referenceDisplayMode == ReferenceDisplayMode.FLOATING &&
            refBmp != null &&
            !refBmp.isRecycled
        ) {
            ReferenceFloatingWindow(
                bitmap = refBmp,
                opacity = viewModel.referenceImageOpacity,
                leftFrac = viewModel.referenceFloatLeftFrac,
                topFrac = viewModel.referenceFloatTopFrac,
                widthFrac = viewModel.referenceFloatWidthFrac,
                heightFrac = viewModel.referenceFloatHeightFrac,
                zoom = viewModel.referenceFloatZoom,
                panX = viewModel.referenceFloatPanX,
                panY = viewModel.referenceFloatPanY,
                onLayoutChange = { l, t, w, h ->
                    viewModel.updateReferenceFloatLayout(l, t, w, h)
                },
                onContentChange = { z, px, py ->
                    viewModel.updateReferenceFloatContent(z, px, py)
                },
                onClose = { viewModel.updateReferenceImageEnabled(false) }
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
                if (mismatch) append("  \u26A0 mismatch")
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
    numeric: SelectionNumericTransform?,
    onSelectFourHandles: () -> Unit,
    onSelectEightHandles: () -> Unit,
    onRotateCcw: () -> Unit,
    onRotateCw: () -> Unit,
    onFlipHorizontal: () -> Unit,
    onFlipVertical: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onCancel: () -> Unit,
    onNudgeX: (Float) -> Unit,
    onNudgeY: (Float) -> Unit,
    onNudgeRotation: (Float) -> Unit,
    onNudgeScalePercent: (Float) -> Unit,
    onApplyX: (Float) -> Unit,
    onApplyY: (Float) -> Unit,
    onApplyRotation: (Float) -> Unit,
    onApplyScalePercent: (Float) -> Unit,
    onExpandMask: (Int) -> Unit,
    onContractMask: (Int) -> Unit,
    onFitSelection: () -> Unit,
    onResetViewport: () -> Unit
) {
    Column(
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(start = 12.dp, top = 12.dp)
            .width(288.dp)
            .testTag(UiTestTags.TRANSFORM_HUD)
            .semantics { contentDescription = "Transform HUD" }
            .clip(RoundedCornerShape(14.dp))
            .background(DarkBackground.copy(alpha = 0.95f))
            .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(14.dp))
            .clickable(
                indication = null,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
            ) {}
            .verticalScroll(rememberScrollState()),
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
            modifier = Modifier.padding(horizontal = 10.dp, vertical = if (hasSelection) 6.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CanvasSelectionActionChip(
                label = "Girar -90",
                icon = "\u21BA",
                testTag = UiTestTags.TRANSFORM_HUD_ROTATE_CCW,
                enabled = hasSelection,
                onClick = onRotateCcw
            )
            CanvasSelectionActionChip(
                label = "Girar +90",
                icon = "\u21BB",
                testTag = UiTestTags.TRANSFORM_HUD_ROTATE_CW,
                enabled = hasSelection,
                onClick = onRotateCw
            )
            CanvasSelectionActionChip(
                label = "Voltear H",
                icon = "\u21C4",
                testTag = UiTestTags.TRANSFORM_HUD_FLIP_HORIZONTAL,
                enabled = hasSelection,
                onClick = onFlipHorizontal
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CanvasSelectionActionChip(
                label = "Voltear V",
                icon = "\u21C5",
                testTag = UiTestTags.TRANSFORM_HUD_FLIP_VERTICAL,
                enabled = hasSelection,
                onClick = onFlipVertical
            )
            CanvasSelectionActionChip(
                label = "Copiar",
                icon = "\u2398",
                testTag = UiTestTags.TRANSFORM_HUD_COPY,
                enabled = hasSelection,
                onClick = onCopy
            )
            CanvasSelectionActionChip(
                label = "Pegar",
                icon = "\u2399",
                testTag = UiTestTags.TRANSFORM_HUD_PASTE,
                enabled = isPasteEnabled,
                onClick = onPaste
            )
            CanvasSelectionActionChip(
                label = "Volver",
                icon = "\u2715",
                testTag = UiTestTags.TRANSFORM_HUD_CANCEL,
                enabled = true,
                onClick = onCancel
            )
        }

        if (hasSelection && numeric != null) {
            NumericTransformPanel(
                numeric = numeric,
                onNudgeX = onNudgeX,
                onNudgeY = onNudgeY,
                onNudgeRotation = onNudgeRotation,
                onNudgeScalePercent = onNudgeScalePercent,
                onApplyX = onApplyX,
                onApplyY = onApplyY,
                onApplyRotation = onApplyRotation,
                onApplyScalePercent = onApplyScalePercent,
                onExpandMask = onExpandMask,
                onContractMask = onContractMask,
                onFitSelection = onFitSelection,
                onResetViewport = onResetViewport
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@Composable
private fun NumericTransformPanel(
    numeric: SelectionNumericTransform,
    onNudgeX: (Float) -> Unit,
    onNudgeY: (Float) -> Unit,
    onNudgeRotation: (Float) -> Unit,
    onNudgeScalePercent: (Float) -> Unit,
    onApplyX: (Float) -> Unit,
    onApplyY: (Float) -> Unit,
    onApplyRotation: (Float) -> Unit,
    onApplyScalePercent: (Float) -> Unit,
    onExpandMask: (Int) -> Unit,
    onContractMask: (Int) -> Unit,
    onFitSelection: () -> Unit,
    onResetViewport: () -> Unit
) {
    var xText by remember(numeric.x) { mutableStateOf(numeric.x.roundToInt().toString()) }
    var yText by remember(numeric.y) { mutableStateOf(numeric.y.roundToInt().toString()) }
    var rotText by remember(numeric.rotationDeg) {
        mutableStateOf(numeric.rotationDeg.roundToInt().toString())
    }
    var scaleText by remember(numeric.scalePercent) {
        mutableStateOf(numeric.scalePercent.roundToInt().toString())
    }
    var morphPxText by remember { mutableStateOf("1") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(DarkSurface.copy(alpha = 0.55f))
            .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(10.dp))
            .padding(8.dp)
            .testTag(UiTestTags.TRANSFORM_HUD_NUMERIC),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            "Numérico",
            color = TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            "Tam ${numeric.width.roundToInt()}×${numeric.height.roundToInt()} px",
            color = TextSecondary,
            fontSize = 10.sp
        )
        NumericAxisRow(
            label = "X",
            valueText = xText,
            onValueChange = { xText = it.filter { ch -> ch.isDigit() || ch == '-' } },
            onMinus = { onNudgeX(-1f) },
            onPlus = { onNudgeX(1f) },
            onMinus10 = { onNudgeX(-10f) },
            onPlus10 = { onNudgeX(10f) },
            onApply = { xText.toFloatOrNull()?.let(onApplyX) },
            testTag = UiTestTags.TRANSFORM_HUD_NUMERIC_X
        )
        NumericAxisRow(
            label = "Y",
            valueText = yText,
            onValueChange = { yText = it.filter { ch -> ch.isDigit() || ch == '-' } },
            onMinus = { onNudgeY(-1f) },
            onPlus = { onNudgeY(1f) },
            onMinus10 = { onNudgeY(-10f) },
            onPlus10 = { onNudgeY(10f) },
            onApply = { yText.toFloatOrNull()?.let(onApplyY) },
            testTag = UiTestTags.TRANSFORM_HUD_NUMERIC_Y
        )
        NumericAxisRow(
            label = "°",
            valueText = rotText,
            onValueChange = { rotText = it.filter { ch -> ch.isDigit() || ch == '-' } },
            onMinus = { onNudgeRotation(-1f) },
            onPlus = { onNudgeRotation(1f) },
            onMinus10 = { onNudgeRotation(-15f) },
            onPlus10 = { onNudgeRotation(15f) },
            onApply = { rotText.toFloatOrNull()?.let(onApplyRotation) },
            testTag = UiTestTags.TRANSFORM_HUD_NUMERIC_ROT
        )
        NumericAxisRow(
            label = "%",
            valueText = scaleText,
            onValueChange = { scaleText = it.filter { ch -> ch.isDigit() } },
            onMinus = { onNudgeScalePercent(-1f) },
            onPlus = { onNudgeScalePercent(1f) },
            onMinus10 = { onNudgeScalePercent(-5f) },
            onPlus10 = { onNudgeScalePercent(5f) },
            onApply = { scaleText.toFloatOrNull()?.let(onApplyScalePercent) },
            testTag = UiTestTags.TRANSFORM_HUD_NUMERIC_SCALE
        )

        // Sprint5 D-27: mask expand / contract
        Text(
            "Máscara (px)",
            color = TextSecondary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.TRANSFORM_HUD_MASK_MORPH),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            NudgeChip("−", onClick = {
                val v = (morphPxText.toIntOrNull() ?: 1) - 1
                morphPxText = v.coerceIn(1, 64).toString()
            })
            androidx.compose.foundation.text.BasicTextField(
                value = morphPxText,
                onValueChange = {
                    morphPxText = it.filter { ch -> ch.isDigit() }.ifBlank { "1" }
                },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(DarkBackground)
                    .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium
                )
            )
            NudgeChip("+", onClick = {
                val v = (morphPxText.toIntOrNull() ?: 1) + 1
                morphPxText = v.coerceIn(1, 64).toString()
            })
            NudgeChip("⊖", onClick = {
                onContractMask(morphPxText.toIntOrNull()?.coerceIn(1, 64) ?: 1)
            })
            NudgeChip("⊕", onClick = {
                onExpandMask(morphPxText.toIntOrNull()?.coerceIn(1, 64) ?: 1)
            }, accent = true)
        }
        Text(
            "⊖ contrae · ⊕ expande",
            color = TextSecondary,
            fontSize = 9.sp
        )
        // T-9: fit selection / reset viewport (also clears D-29 rotation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NudgeChip("Ajustar", onClick = onFitSelection, accent = true)
            NudgeChip("Home", onClick = onResetViewport)
        }
        Text(
            "2 dedos: pellizca + gira el lienzo",
            color = TextSecondary,
            fontSize = 9.sp
        )
    }
}

@Composable
private fun NumericAxisRow(
    label: String,
    valueText: String,
    onValueChange: (String) -> Unit,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    onMinus10: () -> Unit,
    onPlus10: () -> Unit,
    onApply: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            label,
            color = AccentPink,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(16.dp)
        )
        NudgeChip("−10", onMinus10)
        NudgeChip("−", onMinus)
        androidx.compose.foundation.text.BasicTextField(
            value = valueText,
            onValueChange = onValueChange,
            singleLine = true,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(6.dp))
                .background(DarkBackground)
                .border(1.dp, DarkSurfaceVariant, RoundedCornerShape(6.dp))
                .padding(horizontal = 6.dp, vertical = 5.dp),
            textStyle = androidx.compose.ui.text.TextStyle(
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )
        )
        NudgeChip("+", onPlus)
        NudgeChip("+10", onPlus10)
        NudgeChip("OK", onApply, accent = true)
    }
}

@Composable
private fun NudgeChip(
    label: String,
    onClick: () -> Unit,
    accent: Boolean = false
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) AccentPink.copy(alpha = 0.25f) else DarkSurfaceVariant.copy(alpha = 0.55f))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (accent) AccentPink else TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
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

/**
 * Recycle a reference bitmap after consumers have dropped it. Immediate
 * recycle races Compose [Image] / [DrawingView.onDraw] still holding the
 * same instance for one frame.
 */
private fun recycleReferenceLater(
    drawingView: DrawingView,
    bitmap: Bitmap?,
    keepIf: Bitmap? = null
) {
    if (bitmap == null || bitmap === keepIf || bitmap.isRecycled) return
    drawingView.post {
        if (!bitmap.isRecycled && bitmap !== keepIf) {
            bitmap.recycle()
        }
    }
}

/** U-11: decode a project reference image, subsampled to fit [maxWidth]×[maxHeight]. */
private fun decodeReferenceBitmap(
    path: String,
    maxWidth: Int,
    maxHeight: Int
): Bitmap? {
    val file = File(path)
    if (!file.isFile || file.length() <= 0L) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    val reqW = maxWidth.coerceAtLeast(1)
    val reqH = maxHeight.coerceAtLeast(1)
    while (bounds.outWidth / sample > reqW * 2 || bounds.outHeight / sample > reqH * 2) {
        sample *= 2
    }
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
}

