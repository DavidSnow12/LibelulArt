package com.animation.libelulart.ui.toolbar

import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.export.ExportDestinationKind
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.SliderThumb
import com.animation.libelulart.ui.theme.SliderTrack
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Top toolbar with title, drawing tools, and action buttons.
 * Styled like Procreate Dreams header.
 */
@Composable
fun TopToolbar(
    viewModel: AnimationViewModel,
    onHomeClick: (() -> Unit)? = null,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showColorPicker by remember { mutableStateOf(false) }
    var showPenPanel by remember { mutableStateOf(false) }
    var showBrushPanel by remember { mutableStateOf(false) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(viewModel.project.name) }
    var newProjectText by remember { mutableStateOf("Nuevo Proyecto") }
    var preparedExport by remember { mutableStateOf<PreparedExportRequest?>(null) }

    val mp4DocumentLauncher = rememberLauncherForActivityResult(CreateDocument("video/mp4")) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }

    val gifDocumentLauncher = rememberLauncherForActivityResult(CreateDocument("image/gif")) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }

    val pngDirectoryLauncher = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }

    fun closeProPanels() {
        showPenPanel = false
        showBrushPanel = false
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(DarkBackground)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Title
        Column {
            Text(
                text = "Draw & Paint",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            when {
                viewModel.isExporting -> Text("Exportando...", color = TextSecondary, fontSize = 10.sp)
                viewModel.lastExportLabel != null -> Text("Exportado: ${viewModel.lastExportLabel}", color = AccentPink, fontSize = 10.sp)
                viewModel.exportError != null -> Text(viewModel.exportError ?: "Error de export", color = Color(0xFFFF8A80), fontSize = 10.sp)
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Tool buttons row (center)
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Pen tool
            Box {
                ToolButton(
                    emoji = "✎",
                    isActive = viewModel.currentTool == DrawingTool.PEN || showPenPanel,
                    onClick = {
                        closeProPanels()
                        viewModel.selectTool(DrawingTool.PEN)
                    },
                    onLongPress = {
                        closeProPanels()
                        viewModel.selectTool(DrawingTool.PEN)
                        showPenPanel = true
                    }
                )
                BrushSettingsDropdown(
                    expanded = showPenPanel,
                    tool = DrawingTool.PEN,
                    viewModel = viewModel,
                    onDismiss = { showPenPanel = false }
                )
            }

            // Brush tool
            Box {
                ToolButton(
                    emoji = "𖠜",
                    isActive = viewModel.currentTool == DrawingTool.BRUSH || showBrushPanel,
                    onClick = {
                        closeProPanels()
                        viewModel.selectTool(DrawingTool.BRUSH)
                    },
                    onLongPress = {
                        closeProPanels()
                        viewModel.selectTool(DrawingTool.BRUSH)
                        showBrushPanel = true
                    }
                )
                BrushSettingsDropdown(
                    expanded = showBrushPanel,
                    tool = DrawingTool.BRUSH,
                    viewModel = viewModel,
                    onDismiss = { showBrushPanel = false }
                )
            }

            // Eraser tool
            ToolButton(
                emoji = "𖥅",
                isActive = viewModel.currentTool == DrawingTool.ERASER,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.ERASER)
                }
            )

            // Fill tool
            ToolButton(
                emoji = "ꗃ",
                isActive = viewModel.currentTool == DrawingTool.FILL,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.FILL)
                }
            )

            // Lasso selection tool
            ToolButton(
                emoji = "𖣸",
                isActive = viewModel.currentTool == DrawingTool.LASSO,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.LASSO)
                }
            )

            // Undo button
            ToolButton(
                emoji = "☚",
                isActive = false,
                enabled = viewModel.canUndo,
                onClick = { viewModel.undo() },
                fontSize = 30.sp
            )

            // Redo button
            ToolButton(
                emoji = "☛",
                isActive = false,
                enabled = viewModel.canRedo,
                onClick = { viewModel.redo() },
                fontSize = 30.sp
            )

            // Color picker button
            Box {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(viewModel.brushSettings.color))
                        .border(2.dp, if (showColorPicker) AccentPink else Color.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { showColorPicker = !showColorPicker }
                )
                ColorPickerDropdown(
                    expanded = showColorPicker,
                    currentColor = viewModel.brushSettings.color,
                    onColorSelected = { color ->
                        viewModel.setBrushColor(color)
                    },
                    onDismiss = { showColorPicker = false }
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Settings gear (reemplaza Done)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onHomeClick != null) {
                ToolButton(
                    emoji = "𖠿",
                    isActive = false,
                    onClick = onHomeClick
                )
            }

            Box {
                ToolButton(
                    emoji = "𖣓",
                    isActive = showSettingsMenu,
                    onClick = {
                        renameText = viewModel.project.name
                        showSettingsMenu = !showSettingsMenu
                    }
                )

                DropdownMenu(
                    expanded = showSettingsMenu,
                    onDismissRequest = { showSettingsMenu = false },
                    modifier = Modifier.background(DarkSurface)
                ) {
                DropdownMenuItem(
                    text = { Text("Nuevo proyecto", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        newProjectText = "Nuevo Proyecto"
                        showNewProjectDialog = true
                    }
                )
                DropdownMenuItem(
                    text = { Text("Guardar ahora", color = TextPrimary) },
                    onClick = {
                        viewModel.saveProjectNow()
                        showSettingsMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Renombrar proyecto", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        renameText = viewModel.project.name
                        showRenameDialog = true
                    }
                )

                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text("Exportar...", color = TextPrimary) },
                    onClick = {
                        viewModel.clearExportFeedback()
                        showExportDialog = true
                        showSettingsMenu = false
                    }
                )

                if (viewModel.availableProjects.isNotEmpty()) {
                    HorizontalDivider()
                    viewModel.availableProjects.take(8).forEach { summary ->
                        DropdownMenuItem(
                            text = {
                                val mark = if (summary.id == viewModel.currentProjectId) "✓ " else ""
                                Text("${mark}Cargar: ${summary.name}", color = TextSecondary)
                            },
                            onClick = {
                                viewModel.loadProject(summary.id)
                                showSettingsMenu = false
                            }
                        )
                    }
                }
                }
            }
        }
    }

    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Renombrar proyecto") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Nombre") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProject(renameText.ifBlank { "Proyecto" })
                    showRenameDialog = false
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showNewProjectDialog) {
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text("Nuevo proyecto") },
            text = {
                OutlinedTextField(
                    value = newProjectText,
                    onValueChange = { newProjectText = it },
                    singleLine = true,
                    label = { Text("Nombre") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createNewProject(newProjectText.ifBlank { "Nuevo Proyecto" })
                    showNewProjectDialog = false
                }) { Text("Crear") }
            },
            dismissButton = {
                TextButton(onClick = { showNewProjectDialog = false }) { Text("Cancelar") }
            }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            viewModel = viewModel,
            onDismiss = {
                preparedExport = null
                showExportDialog = false
            },
            onConfirm = { pendingRequest: PendingExportRequest ->
                val prepared = viewModel.prepareExport(pendingRequest) ?: return@ExportDialog
                preparedExport = prepared
                showExportDialog = false
                when (prepared.destinationKind) {
                    ExportDestinationKind.DOCUMENT -> {
                        when (prepared.format) {
                            ExportFormat.MP4_H264 -> mp4DocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.GIF -> gifDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.PNG_SEQUENCE -> Unit
                        }
                    }
                    ExportDestinationKind.DIRECTORY -> pngDirectoryLauncher.launch(null)
                }
            }
        )
    }
}

