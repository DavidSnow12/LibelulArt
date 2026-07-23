package com.animation.libelulart.ui

import android.graphics.Bitmap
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
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.border
import com.animation.libelulart.ui.canvas.DrawingCanvas
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.timeline.Timeline
import com.animation.libelulart.ui.toolbar.BrushSliders
import com.animation.libelulart.ui.toolbar.TopToolbar
import com.animation.libelulart.viewmodel.AnimationViewModel
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.LayerFilterType
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.ui.onboarding.OnboardingOverlay
import com.animation.libelulart.ui.project.RestoreDialog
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
    var timelineHeightDp by remember { mutableStateOf(TIMELINE_DEFAULT_HEIGHT) }
    var showLayersPanel by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val context = LocalContext.current

    // SAF launcher: opens the system document picker for audio files.
    // The picked Uri is forwarded to the AudioCoordinator which copies
    // the audio into the project's audio/ dir and decodes the waveform.
    val importAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val displayName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "Audio"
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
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
                    timelineHeight = timelineHeightDp,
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
                    val deltaDp = with(density) { deltaPx.toDp() }
                    timelineHeightDp = (timelineHeightDp + deltaDp)
                        .coerceIn(TIMELINE_MIN_HEIGHT, TIMELINE_MAX_HEIGHT)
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

            // Floating FABs: Audio + Camera (above timeline, bottom-right).
            androidx.compose.foundation.layout.Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 14.dp, bottom = timelineHeightDp + 12.dp)
                    .zIndex(2f),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
            ) {
                androidx.compose.material3.FloatingActionButton(
                    onClick = { viewModel.toggleCameraPerformMode() },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":fab"),
                    containerColor = if (viewModel.isCameraPerformMode) {
                        Color(0xFF4FC3F7)
                    } else {
                        Color(0xFF37474F)
                    },
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = com.animation.libelulart.ui.timeline.TimelineIcons.Camera,
                        contentDescription = "Modo cámara"
                    )
                }
                androidx.compose.material3.FloatingActionButton(
                    onClick = { importAudioLauncher.launch("audio/*") },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag(UiTestTags.AUDIO_IMPORT_FAB),
                    containerColor = AccentPink,
                    contentColor = Color.White
                ) {
                    Icon(
                        imageVector = com.animation.libelulart.ui.timeline.TimelineIcons.MusicNote,
                        contentDescription = "Importar pista de audio"
                    )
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
                    CircularProgressIndicator(
                        modifier = Modifier.size(36.dp),
                        strokeWidth = 3.dp,
                        color = AccentPink
                    )
                }
            }
        }
    }
    val restoreInfo = viewModel.pendingRestoreProjectInfo
    if (restoreInfo != null && !restoreInfo.isStartupRestore) {
        RestoreDialog(
            projectName = restoreInfo.projectName,
            onRestore = { viewModel.restoreProjectAutosave(restoreInfo.projectId) },
            onDiscard = { viewModel.discardProjectAutosave(restoreInfo.projectId) }
        )
    }

    if (viewModel.showEditorOnboarding) {
        OnboardingOverlay(
            onFinished = { viewModel.completeEditorOnboarding() }
        )
    }

    if (viewModel.showTextLayerDialog) {
        TextLayerEditorDialog(
            viewModel = viewModel,
            onImportCustomFont = { uri ->
                val relative = viewModel.importCustomFont(uri)
                if (relative != null) {
                    val base = viewModel.getCurrentLayer()?.textContent
                        ?: TextLayerContent(text = "Texto")
                    val updated = base.copy(fontPathRelativeToProject = relative)
                    if (viewModel.getCurrentLayer()?.textContent == null) {
                        viewModel.addTextLayer(updated)
                    } else {
                        viewModel.updateCurrentTextLayerContent(updated)
                    }
                    true
                } else {
                    false
                }
            }
        )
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
    val thumbnailCache = remember(viewModel.currentProjectId) { mutableStateMapOf<String, androidx.compose.ui.graphics.ImageBitmap>() }

    Column(
        modifier = modifier
            .width(230.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xE518191B)) // Sleek dark glass background
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag(UiTestTags.LAYER_PANEL_ROOT)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Capas",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            LayerIconButton(Icons.Default.Add, "Añadir capa", modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_ADD), onClick = viewModel::addLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(Icons.Default.Add, "Duplicar capa", modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_DUPLICATE), onClick = viewModel::duplicateCurrentLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(Icons.Default.Close, "Eliminar capa", enabled = layers.size > 1, modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_DELETE), onClick = viewModel::deleteCurrentLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(Icons.Default.KeyboardArrowUp, "Mover capa arriba", enabled = viewModel.currentLayerIndex > 0, modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MOVE_UP), onClick = viewModel::moveCurrentLayerUp)
            Spacer(modifier = Modifier.width(4.dp))
            LayerIconButton(Icons.Default.KeyboardArrowDown, "Mover capa abajo", enabled = viewModel.currentLayerIndex < layers.lastIndex, modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MOVE_DOWN), onClick = viewModel::moveCurrentLayerDown)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton(
                text = if (compactMode) "▦" else "▤",
                modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_COMPACT_TOGGLE),
                onClick = { compactMode = !compactMode }
            )
        }

        Spacer(modifier = Modifier.size(8.dp))

        layers.forEachIndexed { index, layer ->
            val isSelected = index == viewModel.currentLayerIndex
            val isBeingDragged = isDragging && draggedLayerIndex == index
            val showOpacity = !compactMode && opacityLayerId == layer.id
            Column(modifier = Modifier.fillMaxWidth()) {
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
                        .clickable { viewModel.selectLayer(index) }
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
                    val thumb = layer.bitmap
                    val thumbKey = "${layer.id}_${System.identityHashCode(thumb)}_${thumb?.width ?: 0}x${thumb?.height ?: 0}"
                    val thumbPreview = remember(thumbKey) {
                        if (thumb != null && !thumb.isRecycled) {
                            val targetW = if (compactMode) 48 else 64
                            val targetH = if (compactMode) 36 else 42
                            val scaled = Bitmap.createScaledBitmap(thumb, targetW, targetH, true)
                            val img = scaled.asImageBitmap()
                            thumbnailCache[thumbKey] = img
                            img
                        } else {
                            null
                        }
                    } ?: thumbnailCache[thumbKey]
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
                                contentDescription = "Preview ${layer.name}",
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
                            text = layer.name,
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
                            .semantics { contentDescription = if (layer.isVisible) "Ocultar capa" else "Mostrar capa" },
                        colors = CheckboxDefaults.colors(
                            checkedColor = AccentPink,
                            uncheckedColor = TextDimmed,
                            checkmarkColor = Color.White
                        )
                    )
                    if (!compactMode) {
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
                            description = if (layer.isLocked) "Desbloquear capa" else "Bloquear capa",
                            active = layer.isLocked,
                            modifier = Modifier.testTag(UiTestTags.layerLock(index)),
                            onClick = { viewModel.toggleLayerLock(index) }
                        )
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
                                text = "Opacidad",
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
                            Text(
                                text = "${(layer.opacity.coerceIn(0f, 1f) * 100).roundToInt()}%",
                                color = TextDimmed,
                                fontSize = 9.sp
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Mezcla",
                                color = TextDimmed,
                                fontSize = 9.sp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            listOf(
                                LayerBlendMode.NORMAL to "Normal",
                                LayerBlendMode.MULTIPLY to "Multi",
                                LayerBlendMode.SCREEN to "Trama",
                                LayerBlendMode.ADD to "Suma"
                            ).forEach { (mode, label) ->
                                val isModeSelected = layer.blendMode == mode
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (isModeSelected) AccentPink else Color.Transparent)
                                        .clickable { viewModel.setLayerBlendMode(index, mode) }
                                        .padding(vertical = 2.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isModeSelected) Color.White else TextDimmed,
                                        fontSize = 8.sp,
                                        fontWeight = if (isModeSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                                Spacer(modifier = Modifier.width(2.dp))
                            }
                        }

                        // Fase 10: layer filter type chips + amount slider
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Filtro",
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
                                LayerFilterType.NONE to "Off",
                                LayerFilterType.GRAYSCALE to "B/N",
                                LayerFilterType.SATURATION to "Sat",
                                LayerFilterType.CONTRAST to "Con",
                                LayerFilterType.BRIGHTNESS to "Bri",
                                LayerFilterType.PIXELATE to "Pix",
                                LayerFilterType.BLUR to "Blur"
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
                                Text("Amt", color = TextDimmed, fontSize = 9.sp)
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
                text = "Frame ${viewModel.currentFrameIndex + 1} · ${layers.size} capas${if (isDragging) " · Reordenando" else ""}",
                color = TextDimmed,
                fontSize = 9.sp,
                modifier = Modifier.weight(1f)
            )
            LayerIconButton(Icons.Default.KeyboardArrowDown, "Fusionar capa abajo", enabled = viewModel.currentLayerIndex > 0, modifier = Modifier.testTag(UiTestTags.LAYER_PANEL_MERGE_DOWN), onClick = viewModel::mergeCurrentLayerDown)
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
