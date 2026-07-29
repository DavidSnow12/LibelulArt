package com.animation.libelulart.ui.timeline

// T-26: extracted from Timeline.kt for maintainability.
// Sprint2 T-8 / T-17: marker lane + long-press edit (name / color / delete).
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.model.TimelineMarker
import com.animation.libelulart.timeline.TimelineViewportState
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun TimelineMarkerLane(
    viewModel: AnimationViewModel,
    frameSlotWidth: Dp,
    viewport: TimelineViewportState,
    renderOffsetX: Float,
    firstVisibleColumn: Int,
    lastVisibleColumn: Int,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val paddingPx = with(density) { TIMELINE_GRID_PADDING.toPx() }
    val slotWidthPx = with(density) { frameSlotWidth.toPx() }
    val effectiveScrollX = viewport.scrollX - renderOffsetX

    val markers = viewModel.getMarkersForCurrentScene()
    val markersBySlot = remember(markers, viewModel.timelineVersion) {
        markers.associateBy { it.timeSlot }
    }

    var editingMarker by remember { mutableStateOf<TimelineMarker?>(null) }

    Box(modifier = modifier.clipToBounds().testTag(UiTestTags.TIMELINE_MARKER_LANE)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawLine(
                color = DividerColor.copy(alpha = 0.25f),
                start = Offset(0f, 0f),
                end = Offset(size.width, 0f),
                strokeWidth = 1f
            )
        }

        for (column in firstVisibleColumn..lastVisibleColumn) {
            val marker = markersBySlot[column] ?: continue
            val screenX = paddingPx + (column * slotWidthPx) - effectiveScrollX

            Box(
                modifier = Modifier
                    .offset { IntOffset(screenX.roundToInt(), 0) }
                    .width(frameSlotWidth.coerceAtLeast(14.dp))
                    .height(MARKER_LANE_HEIGHT)
                    .zIndex(1f)
                    .testTag(UiTestTags.timelineMarker(marker.id))
                    .combinedClickable(
                        onClick = { editingMarker = marker },
                        onLongClick = { editingMarker = marker }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val r = size.width / 2f
                    val path = androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx, cy - r)
                        lineTo(cx + r, cy)
                        lineTo(cx, cy + r)
                        lineTo(cx - r, cy)
                        close()
                    }
                    drawPath(path, Color(marker.color))
                }
            }
        }

        // Tap empty slot → add marker
        Box(
            modifier = Modifier
                .fillMaxSize()
                .zIndex(0f)
                .pointerInput(slotWidthPx, paddingPx, effectiveScrollX, markersBySlot) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            val tapContentX = effectiveScrollX + up.position.x
                            val slot = ((tapContentX - paddingPx) / slotWidthPx).toInt()
                                .coerceAtLeast(0)
                            if (markersBySlot[slot] == null) {
                                viewModel.addMarker(
                                    timeSlot = slot,
                                    name = "Marcador ${slot + 1}"
                                )
                            }
                        }
                    }
                }
        )
    }

    editingMarker?.let { marker ->
        MarkerEditDialog(
            marker = marker,
            onDismiss = { editingMarker = null },
            onSave = { name, color ->
                viewModel.updateMarker(marker.id, name = name, color = color)
                editingMarker = null
            },
            onDelete = {
                viewModel.removeMarker(marker.id)
                editingMarker = null
            }
        )
    }
}

@Composable
private fun MarkerEditDialog(
    marker: TimelineMarker,
    onDismiss: () -> Unit,
    onSave: (name: String, color: Int) -> Unit,
    onDelete: () -> Unit
) {
    var name by remember(marker.id) { mutableStateOf(marker.name) }
    var color by remember(marker.id) { mutableIntStateOf(marker.color) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(UiTestTags.TIMELINE_MARKER_EDIT_DIALOG),
        containerColor = DarkSurface,
        title = {
            Text(
                text = "Editar marcador · frame ${marker.timeSlot + 1}",
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre", color = TextDimmed) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.TIMELINE_MARKER_EDIT_NAME),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentPink,
                        unfocusedBorderColor = DividerColor,
                        cursorColor = AccentPink,
                        focusedLabelColor = AccentPink,
                        unfocusedLabelColor = TextDimmed
                    )
                )
                Text("Color", color = TextDimmed, fontSize = 11.sp)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    MARKER_COLOR_PRESETS.forEach { swatch ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(swatch))
                                .border(
                                    width = if (swatch == color) 2.dp else 1.dp,
                                    color = if (swatch == color) {
                                        AccentPink
                                    } else {
                                        Color.White.copy(alpha = 0.25f)
                                    },
                                    shape = CircleShape
                                )
                                .clickable { color = swatch }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name.trim(), color) },
                modifier = Modifier.testTag(UiTestTags.TIMELINE_MARKER_EDIT_SAVE)
            ) {
                Text("Guardar", color = AccentPink)
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag(UiTestTags.TIMELINE_MARKER_EDIT_DELETE)
                ) {
                    Text("Eliminar", color = Color(0xFFFF8A80))
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(onClick = onDismiss) {
                    Text("Cancelar", color = TextDimmed)
                }
            }
        }
    )
}