@Composable
private fun BrushSettingsDropdown(
    expanded: Boolean,
    tool: DrawingTool,
    viewModel: AnimationViewModel,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .width(320.dp)
            .heightIn(max = 520.dp)
            .background(DarkSurface, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        DropdownMenuItem(
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (tool == DrawingTool.PEN) "Pencil Pro" else "Brush Pro",
                        color = TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Presión S-Pen", color = TextSecondary, fontSize = 11.sp)

                    BrushToggleRow(
                        title = "Presión en tamaño",
                        checked = viewModel.brushSettings.pressureSizeEnabled,
                        onToggle = { viewModel.setPressureSizeEnabled(!viewModel.brushSettings.pressureSizeEnabled) }
                    )
                    BrushToggleRow(
                        title = "Presión en opacidad",
                        checked = viewModel.brushSettings.pressureOpacityEnabled,
                        onToggle = { viewModel.setPressureOpacityEnabled(!viewModel.brushSettings.pressureOpacityEnabled) }
                    )

                    HorizontalDivider(color = DarkSurfaceVariant)

                    BrushSliderRow(
                        label = "Brush stabilization",
                        value = viewModel.brushSettings.stabilization,
                        onValueChange = viewModel::updateBrushStabilization
                    )

                    BrushSliderRow(
                        label = "Suavizado",
                        value = viewModel.brushSettings.smoothing,
                        onValueChange = viewModel::updateBrushSmoothing
                    )

                    BrushSliderRow(
                        label = "Brush spacing",
                        value = viewModel.brushSettings.spacing,
                        onValueChange = viewModel::updateBrushSpacing
                    )

                    HorizontalDivider(color = DarkSurfaceVariant)

                    Text("Add brush shape", color = TextSecondary, fontSize = 11.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BrushShapeButton(
                                label = "Round",
                                selected = viewModel.brushSettings.shape == BrushShape.ROUND,
                                onClick = { viewModel.setBrushShape(BrushShape.ROUND) },
                                modifier = Modifier.weight(1f)
                            )
                            BrushShapeButton(
                                label = "Square",
                                selected = viewModel.brushSettings.shape == BrushShape.SQUARE,
                                onClick = { viewModel.setBrushShape(BrushShape.SQUARE) },
                                modifier = Modifier.weight(1f)
                            )
                            BrushShapeButton(
                                label = "Calligraphy",
                                selected = viewModel.brushSettings.shape == BrushShape.CALLIGRAPHY,
                                onClick = { viewModel.setBrushShape(BrushShape.CALLIGRAPHY) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BrushShapeButton(
                                label = "Marker",
                                selected = viewModel.brushSettings.shape == BrushShape.MARKER,
                                onClick = { viewModel.setBrushShape(BrushShape.MARKER) },
                                modifier = Modifier.weight(1f)
                            )
                            BrushShapeButton(
                                label = "Pencil",
                                selected = viewModel.brushSettings.shape == BrushShape.PENCIL,
                                onClick = { viewModel.setBrushShape(BrushShape.PENCIL) },
                                modifier = Modifier.weight(1f)
                            )
                            BrushShapeButton(
                                label = "Airbrush",
                                selected = viewModel.brushSettings.shape == BrushShape.AIRBRUSH,
                                onClick = { viewModel.setBrushShape(BrushShape.AIRBRUSH) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            onClick = {}
        )
    }
}

@Composable
private fun BrushToggleRow(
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
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(if (checked) "ON" else "OFF", color = if (checked) AccentPink else TextSecondary, fontSize = 11.sp)
    }
}

@Composable
private fun BrushSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val normalizedValue = if (value < 0.02f) 0f else value
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(String.format("%.0f%%", normalizedValue * 100f), color = TextSecondary, fontSize = 11.sp)
        }
        Slider(
            value = normalizedValue,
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
private fun BrushShapeButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.65f))
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) AccentPink else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = if (selected) AccentPink else TextPrimary, fontSize = 11.sp)
    }
}

