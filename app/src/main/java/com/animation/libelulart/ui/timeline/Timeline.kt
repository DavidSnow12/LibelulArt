package com.animation.libelulart.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineGeometry
import com.animation.libelulart.timeline.TimelineGestureMode
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineViewportState
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

private val RULER_HEIGHT = 34.dp
private val TIMELINE_ROW_HEIGHT = 64.dp
private val TIMELINE_GRID_PADDING = 12.dp
private val TIMELINE_VERTICAL_SPACING = 8.dp
private val FPS_PRESETS = listOf(8, 12, 24, 30)
private val TIMELINE_BUTTON_SIZE = 32.dp
private val PLAYHEAD_HIT_WIDTH = 38.dp
private val PLAYHEAD_GRIP_WIDTH = 22.dp
private val PLAYHEAD_GRIP_HEIGHT = 14.dp
private val ONION_COLOR_PRESETS = listOf(
    0xFFFF6B8A,
    0xFFFF9F43,
    0xFFFFE66D,
    0xFF6BCB77,
    0xFF4D96FF,
    0xFFB983FF,
    0xFF000000
)
private val BLOCK_DRAG_EXCLUSION = 18.dp
private val TIMELINE_AUTO_SCROLL_EDGE = 44.dp
private val TIMELINE_AUTO_SCROLL_STEP = 28.dp
private const val TIMELINE_PAN_LOCK_SLOP_PX = 10f
private const val TIMELINE_ZOOM_LOCK_SLOP = 0.035f
private const val EXTRA_TIMELINE_COLUMNS = 6
private const val EXTRA_TIMELINE_ROWS = 3

@Composable
fun Timeline(
    viewModel: AnimationViewModel,
    timelineHeight: Dp,
    onHeightChange: (Float) -> Unit,
    showLayersPanel: Boolean = false,
    onToggleLayersPanel: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val timelineVersion = viewModel.timelineVersion
    val renderState = viewModel.getTimelineRenderState()
    val placements = renderState.placements
    val blocksById = viewModel.getBlocks().associateBy { it.id }
    val frameSlotWidth = BASE_FRAME_WIDTH * viewModel.getTimelineFrameSlotMultiplier()
    val totalColumns = maxOf(
        viewModel.getFrameCount() + EXTRA_TIMELINE_COLUMNS,
        (placements.maxOfOrNull { it.timeIndex + viewModel.getBlockDurationUnits(it.blockId) } ?: 1) + 4
    )
    val totalRows = maxOf(3, (placements.maxOfOrNull { it.laneIndex } ?: 0) + EXTRA_TIMELINE_ROWS)
    val contentWidth = (TIMELINE_GRID_PADDING * 2) + (frameSlotWidth * totalColumns)
    val contentHeight = (TIMELINE_GRID_PADDING * 2) +
        (TIMELINE_ROW_HEIGHT * totalRows) +
        (TIMELINE_VERTICAL_SPACING * (totalRows - 1).coerceAtLeast(0))

    var fpsMenuExpanded by remember { mutableStateOf(false) }
    var frameActionsMenuExpanded by remember { mutableStateOf(false) }
    var onionMenuExpanded by remember { mutableStateOf(false) }

    val toggleFpsMenu = {
        fpsMenuExpanded = !fpsMenuExpanded
        if (fpsMenuExpanded) frameActionsMenuExpanded = false
        if (fpsMenuExpanded) onionMenuExpanded = false
    }
    val toggleFrameActionsMenu = {
        frameActionsMenuExpanded = !frameActionsMenuExpanded
        if (frameActionsMenuExpanded) fpsMenuExpanded = false
        if (frameActionsMenuExpanded) onionMenuExpanded = false
    }
    val openOnionMenu = {
        onionMenuExpanded = true
        fpsMenuExpanded = false
        frameActionsMenuExpanded = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(timelineHeight)
            .background(DarkBackground)
    ) {
        TimelineResizeHandle(onHeightChange = onHeightChange)
        TimelineHeader(
            viewModel = viewModel,
            showLayersPanel = showLayersPanel,
            onToggleLayersPanel = onToggleLayersPanel,
            onionMenuExpanded = onionMenuExpanded,
            frameActionsMenuExpanded = frameActionsMenuExpanded,
            fpsMenuExpanded = fpsMenuExpanded,
            onOpenOnionMenu = openOnionMenu,
            onToggleFrameActionsMenu = toggleFrameActionsMenu,
            onToggleFpsMenu = toggleFpsMenu,
            onDismissOnionMenu = { onionMenuExpanded = false },
            onDismissFrameActionsMenu = { frameActionsMenuExpanded = false },
            onDismissFpsMenu = { fpsMenuExpanded = false }
        )
        TimelineRuler(
            viewModel = viewModel,
            totalColumns = totalColumns,
            contentWidth = contentWidth,
            frameSlotWidth = frameSlotWidth,
            viewport = renderState.viewport,
            modifier = Modifier.fillMaxWidth().height(RULER_HEIGHT).background(DarkBackground)
        )
        TimelineSurface(
            viewModel = viewModel,
            blocksById = blocksById,
            placements = placements,
            totalColumns = totalColumns,
            totalRows = totalRows,
            frameSlotWidth = frameSlotWidth,
            contentWidth = contentWidth,
            contentHeight = contentHeight,
            viewport = renderState.viewport,
            modifier = Modifier.fillMaxWidth().weight(1f).background(DarkPanel)
        )
        TimelineFooter(
            timestamp = viewModel.getTimestamp(),
            fps = viewModel.project.fps,
            onToggleFpsMenu = toggleFpsMenu
        )
    }
}

