package com.animation.libelulart.ui.toolbar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.model.BubbleShape
import com.animation.libelulart.model.BubbleTailAnchor
import com.animation.libelulart.model.TextAlignMode
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.viewmodel.AnimationViewModel

/**
 * Dialog for creating/editing [TextLayerContent] (Fase 17).
 *
 * Drives a plain text field plus font-family dropdown, size slider, color
 * swatch, alignment chips, bubble-shape chips and (optional) custom font
 * import via SAF `.ttf`/`.otf`. The dialog does NOT bake the layer; on
 * "Apply" it calls [AnimationViewModel.updateCurrentTextLayerContent] (new
 * layer) which re-bakes the raster via [TextLayerRenderer].
 *
 * Visible state owned by [AnimationViewModel.showTextLayerDialog]; callers
 * only need to invoke [AnimationViewModel.openTextLayerDialog] from the
 * toolbar — there is no need to pass visibility flags down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextLayerEditorDialog(
    viewModel: AnimationViewModel,
    onImportCustomFont: (uri: android.net.Uri) -> Boolean = { false }
) {
    val initial: TextLayerContent = viewModel.getCurrentLayer()?.textContent
        ?: TextLayerContent(text = "")
    var text by remember { mutableStateOf(initial.text) }
    var fontFamily by remember { mutableStateOf(initial.fontFamily) }
    var sizeSp by remember { mutableStateOf(initial.sizeSp) }
    var color by remember { mutableStateOf(initial.color) }
    var align by remember { mutableStateOf(initial.align) }
    var bubble by remember { mutableStateOf(initial.backgroundBubble) }
    var fontWeight by remember { mutableStateOf(initial.fontStyle) }

    var showFontFamilyPicker by remember { mutableStateOf(false) }
    val importFontLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportCustomFont(uri)
    }

    AlertDialog(
        modifier = Modifier
            .testTag(UiTestTags.TEXT_DIALOG_ROOT)
            .fillMaxWidth(),
        onDismissRequest = { viewModel.dismissTextLayerDialog() },
        title = { Text(text = "Text & Bubbles — Fase 17") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.TEXT_DIALOG_INPUT),
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Texto") },
                    minLines = 2,
                    maxLines = 4
                )

                // Font family dropdown trigger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF1E1E1E))
                        .clickable { showFontFamilyPicker = true }
                        .padding(12.dp)
                        .testTag(UiTestTags.TEXT_DIALOG_FONT_FAMILY),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fuente: $fontFamily", color = Color.White, fontSize = 14.sp)
                    Text("▾", color = Color.White)
                }

                if (showFontFamilyPicker) {
                    FontFamilyPickerSheet(
                        current = fontFamily,
                        onSelect = {
                            fontFamily = it
                            showFontFamilyPicker = false
                        },
                        onImportFont = {
                            importFontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream"))
                        }
                    )
                }

                // Size slider
                Text("Tamaño: ${sizeSp.toInt()} sp", color = Color.White, fontSize = 12.sp)
                Slider(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.TEXT_DIALOG_SIZE),
                    value = sizeSp,
                    onValueChange = { sizeSp = it },
                    valueRange = 8f..120f
                )

                // Align chips
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    AlignChip("Izq", UiTestTags.TEXT_DIALOG_ALIGN_LEFT, align == TextAlignMode.LEFT) {
                        align = TextAlignMode.LEFT
                    }
                    AlignChip("Centro", UiTestTags.TEXT_DIALOG_ALIGN_CENTER, align == TextAlignMode.CENTER) {
                        align = TextAlignMode.CENTER
                    }
                    AlignChip("Der", UiTestTags.TEXT_DIALOG_ALIGN_RIGHT, align == TextAlignMode.RIGHT) {
                        align = TextAlignMode.RIGHT
                    }
                }

                // Color swatches row (primary palette)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        0xFF000000.toInt(),
                        0xFFFFFFFF.toInt(),
                        0xFFFF0000.toInt(),
                        0xFF00AA00.toInt(),
                        0xFF0066FF.toInt(),
                        0xFFFFD700.toInt()
                    ).forEach { swatchColor ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(swatchColor))
                                .border(
                                    width = if (swatchColor == color) 3.dp else 1.dp,
                                    color = if (swatchColor == color) Color.White else Color.DarkGray
                                )
                                .clickable { color = swatchColor }
                                .testTag(UiTestTags.TEXT_DIALOG_COLOR_SWATCH)
                        )
                    }
                }

                // Bubble shape chips
                Text("Bocadillo", color = Color.White, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BubbleChip("Ninguno", UiTestTags.TEXT_DIALOG_BUBBLE_NONE, bubble == BubbleShape.NONE) {
                        bubble = BubbleShape.NONE
                    }
                    BubbleChip("💬", UiTestTags.TEXT_DIALOG_BUBBLE_SPEECH, bubble == BubbleShape.SPEECH) {
                        bubble = BubbleShape.SPEECH
                    }
                    BubbleChip("💭", UiTestTags.TEXT_DIALOG_BUBBLE_THOUGHT, bubble == BubbleShape.THOUGHT) {
                        bubble = BubbleShape.THOUGHT
                    }
                    BubbleChip("💥", UiTestTags.TEXT_DIALOG_BUBBLE_SHOUT, bubble == BubbleShape.SHOUT) {
                        bubble = BubbleShape.SHOUT
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag(UiTestTags.TEXT_DIALOG_CONFIRM),
                onClick = {
                    val content = initial.copy(
                        text = text,
                        fontFamily = fontFamily,
                        sizeSp = sizeSp,
                        color = color,
                        align = align,
                        backgroundBubble = bubble
                    )
                    if (viewModel.getCurrentLayer()?.textContent == null) {
                        viewModel.addTextLayer(content)
                    } else {
                        viewModel.updateCurrentTextLayerContent(content)
                    }
                    viewModel.dismissTextLayerDialog()
                }
            ) { Text("Aplicar") }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(UiTestTags.TEXT_DIALOG_CANCEL),
                onClick = { viewModel.dismissTextLayerDialog() }
            ) { Text("Cancelar") }
        }
    )
}

@Composable
private fun AlignChip(
    label: String,
    testTag: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isActive) Color(0xFFE91E63) else Color(0xFF2A2A2A))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 11.sp)
    }
}

@Composable
private fun BubbleChip(
    label: String,
    testTag: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) Color(0xFFE91E63) else Color(0xFF2A2A2A))
            .border(
                width = if (isActive) 2.dp else 0.dp,
                color = if (isActive) Color.White else Color.Transparent
            )
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Color.White, fontSize = 18.sp)
    }
}

@Composable
private fun FontFamilyPickerSheet(
    current: String,
    onSelect: (String) -> Unit,
    onImportFont: () -> Unit
) {
    val families = listOf("sans-serif", "serif", "monospace", "cursive")
    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1A1A1A))
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items(families) { family ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(family) }
                    .background(if (family == current) Color(0xFFE91E63) else Color.Transparent)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(family, color = Color.White, fontSize = 14.sp)
            }
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onImportFont)
                    .padding(10.dp)
                    .testTag(UiTestTags.TOOLBAR_TEXT_IMPORT_FONT),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Importar fuente personalizada...", color = Color(0xFF66BBFF), fontSize = 13.sp)
            }
        }
    }
}