@Composable
private fun ToolButton(
    emoji: String,
    isActive: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var suppressNextClick by remember { mutableStateOf(false) }

    LaunchedEffect(isPressed, enabled, onLongPress) {
        if (!enabled || onLongPress == null || !isPressed) return@LaunchedEffect
        delay(1_000)
        if (isPressed) {
            suppressNextClick = true
            onLongPress()
        }
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(
                if (isActive) AccentPink.copy(alpha = 0.2f)
                else Color.Transparent
            )
            .then(
                if (enabled) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = {
                            if (suppressNextClick) {
                                suppressNextClick = false
                            } else {
                                onClick()
                            }
                        }
                    )
                } else Modifier
            )
            .then(
                if (isActive) Modifier.border(1.5.dp, AccentPink, CircleShape)
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = emoji,
            fontSize = fontSize,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
        )
    }
}

@Composable
private fun ColorPickerDropdown(
    expanded: Boolean,
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var hue by remember { mutableStateOf(0f) }
    var saturation by remember { mutableStateOf(1f) }
    var value by remember { mutableStateOf(1f) }

    LaunchedEffect(currentColor) {
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(currentColor, hsv)
        hue = hsv[0]
        saturation = hsv[1]
        value = hsv[2]
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .background(DarkSurface, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SpectrumSquare(
                hue = hue,
                saturation = saturation,
                value = value,
                onHueSaturationChange = { newHue, newSaturation ->
                    hue = newHue
                    saturation = newSaturation
                    onColorSelected(Color.hsv(hue, saturation, value).toArgb())
                }
            )

            BrightnessSlider(
                hue = hue,
                saturation = saturation,
                value = value,
                onValueChange = { newValue ->
                    value = newValue
                    onColorSelected(Color.hsv(hue, saturation, value).toArgb())
                }
            )
        }
    }
}

