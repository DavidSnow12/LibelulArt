package com.animation.libelulart.ui.toolbar

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.SliderThumb
import com.animation.libelulart.ui.theme.SliderTrack
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.viewmodel.AnimationViewModel

@Composable
internal fun BrushTuningPanel(
    tool: DrawingTool,
    viewModel: AnimationViewModel,
    presetBaseName: String,
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF2A2B2E))
            .border(1.dp, DividerColor.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Ajustes tecnicos", color = TextPrimary, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
        Text(
            if (tool == DrawingTool.PEN) "Presion, suavizado y forma para lineart" else "Presion y dinamica para brochas",
            color = TextSecondary,
            fontSize = 9.sp
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BrushActionChip(label = "Importar textura", onClick = onImportTexture)
            if (viewModel.brushSettings.customTexturePath != null) {
                BrushActionChip(label = "Procedural", onClick = onClearTexture)
            }
            if (viewModel.brushBrowserCategory != BrushBrowserCategory.USER_BRUSHES) {
                BrushActionChip(label = "Guardar preset", accent = true) {
                    viewModel.saveCurrentAsPreset(presetBaseName)
                }
            }

            HorizontalDivider(color = DividerColor.copy(alpha = 0.35f))

            BrushToggleRow(
                title = "Presion en tamano",
                checked = viewModel.brushSettings.pressureSizeEnabled,
                onToggle = { viewModel.setPressureSizeEnabled(!viewModel.brushSettings.pressureSizeEnabled) }
            )
            BrushToggleRow(
                title = "Presion en opacidad",
                checked = viewModel.brushSettings.pressureOpacityEnabled,
                onToggle = { viewModel.setPressureOpacityEnabled(!viewModel.brushSettings.pressureOpacityEnabled) }
            )

            BrushSliderRow(
                label = "Stabilization (Lazy Mouse)",
                value = viewModel.brushSettings.stabilization,
                onValueChange = viewModel::updateBrushStabilization
            )
            BrushSliderRow(
                label = "Smoothing",
                value = viewModel.brushSettings.smoothing,
                onValueChange = viewModel::updateBrushSmoothing
            )
            BrushSliderRow(
                label = "Spacing",
                value = viewModel.brushSettings.spacing,
                onValueChange = viewModel::updateBrushSpacing
            )

            Text("Forma del brush", color = TextSecondary, fontSize = 11.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrushShapeButton(label = "Round", shape = BrushShape.ROUND, selected = viewModel.brushSettings.shape == BrushShape.ROUND, onClick = { viewModel.setBrushShape(BrushShape.ROUND) }, modifier = Modifier.weight(1f))
                BrushShapeButton(label = "Square", shape = BrushShape.SQUARE, selected = viewModel.brushSettings.shape == BrushShape.SQUARE, onClick = { viewModel.setBrushShape(BrushShape.SQUARE) }, modifier = Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrushShapeButton(label = "Calligraphy", shape = BrushShape.CALLIGRAPHY, selected = viewModel.brushSettings.shape == BrushShape.CALLIGRAPHY, onClick = { viewModel.setBrushShape(BrushShape.CALLIGRAPHY) }, modifier = Modifier.weight(1f))
                BrushShapeButton(label = "Marker", shape = BrushShape.MARKER, selected = viewModel.brushSettings.shape == BrushShape.MARKER, onClick = { viewModel.setBrushShape(BrushShape.MARKER) }, modifier = Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrushShapeButton(label = "Pencil", shape = BrushShape.PENCIL, selected = viewModel.brushSettings.shape == BrushShape.PENCIL, onClick = { viewModel.setBrushShape(BrushShape.PENCIL) }, modifier = Modifier.weight(1f))
                BrushShapeButton(label = "Airbrush", shape = BrushShape.AIRBRUSH, selected = viewModel.brushSettings.shape == BrushShape.AIRBRUSH, onClick = { viewModel.setBrushShape(BrushShape.AIRBRUSH) }, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun BrushToggleRow(
    title: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.6f))
            .clickable(onClick = onToggle)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(if (checked) "ON" else "OFF", color = if (checked) AccentPink else TextSecondary, fontSize = 10.sp)
    }
}

@Composable
internal fun BrushSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val normalizedValue = if (value < 0.02f) 0f else value
    val animatedValue by animateFloatAsState(targetValue = normalizedValue, label = "brushSliderValue:$label")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text(String.format("%.0f%%", animatedValue * 100f), color = TextSecondary, fontSize = 10.sp)
        }
        Slider(
            value = animatedValue,
            onValueChange = onValueChange,
            colors = SliderDefaults.colors(
                thumbColor = SliderThumb,
                activeTrackColor = AccentPink,
                inactiveTrackColor = SliderTrack
            )
        )
    }
}

@Composable
internal fun BrushShapeButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.65f))
            .border(width = if (selected) 1.dp else 0.dp, color = if (selected) AccentPink else Color.Transparent, shape = RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) AccentPink else TextPrimary, fontSize = 11.sp)
    }
}

@Composable
internal fun BrushShapeButton(
    label: String,
    shape: BrushShape,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor by animateColorAsState(
        targetValue = if (selected) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.65f),
        label = "brushShapeBackground:$label"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) AccentPink else Color.Transparent,
        label = "brushShapeBorder:$label"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(backgroundColor)
            .border(width = if (selected) 1.dp else 0.dp, color = borderColor, shape = RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            BrushPresetShapeIcon(shape = shape, tint = if (selected) AccentPink else TextSecondary)
            Text(label, color = if (selected) AccentPink else TextPrimary, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun BrushActionChip(
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (accent) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.75f))
            .border(1.dp, if (accent) AccentPink else DividerColor.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(text = label, color = if (accent) AccentPink else TextPrimary, fontSize = 9.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    }
}

@Composable
internal fun BrushPresetShapeIcon(
    shape: BrushShape,
    tint: Color,
    modifier: Modifier = Modifier.size(14.dp)
) {
    Canvas(modifier = modifier) {
        when (shape) {
            BrushShape.ROUND -> drawCircle(color = tint, radius = size.minDimension * 0.28f)
            BrushShape.SQUARE -> drawRect(
                color = tint,
                topLeft = Offset(size.width * 0.25f, size.height * 0.25f),
                size = Size(size.width * 0.5f, size.height * 0.5f)
            )
            BrushShape.CALLIGRAPHY -> drawLine(
                color = tint,
                start = Offset(size.width * 0.25f, size.height * 0.75f),
                end = Offset(size.width * 0.75f, size.height * 0.25f),
                strokeWidth = size.minDimension * 0.22f
            )
            BrushShape.MARKER -> drawRoundRect(
                color = tint,
                topLeft = Offset(size.width * 0.18f, size.height * 0.3f),
                size = Size(size.width * 0.64f, size.height * 0.4f),
                cornerRadius = CornerRadius(size.minDimension * 0.12f)
            )
            BrushShape.PENCIL -> drawLine(
                color = tint,
                start = Offset(size.width * 0.2f, size.height * 0.8f),
                end = Offset(size.width * 0.8f, size.height * 0.2f),
                strokeWidth = size.minDimension * 0.12f
            )
            BrushShape.AIRBRUSH -> drawCircle(
                color = tint,
                radius = size.minDimension * 0.26f,
                style = Stroke(width = size.minDimension * 0.12f)
            )
        }
    }
}
