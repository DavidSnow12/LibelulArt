package com.animation.libelulart.ui

import android.graphics.Bitmap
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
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
    var draggedLayerIndex by remember(layers.size) { mutableStateOf(-1) }
    var dragOffsetY by remember { mutableStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var editingLayerId by remember(layers.size) { mutableStateOf<Long?>(null) }
    var opacityLayerId by remember(layers.size) { mutableStateOf<Long?>(null) }
    val thumbnailCache = remember { mutableStateMapOf<String, androidx.compose.ui.graphics.ImageBitmap>() }

    Column(
        modifier = modifier
            .width(220.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(DarkPanel.copy(alpha = 0.96f))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Capas",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.weight(1f))
            LayerMiniButton("+", onClick = viewModel::addLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton("⧉", onClick = viewModel::duplicateCurrentLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton("✗", enabled = layers.size > 1, onClick = viewModel::deleteCurrentLayer)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton("↑", enabled = viewModel.currentLayerIndex > 0, onClick = viewModel::moveCurrentLayerUp)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton("↓", enabled = viewModel.currentLayerIndex < layers.lastIndex, onClick = viewModel::moveCurrentLayerDown)
            Spacer(modifier = Modifier.width(4.dp))
            LayerMiniButton(if (compactMode) "▦" else "▤", onClick = { compactMode = !compactMode })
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
                                isSelected -> DarkSurface.copy(alpha = 0.98f)
                                else -> DarkSurfaceVariant.copy(alpha = 0.7f)
                            }
                        )
                        .border(
                            width = if (isSelected) 1.4.dp else 0.dp,
                            color = if (isSelected) AccentPink.copy(alpha = 0.95f) else Color.Transparent,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.selectLayer(index) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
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
                        .background(Color.White.copy(alpha = 0.08f)),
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
                        color = TextPrimary,
                        fontSize = if (compactMode) 9.sp else 10.sp,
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
                    modifier = Modifier.size(16.dp),
                    colors = CheckboxDefaults.colors(
                        checkedColor = AccentPink,
                        uncheckedColor = TextDimmed,
                        checkmarkColor = Color.White
                    )
                )
                if (!compactMode) {
                    Spacer(modifier = Modifier.width(6.dp))
                    LayerMiniButton("α", onClick = {
                        opacityLayerId = if (opacityLayerId == layer.id) null else layer.id
                    })
                    Spacer(modifier = Modifier.width(6.dp))
                    LayerMiniButton(if (layer.isLocked) "🔒" else "🔓", onClick = { viewModel.toggleLayerLock(index) })
                }
            }
                if (showOpacity) {
                    Spacer(modifier = Modifier.size(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(DarkSurfaceVariant.copy(alpha = 0.65f))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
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
                                inactiveTrackColor = DarkSurface
                            )
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "${(layer.opacity.coerceIn(0f, 1f) * 100).roundToInt()}%",
                            color = TextDimmed,
                            fontSize = 9.sp
                        )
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
            LayerMiniButton("⇓", enabled = viewModel.currentLayerIndex > 0, onClick = viewModel::mergeCurrentLayerDown)
        }
    }
}

@Composable
private fun LayerMiniButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) DarkSurfaceVariant else DarkSurfaceVariant.copy(alpha = 0.35f))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = if (enabled) TextPrimary else TextDimmed, fontSize = 10.sp)
    }
}