@Composable
private fun SpectrumSquare(
    hue: Float,
    saturation: Float,
    value: Float,
    onHueSaturationChange: (Float, Float) -> Unit
) {
    val corner = RoundedCornerShape(12.dp)
    val hueGradient = Brush.horizontalGradient(
        listOf(
            Color.hsv(0f, 1f, 1f),
            Color.hsv(60f, 1f, 1f),
            Color.hsv(120f, 1f, 1f),
            Color.hsv(180f, 1f, 1f),
            Color.hsv(240f, 1f, 1f),
            Color.hsv(300f, 1f, 1f),
            Color.hsv(360f, 1f, 1f)
        )
    )

    Canvas(
        modifier = Modifier
            .size(220.dp)
            .clip(corner)
            .border(1.dp, DarkSurfaceVariant, corner)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val newHue = (offset.x / size.width).coerceIn(0f, 1f) * 360f
                    val newSaturation = (offset.y / size.height).coerceIn(0f, 1f)
                    onHueSaturationChange(newHue, newSaturation)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val newHue = (change.position.x / size.width).coerceIn(0f, 1f) * 360f
                    val newSaturation = (change.position.y / size.height).coerceIn(0f, 1f)
                    onHueSaturationChange(newHue, newSaturation)
                    change.consume()
                }
            }
    ) {
        drawRect(brush = hueGradient)
        drawRect(brush = Brush.verticalGradient(listOf(Color.White, Color.Transparent)))
        drawRect(color = Color.Black.copy(alpha = (1f - value).coerceIn(0f, 1f)))

        val selectorX = (hue / 360f).coerceIn(0f, 1f) * size.width
        val selectorY = saturation.coerceIn(0f, 1f) * size.height
        drawCircle(
            color = Color.White,
            radius = 10f,
            center = Offset(selectorX, selectorY),
            style = Stroke(width = 3f)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = 11.5f,
            center = Offset(selectorX, selectorY),
            style = Stroke(width = 1.5f)
        )
    }
}

@Composable
private fun BrightnessSlider(
    hue: Float,
    saturation: Float,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val corner = RoundedCornerShape(8.dp)
    val fullColor = Color.hsv(hue, saturation, 1f)

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .clip(corner)
            .border(1.dp, DarkSurfaceVariant, corner)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val newValue = (offset.x / size.width).coerceIn(0f, 1f)
                    onValueChange(newValue)
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    val newValue = (change.position.x / size.width).coerceIn(0f, 1f)
                    onValueChange(newValue)
                    change.consume()
                }
            }
    ) {
        drawRect(brush = Brush.horizontalGradient(listOf(Color.Black, fullColor)))
        val indicatorX = value.coerceIn(0f, 1f) * size.width
        drawCircle(
            color = Color.White,
            radius = 7f,
            center = Offset(indicatorX, size.height / 2f),
            style = Stroke(width = 2.5f)
        )
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = 8.5f,
            center = Offset(indicatorX, size.height / 2f),
            style = Stroke(width = 1.5f)
        )
    }
}
