package com.animation.libelulart.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.R
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.canvas.DrawingCanvas
import com.animation.libelulart.ui.dnd.DroppedFileKind
import com.animation.libelulart.ui.dnd.FileDropHoverBanner
import com.animation.libelulart.ui.dnd.fileDropTarget
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.timeline.CameraEaseEditorDialog
import com.animation.libelulart.ui.timeline.Timeline
import com.animation.libelulart.ui.timeline.coerceTimelineHeightPx
import com.animation.libelulart.ui.toolbar.BrushSliders
import com.animation.libelulart.ui.toolbar.TopToolbar
import com.animation.libelulart.viewmodel.AnimationViewModel
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.LayerFilterType
import com.animation.libelulart.ui.onboarding.OnboardingOverlay
import com.animation.libelulart.ui.project.RestoreDialog
import com.animation.libelulart.ui.canvas.VectorStrokeEditorDialog
import com.animation.libelulart.ui.toolbar.TextLayerEditorDialog
import kotlin.math.roundToInt

// Timeline height constraints
private val TIMELINE_MIN_HEIGHT = 80.dp
private val TIMELINE_DEFAULT_HEIGHT = 160.dp
private val TIMELINE_MAX_HEIGHT = 400.dp
private val LAYER_ROW_GAP = 6.dp

/**
 * Main animation screen composable.
 *
 * Layout:
 * ┌────────────────────────────────────┐
 * │ TopToolbar                         │
 * ├──┬─────────────────────────────────┤
 * │  │                                 │
 * │SL│       Drawing Canvas            │  ← ALWAYS full size
 * │  │                                 │
 * │  │  ┌──────────════════════════┐   │
 * │  │  │ Timeline (overlay)       │   │  ← overlays from bottom
 * │  │  └──────────────────────────┘   │
 * └──┴─────────────────────────────────┘
 *
 * The timeline OVERLAYS the canvas from the bottom using Box layout.
 * This means the canvas View NEVER changes size when the timeline
 * is resized, so the drawing bitmap stays unchanged.
 */
