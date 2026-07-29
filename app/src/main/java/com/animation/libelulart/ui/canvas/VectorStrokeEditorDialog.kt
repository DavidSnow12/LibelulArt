package com.animation.libelulart.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.R
import com.animation.libelulart.model.VectorStroke
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary

/**
 * D-22: re-edit color/size/opacity of the last vectorized stroke, then
 * re-rasterize via undo+replay.
 */
@Composable
fun VectorStrokeEditorDialog(
    stroke: VectorStroke,
    onDismiss: () -> Unit,
    onApply: (color: Int, size: Float, opacity: Float) -> Unit
) {
    var color by remember(stroke.id) { mutableIntStateOf(stroke.color) }
    var size by remember(stroke.id) { mutableFloatStateOf(stroke.size) }
    var opacity by remember(stroke.id) { mutableFloatStateOf(stroke.opacity) }

    val swatches = remember(stroke.color) {
        listOf(
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFFE53935.toInt(),
            0xFF1E88E5.toInt(),
            0xFF43A047.toInt(),
            0xFFFDD835.toInt(),
            stroke.color
        ).distinct()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .fillMaxWidth(0.9f)
            .testTag(UiTestTags.VECTOR_STROKE_EDITOR),
        containerColor = DarkSurface,
        title = {
            Text(
                stringResource(R.string.vector_stroke_editor_title),
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(
                        R.string.vector_stroke_editor_meta,
                        stroke.points.size,
                        stroke.tool.name
                    ),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    swatches.forEach { swatch ->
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
                Text(
                    stringResource(R.string.vector_stroke_size, size.toInt()),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Slider(
                    value = size,
                    onValueChange = { size = it },
                    valueRange = 1f..80f,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentPink,
                        activeTrackColor = AccentPink
                    )
                )
                Text(
                    stringResource(
                        R.string.vector_stroke_opacity,
                        (opacity * 100).toInt()
                    ),
                    color = TextSecondary,
                    fontSize = 11.sp
                )
                Slider(
                    value = opacity,
                    onValueChange = { opacity = it },
                    valueRange = 0.05f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = AccentPink,
                        activeTrackColor = AccentPink
                    )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1A1A1A))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Box(
                        modifier = Modifier
                            .size(
                                height = (size * 0.35f).coerceIn(2f, 28f).dp,
                                width = 48.dp
                            )
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(color).copy(alpha = opacity))
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(color, size, opacity) }) {
                Text(stringResource(R.string.vector_stroke_reapply), color = AccentPink)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_close), color = TextSecondary)
            }
        }
    )
}
