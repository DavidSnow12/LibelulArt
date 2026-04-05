package com.animation.libelulart.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.brush.brushSizeFromSlider
import com.animation.libelulart.data.brush.brushSizeToSlider
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.SliderThumb
import com.animation.libelulart.ui.theme.SliderTrack
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.viewmodel.AnimationViewModel

/**
 * Vertical sliders on the left side for opacity and brush size.
 * Styled as dark vertical rectangle controls like in Procreate Dreams.
 * bottomPadding auto-adjusts to match the timeline height.
 */
@Composable
fun BrushSliders(
    viewModel: AnimationViewModel,
    bottomPadding: Dp = 0.dp,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(48.dp)
            .padding(top = 8.dp, bottom = bottomPadding + 8.dp, start = 4.dp, end = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Opacity slider
        VerticalSliderControl(
            value = viewModel.brushOpacity,
            onValueChange = { viewModel.updateBrushOpacity(it) },
            label = "Op",
            modifier = Modifier.weight(1f)
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Size slider
        VerticalSliderControl(
            value = brushSizeToSlider(viewModel.brushSize),
            onValueChange = { viewModel.updateBrushSize(brushSizeFromSlider(it)) },
            label = "Sz",
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun VerticalSliderControl(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(DarkSurface)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Vertical slider - rotated horizontal slider
        Box(
            modifier = Modifier
                .weight(1f)
                .width(28.dp),
            contentAlignment = Alignment.Center
        ) {
            Slider(
                value = value.coerceIn(0f, 1f),
                onValueChange = onValueChange,
                modifier = Modifier
                    .graphicsLayer {
                        rotationZ = -90f
                        transformOrigin = TransformOrigin.Center
                    }
                    .layout { measurable, constraints ->
                        // Swap width/height for vertical layout
                        val placeable = measurable.measure(
                            constraints.copy(
                                minWidth = constraints.minHeight,
                                maxWidth = constraints.maxHeight,
                                minHeight = constraints.minWidth,
                                maxHeight = constraints.maxWidth
                            )
                        )
                        layout(placeable.height, placeable.width) {
                            placeable.place(
                                x = -(placeable.width / 2 - placeable.height / 2),
                                y = -(placeable.height / 2 - placeable.width / 2)
                            )
                        }
                    },
                colors = SliderDefaults.colors(
                    thumbColor = SliderThumb,
                    activeTrackColor = AccentPink,
                    inactiveTrackColor = SliderTrack
                )
            )
        }

        Text(
            text = label,
            color = TextDimmed,
            fontSize = 8.sp
        )
    }
}
