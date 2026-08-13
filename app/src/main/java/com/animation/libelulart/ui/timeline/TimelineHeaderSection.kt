package com.animation.libelulart.ui.timeline

// T-26: extracted from Timeline.kt for maintainability.
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.model.TimelineBlock
import com.animation.libelulart.model.TimelineMarker
import com.animation.libelulart.timeline.TimelineActiveInteraction
import com.animation.libelulart.timeline.TimelineBoxSelectionSession
import com.animation.libelulart.timeline.TimelineBlockPlacement
import com.animation.libelulart.timeline.TimelineDetailMode
import com.animation.libelulart.timeline.TimelineGeometry
import com.animation.libelulart.timeline.TimelineLayoutEngine
import com.animation.libelulart.timeline.TimelineRangeHandle
import com.animation.libelulart.timeline.TimelineViewportState
import com.animation.libelulart.ui.preview.PreviewBitmapCache
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.AudioTeal
import com.animation.libelulart.ui.theme.AudioTealDim
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.ErrorRed
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import android.os.SystemClock
@Composable
internal fun TimelineResizeHandle(
    onHeightChange: (Float) -> Unit,
    onHeightChangeFinished: () -> Unit = {}
) {
    val handleCoordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .onGloballyPositioned { handleCoordinates[0] = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    fun fingerWindowY(localY: Float): Float? {
                        val coords = handleCoordinates[0] ?: return null
                        if (!coords.isAttached) return null
                        return timelineFingerWindowY(coords.positionInWindow().y, localY)
                    }
                    val startFingerY = fingerWindowY(down.position.y) ?: return@awaitEachGesture
                    var appliedDelta = 0f
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            onHeightChangeFinished()
                            break
                        }
                        val nowY = fingerWindowY(change.position.y)
                        if (nowY != null) {
                            val totalDelta = timelineHeightDeltaFromFingerWindow(startFingerY, nowY)
                            val step = totalDelta - appliedDelta
                            appliedDelta = totalDelta
                            if (step != 0f) onHeightChange(step)
                        }
                        change.consume()
                    }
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
internal fun TimelineHeader(
    viewModel: AnimationViewModel,
    showLayersPanel: Boolean,
    onToggleLayersPanel: () -> Unit,
    onionMenuExpanded: Boolean,
    onOpenOnionMenu: () -> Unit,
    onDismissOnionMenu: () -> Unit,
) {
    val selectionModeActive = viewModel.isTimelineSelectionMode
    val rangeStart = viewModel.rangeStartSlot
    val rangeEnd = viewModel.rangeEndSlot
    val rangeLabel = when {
        rangeStart != null && rangeEnd != null -> {
            val start = kotlin.math.min(rangeStart, rangeEnd) + 1
            val end = kotlin.math.max(rangeStart, rangeEnd) + 1
            "Rango: $start-$end"
        }
        rangeStart != null -> "Rango: ${rangeStart + 1}-..."
        else -> null
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.TIMELINE_HEADER)
            .padding(horizontal = 12.dp, vertical = 8.dp),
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
            icon = TimelineIcons.SkipPrevious,
            contentDescription = "Anterior",
            testTag = UiTestTags.TIMELINE_STEP_BACK,
            onClick = viewModel::stepFrameBackward,
            onLongClick = viewModel::jumpToSceneStart,
            longPressTimeoutMs = 350L
        )
        Spacer(modifier = Modifier.width(4.dp))
        TimelineIconButton(
            icon = if (viewModel.isPlaying) TimelineIcons.Pause else TimelineIcons.Play,
            contentDescription = "Play",
            testTag = UiTestTags.TIMELINE_PLAY,
            active = viewModel.isPlaying,
            onClick = viewModel::togglePlayback
        )
        Spacer(modifier = Modifier.width(4.dp))
        TimelineIconButton(
            icon = TimelineIcons.SkipNext,
            contentDescription = "Siguiente",
            testTag = UiTestTags.TIMELINE_STEP_FORWARD,
            onClick = viewModel::stepFrameForward,
            onLongClick = viewModel::jumpToSceneEnd,
            longPressTimeoutMs = 350L
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.OnionSkin,
            contentDescription = "Onion Skin",
            testTag = UiTestTags.TIMELINE_ONION,
            active = viewModel.onionSkinSettings.enabled,
            onClick = viewModel::toggleOnionSkin,
            onLongClick = onOpenOnionMenu
        )
        Spacer(modifier = Modifier.width(6.dp))
        // Sprint0 T-7: toggle audio scrub audition. When off, dragging the
        // playhead over audio clips moves silently — useful when nudging
        // the playhead near a marker without wanting to hear every frame
        // burst. Active state mirrors the AudioTeal accent for affinity.
        TimelineHeaderActionChip(
            label = if (viewModel.audioScrubAudition) "Scrub On" else "Scrub Off",
            testTag = "timeline_scrub_audition",
            active = viewModel.audioScrubAudition,
            onClick = viewModel::toggleAudioScrubAudition
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineIconButton(
            icon = TimelineIcons.Layers,
            contentDescription = "Layers",
            testTag = UiTestTags.TIMELINE_LAYERS,
            active = showLayersPanel,
            onClick = onToggleLayersPanel
        )
        Spacer(modifier = Modifier.width(6.dp))
        TimelineHeaderActionChip(
            label = if (selectionModeActive) "Seleccion (${viewModel.getSelectedBlockCount()})" else "Seleccion",
            testTag = UiTestTags.TIMELINE_SELECTION,
            active = selectionModeActive,
            onClick = {
                if (selectionModeActive) {
                    viewModel.exitTimelineSelectionMode()
                } else {
                    viewModel.enterTimelineSelectionMode()
                }
            }
        )
        Spacer(modifier = Modifier.width(6.dp))
        if (selectionModeActive) {
            // Sprint2 T-11: marquee mode — touched (intersect) vs enclosed (contain)
            TimelineHeaderActionChip(
                label = when (viewModel.boxSelectionMode) {
                    com.animation.libelulart.timeline.TimelineBoxSelectionMode.INTERSECT -> "Toca"
                    com.animation.libelulart.timeline.TimelineBoxSelectionMode.CONTAIN -> "Enci"
                },
                testTag = UiTestTags.TIMELINE_BOX_MODE,
                active = true,
                onClick = viewModel::toggleBoxSelectionMode
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Rango",
                testTag = UiTestTags.TIMELINE_RANGE,
                active = viewModel.isTimelineRangeMode,
                onClick = {
                    if (viewModel.isTimelineRangeMode) {
                        viewModel.exitTimelineRangeMode()
                    } else {
                        viewModel.enterTimelineRangeMode()
                    }
                }
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Ripple",
                testTag = UiTestTags.TIMELINE_RIPPLE,
                active = viewModel.isTimelineRippleMode,
                onClick = viewModel::toggleTimelineRippleMode
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (rangeStart != null || rangeEnd != null || viewModel.isTimelineRangeMode) {
                // Sprint2 T-4: loop playback inside A/B range brackets
                TimelineHeaderActionChip(
                    label = if (viewModel.isLoopRangeEnabled) "Loop AB" else "Loop Off",
                    testTag = UiTestTags.TIMELINE_LOOP_RANGE,
                    active = viewModel.isLoopRangeEnabled && rangeStart != null && rangeEnd != null,
                    onClick = viewModel::toggleLoopRangeEnabled
                )
                Spacer(modifier = Modifier.width(6.dp))
                TimelineHeaderActionChip(
                    label = "Limpiar",
                    testTag = UiTestTags.TIMELINE_CLEAR_RANGE,
                    onClick = viewModel::clearRangeSelection
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            TimelineHeaderActionChip(
                label = "Duplicar",
                testTag = UiTestTags.TIMELINE_DUPLICATE_SELECTION,
                onClick = viewModel::duplicateSelectedBlocks
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Borrar",
                testTag = UiTestTags.TIMELINE_DELETE_SELECTION,
                onClick = viewModel::deleteSelectedBlocks
            )
            Spacer(modifier = Modifier.width(6.dp))
            TimelineHeaderActionChip(
                label = "Cancelar",
                testTag = UiTestTags.TIMELINE_CANCEL_SELECTION,
                onClick = viewModel::exitTimelineSelectionMode
            )
            Spacer(modifier = Modifier.width(6.dp))
            if (rangeLabel != null) {
                Text(
                    text = rangeLabel,
                    color = AccentPink.copy(alpha = 0.9f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
        }
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!selectionModeActive) {
                    TimelineIconButton(
                        icon = TimelineIcons.FrameActions,
                        contentDescription = "Agregar frame",
                        testTag = UiTestTags.TIMELINE_ADD_FRAME,
                        onClick = viewModel::addFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TimelineIconButton(
                        icon = TimelineIcons.DuplicateFrame,
                        contentDescription = "Duplicar frame",
                        testTag = UiTestTags.TIMELINE_DUPLICATE_FRAME,
                        onClick = viewModel::duplicateFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TimelineIconButton(
                        icon = TimelineIcons.DeleteFrame,
                        contentDescription = "Borrar frame",
                        testTag = UiTestTags.TIMELINE_DELETE_FRAME,
                        isDestructive = true,
                        onClick = viewModel::deleteFrame
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    // Sprint2 T-16: split active block at playhead
                    TimelineHeaderActionChip(
                        label = "Split",
                        testTag = UiTestTags.TIMELINE_SPLIT_BLOCK,
                        onClick = { viewModel.splitBlockAtPlayhead() }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    // Sprint2 T-10: cycle color label of focused block
                    TimelineHeaderActionChip(
                        label = "Color",
                        testTag = UiTestTags.TIMELINE_CYCLE_LABEL_COLOR,
                        onClick = {
                            viewModel.currentBlockId?.let { viewModel.cycleBlockLabelColor(it) }
                        }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TimelineHeaderActionChip(
                        label = "Marcador",
                        testTag = UiTestTags.TIMELINE_ADD_MARKER,
                        active = viewModel.isMarkerPlacementMode,
                        onClick = viewModel::toggleMarkerPlacementMode
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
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
                    // Sprint2 T-18: onion range 0–20 (was 1–5)
                    OnionSliderRow(
                        label = "Frames previos",
                        valueText = viewModel.onionSkinSettings.previousFrames.toString(),
                        value = viewModel.onionSkinSettings.previousFrames.toFloat(),
                        valueRange = 0f..20f,
                        onValueChange = {
                            viewModel.setOnionSkinPreviousFrames(it.roundToInt().coerceIn(0, 20))
                        }
                    )
                    OnionSliderRow(
                        label = "Frames proximos",
                        valueText = viewModel.onionSkinSettings.nextFrames.toString(),
                        value = viewModel.onionSkinSettings.nextFrames.toFloat(),
                        valueRange = 0f..20f,
                        onValueChange = {
                            viewModel.setOnionSkinNextFrames(it.roundToInt().coerceIn(0, 20))
                        }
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
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Silueta cámara", color = TextDimmed, fontSize = 11.sp)
                            Text(
                                text = "Oscurece fuera del encuadre",
                                color = TextDimmed.copy(alpha = 0.65f),
                                fontSize = 9.sp
                            )
                        }
                        Switch(
                            checked = viewModel.onionSkinSettings.showCameraSilhouette,
                            onCheckedChange = { viewModel.setShowCameraSilhouette(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    // Sprint2 T-5: per-scene onion options
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Siempre encima", color = TextDimmed, fontSize = 11.sp)
                            Text(
                                text = "Onion por encima del dibujo",
                                color = TextDimmed.copy(alpha = 0.65f),
                                fontSize = 9.sp
                            )
                        }
                        Switch(
                            checked = viewModel.onionSkinSettings.alwaysOnTop,
                            onCheckedChange = { viewModel.setOnionSkinAlwaysOnTop(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Color match line", color = TextDimmed, fontSize = 11.sp)
                            Text(
                                text = "Lavado ligero (menos tinte)",
                                color = TextDimmed.copy(alpha = 0.65f),
                                fontSize = 9.sp
                            )
                        }
                        Switch(
                            checked = viewModel.onionSkinSettings.colorMatchLine,
                            onCheckedChange = { viewModel.setOnionSkinColorMatchLine(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    // Sprint2 T-18: onion only on distinct key cels
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Solo keyframes", color = TextDimmed, fontSize = 11.sp)
                            Text(
                                text = "Omite holds; usa cels distintos",
                                color = TextDimmed.copy(alpha = 0.65f),
                                fontSize = 9.sp
                            )
                        }
                        Switch(
                            checked = viewModel.onionSkinSettings.keyframesOnly,
                            onCheckedChange = { viewModel.setOnionSkinKeyframesOnly(it) }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Ajustes de cebolla por escena · Long-press: menú",
                        color = TextDimmed.copy(alpha = 0.72f),
                        fontSize = 9.sp
                    )
                }
            }
        }
    }
}

@Composable
internal fun TimelineHeaderActionChip(
    label: String,
    testTag: String,
    active: Boolean = false,
    leadingIcon: ImageVector? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (active) AccentPink.copy(alpha = 0.16f) else DarkSurfaceVariant.copy(alpha = 0.92f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = 1.dp,
                color = if (active) AccentPink.copy(alpha = 0.88f) else DividerColor.copy(alpha = 0.28f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = if (active) AccentPink else TextPrimary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            color = if (active) AccentPink else TextPrimary,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun TimelineIconButton(
    icon: ImageVector,
    contentDescription: String,
    testTag: String,
    active: Boolean = false,
    isWide: Boolean = false,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    /** Custom long-press delay; null uses Compose default (~500ms). */
    longPressTimeoutMs: Long? = null
) {
    val backgroundColor = when {
        isDestructive && active -> Color(0x55FF6B6B)
        isDestructive -> Color(0x22FF6B6B)
        active -> AccentPink.copy(alpha = 0.18f)
        else -> DarkSurface
    }
    val borderColor = when {
        isDestructive && active -> ErrorRed
        isDestructive -> Color(0xCCFF6B6B)
        active -> AccentPink.copy(alpha = 0.95f)
        else -> DividerColor.copy(alpha = 0.35f)
    }
    val iconTint = when {
        isDestructive -> ErrorRed
        active -> AccentPink
        else -> TextPrimary
    }
    val haptic = LocalHapticFeedback.current

    val clickModifier = if (onLongClick != null && longPressTimeoutMs != null) {
        Modifier.pointerInput(onClick, onLongClick, longPressTimeoutMs) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val pointerId = down.id
                val start = down.position
                var longFired = false
                val result = withTimeoutOrNull(longPressTimeoutMs) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == pointerId }
                            ?: return@withTimeoutOrNull "cancel"
                        if (!change.pressed) return@withTimeoutOrNull "up"
                        if ((change.position - start).getDistance() > 18f) {
                            return@withTimeoutOrNull "cancel"
                        }
                        change.consume()
                    }
                    @Suppress("UNREACHABLE_CODE")
                    "cancel"
                }
                if (result == null) {
                    longFired = true
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) break
                        change.consume()
                    }
                } else if (result == "up" && !longFired) {
                    onClick()
                }
            }
        }
    } else {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    }

    Box(
        modifier = Modifier
            .testTag(testTag)
            .size(width = if (isWide) 42.dp else TIMELINE_BUTTON_SIZE, height = TIMELINE_BUTTON_SIZE)
            .background(backgroundColor, RoundedCornerShape(11.dp))
            .border(
                1.dp,
                borderColor,
                RoundedCornerShape(11.dp)
            )
            .then(clickModifier),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
internal fun OnionSliderRow(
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
internal fun OnionColorRow(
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

