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
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.DynamicsChannel
import com.animation.libelulart.model.DynamicsCurve
import com.animation.libelulart.model.FillStyle
import com.animation.libelulart.model.LassoShape
import com.animation.libelulart.model.LayerBlendMode
import com.animation.libelulart.model.SelectionCombineMode
import androidx.compose.foundation.horizontalScroll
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
    var dynamicsChannel by remember { mutableStateOf(DynamicsChannel.SIZE) }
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

            // Sprint5 D-8: multi-channel dynamics curve editor
            Text("Dinamicas (Sprint 5)", color = TextPrimary, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                DynamicsChannel.entries.forEach { ch ->
                    BrushActionChip(
                        label = ch.labelEs.take(4),
                        accent = dynamicsChannel == ch,
                        onClick = { dynamicsChannel = ch }
                    )
                }
            }
            val (cx, cy) = when (dynamicsChannel) {
                DynamicsChannel.SIZE -> viewModel.brushSettings.sizeCurveX to viewModel.brushSettings.sizeCurveY
                DynamicsChannel.OPACITY -> viewModel.brushSettings.opacityCurveX to viewModel.brushSettings.opacityCurveY
                DynamicsChannel.FLOW -> viewModel.brushSettings.flowCurveX to viewModel.brushSettings.flowCurveY
                DynamicsChannel.SCATTER -> viewModel.brushSettings.scatterCurveX to viewModel.brushSettings.scatterCurveY
                DynamicsChannel.ROTATION -> viewModel.brushSettings.rotationCurveX to viewModel.brushSettings.rotationCurveY
            }
            DynamicsCurveEditor(
                curveX = cx,
                curveY = cy,
                onChange = { x, y -> viewModel.updateDynamicsCurve(dynamicsChannel, x, y) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            )
            // Sprint5 D-9 / D-10 / D-13
            BrushSliderRow(
                label = "Velocidad → tamaño",
                value = viewModel.brushSettings.velocitySizeAmount,
                onValueChange = viewModel::updateVelocitySizeAmount
            )
            BrushSliderRow(
                label = "Tilt → tamaño",
                value = viewModel.brushSettings.tiltSizeAmount,
                onValueChange = viewModel::updateTiltSizeAmount
            )
            BrushSliderRow(
                label = "Scatter",
                value = viewModel.brushSettings.scatterAmount,
                onValueChange = viewModel::updateScatterAmount
            )
            // Sprint5 D-13: shape dynamics
            BrushSliderRow(
                label = "Size jitter",
                value = viewModel.brushSettings.sizeJitter,
                onValueChange = viewModel::updateSizeJitter
            )
            BrushSliderRow(
                label = "Rot. jitter",
                value = viewModel.brushSettings.rotationJitter,
                onValueChange = viewModel::updateRotationJitter
            )
            BrushSliderRow(
                label = "Stamp count",
                value = ((viewModel.brushSettings.stampCount - 1).coerceIn(0, 7) / 7f),
                onValueChange = viewModel::updateStampCount
            )
            // Sprint5 D-32 / D-33 / D-34
            BrushSliderRow(
                label = "Path smooth",
                value = viewModel.brushSettings.pathSmoothAmount,
                onValueChange = viewModel::updatePathSmoothAmount
            )
            if (tool == DrawingTool.PEN || tool == DrawingTool.BRUSH) {
                BrushSliderRow(
                    label = "Wet edge",
                    value = viewModel.brushSettings.wetEdge,
                    onValueChange = viewModel::updateWetEdge
                )
                BrushSliderRow(
                    label = "Dual brush",
                    value = viewModel.brushSettings.dualBrushAmount,
                    onValueChange = viewModel::updateDualBrushAmount
                )
            }
            // Sprint5 D-28: Bézier pen (node path)
            if (tool == DrawingTool.PEN) {
                BrushToggleRow(
                    title = "Pluma Bézier (toques)",
                    checked = viewModel.brushSettings.bezierPenMode,
                    onToggle = {
                        viewModel.setBezierPenMode(!viewModel.brushSettings.bezierPenMode)
                    }
                )
            }
            // Sprint5 D-12: color jitter (pen/brush)
            if (tool == DrawingTool.PEN || tool == DrawingTool.BRUSH) {
                Text("Color jitter", color = TextSecondary, fontSize = 11.sp)
                BrushSliderRow(
                    label = "Hue",
                    value = viewModel.brushSettings.hueJitter,
                    onValueChange = viewModel::updateHueJitter
                )
                BrushSliderRow(
                    label = "Saturación",
                    value = viewModel.brushSettings.satJitter,
                    onValueChange = viewModel::updateSatJitter
                )
                BrushSliderRow(
                    label = "Luminancia",
                    value = viewModel.brushSettings.lumJitter,
                    onValueChange = viewModel::updateLumJitter
                )
            }

            // Sprint5 D-11: stroke blend (pen/brush)
            if (tool == DrawingTool.PEN || tool == DrawingTool.BRUSH) {
                Text("Mezcla del trazo", color = TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        LayerBlendMode.NORMAL,
                        LayerBlendMode.MULTIPLY,
                        LayerBlendMode.SCREEN,
                        LayerBlendMode.OVERLAY,
                        LayerBlendMode.ADD,
                        LayerBlendMode.DARKEN,
                        LayerBlendMode.LIGHTEN,
                        LayerBlendMode.SOFT_LIGHT
                    ).forEach { mode ->
                        BrushActionChip(
                            label = mode.labelEs,
                            accent = viewModel.brushSettings.strokeBlendMode == mode,
                            onClick = { viewModel.setStrokeBlendMode(mode) }
                        )
                    }
                }
            }

            // Sprint5 D-14: smudge strength
            if (tool == DrawingTool.SMUDGE) {
                BrushSliderRow(
                    label = "Fuerza smudge",
                    value = viewModel.brushSettings.smudgeStrength,
                    onValueChange = viewModel::updateSmudgeStrength
                )
            }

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

            // Sprint1 D-2 / D-7 + Sprint5 D-18: fill controls
            if (tool == DrawingTool.FILL || tool == DrawingTool.MAGIC_WAND) {
                if (tool == DrawingTool.FILL) {
                    Text("Estilo de relleno", color = TextSecondary, fontSize = 11.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FillStyle.entries.forEach { style ->
                            BrushActionChip(
                                label = style.labelEs,
                                accent = viewModel.brushSettings.fillStyle == style,
                                onClick = { viewModel.setFillStyle(style) }
                            )
                        }
                    }
                    if (viewModel.brushSettings.fillStyle != FillStyle.SOLID) {
                        Text(
                            "Arrastra en el lienzo · fin = color actual del picker como final",
                            color = TextSecondary,
                            fontSize = 9.sp
                        )
                        BrushActionChip(
                            label = "Fin = color actual",
                            accent = true,
                            onClick = {
                                viewModel.setGradientColorEnd(viewModel.brushSettings.color)
                            }
                        )
                    }
                }
                BrushSliderRow(
                    label = "Fill Tolerance",
                    value = viewModel.brushSettings.fillTolerance / 255f,
                    onValueChange = {
                        viewModel.setBrushFillTolerance(
                            (it * 255f).toInt().coerceIn(0, 255)
                        )
                    }
                )
                BrushToggleRow(
                    title = "Sample Merged",
                    checked = viewModel.brushSettings.fillSampleMerged,
                    onToggle = {
                        viewModel.setFillSampleMerged(!viewModel.brushSettings.fillSampleMerged)
                    }
                )
                BrushToggleRow(
                    title = "8-Connected",
                    checked = viewModel.brushSettings.fillEightConnected,
                    onToggle = {
                        viewModel.setFillEightConnected(!viewModel.brushSettings.fillEightConnected)
                    }
                )
            }

            // Sprint1 D-5: eraser hardness (soft → hard edge)
            if (tool == DrawingTool.ERASER) {
                BrushSliderRow(
                    label = "Hardness",
                    value = viewModel.brushSettings.eraserHardness,
                    onValueChange = viewModel::setEraserHardness
                )
            }

            // Sprint5 D-16: selection combine (lasso + wand)
            if (tool == DrawingTool.LASSO || tool == DrawingTool.MAGIC_WAND) {
                Text("Combinar selección", color = TextSecondary, fontSize = 11.sp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SelectionCombineMode.entries.forEach { mode ->
                        BrushActionChip(
                            label = mode.labelEs,
                            accent = viewModel.brushSettings.selectionCombineMode == mode,
                            onClick = { viewModel.setSelectionCombineMode(mode) }
                        )
                    }
                }
            }

            // Sprint1 D-3: lasso geometry modes
            if (tool == DrawingTool.LASSO) {
                Text("Forma del lazo", color = TextSecondary, fontSize = 11.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrushShapeButton(
                        label = "Free",
                        selected = viewModel.brushSettings.lassoShape == LassoShape.FREEHAND,
                        onClick = { viewModel.setLassoShape(LassoShape.FREEHAND) },
                        modifier = Modifier.weight(1f)
                    )
                    BrushShapeButton(
                        label = "Rect",
                        selected = viewModel.brushSettings.lassoShape == LassoShape.RECTANGLE,
                        onClick = { viewModel.setLassoShape(LassoShape.RECTANGLE) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrushShapeButton(
                        label = "Elipse",
                        selected = viewModel.brushSettings.lassoShape == LassoShape.ELLIPSE,
                        onClick = { viewModel.setLassoShape(LassoShape.ELLIPSE) },
                        modifier = Modifier.weight(1f)
                    )
                    BrushShapeButton(
                        label = "Poly",
                        selected = viewModel.brushSettings.lassoShape == LassoShape.POLYGON,
                        onClick = { viewModel.setLassoShape(LassoShape.POLYGON) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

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
private fun DynamicsCurvePad(
    curveX: Float,
    curveY: Float,
    onChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E1F22))
            .border(1.dp, DividerColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .pointerInput(curveX, curveY) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val x = (change.position.x / size.width).coerceIn(0.05f, 0.95f)
                    val y = (1f - change.position.y / size.height).coerceIn(0.05f, 0.95f)
                    onChange(x, y)
                }
            }
            .then(Modifier)
            .size(height = 96.dp, width = 0.dp) // height via size below
    ) {
        // height: use draw area; size modifier above is wrong. Use fixed in parent.
    }
}

@Composable
internal fun DynamicsCurveEditor(
    curveX: Float,
    curveY: Float,
    onChange: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(100.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E1F22))
            .border(1.dp, DividerColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val x = (change.position.x / size.width).coerceIn(0.05f, 0.95f)
                    val y = (1f - change.position.y / size.height).coerceIn(0.05f, 0.95f)
                    onChange(x, y)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pad = 8f
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            fun mx(t: Float) = pad + t * w
            fun my(v: Float) = pad + (1f - v) * h
            // Grid
            drawLine(Color.White.copy(alpha = 0.12f), Offset(mx(0f), my(0f)), Offset(mx(1f), my(0f)), 1f)
            drawLine(Color.White.copy(alpha = 0.12f), Offset(mx(0f), my(1f)), Offset(mx(1f), my(1f)), 1f)
            drawLine(Color.White.copy(alpha = 0.08f), Offset(mx(0f), my(0f)), Offset(mx(1f), my(1f)), 1f)
            val path = androidx.compose.ui.graphics.Path()
            val steps = 32
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val y = DynamicsCurve.evaluateBezierUnit(t, curveX, curveY)
                val p = Offset(mx(t), my(y))
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, AccentPink, style = Stroke(width = 2.5f))
            drawCircle(AccentPink, 7f, Offset(mx(curveX), my(curveY)))
            drawCircle(Color.White, 3f, Offset(mx(curveX), my(curveY)))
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
