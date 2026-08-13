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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.graphics.Typeface
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.animation.libelulart.model.BubbleShape
import com.animation.libelulart.model.BubbleTailAnchor
import com.animation.libelulart.model.TextAlignMode
import com.animation.libelulart.model.TextLayerContent
import com.animation.libelulart.model.TextLayerRenderer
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
    /** Copies a TTF/OTF into the project and returns the relative path, or null. */
    onImportCustomFont: (uri: android.net.Uri) -> String? = { null }
) {
    // Snapshot once per dialog open so parent recompositions (canvas stamp/bake)
    // never reset fields or remount local state mid-edit (prevents flicker).
    val initial: TextLayerContent = remember {
        viewModel.getCurrentLayer()?.textContent ?: TextLayerContent(text = "")
    }
    val editingExistingText = remember {
        viewModel.getCurrentLayer()?.textContent != null
    }
    var text by remember { mutableStateOf(initial.text) }
    var fontFamily by remember { mutableStateOf(initial.fontFamily) }
    var fontPathRelative by remember { mutableStateOf(initial.fontPathRelativeToProject) }
    var sizeSp by remember { mutableFloatStateOf(initial.sizeSp) }
    var color by remember { mutableIntStateOf(initial.color) }
    var align by remember { mutableStateOf(initial.align) }
    var bubble by remember { mutableStateOf(initial.backgroundBubble) }
    var fontWeight by remember { mutableIntStateOf(initial.fontStyle) }

    var showFontFamilyPicker by remember { mutableStateOf(false) }
    val importFontLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val path = onImportCustomFont(uri)
            if (path != null) {
                fontPathRelative = path
                fontFamily = path.substringAfterLast('/').substringBeforeLast('.')
            }
        }
    }

    // U-8: resolve Typeface for live preview (system family or project TTF/OTF).
    val context = LocalContext.current
    val projectDir = remember(viewModel.currentProjectId) { viewModel.currentProjectDirectory() }
    val previewTypeface = remember(fontFamily, fontPathRelative, fontWeight, projectDir) {
        TextLayerRenderer.resolveTypeface(
            content = TextLayerContent(
                text = text.ifBlank { "Aa" },
                fontFamily = fontFamily,
                fontStyle = fontWeight,
                fontPathRelativeToProject = fontPathRelative
            ),
            context = context,
            projectDir = projectDir
        )
    }
    val previewFontFamily = remember(previewTypeface) { FontFamily(previewTypeface) }

    AlertDialog(
        modifier = Modifier
            .testTag(UiTestTags.TEXT_DIALOG_ROOT)
            .fillMaxWidth(),
        onDismissRequest = { viewModel.dismissTextLayerDialog() },
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = true
        ),
        title = {
            Text(
                text = androidx.compose.ui.res.stringResource(
                    com.animation.libelulart.R.string.text_dialog_title
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.TEXT_DIALOG_INPUT),
                    value = text,
                    onValueChange = { text = it },
                    label = {
                        Text(
                            androidx.compose.ui.res.stringResource(
                                com.animation.libelulart.R.string.text_dialog_label
                            )
                        )
                    },
                    minLines = 2,
                    maxLines = 4
                )

                // U-8: live sample rendered with the real Typeface (system or custom TTF).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF151515))
                        .border(1.dp, Color(0xFF333333), RoundedCornerShape(10.dp))
                        .padding(12.dp)
                        .testTag(UiTestTags.TEXT_DIALOG_FONT_PREVIEW)
                ) {
                    Text(
                        text = text.ifBlank {
                            androidx.compose.ui.res.stringResource(
                                com.animation.libelulart.R.string.text_dialog_font_preview_placeholder
                            )
                        },
                        color = Color(color),
                        fontSize = sizeSp.coerceIn(12f, 48f).sp,
                        fontFamily = previewFontFamily,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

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
                    Text(
                        text = if (fontPathRelative != null) {
                            "Fuente: ${fontPathRelative!!.substringAfterLast('/')} (TTF)"
                        } else {
                            "Fuente: $fontFamily"
                        },
                        color = Color.White,
                        fontSize = 14.sp,
                        fontFamily = previewFontFamily
                    )
                    Text("▾", color = Color.White)
                }

                if (showFontFamilyPicker) {
                    FontFamilyPickerSheet(
                        current = fontFamily,
                        onSelect = {
                            fontFamily = it
                            fontPathRelative = null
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
                        text = text.ifBlank { "Texto" },
                        fontFamily = fontFamily,
                        fontStyle = fontWeight,
                        sizeSp = sizeSp.coerceIn(8f, 120f),
                        color = color,
                        align = align,
                        backgroundBubble = bubble,
                        fontPathRelativeToProject = fontPathRelative
                    )
                    if (editingExistingText) {
                        viewModel.updateCurrentTextLayerContent(content)
                    } else {
                        viewModel.addTextLayer(content)
                    }
                    viewModel.dismissTextLayerDialog()
                }
            ) {
                Text(
                    androidx.compose.ui.res.stringResource(
                        com.animation.libelulart.R.string.editor_apply
                    )
                )
            }
        },
        dismissButton = {
            TextButton(
                modifier = Modifier.testTag(UiTestTags.TEXT_DIALOG_CANCEL),
                onClick = { viewModel.dismissTextLayerDialog() }
            ) {
                Text(
                    androidx.compose.ui.res.stringResource(
                        com.animation.libelulart.R.string.editor_cancel
                    )
                )
            }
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
            val tf = remember(family) {
                when (family) {
                    "serif" -> Typeface.SERIF
                    "monospace" -> Typeface.MONOSPACE
                    "cursive" -> Typeface.create("cursive", Typeface.NORMAL)
                    else -> Typeface.SANS_SERIF
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(family) }
                    .background(if (family == current) Color(0xFFE91E63) else Color.Transparent)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // U-8: each row previews the real system Typeface.
                Text(
                    text = "$family — Aa",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontFamily = FontFamily(tf)
                )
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
