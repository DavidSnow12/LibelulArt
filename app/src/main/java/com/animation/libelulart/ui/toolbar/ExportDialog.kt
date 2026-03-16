package com.animation.libelulart.ui.toolbar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportQualityPreset
import com.animation.libelulart.export.PendingExportRequest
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
    val totalFrames = viewModel.getFrameCount().coerceAtLeast(1)
    var selectedFormat by remember { mutableStateOf(ExportFormat.MP4_H264) }
    var selectedQuality by remember { mutableStateOf(ExportQualityPreset.MEDIUM) }
    var fpsText by remember { mutableStateOf(viewModel.project.fps.toString()) }
    var exportAllFrames by remember { mutableStateOf(true) }
    var startFrameText by remember { mutableStateOf("1") }
    var endFrameText by remember { mutableStateOf(totalFrames.toString()) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar animación") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Resolución: ${viewModel.project.canvasWidth} x ${viewModel.project.canvasHeight}",
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                ExportSectionTitle("Formato")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = "MP4",
                        selected = selectedFormat == ExportFormat.MP4_H264,
                        modifier = Modifier.weight(1f)
                    ) { selectedFormat = ExportFormat.MP4_H264 }
                    ExportChoiceChip(
                        label = "GIF",
                        selected = selectedFormat == ExportFormat.GIF,
                        modifier = Modifier.weight(1f)
                    ) { selectedFormat = ExportFormat.GIF }
                    ExportChoiceChip(
                        label = "PNG",
                        selected = selectedFormat == ExportFormat.PNG_SEQUENCE,
                        modifier = Modifier.weight(1f)
                    ) { selectedFormat = ExportFormat.PNG_SEQUENCE }
                }

                OutlinedTextField(
                    value = fpsText,
                    onValueChange = {
                        fpsText = it.filter { char -> char.isDigit() }.take(2)
                        localError = null
                    },
                    singleLine = true,
                    label = { Text("FPS (1-60)") },
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedFormat != ExportFormat.PNG_SEQUENCE) {
                    ExportSectionTitle("Calidad")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportQualityPreset.entries.forEach { preset ->
                            ExportChoiceChip(
                                label = preset.label,
                                selected = selectedQuality == preset,
                                modifier = Modifier.weight(1f)
                            ) { selectedQuality = preset }
                        }
                    }
                }

                ExportSectionTitle("Rango")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = "Todo",
                        selected = exportAllFrames,
                        modifier = Modifier.weight(1f)
                    ) {
                        exportAllFrames = true
                        startFrameText = "1"
                        endFrameText = totalFrames.toString()
                    }
                    ExportChoiceChip(
                        label = "Manual",
                        selected = !exportAllFrames,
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
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endFrameText,
                            onValueChange = {
                                endFrameText = it.filter(Char::isDigit)
                                localError = null
                            },
                            singleLine = true,
                            label = { Text("Fin") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Text(
                    text = when (selectedFormat) {
                        ExportFormat.PNG_SEQUENCE -> "Se abrirá el selector de carpeta para guardar la secuencia PNG."
                        ExportFormat.MP4_H264 -> "Se abrirá el selector de archivo para guardar el video MP4."
                        ExportFormat.GIF -> "Se abrirá el selector de archivo para guardar el GIF."
                    },
                    color = TextSecondary,
                    fontSize = 11.sp
                )

                val errorMessage = localError ?: viewModel.exportError
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFF8A80),
                        fontSize = 11.sp
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val fps = fpsText.toIntOrNull()
                    if (fps == null) {
                        localError = "Ingresa un FPS válido"
                        return@TextButton
                    }

                    val start = if (exportAllFrames) {
                        0
                    } else {
                        val parsed = startFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = "El frame inicial debe ser mayor que 0"
                            return@TextButton
                        }
                        parsed - 1
                    }

                    val end = if (exportAllFrames) {
                        totalFrames - 1
                    } else {
                        val parsed = endFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = "El frame final debe ser mayor que 0"
                            return@TextButton
                        }
                        parsed - 1
                    }

                    onConfirm(
                        PendingExportRequest(
                            format = selectedFormat,
                            projectName = viewModel.project.name,
                            fps = fps,
                            width = viewModel.project.canvasWidth,
                            height = viewModel.project.canvasHeight,
                            quality = selectedQuality,
                            exportAllFrames = exportAllFrames,
                            rangeStart = start,
                            rangeEnd = end
                        )
                    )
                }
            ) { Text("Elegir destino") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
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
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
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
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) AccentPink else TextPrimary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}
