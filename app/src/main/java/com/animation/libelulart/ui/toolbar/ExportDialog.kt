package com.animation.libelulart.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportQualityPreset
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.export.ExportSettingsResolver
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.viewmodel.AnimationViewModel

@Composable
fun ExportDialog(
    viewModel: AnimationViewModel,
    onDismiss: () -> Unit,
    onConfirm: (PendingExportRequest) -> Unit
) {
    var selectedFormat by remember { mutableStateOf(ExportFormat.MP4_H264) }
    var selectedSceneScope by remember { mutableStateOf(ExportSceneScope.CURRENT_SCENE) }
    var selectedBackgroundMode by remember { mutableStateOf(ExportBackgroundMode.SOLID_COLOR) }
    var selectedBackgroundColor by remember(viewModel.currentProjectId, viewModel.project.canvasColor) {
        mutableStateOf(viewModel.project.canvasColor)
    }
    var selectedQuality by remember { mutableStateOf(ExportQualityPreset.MEDIUM) }
    var fpsText by remember { mutableStateOf(viewModel.project.fps.toString()) }
    var exportAllFrames by remember { mutableStateOf(true) }
    val totalFrames = viewModel.getExportFrameCount(selectedSceneScope)
    var startFrameText by remember(selectedSceneScope, totalFrames) { mutableStateOf("1") }
    var endFrameText by remember(selectedSceneScope, totalFrames) { mutableStateOf(totalFrames.toString()) }
    var localError by remember { mutableStateOf<String?>(null) }
    var showBackgroundColorPicker by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    // Advanced settings state
    var gifLoopCount by remember { mutableStateOf(0) } // 0 = infinite
    var manualBitrateEnabled by remember { mutableStateOf(false) }
    var bitrateSliderValue by remember { mutableStateOf(6f) } // Mbps
    var selectedResolutionPreset by remember { mutableStateOf("Original") }
    val supportsTransparentBackground = ExportSettingsResolver.supportsTransparentBackground(selectedFormat)
    val alphaVideoCapability = viewModel.alphaVideoCapability

    LaunchedEffect(selectedFormat) {
        if (!supportsTransparentBackground) {
            selectedBackgroundMode = ExportBackgroundMode.SOLID_COLOR
            showBackgroundColorPicker = false
        }
    }

    LaunchedEffect(Unit) {
        viewModel.ensureAlphaVideoCapability()
    }

    LaunchedEffect(selectedBackgroundMode) {
        if (selectedBackgroundMode != ExportBackgroundMode.SOLID_COLOR) {
            showBackgroundColorPicker = false
        }
    }

    LaunchedEffect(alphaVideoCapability) {
        if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
            alphaVideoCapability !is AlphaVideoCapability.Supported
        ) {
            selectedFormat = ExportFormat.MP4_H264
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar animacion") },
        text = {
            Column(
                modifier = Modifier
                    .testTag(UiTestTags.EXPORT_DIALOG_ROOT)
                    .heightIn(max = 720.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Resolucion: ${viewModel.project.canvasWidth} x ${viewModel.project.canvasHeight}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                ExportSectionTitle("Formato")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = "MP4",
                        selected = selectedFormat == ExportFormat.MP4_H264,
                        testTag = UiTestTags.exportDialogFormat("mp4"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.MP4_H264
                        localError = null
                    }
                    ExportChoiceChip(
                        label = "MP4 Transparente",
                        selected = selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL,
                        enabled = alphaVideoCapability is AlphaVideoCapability.Supported,
                        testTag = UiTestTags.exportDialogFormat("mp4_transparent"),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (alphaVideoCapability is AlphaVideoCapability.Supported) {
                            selectedFormat = ExportFormat.VIDEO_ALPHA_EXPERIMENTAL
                            localError = null
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = "GIF",
                        selected = selectedFormat == ExportFormat.GIF,
                        testTag = UiTestTags.exportDialogFormat("gif"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.GIF
                        localError = null
                    }
                    ExportChoiceChip(
                        label = "PNG",
                        selected = selectedFormat == ExportFormat.PNG_SEQUENCE,
                        testTag = UiTestTags.exportDialogFormat("png"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.PNG_SEQUENCE
                        localError = null
                    }
                }

                when (alphaVideoCapability) {
                    AlphaVideoCapability.Checking -> Text(
                        text = "Comprobando compatibilidad de MP4 Transparente...",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    is AlphaVideoCapability.Unsupported -> Text(
                        text = alphaVideoCapability.reason,
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    is AlphaVideoCapability.Supported -> {
                        if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
                            Text(
                                text = "MP4 Transparente es experimental. Conserva transparencia si este dispositivo lo soporta.",
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    AlphaVideoCapability.Unknown -> Unit
                }

                if (selectedFormat == ExportFormat.MP4_H264) {
                    Text(
                        text = "MP4: compatible y estable. No conserva transparencia.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                } else if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                    alphaVideoCapability is AlphaVideoCapability.Supported
                ) {
                    Text(
                        text = "MP4 Transparente: experimental. Conserva transparencia si este dispositivo lo soporta.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                ExportSectionTitle("Escenas")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = ExportSceneScope.CURRENT_SCENE.label,
                        selected = selectedSceneScope == ExportSceneScope.CURRENT_SCENE,
                        testTag = UiTestTags.exportDialogSceneScope(ExportSceneScope.CURRENT_SCENE.label),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedSceneScope = ExportSceneScope.CURRENT_SCENE
                        exportAllFrames = true
                        startFrameText = "1"
                        endFrameText = viewModel.getExportFrameCount(ExportSceneScope.CURRENT_SCENE).toString()
                        localError = null
                    }
                    ExportChoiceChip(
                        label = ExportSceneScope.ALL_SCENES.label,
                        selected = selectedSceneScope == ExportSceneScope.ALL_SCENES,
                        testTag = UiTestTags.exportDialogSceneScope(ExportSceneScope.ALL_SCENES.label),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedSceneScope = ExportSceneScope.ALL_SCENES
                        exportAllFrames = true
                        startFrameText = "1"
                        endFrameText = viewModel.getExportFrameCount(ExportSceneScope.ALL_SCENES).toString()
                        localError = null
                    }
                }

                ExportSectionTitle("Fondo")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = ExportBackgroundMode.SOLID_COLOR.label,
                        selected = selectedBackgroundMode == ExportBackgroundMode.SOLID_COLOR,
                        testTag = UiTestTags.exportDialogBackground(ExportBackgroundMode.SOLID_COLOR.label),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedBackgroundMode = ExportBackgroundMode.SOLID_COLOR
                        localError = null
                    }
                    ExportChoiceChip(
                        label = ExportBackgroundMode.TRANSPARENT.label,
                        selected = selectedBackgroundMode == ExportBackgroundMode.TRANSPARENT,
                        enabled = supportsTransparentBackground,
                        testTag = UiTestTags.exportDialogBackground(ExportBackgroundMode.TRANSPARENT.label),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (supportsTransparentBackground) {
                            selectedBackgroundMode = ExportBackgroundMode.TRANSPARENT
                            localError = null
                        }
                    }
                }

                if (!supportsTransparentBackground) {
                    Text(
                        text = "MP4 estandar usa una ruta sin alpha. Solo admite Color.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
                    Text(
                        text = if (selectedBackgroundMode == ExportBackgroundMode.TRANSPARENT) {
                            "MP4 Transparente intentara conservar transparencia real si el codec validado del dispositivo la soporta."
                        } else {
                            "MP4 Transparente exportara un video experimental usando el color de fondo elegido."
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                if (selectedBackgroundMode == ExportBackgroundMode.TRANSPARENT) {
                    Text(
                        text = if (selectedFormat == ExportFormat.GIF) {
                            "GIF mantiene transparencia real en pixeles totalmente transparentes."
                        } else {
                            "PNG se exportara con alpha real y sin fondo de color."
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    if (selectedFormat == ExportFormat.GIF) {
                        Text(
                            text = "La transparencia parcial se ajusta al limite binario propio del formato GIF.",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    }
                }

                if (selectedBackgroundMode == ExportBackgroundMode.SOLID_COLOR) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Color de fondo",
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = formatHexColor(selectedBackgroundColor),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                        Box {
                            ColorPreviewSwatch(
                                color = selectedBackgroundColor,
                                circular = true,
                                size = 34.dp,
                                modifier = Modifier.clickable { showBackgroundColorPicker = true }
                            )
                            DropdownMenu(
                                expanded = showBackgroundColorPicker,
                                onDismissRequest = { showBackgroundColorPicker = false },
                                modifier = Modifier
                                    .background(DarkSurface, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                ColorSpectrumControls(
                                    currentColor = selectedBackgroundColor,
                                    onColorSelected = { selectedBackgroundColor = it }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = fpsText,
                    onValueChange = {
                        fpsText = it.filter(Char::isDigit).take(2)
                        localError = null
                    },
                    singleLine = true,
                    label = { Text("FPS (1-60)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.EXPORT_DIALOG_FPS_INPUT)
                )

                if (selectedFormat != ExportFormat.PNG_SEQUENCE) {
                    ExportSectionTitle("Calidad")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportQualityPreset.entries.forEach { preset ->
                            ExportChoiceChip(
                                label = preset.label,
                                selected = selectedQuality == preset,
                                testTag = UiTestTags.exportDialogQuality(preset.label),
                                modifier = Modifier.weight(1f)
                            ) { selectedQuality = preset }
                        }
                    }
                }

                if (selectedSceneScope == ExportSceneScope.CURRENT_SCENE) {
                    ExportSectionTitle("Rango")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportChoiceChip(
                            label = "Todo",
                            selected = exportAllFrames,
                            testTag = UiTestTags.EXPORT_DIALOG_ALL_RANGE,
                            modifier = Modifier.weight(1f)
                        ) {
                            exportAllFrames = true
                            startFrameText = "1"
                            endFrameText = totalFrames.toString()
                        }
                        ExportChoiceChip(
                            label = "Manual",
                            selected = !exportAllFrames,
                            testTag = UiTestTags.EXPORT_DIALOG_MANUAL_RANGE,
                            modifier = Modifier.weight(1f)
                        ) { exportAllFrames = false }
                    }

                    if (!exportAllFrames) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = startFrameText,
                                onValueChange = {
                                    startFrameText = it.filter(Char::isDigit)
                                    localError = null
                                },
                                singleLine = true,
                                label = { Text("Inicio") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.EXPORT_DIALOG_START_INPUT)
                            )
                            OutlinedTextField(
                                value = endFrameText,
                                onValueChange = {
                                    endFrameText = it.filter(Char::isDigit)
                                    localError = null
                                },
                                singleLine = true,
                                label = { Text("Fin") },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.EXPORT_DIALOG_END_INPUT)
                            )
                        }
                    }
                } else {
                    Text(
                        text = "Todas las escenas se exportan completas en el orden actual del proyecto.",
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Text(
                    text = when {
                        selectedFormat == ExportFormat.PNG_SEQUENCE &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            "Se abrira una carpeta principal con subcarpetas por escena."
                        }
                        selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            "Se guardara un MP4 experimental con alpha real concatenando todas las escenas."
                        }
                        selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> {
                            "Se guardara un MP4 experimental con alpha real."
                        }
                        selectedFormat == ExportFormat.PNG_SEQUENCE -> {
                            "Se abrira el selector de carpeta para guardar la secuencia PNG."
                        }
                        selectedFormat == ExportFormat.MP4_H264 &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            "Se guardara un MP4 estandar sin alpha concatenando todas las escenas."
                        }
                        selectedFormat == ExportFormat.GIF &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            "Se exportara un solo GIF concatenando todas las escenas."
                        }
                        selectedFormat == ExportFormat.MP4_H264 -> {
                            "Se guardara un MP4 estandar sin alpha."
                        }
                        else -> {
                            "Se abrira el selector de archivo para guardar el GIF."
                        }
                    },
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                // --- Advanced Settings Section ---
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Avanzado",
                        color = AccentPink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (showAdvanced) "▲" else "▼",
                        color = AccentPink,
                        fontSize = 13.sp
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // GIF Loop Count
                        if (selectedFormat == ExportFormat.GIF) {
                            ExportSectionTitle("Repeticiones GIF")
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val loopPresets = listOf(0 to "Infinito", 1 to "1x", 2 to "2x", 3 to "3x", 5 to "5x", 10 to "10x")
                                loopPresets.forEach { (count, label) ->
                                    ExportChoiceChip(
                                        label = label,
                                        selected = gifLoopCount == count,
                                        testTag = "export_gif_loop_$count",
                                        modifier = Modifier.weight(1f)
                                    ) { gifLoopCount = count }
                                }
                            }
                        }

                        // Bitrate (for MP4 and Alpha Video)
                        if (selectedFormat == ExportFormat.MP4_H264 || selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
                            ExportSectionTitle("Bitrate")
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportChoiceChip(
                                    label = "Auto",
                                    selected = !manualBitrateEnabled,
                                    testTag = "export_bitrate_auto",
                                    modifier = Modifier.weight(1f)
                                ) { manualBitrateEnabled = false }
                                ExportChoiceChip(
                                    label = "Manual",
                                    selected = manualBitrateEnabled,
                                    testTag = "export_bitrate_manual",
                                    modifier = Modifier.weight(1f)
                                ) { manualBitrateEnabled = true }
                            }
                            if (manualBitrateEnabled) {
                                Text(
                                    text = "${bitrateSliderValue.toInt()} Mbps",
                                    color = TextPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Slider(
                                    value = bitrateSliderValue,
                                    onValueChange = { bitrateSliderValue = it },
                                    valueRange = 1f..20f,
                                    steps = 18,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        // Output Resolution
                        ExportSectionTitle("Resolución de salida")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val resPresets = listOf("Original", "720p", "1080p", "4K")
                            resPresets.forEach { preset ->
                                ExportChoiceChip(
                                    label = preset,
                                    selected = selectedResolutionPreset == preset,
                                    testTag = "export_res_$preset",
                                    modifier = Modifier.weight(1f)
                                ) { selectedResolutionPreset = preset }
                            }
                        }
                    }
                }

                val errorMessage = localError ?: viewModel.exportError
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF8A80),
                        fontSize = 11.sp,
                        modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_ERROR)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val fps = fpsText.toIntOrNull()
                    if (fps == null) {
                        localError = "Ingresa un FPS valido"
                        return@TextButton
                    }

                    val start = if (selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames) {
                        0
                    } else {
                        val parsed = startFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = "El frame inicial debe ser mayor que 0"
                            return@TextButton
                        }
                        parsed - 1
                    }

                    val end = if (selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames) {
                        totalFrames - 1
                    } else {
                        val parsed = endFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = "El frame final debe ser mayor que 0"
                            return@TextButton
                        }
                        parsed - 1
                    }

                    // Resolve output resolution from preset
                    val canvasW = viewModel.project.canvasWidth
                    val canvasH = viewModel.project.canvasHeight
                    val (outW, outH) = when (selectedResolutionPreset) {
                        "720p" -> 1280 to 720
                        "1080p" -> 1920 to 1080
                        "4K" -> 3840 to 2160
                        else -> null to null // Original
                    }

                    onConfirm(
                        PendingExportRequest(
                            format = selectedFormat,
                            projectName = viewModel.project.name,
                            sceneScope = selectedSceneScope,
                            backgroundMode = selectedBackgroundMode,
                            backgroundColor = selectedBackgroundColor,
                            fps = fps,
                            width = canvasW,
                            height = canvasH,
                            quality = selectedQuality,
                            exportAllFrames = selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames,
                            rangeStart = start,
                            rangeEnd = end,
                            gifLoopCount = if (selectedFormat == ExportFormat.GIF) gifLoopCount else 0,
                            manualBitrate = if (manualBitrateEnabled) (bitrateSliderValue.toInt() * 1_000_000) else null,
                            outputWidth = outW,
                            outputHeight = outH
                        )
                    )
                },
                modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_CONFIRM)
            ) { Text("Elegir destino") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_CANCEL)
            ) { Text("Cancelar") }
        },
        containerColor = DarkSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary
    )
}

@Composable
private fun ExportSectionTitle(text: String) {
    Text(
        text = text,
        color = TextPrimary,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp
    )
}

@Composable
private fun ExportChoiceChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    testTag: String? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .semantics {
                role = Role.Button
                if (!enabled) {
                    disabled()
                }
            }
            .height(38.dp)
            .border(
                width = 1.dp,
                color = if (selected) AccentPink else DarkSurfaceVariant,
                shape = RoundedCornerShape(10.dp)
            )
            .background(
                if (selected) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.4f),
                RoundedCornerShape(10.dp)
            )
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = when {
                !enabled -> TextSecondary.copy(alpha = 0.6f)
                selected -> AccentPink
                else -> TextPrimary
            },
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

private fun formatHexColor(color: Int): String {
    return "#%06X".format(color and 0x00FFFFFF)
}