@Composable
fun AnimationScreen(
    viewModel: AnimationViewModel,
    onHomeClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showLayersPanel by remember { mutableStateOf(false) }
    var isFileDropHover by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val context = LocalContext.current
    val defaultTimelineHeightPx = with(density) { TIMELINE_DEFAULT_HEIGHT.toPx() }
    var timelineHeightPx by remember { mutableFloatStateOf(defaultTimelineHeightPx) }
    var canvasExcludeHeightDp by remember { mutableStateOf(TIMELINE_DEFAULT_HEIGHT) }
    val minTimelineHeightPx = with(density) { TIMELINE_MIN_HEIGHT.toPx() }
    val maxTimelineHeightPx = with(density) { TIMELINE_MAX_HEIGHT.toPx() }
    val timelineHeightDp = with(density) { timelineHeightPx.toDp() }
    // U-17: keyboard shortcuts (Ctrl+Z/Y, B/E/G/L/I, Space play).
    val editorFocusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { editorFocusRequester.requestFocus() }
    }

    // SAF launcher: opens the system document picker for audio files.
    // The picked Uri is forwarded to the AudioCoordinator which copies
    // the audio into the project's audio/ dir and decodes the waveform.
    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val displayName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                ?: context.getString(R.string.editor_default_audio)
            viewModel.importAudioClip(uri, displayName)
        }
    }

    // Show feedback toasts when AudioCoordinator emits import messages.
    val audioFeedback = viewModel.audioImportFeedback
    LaunchedEffect(audioFeedback) {
        if (audioFeedback != null) {
            Toast.makeText(context, audioFeedback, Toast.LENGTH_SHORT).show()
            viewModel.clearAudioImportFeedback()
        }
    }

    val referenceFeedback = viewModel.referenceImageFeedback
    LaunchedEffect(referenceFeedback) {
        if (referenceFeedback != null) {
            Toast.makeText(context, referenceFeedback, Toast.LENGTH_SHORT).show()
            viewModel.clearReferenceImageFeedback()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .focusRequester(editorFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Don't steal keys while text dialogs capture focus (they take priority).
                if (viewModel.showTextLayerDialog) return@onPreviewKeyEvent false
                when {
                    event.isCtrlPressed && event.key == Key.Z -> {
                        viewModel.undo(); true
                    }
                    event.isCtrlPressed && event.key == Key.Y -> {
                        viewModel.redo(); true
                    }
                    !event.isCtrlPressed && event.key == Key.B -> {
                        viewModel.selectTool(DrawingTool.BRUSH); true
                    }
                    !event.isCtrlPressed && event.key == Key.S -> {
                        viewModel.selectTool(DrawingTool.SMUDGE); true
                    }
                    !event.isCtrlPressed && event.key == Key.W -> {
                        viewModel.selectTool(DrawingTool.MAGIC_WAND); true
                    }
                    !event.isCtrlPressed && event.key == Key.E -> {
                        viewModel.selectTool(DrawingTool.ERASER); true
                    }
                    !event.isCtrlPressed && event.key == Key.G -> {
                        viewModel.selectTool(DrawingTool.FILL); true
                    }
                    !event.isCtrlPressed && event.key == Key.L -> {
                        viewModel.selectTool(DrawingTool.LASSO); true
                    }
                    !event.isCtrlPressed && event.key == Key.I -> {
                        viewModel.toggleEyedropper(); true
                    }
                    !event.isCtrlPressed && event.key == Key.Spacebar -> {
                        viewModel.togglePlayback()
                        true
                    }
                    !event.isCtrlPressed && event.key == Key.Q -> {
                        viewModel.requestQuickRadialMenu(); true
                    }
                    !event.isCtrlPressed && event.key == Key.V -> {
                        viewModel.openVectorStrokeEditor(); true
                    }
                    else -> false
                }
            }
            .fileDropTarget(
                acceptedKinds = setOf(
                    DroppedFileKind.IMAGE,
                    DroppedFileKind.AUDIO,
                    DroppedFileKind.FONT
                ),
                onHoverChange = { isFileDropHover = it },
                onDrop = { files ->
                    var handled = false
                    files.forEach { file ->
                        when (file.kind) {
                            DroppedFileKind.IMAGE -> {
                                viewModel.importReferenceImage(file.uri)
                                handled = true
                            }
                            DroppedFileKind.AUDIO -> {
                                val name = file.displayName
                                    ?.substringBeforeLast('.')
                                    ?.ifBlank { null }
                                    ?: context.getString(R.string.editor_default_audio)
                                viewModel.importAudioClip(file.uri, name)
                                handled = true
                            }
                            DroppedFileKind.FONT -> {
                                val relative = viewModel.importCustomFont(file.uri)
                                Toast.makeText(
                                    context,
                                    if (relative != null) {
                                        context.getString(R.string.font_import_success)
                                    } else {
                                        context.getString(R.string.font_import_error)
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                                handled = relative != null || handled
                            }
                            else -> Unit
                        }
                    }
                    handled
                }
            )
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Top toolbar (fixed height)
        TopToolbar(
            viewModel = viewModel,
            onHomeClick = onHomeClick,
            onDone = { /* handle done */ }
        )

        // Content area: Canvas is full size, Timeline overlays from bottom
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // Canvas + sliders fill the ENTIRE remaining space (never changes size)
            Row(modifier = Modifier.fillMaxSize()) {
                // Left: Brush sliders (auto-adjust to end at timeline top)
                BrushSliders(
                    viewModel = viewModel,
                    bottomPadding = timelineHeightDp,
                    modifier = Modifier.fillMaxHeight()
                )

                // Center: Drawing canvas (with touch exclusion for timeline area)
                DrawingCanvas(
                    viewModel = viewModel,
                    timelineHeight = canvasExcludeHeightDp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }

            // Timeline overlays from the bottom (does NOT affect canvas size)
            Timeline(
                viewModel = viewModel,
                timelineHeight = timelineHeightDp,
                onHeightChange = { deltaPx ->
                    timelineHeightPx = coerceTimelineHeightPx(
                        heightPx = timelineHeightPx + deltaPx,
                        minPx = minTimelineHeightPx,
                        maxPx = maxTimelineHeightPx
                    )
                },
                onHeightChangeFinished = {
                    canvasExcludeHeightDp = timelineHeightDp
                },
                showLayersPanel = showLayersPanel,
                onToggleLayersPanel = { showLayersPanel = !showLayersPanel },
                onImportAudio = { importAudioLauncher.launch("audio/*") },
                modifier = Modifier.align(Alignment.BottomCenter)
            )

            if (showLayersPanel) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(0.5f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showLayersPanel = false }
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showLayersPanel,
                enter = fadeIn(animationSpec = tween(110)) + scaleIn(
                    animationSpec = tween(110),
                    initialScale = 0.96f,
                    transformOrigin = TransformOrigin(1f, 0f)
                ),
                exit = fadeOut(animationSpec = tween(90)) + scaleOut(
                    animationSpec = tween(90),
                    targetScale = 0.96f,
                    transformOrigin = TransformOrigin(1f, 0f)
                ),
                label = "layersPanelVisibility",
                modifier = Modifier
                    .zIndex(1f)
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 14.dp, bottom = timelineHeightDp + 12.dp)
            ) {
                FloatingLayersPanel(
                    viewModel = viewModel
                )
            }

            // Exit Camera Perform (center).
            if (viewModel.isCameraPerformMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .zIndex(3f)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xFF4FC3F7))
                        .clickable { viewModel.exitCameraPerformMode(commit = true) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":exit")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = com.animation.libelulart.ui.timeline.TimelineIcons.Camera,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.editor_exit_camera),
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }

            // Loading overlay for async operations (export, audio import)
            if (viewModel.isExporting || viewModel.isAudioBusy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .zIndex(10f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (viewModel.isExporting && viewModel.exportProgress > 0f) {
                            CircularProgressIndicator(
                                progress = { viewModel.exportProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.size(48.dp),
                                strokeWidth = 3.dp,
                                color = AccentPink,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(36.dp),
                                strokeWidth = 3.dp,
                                color = AccentPink
                            )
                        }
                        if (viewModel.isExporting) {
                            val status = viewModel.exportStatus
                            val pct = (viewModel.exportProgress * 100f).toInt().coerceIn(0, 100)
                            Text(
                                text = status?.let {
                                    stringResource(R.string.editor_export_status_pct, it, pct)
                                } ?: stringResource(R.string.editor_exporting_pct, pct),
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                            androidx.compose.material3.TextButton(
                                onClick = { viewModel.cancelExport() }
                            ) {
                                Text(
                                    stringResource(R.string.editor_cancel),
                                    color = AccentPink,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    FileDropHoverBanner(
        visible = isFileDropHover,
        label = stringResource(R.string.file_drop_editor),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
            .testTag(UiTestTags.EDITOR_FILE_DROP_BANNER)
    )

    // Crash-recovery notice: small bottom-end banner (no blocking dialog).
    val restoreInfo = viewModel.pendingRestoreProjectInfo
    if (restoreInfo != null && !restoreInfo.isStartupRestore) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(30f)
                .align(Alignment.BottomEnd),
            contentAlignment = Alignment.BottomEnd
        ) {
            RestoreDialog(
                projectName = restoreInfo.projectName,
                onRestore = { viewModel.restoreProjectAutosave(restoreInfo.projectId) },
                onDiscard = { viewModel.discardProjectAutosave(restoreInfo.projectId) }
            )
        }
    }
    } // Box root (U-15 drop target)

    if (viewModel.showEditorOnboarding) {
        OnboardingOverlay(
            onFinished = { viewModel.completeEditorOnboarding() }
        )
    }

    if (viewModel.showTextLayerDialog) {
        TextLayerEditorDialog(
            viewModel = viewModel,
            onImportCustomFont = { uri -> viewModel.importCustomFont(uri) }
        )
    }

    val showVectorEditor = viewModel.showVectorStrokeEditor
    val vectorStroke = viewModel.lastVectorStroke
    LaunchedEffect(showVectorEditor, vectorStroke) {
        if (showVectorEditor && vectorStroke == null) {
            viewModel.dismissVectorStrokeEditor()
        }
    }
    if (showVectorEditor && vectorStroke != null) {
        VectorStrokeEditorDialog(
            stroke = vectorStroke,
            onDismiss = viewModel::dismissVectorStrokeEditor,
            onApply = { color, size, opacity ->
                viewModel.applyVectorStrokeEdit(color, size, opacity)
            }
        )
    }

    // T-6: cubic-bezier ease editor for camera keyframe segments.
    viewModel.cameraEaseEditorKeyframeId?.let { easeId ->
        val easeKf = viewModel.getCameraKeyframesForCurrentScene()
            .firstOrNull { it.id == easeId }
        if (easeKf != null) {
            CameraEaseEditorDialog(
                keyframe = easeKf,
                onDismiss = viewModel::dismissCameraEaseEditor,
                onApply = { x1, y1, x2, y2, zoomInterp, rotInterp ->
                    viewModel.updateCameraKeyframe(
                        keyframeId = easeId,
                        interpolation = com.animation.libelulart.model.CameraInterpolation.BEZIER,
                        easeX1 = x1,
                        easeY1 = y1,
                        easeX2 = x2,
                        easeY2 = y2,
                        zoomInterpolation = zoomInterp,
                        clearZoomInterpolation = zoomInterp == null,
                        rotationInterpolation = rotInterp,
                        clearRotationInterpolation = rotInterp == null
                    )
                }
            )
        } else {
            // Stale id (key deleted) — close quietly.
            LaunchedEffect(easeId) { viewModel.dismissCameraEaseEditor() }
        }
    }
}

@Composable
private fun FloatingLayersPanel(
    viewModel: AnimationViewModel,
    modifier: Modifier = Modifier
) {
    val layers = viewModel.getCurrentLayers()
    @Suppress("UNUSED_VARIABLE")
    val panelVersion = viewModel.frameVersion + viewModel.timelineVersion
    val density = LocalDensity.current
    var compactMode by remember { mutableStateOf(false) }
    val rowHeight = if (compactMode) 36.dp else 46.dp
    val rowStepPx = with(density) { (rowHeight + LAYER_ROW_GAP).toPx() }
    var draggedLayerIndex by remember(viewModel.currentProjectId, layers.size) { mutableStateOf(-1) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var editingLayerId by remember(viewModel.currentProjectId, layers.size) { mutableStateOf<Long?>(null) }
    var opacityLayerId by remember(viewModel.currentProjectId, layers.size) { mutableStateOf<Long?>(null) }
    // Sprint4 U-5: multi-select layer indices (additive with long-press / checkbox mode)
    var multiSelectMode by remember(viewModel.currentProjectId) { mutableStateOf(false) }
    var selectedLayerIds by remember(viewModel.currentProjectId) { mutableStateOf(setOf<Long>()) }
    val thumbnailCache = remember(viewModel.currentProjectId) { LayerThumbnailCache() }
    val hideLayerDesc = stringResource(R.string.layer_hide)
    val showLayerDesc = stringResource(R.string.layer_show)
    val lockLayerDesc = stringResource(R.string.layer_lock)
    val unlockLayerDesc = stringResource(R.string.layer_unlock)
    val filterOffLabel = stringResource(R.string.layer_filter_off)
    val filterGrayscaleLabel = stringResource(R.string.layer_filter_grayscale)
    val filterSatLabel = stringResource(R.string.layer_filter_saturation)
    val filterContrastLabel = stringResource(R.string.layer_filter_contrast)
    val filterBrightLabel = stringResource(R.string.layer_filter_brightness)
    val filterPixelLabel = stringResource(R.string.layer_filter_pixelate)
    val filterBlurLabel = stringResource(R.string.layer_filter_blur)
    thumbnailCache.retain(layers.map { it.id }.toSet())

    Column(
        modifier = modifier
            .width(230.dp)
            .clip(RoundedCornerShape(16.dp))
            // Sprint4 U-2: glass surface from Material scheme
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.94f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag(UiTestTags.LAYER_PANEL_ROOT)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (multiSelectMode && selectedLayerIds.isNotEmpty()) {
                    stringResource(R.string.editor_layers_selected, selectedLayerIds.size)
                } else {
                    stringResource(R.string.editor_layers)
                },
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            LayerMiniButton(
                text = if (multiSelectMode) "✓" else "☰",
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MULTI_SELECT),
                onClick = {
                    multiSelectMode = !multiSelectMode
                    if (!multiSelectMode) selectedLayerIds = emptySet()
                }
            )
            Spacer(modifier = Modifier.width(4.dp))
            // Sprint4 U-5: group selected layers into a folder
            if (multiSelectMode && selectedLayerIds.size >= 2) {
                LayerMiniButton(
                    text = "📁",
                    modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_GROUP),
                    onClick = {
                        viewModel.groupLayers(selectedLayerIds)
                        selectedLayerIds = emptySet()
                        multiSelectMode = false
                    }
                )
                Spacer(modifier = Modifier.width(4.dp))
            }
            LayerIconButton(
                Icons.Default.Add,
                stringResource(R.string.layer_add),
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_ADD),
                onClick = viewModel::addLayer
            )
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(
                Icons.Default.Add,
                stringResource(R.string.layer_duplicate),
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_DUPLICATE),
                onClick = viewModel::duplicateCurrentLayer
            )
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(
                Icons.Default.Close,
                stringResource(R.string.layer_delete),
                enabled = layers.size > 1 || viewModel.referenceLayerSelected,
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_DELETE),
                onClick = {
                    if (viewModel.referenceLayerSelected) {
                        // Wipe reference from disk + UI + both display modes.
                        viewModel.clearReferenceImage()
                    } else if (multiSelectMode && selectedLayerIds.size > 1) {
                        // Delete multi-selected from top indices down
                        layers.mapIndexedNotNull { i, l -> if (l.id in selectedLayerIds) i else null }
                            .sortedDescending()
                            .forEach { idx ->
                                if (viewModel.getCurrentLayers().size > 1) {
                                    viewModel.selectLayer(idx)
                                    viewModel.deleteCurrentLayer()
                                }
                            }
                        selectedLayerIds = emptySet()
                    } else {
                        viewModel.deleteCurrentLayer()
                    }
                }
            )
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(
                Icons.Default.KeyboardArrowUp,
                stringResource(R.string.layer_move_up),
                enabled = viewModel.currentLayerIndex > 0,
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MOVE_UP),
                onClick = viewModel::moveCurrentLayerUp
            )
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(
                Icons.Default.KeyboardArrowDown,
                stringResource(R.string.layer_move_down),
                enabled = viewModel.currentLayerIndex < layers.lastIndex,
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MOVE_DOWN),
                onClick = viewModel::moveCurrentLayerDown
            )
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton(
                text = if (compactMode) "▦" else "▤",
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_COMPACT_TOGGLE),
                onClick = { compactMode = !compactMode }
            )
        }

        Spacer(modifier = Modifier.size(8.dp))

        // Sprint4 U-5: hide children of collapsed groups in the panel list.
        val collapsedGroupIds = layers
            .filter { it.isGroupFolder && !it.isGroupExpanded }
            .map { it.id }
            .toSet()
        val visibleLayerEntries = layers.mapIndexedNotNull { index, layer ->
            val parent = layer.parentGroupId
            if (parent != null && parent in collapsedGroupIds) null else index to layer
        }

        // Virtual dedicated reference layer (not part of frame.layers / export).
        if (viewModel.hasReferenceLayer) {
            val refSelected = viewModel.referenceLayerSelected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (refSelected) AccentPink.copy(alpha = 0.18f)
                        else Color.White.copy(alpha = 0.03f)
                    )
                    .border(
                        width = if (refSelected) 1.5.dp else 1.dp,
                        color = if (refSelected) AccentPink.copy(alpha = 0.85f)
                        else Color.White.copy(alpha = 0.08f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .testTag(UiTestTags.LAYER_PANEL_REFERENCE_ROW)
                    .clickable {
                        viewModel.selectReferenceLayer()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = if (compactMode) 28.dp else 34.dp, height = if (compactMode) 22.dp else 26.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(AccentPink.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("⬚", color = AccentPink, fontSize = 12.sp)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Referencia",
                    color = TextPrimary,
                    fontSize = if (compactMode) 9.sp else 10.sp,
                    fontWeight = if (refSelected) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f)
                )
                Checkbox(
                    checked = viewModel.referenceImageEnabled,
                    onCheckedChange = { viewModel.updateReferenceImageEnabled(it) },
                    modifier = Modifier.size(24.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = AccentPink,
                        uncheckedColor = TextDimmed,
                        checkmarkColor = Color.White
                    )
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        visibleLayerEntries.forEach { (index, layer) ->
            val isActive = index == viewModel.currentLayerIndex && !viewModel.referenceLayerSelected
            val isMultiSelected = layer.id in selectedLayerIds
            val isSelected = if (multiSelectMode) isMultiSelected else isActive
            val isBeingDragged = isDragging && draggedLayerIndex == index
            val showOpacity = !compactMode && opacityLayerId == layer.id && !layer.isGroupFolder
            val nestPad = if (layer.parentGroupId != null) 12.dp else 0.dp
            Column(modifier = Modifier.fillMaxWidth().padding(start = nestPad)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (isBeingDragged) {
                                Modifier.pointerInput(index, layers.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedLayerIndex = index
                                            isDragging = true
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y

                                            if (dragOffsetY > rowStepPx / 2f && draggedLayerIndex < layers.lastIndex) {
                                                viewModel.moveLayer(draggedLayerIndex, draggedLayerIndex + 1)
                                                draggedLayerIndex += 1
                                                dragOffsetY -= rowStepPx
                                            } else if (dragOffsetY < -rowStepPx / 2f && draggedLayerIndex > 0) {
                                                viewModel.moveLayer(draggedLayerIndex, draggedLayerIndex - 1)
                                                draggedLayerIndex -= 1
                                                dragOffsetY += rowStepPx
                                            }
                                        },
                                        onDragEnd = {
                                            isDragging = false
                                            draggedLayerIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                            draggedLayerIndex = -1
                                            dragOffsetY = 0f
                                        }
                                    )
                                }.offset { IntOffset(0, dragOffsetY.roundToInt()) }
                            } else {
                                Modifier.pointerInput(index, layers.size) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedLayerIndex = index
                                            isDragging = true
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount.y

                                            if (dragOffsetY > rowStepPx / 2f && draggedLayerIndex < layers.lastIndex) {
                                                viewModel.moveLayer(draggedLayerIndex, draggedLayerIndex + 1)
                                                draggedLayerIndex += 1
                                                dragOffsetY -= rowStepPx
                                            } else if (dragOffsetY < -rowStepPx / 2f && draggedLayerIndex > 0) {
                                                viewModel.moveLayer(draggedLayerIndex, draggedLayerIndex - 1)
                                                draggedLayerIndex -= 1
                                                dragOffsetY += rowStepPx
                                            }
                                        },
                                        onDragEnd = {
                                            isDragging = false
                                            draggedLayerIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            isDragging = false
                                            draggedLayerIndex = -1
                                            dragOffsetY = 0f
                                        }
                                    )
                                }
                            }
                        )
                        .height(rowHeight)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            when {
                                isBeingDragged -> AccentPink.copy(alpha = 0.22f)
                                isSelected -> Color.White.copy(alpha = 0.08f)
                                else -> Color.White.copy(alpha = 0.02f)
                            }
                        )
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) AccentPink.copy(alpha = 0.8f) else Color.White.copy(alpha = 0.05f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .testTag(UiTestTags.layerRow(index))
                        .clickable {
                            viewModel.deselectReferenceLayer()
                            if (layer.isGroupFolder) {
                                // Tap folder: select + toggle expand
                                viewModel.selectLayer(index)
                                viewModel.toggleGroupExpanded(layer.id)
                            } else if (multiSelectMode) {
                                selectedLayerIds = if (layer.id in selectedLayerIds) {
                                    selectedLayerIds - layer.id
                                } else {
                                    selectedLayerIds + layer.id
                                }
                                viewModel.selectLayer(index)
                            } else {
                                viewModel.selectLayer(index)
                            }
                        }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 3.dp, height = if (compactMode) 18.dp else 24.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (isSelected) AccentPink else Color.Transparent)
                            .alpha(if (isSelected) 1f else 0f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    if (layer.isGroupFolder) {
                        // Folder affordance
                        Box(
                            modifier = Modifier
                                .size(width = if (compactMode) 28.dp else 34.dp, height = if (compactMode) 22.dp else 26.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(AccentPink.copy(alpha = 0.18f))
                                .border(0.5.dp, AccentPink.copy(alpha = 0.4f), RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (layer.isGroupExpanded) "▾" else "▸",
                                color = AccentPink,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        val thumbPreview = thumbnailCache.preview(
                            layerId = layer.id,
                            source = layer.bitmap,
                            targetWidth = if (compactMode) 48 else 64,
                            targetHeight = if (compactMode) 36 else 42
                        )
                        Box(
                            modifier = Modifier
                                .size(width = if (compactMode) 28.dp else 34.dp, height = if (compactMode) 22.dp else 26.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.Black.copy(alpha = 0.25f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(5.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (thumbPreview != null) {
                                Image(
                                    bitmap = thumbPreview,
                                    contentDescription = stringResource(
                                        R.string.layer_preview_desc,
                                        layer.name
                                    ),
                                    modifier = Modifier.matchParentSize()
                                )
                            } else {
                                Text(
                                    text = if (isSelected) "❐" else "□",
                                    color = if (isSelected) AccentPink else TextDimmed,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (!compactMode && editingLayerId == layer.id) {
                        var draftName by remember(layer.id, layer.name) { mutableStateOf(layer.name) }
                        BasicTextField(
                            value = draftName,
                            onValueChange = {
                                draftName = it
                                viewModel.renameLayer(index, it)
                            },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = TextPrimary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(
                            text = if (layer.isGroupFolder) "📁 ${layer.name}" else layer.name,
                            color = if (isSelected) TextPrimary else TextPrimary.copy(alpha = 0.75f),
                            fontSize = if (compactMode) 9.sp else 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    if (!compactMode) editingLayerId = layer.id
                                    else viewModel.selectLayer(index)
                                },
                            maxLines = 1
                        )
                    }
                    Checkbox(
                        checked = layer.isVisible,
                        onCheckedChange = { viewModel.toggleLayerVisibility(index) },
                        modifier = Modifier
                            .size(24.dp)
                            .testTag(UiTestTags.layerVisibility(index))
                            .semantics {
                                contentDescription = if (layer.isVisible) {
                                    hideLayerDesc
                                } else {
                                    showLayerDesc
                                }
                            },
                        colors = CheckboxDefaults.colors(
                            checkedColor = AccentPink,
                            uncheckedColor = TextDimmed,
                            checkmarkColor = Color.White
                        )
                    )
                    if (!compactMode) {
                        if (layer.isGroupFolder) {
                            Spacer(modifier = Modifier.width(6.dp))
                            LayerMiniButton(
                                text = "↗",
                                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_UNGROUP),
                                onClick = { viewModel.ungroupLayer(layer.id) }
                            )
                        } else {
                            Spacer(modifier = Modifier.width(6.dp))
                            LayerMiniButton(
                                text = "α",
                                active = showOpacity,
                                modifier = Modifier.testTag(UiTestTags.layerOpacity(index)),
                                onClick = {
                                    opacityLayerId = if (opacityLayerId == layer.id) null else layer.id
                                }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            LayerIconButton(
                                icon = Icons.Default.Lock,
                                description = if (layer.isLocked) unlockLayerDesc else lockLayerDesc,
                                active = layer.isLocked,
                                modifier = Modifier.testTag(UiTestTags.layerLock(index)),
                                onClick = { viewModel.toggleLayerLock(index) }
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            // Sprint5 D-15: alpha lock (paint only on opaque)
                            LayerMiniButton(
                                text = "αL",
                                active = layer.isAlphaLocked,
                                modifier = Modifier.testTag(UiTestTags.layerAlphaLock(index)),
                                onClick = { viewModel.toggleLayerAlphaLock(index) }
                            )
                        }
                    }
                }
                if (showOpacity) {
                    Spacer(modifier = Modifier.size(6.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                            .border(0.5.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.editor_opacity),
                                color = TextDimmed,
                                fontSize = 9.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Slider(
                                value = layer.opacity.coerceIn(0f, 1f),
                                onValueChange = { viewModel.setLayerOpacity(index, it) },
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f),
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentPink,
                                    activeTrackColor = AccentPink,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.1f)
                                )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            // Sprint4 U-5: always-visible opacity tooltip %
                            Text(
                                text = "${(layer.opacity.coerceIn(0f, 1f) * 100).roundToInt()}%",
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        // Sprint4 U-6: full blend-mode set (scrollable chip row)
                        Text(
                            text = stringResource(
                                R.string.editor_blend_with_mode,
                                layer.blendMode.labelEs
                            ),
                            color = TextDimmed,
                            fontSize = 9.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            LayerBlendMode.entries.forEach { mode ->
                                val isModeSelected = layer.blendMode == mode
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(
                                            if (isModeSelected) AccentPink
                                            else Color.White.copy(alpha = 0.06f)
                                        )
                                        .clickable { viewModel.setLayerBlendMode(index, mode) }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = mode.labelEs,
                                        color = if (isModeSelected) Color.White else TextDimmed,
                                        fontSize = 8.sp,
                                        fontWeight = if (isModeSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        // Fase 10: layer filter type chips + amount slider
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.editor_filter),
                                color = TextDimmed,
                                fontSize = 9.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.layerFilter(index)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf(
                                LayerFilterType.NONE to filterOffLabel,
                                LayerFilterType.GRAYSCALE to filterGrayscaleLabel,
                                LayerFilterType.SATURATION to filterSatLabel,
                                LayerFilterType.CONTRAST to filterContrastLabel,
                                LayerFilterType.BRIGHTNESS to filterBrightLabel,
                                LayerFilterType.PIXELATE to filterPixelLabel,
                                LayerFilterType.BLUR to filterBlurLabel
                            ).forEach { (type, label) ->
                                val selected = layer.filter.type == type
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (selected) AccentPink else Color.Transparent)
                                        .clickable { viewModel.setLayerFilterType(index, type) }
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) Color.White else TextDimmed,
                                        fontSize = 7.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                        if (layer.filter.type != LayerFilterType.NONE &&
                            layer.filter.type != LayerFilterType.GRAYSCALE
                        ) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    stringResource(R.string.editor_filter_amount),
                                    color = TextDimmed,
                                    fontSize = 9.sp
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                val maxAmt =
                                    if (layer.filter.type == LayerFilterType.SATURATION ||
                                        layer.filter.type == LayerFilterType.CONTRAST
                                    ) 2f else 1f
                                Slider(
                                    value = layer.filter.amount.coerceIn(0f, maxAmt),
                                    onValueChange = { viewModel.setLayerFilterAmount(index, it) },
                                    valueRange = 0f..maxAmt,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(UiTestTags.layerFilterAmount(index)),
                                    colors = SliderDefaults.colors(
                                        thumbColor = AccentPink,
                                        activeTrackColor = AccentPink,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.1f)
                                    )
                                )
                            }
                        }
                    }
                }
                if (index != layers.lastIndex) {
                    Spacer(modifier = Modifier.size(6.dp))
                }
            }
        }

        Spacer(modifier = Modifier.size(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (isDragging) {
                    stringResource(
                        R.string.editor_frame_layers_reordering,
                        viewModel.currentFrameIndex + 1,
                        layers.size
                    )
                } else {
                    stringResource(
                        R.string.editor_frame_layers,
                        viewModel.currentFrameIndex + 1,
                        layers.size
                    )
                },
                color = TextDimmed,
                fontSize = 9.sp,
                modifier = Modifier.weight(1f)
            )
            LayerIconButton(
                Icons.Default.KeyboardArrowDown,
                stringResource(R.string.layer_merge_down),
                enabled = viewModel.currentLayerIndex > 0,
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MERGE_DOWN),
                onClick = viewModel::mergeCurrentLayerDown
            )
        }
    }
}

@Composable
private fun LayerMiniButton(
    text: String,
    enabled: Boolean = true,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = when {
        !enabled -> Color.White.copy(alpha = 0.04f)
        active -> AccentPink
        else -> Color.White.copy(alpha = 0.1f)
    }
    val contentColor = when {
        !enabled -> TextDimmed.copy(alpha = 0.4f)
        active -> Color.White
        else -> TextDimmed
    }
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = contentColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LayerIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    enabled: Boolean = true,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = when {
        !enabled -> Color.White.copy(alpha = 0.04f)
        active -> AccentPink
        else -> Color.White.copy(alpha = 0.1f)
    }
    val contentColor = when {
        !enabled -> TextDimmed.copy(alpha = 0.4f)
        active -> Color.White
        else -> TextDimmed
    }
    Box(
        modifier = modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bgColor)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = contentColor,
            modifier = Modifier.size(14.dp)
        )
    }
}
