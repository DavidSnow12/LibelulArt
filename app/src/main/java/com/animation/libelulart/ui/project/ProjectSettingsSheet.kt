package com.animation.libelulart.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.model.DEFAULT_CANVAS_COLOR
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.toolbar.ColorPreviewSwatch
import com.animation.libelulart.ui.toolbar.ColorSpectrumControls

enum class ProjectSettingsMode {
    CREATE,
    EDIT
}

private data class ResolutionPreset(
    val label: String,
    val width: Int,
    val height: Int
)

private val defaultResolutionPresets = listOf(
    ResolutionPreset("1920 x 1080", 1920, 1080),
    ResolutionPreset("1080 x 1920", 1080, 1920),
    ResolutionPreset("1280 x 720", 1280, 720),
    ResolutionPreset("2048 x 2048", 2048, 2048)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectSettingsSheet(
    mode: ProjectSettingsMode,
    initialName: String,
    initialFps: Int,
    initialCanvasColor: Int = DEFAULT_CANVAS_COLOR,
    initialWidth: Int? = null,
    initialHeight: Int? = null,
    onDismiss: () -> Unit,
    onSubmit: (name: String, fps: Int, width: Int?, height: Int?, canvasColor: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val supportsResolutionEditing = mode == ProjectSettingsMode.CREATE
    val defaultPreset = defaultResolutionPresets.first()

    var name by remember(mode, initialName) { mutableStateOf(initialName) }
    var fps by remember(mode, initialFps) { mutableStateOf(initialFps.toString()) }
    var width by remember(mode, initialWidth) {
        mutableStateOf((initialWidth ?: defaultPreset.width).toString())
    }
    var height by remember(mode, initialHeight) {
        mutableStateOf((initialHeight ?: defaultPreset.height).toString())
    }
    var selectedPreset by remember(mode, initialWidth, initialHeight) {
        mutableStateOf(
            defaultResolutionPresets.firstOrNull { it.width == initialWidth && it.height == initialHeight }?.label
                ?: defaultPreset.label
        )
    }
    var canvasColor by remember(mode, initialCanvasColor) { mutableStateOf(initialCanvasColor) }
    var showColorPicker by remember { mutableStateOf(false) }

    val parsedFps = fps.toIntOrNull()
    val parsedWidth = width.toIntOrNull()
    val parsedHeight = height.toIntOrNull()
    val isValid = parsedFps != null &&
        parsedFps in 1..60 &&
        (!supportsResolutionEditing || (
            parsedWidth != null &&
                parsedHeight != null &&
                parsedWidth > 0 &&
                parsedHeight > 0
            ))

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.PROJECT_SHEET_ROOT)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (mode == ProjectSettingsMode.CREATE) "Crear proyecto" else "Editar proyecto",
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (mode == ProjectSettingsMode.CREATE) {
                        "Define nombre, resolucion, FPS y color del canvas."
                    } else {
                        "Actualiza nombre, FPS y color del canvas del proyecto."
                    },
                    color = TextDimmed,
                    fontSize = 13.sp
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.PROJECT_SHEET_NAME_INPUT),
                label = { Text("Nombre") },
                singleLine = true
            )

            if (supportsResolutionEditing) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Resolucion",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    )

                    defaultResolutionPresets.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                ProjectPresetChip(
                                    text = preset.label,
                                    selected = selectedPreset == preset.label,
                                    testTag = UiTestTags.projectSheetPreset(preset.label),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        selectedPreset = preset.label
                                        width = preset.width.toString()
                                        height = preset.height.toString()
                                    }
                                )
                            }
                            if (rowPresets.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = width,
                        onValueChange = {
                            width = it.filter(Char::isDigit)
                            selectedPreset = ""
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.PROJECT_SHEET_WIDTH_INPUT),
                        label = { Text("Ancho") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = height,
                        onValueChange = {
                            height = it.filter(Char::isDigit)
                            selectedPreset = ""
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag(UiTestTags.PROJECT_SHEET_HEIGHT_INPUT),
                        label = { Text("Alto") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            }

            OutlinedTextField(
                value = fps,
                onValueChange = { fps = it.filter(Char::isDigit) },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.PROJECT_SHEET_FPS_INPUT),
                label = { Text("FPS (1-60)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Color del canvas",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = formatHexColor(canvasColor),
                            color = TextDimmed,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "Visible solo dentro del editor del proyecto.",
                            color = TextDimmed,
                            fontSize = 11.sp
                        )
                    }
                    Box {
                        ColorPreviewSwatch(
                            color = canvasColor,
                            circular = true,
                            size = 34.dp,
                            modifier = Modifier
                                .testTag(UiTestTags.PROJECT_SHEET_COLOR_SWATCH)
                                .clickable { showColorPicker = true }
                        )
                        DropdownMenu(
                            expanded = showColorPicker,
                            onDismissRequest = { showColorPicker = false },
                            modifier = Modifier
                                .background(DarkSurface, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            ColorSpectrumControls(
                                currentColor = canvasColor,
                                onColorSelected = { canvasColor = it }
                            )
                        }
                    }
                }
            }

            Text(
                text = when {
                    !isValid -> "Ingresa un FPS entre 1 y 60${if (supportsResolutionEditing) " y una resolucion valida." else "."}"
                    supportsResolutionEditing -> "Proyecto: ${parsedWidth}x${parsedHeight} a ${parsedFps} FPS"
                    else -> "Proyecto listo para guardar a ${parsedFps} FPS"
                },
                color = if (isValid) TextDimmed else Color(0xFFFF8A80),
                fontSize = 12.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .testTag(UiTestTags.PROJECT_SHEET_CANCEL)
                ) {
                    Text("Cancelar")
                }
                TextButton(
                    onClick = {
                        if (isValid) {
                            onSubmit(
                                name,
                                parsedFps ?: initialFps,
                                if (supportsResolutionEditing) parsedWidth else null,
                                if (supportsResolutionEditing) parsedHeight else null,
                                canvasColor
                            )
                        }
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag(UiTestTags.PROJECT_SHEET_CONFIRM),
                    enabled = isValid
                ) {
                    Text(if (mode == ProjectSettingsMode.CREATE) "Crear" else "Guardar")
                }
            }
        }
    }
}

@Composable
private fun ProjectPresetChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String? = null,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .background(
                if (selected) AccentPink.copy(alpha = 0.18f) else DarkPanel,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) AccentPink else TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

private fun formatHexColor(color: Int): String {
    return "#%06X".format(color and 0x00FFFFFF)
}