@Composable
private fun TimelineResizeHandle(onHeightChange: (Float) -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(12.dp).pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                if (dragAmount.y != 0f) onHeightChange(-dragAmount.y)
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier.width(48.dp).height(4.dp)
                .background(DividerColor, RoundedCornerShape(999.dp))
        )
    }
}

@Composable
private fun TimelineHeader(
    viewModel: AnimationViewModel,
    showLayersPanel: Boolean,
    onToggleLayersPanel: () -> Unit,
    onionMenuExpanded: Boolean,
    frameActionsMenuExpanded: Boolean,
    fpsMenuExpanded: Boolean,
    onOpenOnionMenu: () -> Unit,
    onToggleFrameActionsMenu: () -> Unit,
    onToggleFpsMenu: () -> Unit,
    onDismissOnionMenu: () -> Unit,
    onDismissFrameActionsMenu: () -> Unit,
    onDismissFpsMenu: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = viewModel.project.name,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        TimelineIconButton(
            icon = if (viewModel.isPlaying) TimelineIcons.Pause else TimelineIcons.Play,
            contentDescription = "Play",
            active = viewModel.isPlaying,
            onClick = viewModel::togglePlayback
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.OnionSkin,
            contentDescription = "Onion Skin",
            active = viewModel.onionSkinSettings.enabled,
            onClick = viewModel::toggleOnionSkin,
            onLongClick = onOpenOnionMenu
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.Layers,
            contentDescription = "Layers",
            active = showLayersPanel,
            onClick = onToggleLayersPanel
        )
        Spacer(modifier = Modifier.width(6.dp))
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TimelineIconButton(
                    icon = TimelineIcons.FrameActions,
                    contentDescription = "Frame Actions",
                    onClick = onToggleFrameActionsMenu
                )
                Spacer(modifier = Modifier.width(6.dp))
                TimelineIconButton(
                    icon = TimelineIcons.Fps,
                    contentDescription = "FPS",
                    isWide = true,
                    onClick = onToggleFpsMenu
                )
            }

            DropdownMenu(
                modifier = Modifier.background(DarkPanel),
                expanded = onionMenuExpanded,
                onDismissRequest = onDismissOnionMenu,
                offset = DpOffset(x = (-186).dp, y = 8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .width(242.dp)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Onion Skin",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Activado", color = TextDimmed, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Switch(
                            checked = viewModel.onionSkinSettings.enabled,
                            onCheckedChange = { viewModel.setOnionSkinEnabled(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    OnionSliderRow(
                        label = "Frames previos",
                        valueText = viewModel.onionSkinSettings.previousFrames.toString(),
                        value = viewModel.onionSkinSettings.previousFrames.toFloat(),
                        valueRange = 1f..5f,
                        onValueChange = { viewModel.setOnionSkinPreviousFrames(it.roundToInt().coerceIn(1, 5)) }
                    )
                    OnionSliderRow(
                        label = "Frames proximos",
                        valueText = viewModel.onionSkinSettings.nextFrames.toString(),
                        value = viewModel.onionSkinSettings.nextFrames.toFloat(),
                        valueRange = 1f..5f,
                        onValueChange = { viewModel.setOnionSkinNextFrames(it.roundToInt().coerceIn(1, 5)) }
                    )
                    OnionSliderRow(
                        label = "Opacidad previa",
                        valueText = "${(viewModel.onionSkinSettings.previousOpacity * 100f).roundToInt()}%",
                        value = viewModel.onionSkinSettings.previousOpacity,
                        valueRange = 0f..1f,
                        onValueChange = { viewModel.setOnionSkinPreviousOpacity(it) }
                    )
                    OnionSliderRow(
                        label = "Opacidad proxima",
                        valueText = "${(viewModel.onionSkinSettings.nextOpacity * 100f).roundToInt()}%",
                        value = viewModel.onionSkinSettings.nextOpacity,
                        valueRange = 0f..1f,
                        onValueChange = { viewModel.setOnionSkinNextOpacity(it) }
                    )
                    Text("Color previo", color = TextDimmed, fontSize = 10.sp)
                    OnionColorRow(
                        selectedColor = viewModel.onionSkinSettings.previousColor,
                        onColorSelected = viewModel::setOnionSkinPreviousColor
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Color proximo", color = TextDimmed, fontSize = 10.sp)
                    OnionColorRow(
                        selectedColor = viewModel.onionSkinSettings.nextColor,
                        onColorSelected = viewModel::setOnionSkinNextColor
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Mantener presionado: 500 ms",
                        color = TextDimmed.copy(alpha = 0.72f),
                        fontSize = 9.sp
                    )
                }
            }

            DropdownMenu(
                expanded = frameActionsMenuExpanded,
                onDismissRequest = onDismissFrameActionsMenu,
                offset = DpOffset(x = (-56).dp, y = (-146).dp)
            ) {
                DropdownMenuItem(
                    text = { Text("Agregar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.addFrame()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Duplicar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.duplicateFrame()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Borrar frame") },
                    onClick = {
                        onDismissFrameActionsMenu()
                        viewModel.deleteFrame()
                    }
                )
            }

            DropdownMenu(
                expanded = fpsMenuExpanded,
                onDismissRequest = onDismissFpsMenu,
                offset = DpOffset(x = 0.dp, y = (-196).dp)
            ) {
                FPS_PRESETS.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text("$preset FPS") },
                        onClick = {
                            onDismissFpsMenu()
                            viewModel.updateCurrentProjectFps(preset)
                        }
                    )
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun TimelineIconButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    isWide: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(width = if (isWide) 42.dp else TIMELINE_BUTTON_SIZE, height = TIMELINE_BUTTON_SIZE)
            .background(if (active) AccentPink.copy(alpha = 0.18f) else DarkSurface, RoundedCornerShape(11.dp))
            .border(
                1.dp,
                if (active) AccentPink.copy(alpha = 0.95f) else DividerColor.copy(alpha = 0.35f),
                RoundedCornerShape(11.dp)
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) AccentPink else TextPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun OnionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextDimmed, fontSize = 10.sp, modifier = Modifier.weight(1f))
            Text(valueText, color = TextPrimary, fontSize = 10.sp)
        }
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = AccentPink,
                activeTrackColor = AccentPink.copy(alpha = 0.9f),
                inactiveTrackColor = DividerColor.copy(alpha = 0.6f)
            )
        )
    }
}

@Composable
private fun OnionColorRow(
    selectedColor: Int,
    onColorSelected: (Int) -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ONION_COLOR_PRESETS.forEach { colorValue ->
            val selected = selectedColor == colorValue.toInt()
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(20.dp)
                    .background(Color(colorValue), CircleShape)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) AccentPink else DividerColor,
                        shape = CircleShape
                    )
                    .clickable { onColorSelected(colorValue.toInt()) }
            )
        }
    }
}

@Composable
private fun TimelineRuler(
    viewModel: AnimationViewModel,
    totalColumns: Int,
    contentWidth: Dp,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val playheadHitWidthPx = with(density) { PLAYHEAD_HIT_WIDTH.toPx() }
    val playheadGripWidthPx = with(density) { PLAYHEAD_GRIP_WIDTH.toPx() }
    val playheadGeometry = TimelineGeometry(slotWidthPx, 0f, 0f, paddingPx)
    val latestTotalColumns by rememberUpdatedState(totalColumns)

    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val transformModifier = rememberTimelineTransformModifier(
            viewModel = viewModel,
            viewport = viewport,
            contentWidthPx = contentWidthPx,
            contentHeightPx = with(density) { RULER_HEIGHT.toPx() },
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = with(density) { RULER_HEIGHT.toPx() },
            allowVerticalPan = false
        )
        val playheadX = paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - viewport.scrollX
        val firstVisibleColumn = ((viewport.scrollX - paddingPx) / slotWidthPx).toInt().coerceAtLeast(0)
        val lastVisibleColumn = ceil((viewport.scrollX + viewportWidthPx - paddingPx) / slotWidthPx)
            .toInt().coerceAtMost(totalColumns - 1)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(transformModifier)
                .pointerInput(slotWidthPx, paddingPx) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        val pointerId = down.id
                        val startPosition = down.position
                        val dynamicMaxSlot = (latestTotalColumns - 1).coerceAtLeast(0).toFloat()
                        viewModel.clearStaleTimelineInteractionLock()

                        val viewportNow = viewModel.timelineViewport
                        val playheadCenterViewportX =
                            paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - viewportNow.scrollX
                        val playheadHit = abs(startPosition.x - playheadCenterViewportX) <= (playheadHitWidthPx * 0.5f)

                        if (playheadHit) {
                            val anchorPx = playheadCenterViewportX - startPosition.x
                            val startSlot = TimelineLayoutEngine.clampSlot(
                                TimelineLayoutEngine.playheadSlotFromContentX(
                                contentX = viewportNow.scrollX + playheadCenterViewportX,
                                geometry = playheadGeometry
                                ),
                                dynamicMaxSlot
                            )
                            if (!viewModel.beginPlayheadScrub(startSlot, anchorPx)) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginPlayheadScrub(startSlot, anchorPx)) return@awaitEachGesture
                            }

                            try {
                                down.consume()

                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    val liveViewport = viewModel.timelineViewport
                                    val liveAnchor = viewModel.timelineScrubSession?.playheadDragAnchorPx ?: anchorPx
                                    val playheadCenterX = change.position.x + liveAnchor
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = liveViewport.scrollX + playheadCenterX,
                                            geometry = playheadGeometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.updatePlayheadScrub(slot)
                                    change.consume()
                                }
                            } finally {
                                viewModel.endPlayheadScrub()
                            }
                            return@awaitEachGesture
                        }

                        viewModel.clearStaleTimelineInteractionLock()
                        if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                            return@awaitEachGesture
                        }

                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (!moved) {
                                    val tapViewport = viewModel.timelineViewport
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = tapViewport.scrollX + change.position.x,
                                            geometry = playheadGeometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.selectFrameAtSlot(slot)
                                    change.consume()
                                }
                                return@awaitEachGesture
                            }
                            if (!moved && (change.position - startPosition).getDistance() > 6f) {
                                moved = true
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (column in firstVisibleColumn..lastVisibleColumn) {
                    val x = paddingPx + (column * slotWidthPx) - viewport.scrollX
                    drawLine(DividerColor.copy(alpha = 0.28f), Offset(x, 0f), Offset(x, size.height), 1f)
                }
            }
            for (column in firstVisibleColumn..lastVisibleColumn) {
                val screenX = paddingPx + (column * slotWidthPx) - viewport.scrollX
                Box(
                    modifier = Modifier.offset { IntOffset(screenX.roundToInt(), 0) }.width(frameSlotWidth).fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${column + 1}",
                        color = if (column == viewModel.currentFrameIndex) AccentPink else TextDimmed,
                        fontSize = 10.sp,
                        fontWeight = if (column == viewModel.currentFrameIndex) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
            Box(
                modifier = Modifier.offset { IntOffset((playheadX - 1f).roundToInt(), 0) }
                    .width(2.dp).fillMaxSize().background(AccentPink).zIndex(2f)
            )
            Box(
                modifier = Modifier.offset {
                    IntOffset(
                        x = (playheadX - (playheadGripWidthPx * 0.5f)).roundToInt(),
                        y = with(density) { 2.dp.roundToPx() }
                    )
                }
                    .width(PLAYHEAD_GRIP_WIDTH)
                    .height(PLAYHEAD_GRIP_HEIGHT)
                    .background(AccentPink, RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp, topStart = 6.dp, topEnd = 6.dp))
                    .border(1.dp, AccentPink.copy(alpha = 0.95f), RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp, topStart = 6.dp, topEnd = 6.dp))
                    .zIndex(4f)
            )
        }
    }
}

@Composable
private fun TimelineSurface(
    viewModel: AnimationViewModel,
    blocksById: Map<Long, TimelineBlock>,
    placements: List<TimelineBlockPlacement>,
    totalColumns: Int,
    totalRows: Int,
    frameSlotWidth: Dp,
    contentWidth: Dp,
    contentHeight: Dp,
    viewport: TimelineViewportState,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val rowHeightPx = with(density) { TIMELINE_ROW_HEIGHT.toPx() }
    val rowSpacingPx = with(density) { TIMELINE_VERTICAL_SPACING.toPx() }
    val contentWidthPx = with(density) { contentWidth.toPx() }
    val contentHeightPx = with(density) { contentHeight.toPx() }
    val geometry = TimelineGeometry(slotWidthPx, rowHeightPx, rowSpacingPx, paddingPx)
    val latestPlacements by rememberUpdatedState(placements)
    val latestBlocksById by rememberUpdatedState(blocksById)
    val latestTotalColumns by rememberUpdatedState(totalColumns)
    val autoScrollEdgePx = with(density) { TIMELINE_AUTO_SCROLL_EDGE.toPx() }
    val autoScrollStepPx = with(density) { TIMELINE_AUTO_SCROLL_STEP.toPx() }
    val dragExclusionPx = with(density) { BLOCK_DRAG_EXCLUSION.toPx() }
    BoxWithConstraints(modifier = modifier.clipToBounds()) {
        val viewportWidthPx = with(density) { maxWidth.toPx() }
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val transformModifier = rememberTimelineTransformModifier(
            viewModel = viewModel,
            viewport = viewport,
            contentWidthPx = contentWidthPx,
            contentHeightPx = contentHeightPx,
            viewportWidthPx = viewportWidthPx,
            viewportHeightPx = viewportHeightPx,
            allowVerticalPan = true
        )

        LaunchedEffect(contentWidthPx, contentHeightPx, viewportWidthPx, viewportHeightPx, viewport) {
            val clamped = TimelineLayoutEngine.clampViewport(
                viewport = viewport,
                contentWidthPx = contentWidthPx,
                contentHeightPx = contentHeightPx,
                viewportWidthPx = viewportWidthPx,
                viewportHeightPx = viewportHeightPx
            )
            if (clamped != viewport) {
                viewModel.updateTimelineViewport(clamped.scrollX, clamped.scrollY, clamped.zoom)
            }
        }

        val playheadX = paddingPx + ((viewModel.getEffectivePlayheadSlot() + 0.5f) * slotWidthPx) - viewport.scrollX
        val rowStep = rowHeightPx + rowSpacingPx
        val firstVisibleColumn = ((viewport.scrollX - paddingPx) / slotWidthPx).toInt().coerceAtLeast(0)
        val lastVisibleColumn = ceil((viewport.scrollX + viewportWidthPx - paddingPx) / slotWidthPx)
            .toInt().coerceAtMost(totalColumns)
        val firstVisibleRow = ((viewport.scrollY - paddingPx) / rowStep).toInt().coerceAtLeast(0)
        val lastVisibleRow = ceil((viewport.scrollY + viewportHeightPx - paddingPx) / rowStep)
            .toInt().coerceAtMost(totalRows)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(transformModifier)
                .pointerInput(slotWidthPx, rowHeightPx, rowSpacingPx, paddingPx) {
                    awaitEachGesture {
                        val downEvent = awaitPointerEvent(PointerEventPass.Initial)
                        val down = downEvent.changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
                        val pointerId = down.id
                        val startViewportPosition = down.position
                        val dynamicMaxSlot = (latestTotalColumns - 1).coerceAtLeast(0).toFloat()
                        viewModel.clearStaleTimelineInteractionLock()
                        val startViewport = viewModel.timelineViewport
                        val downContentX = startViewport.scrollX + startViewportPosition.x
                        val downContentY = startViewport.scrollY + startViewportPosition.y
                        val downHit = TimelineLayoutEngine.hitTestBlock(
                            placements = latestPlacements,
                            blocksById = latestBlocksById,
                            contentX = downContentX,
                            contentY = downContentY,
                            geometry = geometry
                        )

                        val isResizeZone = downHit != null &&
                            TimelineLayoutEngine.hitTestResizeGrip(
                                hit = downHit,
                                contentX = downContentX,
                                gripWidthPx = dragExclusionPx
                            )

                        if (isResizeZone) {
                            if (
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE &&
                                viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                            ) {
                                return@awaitEachGesture
                            }
                            if (!viewModel.beginBlockResize(
                                    blockId = downHit.blockId,
                                    startTimeIndex = downHit.placement.timeIndex,
                                    initialDurationUnits = viewModel.getBlockDurationUnits(downHit.blockId),
                                    anchorLeftContentX = downHit.leftPx,
                                    initialPointerContentX = downContentX,
                                    laneIndex = downHit.placement.laneIndex
                                )
                            ) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginBlockResize(
                                        blockId = downHit.blockId,
                                        startTimeIndex = downHit.placement.timeIndex,
                                        initialDurationUnits = viewModel.getBlockDurationUnits(downHit.blockId),
                                        anchorLeftContentX = downHit.leftPx,
                                        initialPointerContentX = downContentX,
                                        laneIndex = downHit.placement.laneIndex
                                    )
                                ) {
                                    return@awaitEachGesture
                                }
                            }

                            if (viewModel.currentBlockId != downHit.blockId) {
                                viewModel.selectBlock(downHit.blockId)
                            }

                            try {
                                down.consume()
                                viewModel.updateBlockResize(downContentX, slotWidthPx)
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    if (event.changes.count { it.pressed } >= 2) break

                                    var liveViewport = viewModel.timelineViewport
                                    val autoScroll = TimelineLayoutEngine.computeAutoScrollDelta(
                                        pointerViewportX = change.position.x,
                                        pointerViewportY = change.position.y,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        edgeThresholdPx = autoScrollEdgePx,
                                        maxStepPx = autoScrollStepPx,
                                        allowVertical = false
                                    )
                                    if (autoScroll != Offset.Zero) {
                                        viewModel.updateTimelineViewport(
                                            scrollX = liveViewport.scrollX + autoScroll.x,
                                            scrollY = liveViewport.scrollY,
                                            zoom = liveViewport.zoom
                                        )
                                        liveViewport = viewModel.timelineViewport
                                    }

                                    val pointerContentX = liveViewport.scrollX + change.position.x
                                    viewModel.updateBlockResize(pointerContentX, slotWidthPx)
                                    change.consume()
                                }
                            } finally {
                                if (viewModel.timelineResizeSession?.blockId == downHit.blockId) {
                                    viewModel.endBlockResize()
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_RESIZE) {
                            return@awaitEachGesture
                        }

                        if (downHit != null) {
                            if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                                return@awaitEachGesture
                            }

                            val pointerOffsetInBlock = Offset(
                                x = (downContentX - downHit.leftPx).coerceIn(0f, downHit.widthPx),
                                y = (downContentY - downHit.topPx).coerceIn(0f, downHit.heightPx)
                            )
                            if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                viewModel.clearStaleTimelineInteractionLock()
                                if (!viewModel.beginBlockDrag(downHit.blockId, pointerOffsetInBlock)) {
                                    return@awaitEachGesture
                                }
                            }
                            viewModel.selectBlock(downHit.blockId)
                            var didMove = false
                            try {
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                                    if (!change.pressed) break
                                    if (event.changes.count { it.pressed } >= 2) {
                                        break
                                    }

                                    val liveViewport = viewModel.timelineViewport
                                    val pointerContentX = liveViewport.scrollX + change.position.x
                                    val pointerContentY = liveViewport.scrollY + change.position.y
                                    val targetLeft = pointerContentX - pointerOffsetInBlock.x
                                    val targetTop = pointerContentY - pointerOffsetInBlock.y
                                    val targetSlot = TimelineLayoutEngine.blockSlotFromContentX(targetLeft, geometry)
                                    val targetLane = TimelineLayoutEngine.laneFromContentY(targetTop, geometry)
                                    viewModel.updateBlockDrag(targetSlot, targetLane)

                                    val autoScroll = TimelineLayoutEngine.computeAutoScrollDelta(
                                        pointerViewportX = change.position.x,
                                        pointerViewportY = change.position.y,
                                        viewportWidthPx = viewportWidthPx,
                                        viewportHeightPx = viewportHeightPx,
                                        edgeThresholdPx = autoScrollEdgePx,
                                        maxStepPx = autoScrollStepPx,
                                        allowVertical = true
                                    )
                                    if (autoScroll != Offset.Zero) {
                                        viewModel.updateTimelineViewport(
                                            scrollX = liveViewport.scrollX + autoScroll.x,
                                            scrollY = liveViewport.scrollY + autoScroll.y,
                                            zoom = liveViewport.zoom
                                        )
                                    }

                                    if (!didMove && (change.position - startViewportPosition).getDistance() > 2f) {
                                        didMove = true
                                    }
                                    if (autoScroll != Offset.Zero) {
                                        didMove = true
                                    }
                                    change.consume()
                                }
                            } finally {
                                val activeDragBlock = viewModel.timelineDragSession?.draggedBlockId
                                if (activeDragBlock == downHit.blockId) {
                                    if (didMove) {
                                        viewModel.endBlockDrag()
                                    } else {
                                        viewModel.cancelBlockDrag()
                                        viewModel.selectBlock(downHit.blockId)
                                    }
                                }
                            }
                            return@awaitEachGesture
                        }

                        if (viewModel.activeTimelineInteraction != TimelineActiveInteraction.NONE) {
                            return@awaitEachGesture
                        }

                        var moved = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                if (!moved) {
                                    val liveViewport = viewModel.timelineViewport
                                    val slot = TimelineLayoutEngine.clampSlot(
                                        TimelineLayoutEngine.playheadSlotFromContentX(
                                            contentX = liveViewport.scrollX + change.position.x,
                                            geometry = geometry
                                        ),
                                        dynamicMaxSlot
                                    )
                                    viewModel.selectFrameAtSlot(slot)
                                    change.consume()
                                }
                                break
                            }
                            if (!moved && (change.position - startViewportPosition).getDistance() > 6f) {
                                moved = true
                            }
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                for (column in firstVisibleColumn..lastVisibleColumn) {
                    val x = paddingPx + (column * slotWidthPx) - viewport.scrollX
                    drawLine(
                        color = DividerColor.copy(alpha = if (column == viewModel.currentFrameIndex) 0.56f else 0.22f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = if (column == viewModel.currentFrameIndex) 2f else 1f
                    )
                }
                for (row in firstVisibleRow..lastVisibleRow) {
                    val y = paddingPx + (row * rowStep) - viewport.scrollY
                    drawLine(
                        color = DividerColor.copy(alpha = 0.18f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                }
                drawRect(color = DividerColor.copy(alpha = 0.22f), style = Stroke(width = 1f))
            }

            Box(
                modifier = Modifier.offset { IntOffset((playheadX - 1f).roundToInt(), 0) }
                    .width(2.dp).fillMaxSize().background(AccentPink.copy(alpha = 0.95f)).zIndex(1f)
            )

            val stablePlacements = placements.sortedWith(
                compareBy<TimelineBlockPlacement> { it.laneIndex }
                    .thenBy { it.timeIndex }
                    .thenBy { it.zOrder }
                    .thenBy { it.blockId }
            )
            stablePlacements.forEach { placement ->
                key(placement.blockId, placement.timeIndex, viewModel.getBlockDurationUnits(placement.blockId)) {
                    val block = blocksById[placement.blockId]
                    if (block != null) {
                        val blockLeftPx = TimelineLayoutEngine.blockLeftPx(placement, geometry)
                        val blockTopPx = TimelineLayoutEngine.blockTopPx(placement, geometry)
                        val blockRightPx = blockLeftPx + (viewModel.getBlockDurationUnits(block.id) * slotWidthPx)
                        val blockBottomPx = blockTopPx + rowHeightPx
                        val shouldCull = viewModel.activeTimelineInteraction != TimelineActiveInteraction.BLOCK_RESIZE
                        val isVisible = !shouldCull ||
                            (
                                blockRightPx >= viewport.scrollX - slotWidthPx &&
                                    blockLeftPx <= viewport.scrollX + viewportWidthPx + slotWidthPx &&
                                    blockBottomPx >= viewport.scrollY - rowHeightPx &&
                                    blockTopPx <= viewport.scrollY + viewportHeightPx + rowHeightPx
                                )

                        if (isVisible) {
                            TimelineBlockCard(
                                viewModel = viewModel,
                                block = block,
                                placement = placement,
                                geometry = geometry,
                                frameSlotWidth = frameSlotWidth,
                                viewport = viewport,
                                viewportWidthPx = viewportWidthPx
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineBlockCard(
    viewModel: AnimationViewModel,
    block: TimelineBlock,
    placement: TimelineBlockPlacement,
    geometry: TimelineGeometry,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    viewportWidthPx: Float
) {
    val blockLeftContentPx = TimelineLayoutEngine.blockLeftPx(placement, geometry)
    val baseLeftPx = TimelineLayoutEngine.blockLeftPx(placement, geometry) - viewport.scrollX
    val baseTopPx = TimelineLayoutEngine.blockTopPx(placement, geometry) - viewport.scrollY
    val isSelected = viewModel.currentBlockId == block.id
    val durationUnits = viewModel.getBlockDurationUnits(block.id)
    val blockWidthPx = durationUnits * geometry.slotWidthPx

    Box(
        modifier = Modifier
            .zIndex(if (isSelected) 4f else 2f)
            .offset {
                IntOffset(
                    x = baseLeftPx.roundToInt(),
                    y = baseTopPx.roundToInt()
                )
            }
    ) {
        Box(modifier = Modifier.height(TIMELINE_ROW_HEIGHT)) {
            FrameThumbnail(
                previewKey = viewModel.getBlockPreviewCacheKey(block.id),
                bitmapProvider = { viewModel.renderBlockComposite(block.id) },
                isSelected = isSelected,
                isDragging = viewModel.activeTimelineInteraction == TimelineActiveInteraction.BLOCK_DRAG && isSelected,
                frameIndex = placement.timeIndex,
                durationUnits = durationUnits,
                frameSlotWidth = frameSlotWidth,
                showResizeRight = true,
                blockWidthPx = blockWidthPx,
                viewportScrollX = viewport.scrollX,
                viewportWidthPx = viewportWidthPx,
                blockLeftContentPx = blockLeftContentPx,
                onClick = {},
            )

            Box(
                modifier = Modifier.offset(x = 8.dp, y = 6.dp).size(24.dp)
                    .background(
                        if (isSelected) AccentPink.copy(alpha = 0.22f) else DarkSurface.copy(alpha = 0.85f),
                        CircleShape
                    )
                    .border(
                        1.dp,
                        if (isSelected) AccentPink.copy(alpha = 0.95f) else DividerColor.copy(alpha = 0.25f),
                        CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "${placement.laneIndex + 1}",
                    color = if (isSelected) AccentPink else TextDimmed,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun rememberTimelineTransformModifier(
    viewModel: AnimationViewModel,
    viewport: TimelineViewportState,
    contentWidthPx: Float,
    contentHeightPx: Float,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    allowVerticalPan: Boolean
): Modifier {
    val currentViewport by rememberUpdatedState(viewport)
    val updateViewport by rememberUpdatedState(viewModel::updateTimelineViewport)
    val beginTimelineTransform by rememberUpdatedState(viewModel::beginTimelineTransform)
    val endTimelineTransform by rememberUpdatedState(viewModel::endTimelineTransform)

    return Modifier.pointerInput(contentWidthPx, contentHeightPx, viewportWidthPx, viewportHeightPx, allowVerticalPan) {
        awaitEachGesture {
            val activePointers = mutableMapOf<PointerId, Offset>()
            var previousCentroid: Offset? = null
            var previousSpan: Float? = null
            var gestureViewport = currentViewport
            var gestureContentWidthPx = contentWidthPx
            var gestureMode = TimelineGestureMode.NONE
            var ownsTransform = false

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                event.changes.forEach { change ->
                    if (change.pressed) {
                        activePointers[change.id] = change.position
                    } else {
                        activePointers.remove(change.id)
                    }
                }

                if (activePointers.size >= 2) {
                    if (!ownsTransform) {
                        if (!beginTimelineTransform()) {
                            previousCentroid = null
                            previousSpan = null
                            continue
                        }
                        ownsTransform = true
                    }
                    val centroid = activePointers.values.fold(Offset.Zero) { acc, offset -> acc + offset } /
                        activePointers.size.toFloat()
                    val span = TimelineLayoutEngine.averageDistanceToCentroid(activePointers.values, centroid)
                    val lastCentroid = previousCentroid
                    val lastSpan = previousSpan
                    if (lastCentroid != null && lastSpan != null) {
                        val centroidDelta = centroid - lastCentroid
                        val panDistance = centroidDelta.getDistance()
                        val zoomChange = span / lastSpan
                        val zoomDelta = abs(1f - zoomChange)

                        if (gestureMode == TimelineGestureMode.NONE) {
                            val panScore = panDistance / TIMELINE_PAN_LOCK_SLOP_PX
                            val zoomScore = zoomDelta / TIMELINE_ZOOM_LOCK_SLOP
                            gestureMode = when {
                                zoomScore > 1f && zoomScore >= panScore -> TimelineGestureMode.ZOOM_LOCKED
                                panScore > 1f -> TimelineGestureMode.PAN_LOCKED
                                else -> TimelineGestureMode.NONE
                            }
                        }

                        val updatedViewport = when (gestureMode) {
                            TimelineGestureMode.PAN_LOCKED -> {
                                TimelineLayoutEngine.clampViewport(
                                    viewport = TimelineViewportState(
                                        scrollX = gestureViewport.scrollX + (lastCentroid.x - centroid.x),
                                        scrollY = if (allowVerticalPan) gestureViewport.scrollY + (lastCentroid.y - centroid.y) else gestureViewport.scrollY,
                                        zoom = gestureViewport.zoom
                                    ),
                                    contentWidthPx = gestureContentWidthPx,
                                    contentHeightPx = contentHeightPx,
                                    viewportWidthPx = viewportWidthPx,
                                    viewportHeightPx = viewportHeightPx
                                )
                            }

                            TimelineGestureMode.ZOOM_LOCKED -> {
                                val transformed = TimelineLayoutEngine.transformViewport(
                                    viewport = gestureViewport,
                                    previousCentroid = lastCentroid,
                                    currentCentroid = centroid,
                                    zoomChange = zoomChange,
                                    contentWidthPx = gestureContentWidthPx,
                                    contentHeightPx = contentHeightPx,
                                    viewportWidthPx = viewportWidthPx,
                                    viewportHeightPx = viewportHeightPx,
                                    allowVerticalPan = allowVerticalPan
                                )
                                val widthScale = transformed.zoom / gestureViewport.zoom.coerceAtLeast(0.35f)
                                gestureContentWidthPx *= widthScale
                                transformed
                            }

                            TimelineGestureMode.NONE -> gestureViewport
                        }

                        if (gestureMode != TimelineGestureMode.NONE && updatedViewport != gestureViewport) {
                            gestureViewport = updatedViewport
                            updateViewport(updatedViewport.scrollX, updatedViewport.scrollY, updatedViewport.zoom)
                            event.changes.filter { it.pressed }.forEach { it.consume() }
                        }
                    }
                    previousCentroid = centroid
                    previousSpan = span
                } else {
                    if (activePointers.isEmpty()) break
                    previousCentroid = null
                    previousSpan = null
                    gestureMode = TimelineGestureMode.NONE
                }
            }
            if (ownsTransform) {
                endTimelineTransform()
            }
        }
    }
}

@Composable
private fun TimelineFooter(timestamp: String, fps: Int, onToggleFpsMenu: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = timestamp,
            color = TextDimmed,
            fontSize = 10.sp,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier.background(DarkSurfaceVariant, RoundedCornerShape(10.dp))
                .clickable(onClick = onToggleFpsMenu)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = "FPS $fps",
                color = AccentPink,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
