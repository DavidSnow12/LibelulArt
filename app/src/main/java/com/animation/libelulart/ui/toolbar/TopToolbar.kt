package com.animation.libelulart.ui.toolbar

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewRenderer
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.data.brush.resolveTexturePreviewSubtype
import com.animation.libelulart.data.brush.resolveVisualBrushFamily
import com.animation.libelulart.export.ExportDestinationKind
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.project.ProjectSettingsMode
import com.animation.libelulart.ui.project.ProjectSettingsSheet
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.SliderThumb
import com.animation.libelulart.ui.theme.SliderTrack
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.ui.theme.ErrorRed
import com.animation.libelulart.ui.theme.BlueAccent
import com.animation.libelulart.ui.theme.WarmAccent
import com.animation.libelulart.ui.theme.WarmAccentDark
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.delay
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.sin

private const val TOOL_LONG_PRESS_DELAY_MS = 500L
private val TOOLBAR_TITLE_WIDTH = 280.dp
private val TOOLBAR_STATUS_HEIGHT = 18.dp
private val TOOLBAR_SCENE_TEXT_MAX_WIDTH = 210.dp

private data class BrushLibraryLayoutSpec(
    val dropdownWidth: androidx.compose.ui.unit.Dp,
    val dropdownMaxHeight: androidx.compose.ui.unit.Dp,
    val menuOffsetX: androidx.compose.ui.unit.Dp,
    val contentMinHeight: androidx.compose.ui.unit.Dp,
    val railWidth: androidx.compose.ui.unit.Dp,
    val tuningPanelWidth: androidx.compose.ui.unit.Dp,
    val contentGap: androidx.compose.ui.unit.Dp
)

private fun brushLibraryLayoutSpec(
    screenWidthDp: Int,
    screenHeightDp: Int
): BrushLibraryLayoutSpec {
    val widthDp = screenWidthDp.dp
    val heightDp = screenHeightDp.dp
    return when {
        screenWidthDp >= 1400 -> {
            val dropdownWidth = (widthDp * 0.42f).coerceIn(640.dp, 700.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.62f).coerceIn(520.dp, 560.dp),
                menuOffsetX = (dropdownWidth * -0.34f).coerceIn((-340).dp, (-250).dp),
                contentMinHeight = 280.dp,
                railWidth = 108.dp,
                tuningPanelWidth = 176.dp,
                contentGap = 6.dp
            )
        }

        screenWidthDp >= 1000 -> {
            val dropdownWidth = (widthDp * 0.56f).coerceIn(600.dp, 660.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.68f).coerceIn(480.dp, 520.dp),
                menuOffsetX = (dropdownWidth * -0.3f).coerceIn((-280).dp, (-190).dp),
                contentMinHeight = 260.dp,
                railWidth = 104.dp,
                tuningPanelWidth = 170.dp,
                contentGap = 6.dp
            )
        }

        else -> {
            val dropdownWidth = (widthDp - 24.dp).coerceIn(320.dp, 560.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.74f).coerceIn(420.dp, 520.dp),
                menuOffsetX = (dropdownWidth * -0.22f).coerceIn((-160).dp, (-92).dp),
                contentMinHeight = 220.dp,
                railWidth = 104.dp,
                tuningPanelWidth = 158.dp,
                contentGap = 6.dp
            )
        }
    }
}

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
    var showCreateProjectSheet by remember { mutableStateOf(false) }
    var showProjectSettingsSheet by remember { mutableStateOf(false) }
    var showScenesDialog by remember { mutableStateOf(false) }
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

    val brushPresetExportLauncher = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        if (uri != null) {
            viewModel.exportBrushPresets(uri)
        }
    }

    val brushPresetImportLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importBrushPresets(uri)
        }
    }

    val brushTextureImportLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importBrushTexture(uri)
        }
    }

    fun closeProPanels() {
        showPenPanel = false
        showBrushPanel = false
    }

    val activePreset = remember(viewModel.lastAppliedPresetId, viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.id == viewModel.lastAppliedPresetId }
    }
    val defaultPenPreset = remember(viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.tool == DrawingTool.PEN } ?: BrushPreset(name = "Pen", tool = DrawingTool.PEN)
    }
    val defaultBrushPreset = remember(viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.tool == DrawingTool.BRUSH } ?: BrushPreset(name = "Brush", tool = DrawingTool.BRUSH)
    }
    val basePenPreset = remember(activePreset, defaultPenPreset) {
        activePreset?.takeIf { it.tool == DrawingTool.PEN } ?: defaultPenPreset
    }
    val baseBrushPreset = remember(activePreset, defaultBrushPreset) {
        activePreset?.takeIf { it.tool == DrawingTool.BRUSH } ?: defaultBrushPreset
    }
    val penCompactPreview = remember(viewModel.currentTool, viewModel.brushSettings, basePenPreset) {
        if (viewModel.currentTool == DrawingTool.PEN) {
            basePenPreset.copy(
                id = "compact-pen",
                tool = DrawingTool.PEN,
                color = viewModel.brushSettings.color,
                size = viewModel.brushSettings.size,
                opacity = viewModel.brushSettings.opacity,
                pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
                pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
                stabilization = viewModel.brushSettings.stabilization,
                smoothing = viewModel.brushSettings.smoothing,
                shape = viewModel.brushSettings.shape,
                spacing = viewModel.brushSettings.spacing,
                customTexturePath = viewModel.brushSettings.customTexturePath
            )
        } else {
            basePenPreset.copy(id = "compact-pen")
        }
    }
    val brushCompactPreview = remember(viewModel.currentTool, viewModel.brushSettings, baseBrushPreset) {
        if (viewModel.currentTool == DrawingTool.BRUSH) {
            baseBrushPreset.copy(
                id = "compact-brush",
                tool = DrawingTool.BRUSH,
                color = viewModel.brushSettings.color,
                size = viewModel.brushSettings.size,
                opacity = viewModel.brushSettings.opacity,
                pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
                pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
                stabilization = viewModel.brushSettings.stabilization,
                smoothing = viewModel.brushSettings.smoothing,
                shape = viewModel.brushSettings.shape,
                spacing = viewModel.brushSettings.spacing,
                customTexturePath = viewModel.brushSettings.customTexturePath
            )
        } else {
            baseBrushPreset.copy(id = "compact-brush")
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(DarkBackground)
            .testTag(UiTestTags.TOOLBAR_ROOT)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Title
        Column(
            modifier = Modifier.width(TOOLBAR_TITLE_WIDTH),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "Draw & Paint",
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(TOOLBAR_STATUS_HEIGHT),
                contentAlignment = Alignment.CenterStart
            ) {
                when {
                    viewModel.isExporting -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = TextSecondary
                        )
                        Text(
                            text = "Exportando...",
                            color = TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    viewModel.lastExportLabel != null -> Text(
                        text = "Exportado: ${viewModel.lastExportLabel}",
                        color = AccentPink,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    viewModel.exportError != null -> Text(
                        text = viewModel.exportError ?: "Error de export",
                        color = ErrorRed,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    viewModel.brushPresetFeedbackMessage != null -> Text(
                        text = viewModel.brushPresetFeedbackMessage ?: "",
                        color = if (viewModel.brushPresetFeedbackIsError) ErrorRed else AccentPink,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    else -> Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SceneStepperButton(
                            label = "<",
                            testTag = UiTestTags.TOOLBAR_SCENE_PREVIOUS,
                            enabled = viewModel.canSelectPreviousScene(),
                            onClick = viewModel::selectPreviousScene
                        )
                        Text(
                            modifier = Modifier
                                .widthIn(max = TOOLBAR_SCENE_TEXT_MAX_WIDTH)
                                .testTag(UiTestTags.TOOLBAR_SCENE_STATUS),
                            text = "Escena ${viewModel.getCurrentSceneIndex() + 1}/${viewModel.getSceneCount()}: ${viewModel.getCurrentSceneName()}",
                            color = TextSecondary,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SceneStepperButton(
                            label = ">",
                            testTag = UiTestTags.TOOLBAR_SCENE_NEXT,
                            enabled = viewModel.canSelectNextScene(),
                            onClick = viewModel::selectNextScene
                        )
                    }
                }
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
                BrushToolButton(
                    label = "P",
                    previewPreset = penCompactPreview,
                    isActive = viewModel.currentTool == DrawingTool.PEN || showPenPanel,
                    accessibilityLabel = "Pen Tool",
                    testTag = "toolButton:Pen Tool",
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
                    onExportPresets = {
                        brushPresetExportLauncher.launch(viewModel.getSuggestedBrushPresetExportFileName())
                    },
                    onImportPresets = {
                        brushPresetImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onImportTexture = {
                        brushTextureImportLauncher.launch(arrayOf("image/png", "image/jpeg", "image/*"))
                    },
                    onClearTexture = viewModel::clearBrushTexture,
                    onDismiss = { showPenPanel = false }
                )
            }

            // Brush tool
            Box {
                BrushToolButton(
                    label = "B",
                    previewPreset = brushCompactPreview,
                    isActive = viewModel.currentTool == DrawingTool.BRUSH || showBrushPanel,
                    accessibilityLabel = "Brush Tool",
                    testTag = "toolButton:Brush Tool",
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
                    onExportPresets = {
                        brushPresetExportLauncher.launch(viewModel.getSuggestedBrushPresetExportFileName())
                    },
                    onImportPresets = {
                        brushPresetImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    onImportTexture = {
                        brushTextureImportLauncher.launch(arrayOf("image/png", "image/jpeg", "image/*"))
                    },
                    onClearTexture = viewModel::clearBrushTexture,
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
                isActive = viewModel.currentTool == DrawingTool.LASSO || viewModel.currentTool == DrawingTool.TRANSFORM,
                accessibilityLabel = if (viewModel.currentTool == DrawingTool.TRANSFORM) "Transform Tool" else "Lasso Tool",
                testTag = if (viewModel.currentTool == DrawingTool.TRANSFORM) UiTestTags.TOOLBAR_TRANSFORM_TOOL else UiTestTags.TOOLBAR_LASSO_TOOL,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.LASSO)
                },
                onLongPress = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.TRANSFORM)
                }
            )

            // Undo button
            ToolButton(
                emoji = "☚",
                isActive = false,
                enabled = viewModel.canUndo,
                accessibilityLabel = "Undo",
                testTag = UiTestTags.TOOLBAR_UNDO,
                onClick = { viewModel.undo() },
                fontSize = 30.sp
            )

            // Redo button
            ToolButton(
                emoji = "☛",
                isActive = false,
                enabled = viewModel.canRedo,
                accessibilityLabel = "Redo",
                testTag = UiTestTags.TOOLBAR_REDO,
                onClick = { viewModel.redo() },
                fontSize = 30.sp
            )

            // Color picker button
            Box {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .testTag(UiTestTags.TOOLBAR_BRUSH_COLOR)
                        .semantics { contentDescription = "Brush Color" }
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
                    testTag = UiTestTags.TOOLBAR_HOME,
                    onClick = onHomeClick
                )
            }

            Box {
                ToolButton(
                    emoji = "𖣓",
                    isActive = showSettingsMenu,
                    testTag = UiTestTags.TOOLBAR_SETTINGS,
                    onClick = { showSettingsMenu = !showSettingsMenu }
                )

                DropdownMenu(
                    expanded = showSettingsMenu,
                    onDismissRequest = { showSettingsMenu = false },
                    modifier = Modifier
                        .background(DarkSurface)
                        .testTag(UiTestTags.TOOLBAR_SETTINGS_MENU)
                ) {
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_NEW_PROJECT),
                    text = { Text("Nuevo proyecto", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        showCreateProjectSheet = true
                    }
                )
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_SAVE_NOW),
                    text = { Text("Guardar ahora", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        viewModel.saveProjectNowAsync()
                    }
                )
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_PROJECT_SETTINGS),
                    text = { Text("Ajustes del proyecto...", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        showProjectSettingsSheet = true
                    }
                )
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_SCENES),
                    text = { Text("Escenas...", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        showScenesDialog = true
                    }
                )

                HorizontalDivider()
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_EXPORT),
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
                                showSettingsMenu = false
                                viewModel.loadProjectAsync(summary.id)
                            }
                        )
                    }
                }
                }
            }
        }
    }

    if (showCreateProjectSheet) {
        ProjectSettingsSheet(
            mode = ProjectSettingsMode.CREATE,
            initialName = "Nuevo Proyecto",
            initialFps = 8,
            onDismiss = { showCreateProjectSheet = false },
            onSubmit = { name, fps, width, height, canvasColor ->
                viewModel.createNewProject(
                    name = name.ifBlank { "Nuevo Proyecto" },
                    fps = fps,
                    projectWidth = width ?: 1920,
                    projectHeight = height ?: 1080,
                    canvasColor = canvasColor
                )
                showCreateProjectSheet = false
            }
        )
    }

    if (showProjectSettingsSheet) {
        ProjectSettingsSheet(
            mode = ProjectSettingsMode.EDIT,
            initialName = viewModel.project.name,
            initialFps = viewModel.project.fps,
            initialCanvasColor = viewModel.project.canvasColor,
            onDismiss = { showProjectSettingsSheet = false },
            onSubmit = { name, fps, _, _, canvasColor ->
                viewModel.updateCurrentProjectSettings(name, fps, canvasColor)
                showProjectSettingsSheet = false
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
                            ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> mp4DocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.GIF -> gifDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.PNG_SEQUENCE -> Unit
                        }
                    }
                    ExportDestinationKind.DIRECTORY -> pngDirectoryLauncher.launch(null)
                }
            }
        )
    }

    if (showScenesDialog) {
        ScenesDialog(
            viewModel = viewModel,
            onDismiss = { showScenesDialog = false }
        )
    }

    if (viewModel.isSaveBrushPresetDialogVisible) {
        BrushPresetNameDialog(
            title = "Guardar preset",
            confirmLabel = "Guardar",
            value = viewModel.saveBrushPresetName,
            errorMessage = viewModel.saveBrushPresetError,
            onValueChange = viewModel::updateSaveBrushPresetName,
            onDismiss = viewModel::dismissSaveBrushPresetDialog,
            onConfirm = viewModel::confirmSaveBrushPreset
        )
    }

    if (viewModel.renameBrushPresetId != null) {
        BrushPresetNameDialog(
            title = "Renombrar preset",
            confirmLabel = "Guardar",
            value = viewModel.renameBrushPresetName,
            errorMessage = viewModel.renameBrushPresetError,
            onValueChange = viewModel::updateRenamePresetName,
            onDismiss = viewModel::dismissRenamePresetDialog,
            onConfirm = viewModel::confirmRenamePreset
        )
    }

    val presetPendingDelete = remember(viewModel.presetPendingDeletionId, viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.id == viewModel.presetPendingDeletionId }
    }
    if (presetPendingDelete != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeletePresetRequest,
            containerColor = DarkSurface,
            title = { Text("Borrar preset", color = TextPrimary) },
            text = {
                Text(
                    "Se borrara \"${presetPendingDelete.name}\" de la biblioteca global.",
                    color = TextSecondary
                )
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissDeletePresetRequest) {
                    Text("Cancelar", color = TextSecondary)
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDeletePreset) {
                    Text("Borrar", color = ErrorRed)
                }
            }
        )
    }
}

@Composable
private fun SceneStepperButton(
    label: String,
    testTag: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(testTag)
            .clip(RoundedCornerShape(999.dp))
            .background(if (enabled) DarkSurface else DarkSurface.copy(alpha = 0.45f))
            .border(
                1.dp,
                if (enabled) DividerColor.copy(alpha = 0.7f) else DividerColor.copy(alpha = 0.25f),
                RoundedCornerShape(999.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.45f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BrushSettingsDropdown(
    expanded: Boolean,
    tool: DrawingTool,
    viewModel: AnimationViewModel,
    onExportPresets: () -> Unit,
    onImportPresets: () -> Unit,
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit,
    onDismiss: () -> Unit
) {
    val configuration = LocalConfiguration.current
    val layout = remember(configuration.screenWidthDp, configuration.screenHeightDp) {
        brushLibraryLayoutSpec(
            screenWidthDp = configuration.screenWidthDp,
            screenHeightDp = configuration.screenHeightDp
        )
    }
    val dropdownWidth = layout.dropdownWidth
    val dropdownMaxHeight = layout.dropdownMaxHeight
    val menuOffsetX = layout.menuOffsetX
    val tuningPanelWidth = layout.tuningPanelWidth
    val isCompactLayout = configuration.screenWidthDp < 1000
    LaunchedEffect(isCompactLayout) {
        viewModel.updateBrushLibraryCompactLayout(isCompactLayout)
    }
    val visiblePresets = remember(viewModel.brushPresets, tool) {
        viewModel.brushPresets
            .filter { preset -> preset.tool == tool }
            .ifEmpty { viewModel.brushPresets }
            .sortedWith(
                compareBy<BrushPreset>(
                    { if (presetIsFactory(it)) 0 else 1 },
                    { BrushPresetRepository.factorySortIndex(it.factoryKey) },
                    { if (presetIsFactory(it)) it.name else "" },
                    { it.createdAt }
                )
            )
    }
    val factoryPresets = remember(visiblePresets) { visiblePresets.filter(::presetIsFactory) }
    val userPresets = remember(visiblePresets) { visiblePresets.filterNot(::presetIsFactory) }
    val visibleCategories = remember(
        viewModel.brushBrowserCategories,
        factoryPresets,
        userPresets,
        viewModel.brushTextureEntries
    ) {
        viewModel.brushBrowserCategories.filter { category ->
            when {
                category == BrushBrowserCategory.USER_BRUSHES -> userPresets.isNotEmpty()
                category.isTextureCategory -> viewModel.brushTextureEntries.any { it.browserCategory() == category }
                else -> factoryPresets.any { it.browserCategory() == category }
            }
        }
    }
    val categoryCounts = remember(factoryPresets, userPresets, viewModel.brushTextureEntries) {
        BrushBrowserCategory.entries.associateWith { category ->
            when {
                category == BrushBrowserCategory.USER_BRUSHES -> userPresets.size
                category.isTextureCategory -> viewModel.brushTextureEntries.count { it.browserCategory() == category }
                else -> factoryPresets.count { it.browserCategory() == category }
            }
        }
    }
    val activePreset = remember(viewModel.lastAppliedPresetId, viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.id == viewModel.lastAppliedPresetId }
    }
    val presetBaseName = remember(tool, viewModel.brushPresets.size) { viewModel.getSuggestedBrushPresetName() }
    val textureLabel = remember(viewModel.brushSettings.customTexturePath) {
        brushTextureLabel(viewModel.brushSettings.customTexturePath)
    }
    val livePreviewPreset = remember(
        tool,
        viewModel.brushSettings,
        activePreset?.name
    ) {
        BrushPreset(
            id = "live-preview",
            name = activePreset?.name ?: presetBaseName,
            color = viewModel.brushSettings.color,
            tool = if (tool == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN,
            size = viewModel.brushSettings.size,
            opacity = viewModel.brushSettings.opacity,
            pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
            pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
            stabilization = viewModel.brushSettings.stabilization,
            smoothing = viewModel.brushSettings.smoothing,
            shape = viewModel.brushSettings.shape,
            spacing = viewModel.brushSettings.spacing,
            customTexturePath = viewModel.brushSettings.customTexturePath
        )
    }
    val activeTextureReference = viewModel.brushSettings.customTexturePath
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(menuOffsetX, 8.dp),
        modifier = Modifier
            .width(dropdownWidth)
            .heightIn(max = dropdownMaxHeight)
            .background(DarkSurface, RoundedCornerShape(14.dp))
            .padding(8.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = dropdownMaxHeight - 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Brush Library",
                        color = TextPrimary,
                        fontSize = if (isCompactLayout) 15.sp else 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        if (tool == DrawingTool.PEN) {
                            "Sketching e inking con navegador vertical"
                        } else {
                            "Brushes, markers y texturas con navegador vertical"
                        },
                        color = TextSecondary,
                        fontSize = if (isCompactLayout) 9.sp else 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(if (isCompactLayout) 4.dp else 6.dp)) {
                    BrushActionChip(label = if (isCompactLayout) "Imp" else "Importar", onClick = onImportPresets)
                    BrushActionChip(label = if (isCompactLayout) "Exp" else "Exportar", onClick = onExportPresets)
                    BrushActionChip(label = "Guardar", accent = true, onClick = viewModel::showSaveBrushPresetDialog)
                }
            }

            Crossfade(targetState = activePreset?.name ?: "Sin preset aplicado", label = "activePresetSummary") { activeName ->
                Text(
                    text = "Activo: $activeName",
                    color = if (activePreset != null) AccentPink else TextSecondary,
                    fontSize = 9.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = layout.contentMinHeight, max = dropdownMaxHeight - 92.dp),
                horizontalArrangement = Arrangement.spacedBy(layout.contentGap)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DarkSurfaceVariant.copy(alpha = 0.36f))
                        .border(1.dp, DividerColor.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(layout.contentGap)
                    ) {
                        BrushBrowserRail(
                            categories = visibleCategories,
                            selectedCategory = viewModel.brushBrowserCategory,
                            categoryCounts = categoryCounts,
                            onSelectCategory = viewModel::selectBrushBrowserCategory,
                            modifier = Modifier
                                .width(layout.railWidth)
                                .fillMaxHeight()
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF2D2E31))
                                .border(1.dp, DividerColor.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                                .padding(8.dp)
                        ) {
                            when (viewModel.brushBrowserCategory) {
                                BrushBrowserCategory.TEXTURES,
                                BrushBrowserCategory.IMPORTED -> {
                                    val visibleTextures = viewModel.brushTextureEntries.filter {
                                        it.browserCategory() == viewModel.brushBrowserCategory
                                    }
                                    BrushTextureVerticalList(
                                        title = viewModel.brushBrowserCategory.title,
                                        subtitle = viewModel.brushBrowserCategory.subtitle,
                                        entries = visibleTextures,
                                        thumbnailPaths = viewModel.brushTextureThumbnailPaths,
                                        selectedReference = activeTextureReference,
                                        onApply = { entry -> viewModel.applyBrushTextureReference(entry.reference) },
                                        onImportTexture = onImportTexture,
                                        onClearTexture = onClearTexture
                                    )
                                }

                                BrushBrowserCategory.USER_BRUSHES -> {
                                    BrushPresetVerticalList(
                                        title = viewModel.brushBrowserCategory.title,
                                        subtitle = viewModel.brushBrowserCategory.subtitle,
                                        presets = userPresets,
                                        thumbnailPaths = viewModel.brushPresetThumbnailPaths,
                                        selectedPresetId = viewModel.lastAppliedPresetId,
                                        selectionPulse = viewModel.brushPresetSelectionPulse,
                                        onApply = viewModel::applyPreset,
                                        onRename = { preset -> viewModel.beginRenamePreset(preset.id) },
                                        onDelete = { preset -> viewModel.requestDeletePreset(preset.id) },
                                        emptyMessage = "Aun no tienes pinceles guardados."
                                    )
                                }

                                else -> {
                                    val categoryPresets = factoryPresets.filter { it.browserCategory() == viewModel.brushBrowserCategory }
                                    BrushPresetVerticalList(
                                        title = viewModel.brushBrowserCategory.title,
                                        subtitle = viewModel.brushBrowserCategory.subtitle,
                                        presets = categoryPresets,
                                        thumbnailPaths = viewModel.brushPresetThumbnailPaths,
                                        selectedPresetId = viewModel.lastAppliedPresetId,
                                        selectionPulse = viewModel.brushPresetSelectionPulse,
                                        onApply = viewModel::applyPreset,
                                        onRename = { preset -> viewModel.beginRenamePreset(preset.id) },
                                        onDelete = { preset -> viewModel.requestDeletePreset(preset.id) },
                                        emptyMessage = "No hay pinceles en esta familia para la herramienta actual."
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .width(tuningPanelWidth)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (viewModel.showLivePreviewInTuningPanel) {
                        BrushLivePreviewCard(
                            preset = livePreviewPreset,
                            textureName = textureLabel,
                            compact = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    BrushTuningPanel(
                        tool = tool,
                        viewModel = viewModel,
                        presetBaseName = presetBaseName,
                        onImportTexture = onImportTexture,
                        onClearTexture = onClearTexture,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BrushTuningPanel(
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
        Text("Ajustes tecnicos", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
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
                label = "Stabilization",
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
                BrushShapeButton(
                    label = "Round",
                    shape = BrushShape.ROUND,
                    selected = viewModel.brushSettings.shape == BrushShape.ROUND,
                    onClick = { viewModel.setBrushShape(BrushShape.ROUND) },
                    modifier = Modifier.weight(1f)
                )
                BrushShapeButton(
                    label = "Square",
                    shape = BrushShape.SQUARE,
                    selected = viewModel.brushSettings.shape == BrushShape.SQUARE,
                    onClick = { viewModel.setBrushShape(BrushShape.SQUARE) },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrushShapeButton(
                    label = "Calligraphy",
                    shape = BrushShape.CALLIGRAPHY,
                    selected = viewModel.brushSettings.shape == BrushShape.CALLIGRAPHY,
                    onClick = { viewModel.setBrushShape(BrushShape.CALLIGRAPHY) },
                    modifier = Modifier.weight(1f)
                )
                BrushShapeButton(
                    label = "Marker",
                    shape = BrushShape.MARKER,
                    selected = viewModel.brushSettings.shape == BrushShape.MARKER,
                    onClick = { viewModel.setBrushShape(BrushShape.MARKER) },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BrushShapeButton(
                    label = "Pencil",
                    shape = BrushShape.PENCIL,
                    selected = viewModel.brushSettings.shape == BrushShape.PENCIL,
                    onClick = { viewModel.setBrushShape(BrushShape.PENCIL) },
                    modifier = Modifier.weight(1f)
                )
                BrushShapeButton(
                    label = "Airbrush",
                    shape = BrushShape.AIRBRUSH,
                    selected = viewModel.brushSettings.shape == BrushShape.AIRBRUSH,
                    onClick = { viewModel.setBrushShape(BrushShape.AIRBRUSH) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BrushBrowserRail(
    categories: List<BrushBrowserCategory>,
    selectedCategory: BrushBrowserCategory,
    categoryCounts: Map<BrushBrowserCategory, Int>,
    onSelectCategory: (BrushBrowserCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF2A2B2E))
            .border(1.dp, DividerColor.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
            .padding(6.dp)
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        categories.forEach { category ->
            BrushBrowserRailButton(
                iconLabel = category.tag,
                title = category.title,
                count = categoryCounts[category] ?: 0,
                accent = browserCategoryAccent(category),
                selected = selectedCategory == category,
                onClick = { onSelectCategory(category) }
            )
        }
    }
}

@Composable
private fun BrushBrowserRailButton(
    iconLabel: String,
    title: String,
    count: Int,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.02f else 1f,
        label = "brushRailScale:$title"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) accent else DividerColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = if (selected) 0.2f else 0.12f))
                .border(1.dp, accent.copy(alpha = if (selected) 0.8f else 0.24f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(iconLabel, color = if (selected) accent else TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, color = if (selected) accent else TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(
            text = count.toString(),
            color = if (selected) accent else TextSecondary,
            fontSize = 8.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun BrushPresetVerticalList(
    title: String,
    subtitle: String,
    presets: List<BrushPreset>,
    thumbnailPaths: Map<String, String>,
    selectedPresetId: String?,
    selectionPulse: Int,
    onApply: (BrushPreset) -> Unit,
    onRename: (BrushPreset) -> Unit,
    onDelete: (BrushPreset) -> Unit,
    emptyMessage: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BrushCollectionHeader(
            title = title,
            subtitle = subtitle,
            count = presets.size,
            accent = if (presets.any(::presetIsFactory)) Color(0xFF8CCB9B) else Color(0xFF89C2FF)
        )
        if (presets.isEmpty()) {
            Text(emptyMessage, color = TextSecondary, fontSize = 10.sp)
        } else {
            presets.forEach { preset ->
                BrushPresetCard(
                    preset = preset,
                    thumbnailPath = thumbnailPaths[preset.id],
                    isSelected = preset.id == selectedPresetId,
                    selectionPulse = selectionPulse,
                    onApply = { onApply(preset) },
                    onRename = { onRename(preset) },
                    onDelete = { onDelete(preset) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BrushTextureVerticalList(
    title: String,
    subtitle: String,
    entries: List<BrushTextureEntry>,
    thumbnailPaths: Map<String, String>,
    selectedReference: String?,
    onApply: (BrushTextureEntry) -> Unit,
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrushCollectionHeader(
                title = title,
                subtitle = subtitle,
                count = entries.size,
                accent = WarmAccent,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushActionChip(label = "Importar", onClick = onImportTexture)
                if (selectedReference != null) {
                    BrushActionChip(label = "Procedural", onClick = onClearTexture)
                }
            }
        }

        if (entries.isEmpty()) {
            Text("No hay texturas disponibles todavia.", color = TextSecondary, fontSize = 10.sp)
        } else {
            entries.forEach { entry ->
                BrushTextureCard(
                    entry = entry,
                    thumbnailPath = thumbnailPaths[entry.id],
                    isSelected = if (entry.isProcedural) selectedReference == null else selectedReference == entry.reference,
                    onApply = { onApply(entry) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BrushPresetCardGrid(
    presets: List<BrushPreset>,
    thumbnailPaths: Map<String, String>,
    selectedPresetId: String?,
    selectionPulse: Int,
    onApply: (BrushPreset) -> Unit,
    onRename: (BrushPreset) -> Unit,
    onDelete: (BrushPreset) -> Unit
) {
    val columns = 2
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        presets.chunked(columns).forEach { rowPresets ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowPresets.forEach { preset ->
                    BrushPresetCard(
                        preset = preset,
                        thumbnailPath = thumbnailPaths[preset.id],
                        isSelected = preset.id == selectedPresetId,
                        selectionPulse = selectionPulse,
                        onApply = { onApply(preset) },
                        onRename = { onRename(preset) },
                        onDelete = { onDelete(preset) },
                        modifier = Modifier.weight(1f)
                    )
                }
                repeat(columns - rowPresets.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun BrushPresetSectionHeader(
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp)
        }
        if (actionLabel != null && onAction != null) {
            BrushActionChip(label = actionLabel, accent = true, onClick = onAction)
        }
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
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = TextPrimary, fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(if (checked) "ON" else "OFF", color = if (checked) AccentPink else TextSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun BrushSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    val normalizedValue = if (value < 0.02f) 0f else value
    val animatedValue by animateFloatAsState(
        targetValue = normalizedValue,
        label = "brushSliderValue:$label"
    )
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
private fun BrushShapeButton(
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
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrushPresetShapeIcon(
                shape = shape,
                tint = if (selected) AccentPink else TextSecondary
            )
            Text(label, color = if (selected) AccentPink else TextPrimary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun BrushActionChip(
    label: String,
    accent: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (accent) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.75f))
            .border(
                1.dp,
                if (accent) AccentPink else DividerColor.copy(alpha = 0.35f),
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            color = if (accent) AccentPink else TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BrushPresetCard(
    preset: BrushPreset,
    thumbnailPath: String?,
    isSelected: Boolean,
    selectionPulse: Int,
    onApply: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pulseScaleTarget by remember(preset.id) { mutableStateOf(1f) }
    val scale by animateFloatAsState(
        targetValue = pulseScaleTarget,
        label = "presetScale:${preset.id}"
    )
    val backgroundColor by animateColorAsState(
        targetValue = when {
            isSelected -> Color(0xFF1777F2)
            else -> Color(0xFF353535)
        },
        label = "presetBackground:${preset.id}"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> Color(0xFF5CA6FF)
            else -> Color.White.copy(alpha = 0.06f)
        },
        label = "presetBorder:${preset.id}"
    )

    LaunchedEffect(isSelected, selectionPulse) {
        if (!isSelected || selectionPulse == 0) return@LaunchedEffect
        pulseScaleTarget = 1.03f
        delay(180)
        pulseScaleTarget = 1f
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onApply)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = preset.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = brushPreviewCaption(preset),
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BrushInfoChip(
                label = if (isSelected) "Activo" else brushCharacterLabel(preset),
                tint = if (isSelected) Color.White else browserCategoryAccent(preset.browserCategory())
            )
        }

        BrushPresetThumbnail(
            preset = preset,
            thumbnailPath = thumbnailPath,
            isSelected = isSelected,
            previewKind = BrushPreviewKind.LIBRARY_PRESET,
            thumbnailHeight = if (isSelected) 58.dp else 44.dp,
            modifier = Modifier.fillMaxWidth()
        )

        if (isSelected || !presetIsFactory(preset)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrushInfoChip(label = if (preset.tool == DrawingTool.PEN) "Lapiz" else "Pincel", tint = Color.White.copy(alpha = 0.8f))
                BrushInfoChip(label = if (preset.customTexturePath != null) "Textura" else "Procedural", tint = Color.White.copy(alpha = 0.72f))
            }
        }

        if (isSelected && !presetIsFactory(preset)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushActionChip(label = "Renombrar", onClick = onRename)
                BrushActionChip(label = "Borrar", onClick = onDelete)
            }
        }
    }
}

@Composable
private fun BrushTextureCard(
    entry: BrushTextureEntry,
    thumbnailPath: String?,
    isSelected: Boolean,
    onApply: () -> Unit,
    modifier: Modifier = Modifier
) {
    var pulseScaleTarget by remember(entry.id) { mutableStateOf(1f) }
    val scale by animateFloatAsState(
        targetValue = pulseScaleTarget,
        label = "textureScale:${entry.id}"
    )
    val backgroundColor by animateColorAsState(
        targetValue = if (isSelected) Color(0xFF1777F2) else Color(0xFF353535),
        label = "textureBackground:${entry.id}"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) Color(0xFF5CA6FF) else Color.White.copy(alpha = 0.06f),
        label = "textureBorder:${entry.id}"
    )

    LaunchedEffect(isSelected) {
        if (!isSelected) return@LaunchedEffect
        pulseScaleTarget = 1.02f
        delay(160)
        pulseScaleTarget = 1f
    }

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(12.dp))
            .background(backgroundColor)
            .border(1.1.dp, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onApply)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.name,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = entry.subtitle,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BrushInfoChip(
                label = if (isSelected) "Activa" else textureSourceLabel(entry),
                tint = if (isSelected) Color.White else textureSourceTint(entry)
            )
        }

        BrushTextureThumbnail(
            entry = entry,
            thumbnailPath = thumbnailPath,
            isSelected = isSelected,
            previewKind = BrushPreviewKind.LIBRARY_TEXTURE,
            modifier = Modifier.fillMaxWidth()
        )

        if (isSelected) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrushInfoChip(label = textureMoodLabel(entry), tint = Color.White.copy(alpha = 0.8f))
                BrushInfoChip(
                    label = if (entry.isProcedural) "Motor" else "Tip real",
                    tint = Color.White.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
private fun BrushLivePreviewCard(
    preset: BrushPreset,
    textureName: String?,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.62f))
            .border(1.dp, DividerColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(if (compact) 6.dp else 10.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Preview en vivo",
                color = TextPrimary,
                fontSize = if (compact) 10.sp else 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            BrushInfoChip(
                label = if (textureName != null) "Texturizado" else "Procedural",
                tint = if (textureName != null) AccentPink else TextSecondary
            )
        }
        BrushPresetThumbnail(
            preset = preset,
            thumbnailPath = null,
            isSelected = false,
            previewKind = BrushPreviewKind.LIVE_PREVIEW,
            thumbnailHeight = if (compact) 56.dp else 84.dp,
            modifier = Modifier.fillMaxWidth()
        )
        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                BrushInfoChip(label = if (preset.tool == DrawingTool.PEN) "Lapiz" else "Pincel", tint = TextSecondary)
                BrushInfoChip(label = brushShapeLabel(preset.shape), tint = brushPreviewAccent(preset))
                BrushInfoChip(label = "${preset.size.toInt()}px", tint = TextSecondary)
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BrushInfoChip(label = if (preset.tool == DrawingTool.PEN) "Lapiz" else "Pincel", tint = TextSecondary)
                BrushInfoChip(label = "${preset.size.toInt()} px", tint = TextSecondary)
                BrushInfoChip(label = "${(preset.opacity * 100f).toInt()}%", tint = TextSecondary)
                BrushInfoChip(label = brushShapeLabel(preset.shape), tint = brushPreviewAccent(preset))
            }
            Text(
                text = brushPreviewCaption(preset),
                color = TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun BrushPresetThumbnail(
    preset: BrushPreset,
    thumbnailPath: String?,
    isSelected: Boolean,
    previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_PRESET,
    thumbnailHeight: androidx.compose.ui.unit.Dp = 96.dp,
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromPreset(preset, previewKind),
            widthPx = if (previewKind == BrushPreviewKind.TOOLBAR_ICON) 104 else 360,
            heightPx = if (previewKind == BrushPreviewKind.TOOLBAR_ICON) 104 else if (previewKind == BrushPreviewKind.LIVE_PREVIEW) 140 else 176
        )
    } else {
        null
    }
    val accent = brushPreviewAccent(preset)
    val frameColor = if (isSelected) {
        AccentPink.copy(alpha = 0.45f)
    } else {
        accent.copy(alpha = 0.24f)
    }
    Box(
        modifier = modifier
            .height(thumbnailHeight)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF232427))
            .border(1.dp, frameColor, RoundedCornerShape(12.dp))
    ) {
        val image = cachedImage ?: generatedImage
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "Thumbnail ${preset.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BrushTextureThumbnail(
    entry: BrushTextureEntry,
    thumbnailPath: String?,
    isSelected: Boolean,
    previewKind: BrushPreviewKind = BrushPreviewKind.LIBRARY_TEXTURE,
    modifier: Modifier = Modifier
) {
    val cachedImage = rememberBrushPresetThumbnail(thumbnailPath)
    val generatedImage = if (cachedImage == null) {
        rememberBrushPreviewBitmap(
            spec = BrushPreviewSpec.fromTextureEntry(entry, previewKind),
            widthPx = 360,
            heightPx = 176
        )
    } else {
        null
    }
    val accent = browserCategoryAccent(entry.browserCategory())
    Box(
        modifier = modifier
            .height(if (isSelected) 56.dp else 44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF232427))
            .border(
                1.dp,
                if (isSelected) AccentPink.copy(alpha = 0.45f) else accent.copy(alpha = 0.24f),
                RoundedCornerShape(12.dp)
            )
    ) {
        val image = cachedImage ?: generatedImage
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = "Thumbnail ${entry.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
private fun BrushPresetThumbnailCanvas(
    preset: BrushPreset,
    modifier: Modifier = Modifier
) {
    val accent = browserCategoryAccent(visualBrushFamily(preset))
    Canvas(modifier = modifier) {
        val corner = size.minDimension * 0.14f
        drawRoundRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(DarkSurfaceVariant, DarkSurface)
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.04f),
            topLeft = Offset(size.width * 0.04f, size.height * 0.09f),
            size = Size(size.width * 0.92f, size.height * 0.83f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f)
        )

        when (visualBrushFamily(preset)) {
            BrushBrowserCategory.SKETCHING -> drawSketchHeroStroke(preset)
            BrushBrowserCategory.INKING -> drawInkingHeroStroke(preset)
            BrushBrowserCategory.CALLIGRAPHY -> drawCalligraphyHeroStroke()
            BrushBrowserCategory.MARKERS -> drawMarkerHeroStroke()
            BrushBrowserCategory.USER_BRUSHES -> drawDerivedHeroStroke(preset)
            else -> drawInkingHeroStroke(preset)
        }

        drawRoundRect(
            color = accent.copy(alpha = 0.22f),
            topLeft = Offset(1f, 1f),
            size = Size(size.width - 2f, size.height - 2f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
            style = Stroke(width = 1f)
        )
    }
}

@Composable
private fun BrushTextureThumbnailCanvas(
    entry: BrushTextureEntry,
    modifier: Modifier = Modifier
) {
    val accent = browserCategoryAccent(entry.browserCategory())
    val subtype = textureSubtype(entry)
    val variant = (kotlin.math.abs(entry.id.hashCode()) + subtype.hashCode()) % 3
    Canvas(modifier = modifier) {
        val corner = size.minDimension * 0.14f
        drawRoundRect(
            brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                colors = listOf(DarkSurfaceVariant, DarkSurface)
            ),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.04f),
            topLeft = Offset(size.width * 0.04f, size.height * 0.09f),
            size = Size(size.width * 0.92f, size.height * 0.83f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(18f, 18f)
        )

        if (entry.isProcedural) {
            drawPath(
                path = heroStrokePath(size, 0.64f, 0.38f, 0.64f, 0.36f),
                color = Color(0xFFF8F8F5),
                style = Stroke(width = size.height * 0.11f, cap = StrokeCap.Round)
            )
        } else {
            val centerY = when (variant) {
                0 -> 0.62f
                1 -> 0.66f
                else -> 0.58f
            }
            val thickness = when (subtype) {
                "ink" -> 0.16f
                "pencil" -> 0.2f
                "charcoal" -> 0.24f
                "wash" -> 0.28f
                "imported" -> 0.22f
                else -> if (variant == 1) 0.18f else 0.22f
            }
            drawPath(
                path = heroRibbonPath(size, centerY, thickness),
                color = Color(0xFFF8F8F5)
            )
            repeat(28) { index ->
                val strokeWidth = when (subtype) {
                    "ink" -> 1f
                    "charcoal" -> 1.8f
                    "wash" -> 2.2f
                    else -> 1.2f
                }
                drawLine(
                    color = Color.White.copy(alpha = 0.12f + previewNoise(index + entry.id.hashCode()) * 0.16f),
                    start = Offset(size.width * 0.12f, size.height * (0.4f + variant * 0.03f + index * 0.007f)),
                    end = Offset(size.width * 0.86f, size.height * (0.32f + variant * 0.02f + index * 0.01f)),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }
            drawPath(
                path = heroStrokePath(size, 0.64f, 0.38f, 0.64f, 0.36f + variant * 0.02f),
                color = Color.White.copy(alpha = 0.2f),
                style = Stroke(width = size.height * 0.03f, cap = StrokeCap.Round)
            )
            if (subtype == "charcoal") {
                repeat(20) { index ->
                    val point = pointOnHeroPath(size, index / 19f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.2f),
                        radius = size.height * 0.01f,
                        center = Offset(point.x, point.y + (previewNoise(index + 79) - 0.5f) * size.height * 0.14f)
                    )
                }
            }
            if (subtype == "wash") {
                drawPath(
                    path = heroRibbonPath(size, centerY + 0.02f, thickness + 0.07f),
                    color = Color.White.copy(alpha = 0.16f)
                )
            }
        }
        drawRoundRect(
            color = accent.copy(alpha = 0.22f),
            topLeft = Offset(1f, 1f),
            size = Size(size.width - 2f, size.height - 2f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(corner, corner),
            style = Stroke(width = 1f)
        )
    }
}

private fun previewNoise(seed: Int): Float {
    val angle = (seed * 12.9898f) % 360f
    return ((sin(angle) + 1f) * 0.5f).coerceIn(0f, 1f)
}

private fun heroStrokePath(
    size: Size,
    startY: Float,
    ctrlYOffsetA: Float,
    ctrlYOffsetB: Float,
    endY: Float
): androidx.compose.ui.graphics.Path {
    return androidx.compose.ui.graphics.Path().apply {
        moveTo(size.width * 0.13f, size.height * startY)
        cubicTo(
            size.width * 0.3f,
            size.height * ctrlYOffsetA,
            size.width * 0.64f,
            size.height * ctrlYOffsetB,
            size.width * 0.88f,
            size.height * endY
        )
    }
}

private fun heroRibbonPath(
    size: Size,
    centerY: Float,
    thickness: Float
): androidx.compose.ui.graphics.Path {
    return androidx.compose.ui.graphics.Path().apply {
        moveTo(size.width * 0.13f, size.height * centerY)
        cubicTo(
            size.width * 0.3f,
            size.height * (centerY - thickness),
            size.width * 0.64f,
            size.height * (centerY + thickness * 0.18f),
            size.width * 0.88f,
            size.height * (centerY - thickness * 0.14f)
        )
        lineTo(size.width * 0.88f, size.height * (centerY + thickness * 0.42f))
        cubicTo(
            size.width * 0.64f,
            size.height * (centerY + thickness),
            size.width * 0.3f,
            size.height * (centerY + thickness * 1.14f),
            size.width * 0.13f,
            size.height * (centerY + thickness * 0.9f)
        )
        close()
    }
}

private fun browserCategoryAccent(category: BrushBrowserCategory): Color {
    return when (category) {
        BrushBrowserCategory.SKETCHING -> Color(0xFFC0AA76)
        BrushBrowserCategory.INKING -> BlueAccent
        BrushBrowserCategory.CALLIGRAPHY -> Color(0xFFAD88F6)
        BrushBrowserCategory.MARKERS -> WarmAccentDark
        BrushBrowserCategory.TEXTURES -> BlueAccent
        BrushBrowserCategory.IMPORTED -> WarmAccentDark
        BrushBrowserCategory.USER_BRUSHES -> Color(0xFF63C7D6)
    }
}

private fun visualBrushFamily(preset: BrushPreset): BrushBrowserCategory {
    return resolveVisualBrushFamily(preset)
}

private fun brushPreviewAccent(preset: BrushPreset): Color {
    return browserCategoryAccent(visualBrushFamily(preset))
}

private fun brushPreviewCaption(preset: BrushPreset): String {
    val textureLabel = brushTextureLabel(preset.customTexturePath)
    val finishLabel = when (visualBrushFamily(preset)) {
        BrushBrowserCategory.SKETCHING -> "dry grain"
        BrushBrowserCategory.INKING -> "monoline"
        BrushBrowserCategory.CALLIGRAPHY -> "ribbon nib"
        BrushBrowserCategory.MARKERS -> "opaque fill"
        BrushBrowserCategory.USER_BRUSHES -> "custom"
        else -> "stroke"
    }
    return if (textureLabel != null) {
        "$finishLabel - $textureLabel"
    } else {
        "$finishLabel - procedural"
    }
}

private fun brushTextureLabel(texturePath: String?): String? {
    if (texturePath.isNullOrBlank()) return null
    val raw = texturePath.substringAfterLast('/').substringBeforeLast('.')
    return raw
        .replace('_', ' ')
        .replace('-', ' ')
        .trim()
        .ifBlank { null }
}

private fun brushCharacterLabel(preset: BrushPreset): String {
    return when (visualBrushFamily(preset)) {
        BrushBrowserCategory.SKETCHING -> "Sketch"
        BrushBrowserCategory.INKING -> "Monoline"
        BrushBrowserCategory.CALLIGRAPHY -> "Calligraphy"
        BrushBrowserCategory.MARKERS -> "Marker"
        BrushBrowserCategory.USER_BRUSHES -> "Custom"
        else -> "Brush"
    }
}

private fun brushTextureModeShortLabel(preset: BrushPreset): String {
    return if (preset.customTexturePath != null) "TXT" else "PRO"
}

private fun textureSourceLabel(entry: BrushTextureEntry): String {
    return when {
        entry.isProcedural -> "Procedural"
        entry.reference?.startsWith("asset://") == true -> "De fabrica"
        else -> "Importada"
    }
}

private fun textureSourceTint(entry: BrushTextureEntry): Color {
    return when {
        entry.isProcedural -> TextSecondary
        entry.reference?.startsWith("asset://") == true -> Color(0xFF8CCB9B)
        else -> WarmAccent
    }
}

private fun textureMoodLabel(entry: BrushTextureEntry): String {
    val normalized = textureSubtype(entry)
    return when {
        entry.isProcedural -> "Clean"
        normalized == "ink" -> "Ink"
        normalized == "pencil" -> "Grain"
        normalized == "charcoal" -> "Dry"
        normalized == "wash" -> "Wash"
        normalized == "imported" -> "Import"
        else -> "Tip"
    }
}

private fun textureSubtype(entry: BrushTextureEntry): String {
    return when (resolveTexturePreviewSubtype(entry.reference, entry.name, entry.source)) {
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.PROCEDURAL -> "procedural"
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.INK_TIP -> "ink"
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.PENCIL_GRAIN -> "pencil"
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.CHARCOAL_EDGE -> "charcoal"
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.WASH -> "wash"
        com.animation.libelulart.data.brush.BrushTexturePreviewSubtype.IMPORTED -> "imported"
        else -> "generic"
    }
}

private fun brushTextureAccent(label: String): Color {
    val normalized = label.lowercase()
    return when {
        "charcoal" in normalized -> Color(0xFFD8B36A)
        "pencil" in normalized -> Color(0xFF9CB7D9)
        "ink" in normalized -> Color(0xFFA3E1D4)
        "water" in normalized -> Color(0xFF7EBEE7)
        "import" in normalized -> WarmAccent
        else -> Color(0xFF89C2FF)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSketchHeroStroke(preset: BrushPreset) {
    val variant = kotlin.math.abs(preset.id.hashCode() + (preset.spacing * 1000f).toInt()) % 3
    val path = heroStrokePath(size, 0.74f, 0.24f, 0.82f, 0.28f)
    drawPath(
        path = path,
        color = Color(0xFFF7F7F4),
        style = Stroke(width = (size.height * (0.16f * (0.86f + (preset.size / 24f).coerceIn(0.2f, 1.4f) * 0.22f))).coerceIn(10f, 34f), cap = StrokeCap.Round)
    )
    repeat(64) { index ->
        val t = index / 63f
        val point = pointOnHeroPath(size, t)
        val jitter = (sin((index + preset.id.hashCode()) * 0.62f) * size.height * 0.016f).toFloat()
        drawCircle(
            color = Color.White.copy(alpha = 0.08f + previewNoise(index + preset.id.hashCode()) * 0.18f),
            radius = (size.height * 0.014f * (0.8f + previewNoise(index * 29 + preset.id.hashCode()))).coerceAtLeast(1f),
            center = Offset(point.x, point.y + jitter)
        )
    }
    repeat(18) { index ->
        val t = index / 17f
        val point = pointOnHeroPath(size, t)
        drawCircle(
            color = Color(0xFFEDE3CC).copy(alpha = 0.12f + previewNoise(index + 93) * 0.14f),
            radius = size.height * 0.011f,
            center = point
        )
    }
    if (variant != 1) {
        drawPath(
            path = heroStrokePath(size, 0.7f, 0.48f, 0.67f, 0.46f),
            color = Color.White.copy(alpha = 0.18f),
            style = Stroke(width = size.height * 0.032f, cap = StrokeCap.Round)
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInkingHeroStroke(preset: BrushPreset) {
    val variant = kotlin.math.abs(preset.id.hashCode() + (preset.opacity * 100f).toInt()) % 3
    val mainPath = when (variant) {
        0 -> heroStrokePath(size, 0.62f, 0.36f, 0.6f, 0.34f)
        1 -> heroStrokePath(size, 0.58f, 0.34f, 0.56f, 0.32f)
        else -> heroStrokePath(size, 0.66f, 0.42f, 0.62f, 0.38f)
    }
    drawPath(
        path = mainPath,
        color = Color(0xFFF9F9F6),
        style = Stroke(width = (size.height * 0.1f * (0.9f + (preset.size / 28f).coerceIn(0.15f, 1.1f) * 0.18f)).coerceIn(8f, 24f), cap = StrokeCap.Round)
    )
    drawPath(
        path = heroStrokePath(size, 0.68f, 0.5f, 0.64f, 0.42f + variant * 0.02f),
        color = Color.White.copy(alpha = 0.2f),
        style = Stroke(width = size.height * 0.035f, cap = StrokeCap.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCalligraphyHeroStroke() {
    drawPath(
        path = heroRibbonPath(size, 0.68f, 0.18f),
        color = Color(0xFFF8F8F4)
    )
    drawPath(
        path = heroStrokePath(size, 0.68f, 0.18f, 0.78f, 0.26f),
        color = Color.White.copy(alpha = 0.14f),
        style = Stroke(width = size.height * 0.03f, cap = StrokeCap.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMarkerHeroStroke() {
    drawPath(
        path = heroRibbonPath(size, 0.72f, 0.22f),
        color = Color(0xFFF8F8F4)
    )
    repeat(18) { index ->
        drawLine(
            color = Color.White.copy(alpha = 0.06f + previewNoise(index) * 0.08f),
            start = Offset(size.width * (0.18f + index * 0.024f), size.height * 0.42f),
            end = Offset(size.width * (0.4f + index * 0.024f), size.height * 0.62f),
            strokeWidth = 1.1f
        )
    }
    drawPath(
        path = heroStrokePath(size, 0.73f, 0.54f, 0.7f, 0.48f),
        color = Color.White.copy(alpha = 0.17f),
        style = Stroke(width = size.height * 0.05f, cap = StrokeCap.Round)
    )
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDerivedHeroStroke(preset: BrushPreset) {
    when {
        preset.shape == BrushShape.MARKER -> drawMarkerHeroStroke()
        preset.shape == BrushShape.CALLIGRAPHY -> drawCalligraphyHeroStroke()
        preset.customTexturePath?.contains("pencil", ignoreCase = true) == true -> drawSketchHeroStroke(preset)
        preset.customTexturePath?.contains("charcoal", ignoreCase = true) == true -> drawSketchHeroStroke(preset)
        preset.spacing > 0.42f -> drawSketchHeroStroke(preset)
        else -> drawInkingHeroStroke(preset)
    }
}

private fun pointOnHeroPath(size: Size, t: Float): Offset {
    val clampedT = t.coerceIn(0f, 1f)
    val p0 = Offset(size.width * 0.13f, size.height * 0.74f)
    val p1 = Offset(size.width * 0.3f, size.height * 0.24f)
    val p2 = Offset(size.width * 0.64f, size.height * 0.82f)
    val p3 = Offset(size.width * 0.88f, size.height * 0.28f)
    val oneMinusT = 1f - clampedT
    return (p0 * (oneMinusT * oneMinusT * oneMinusT)) +
        (p1 * (3f * oneMinusT * oneMinusT * clampedT)) +
        (p2 * (3f * oneMinusT * clampedT * clampedT)) +
        (p3 * (clampedT * clampedT * clampedT))
}

@Composable
private fun rememberBrushPresetThumbnail(thumbnailPath: String?): androidx.compose.ui.graphics.ImageBitmap? {
    return remember(thumbnailPath) {
        thumbnailPath
            ?.takeIf { File(it).exists() }
            ?.let { BitmapFactory.decodeFile(it) }
            ?.asImageBitmap()
    }
}

@Composable
private fun rememberBrushPreviewBitmap(
    spec: BrushPreviewSpec,
    widthPx: Int,
    heightPx: Int
): androidx.compose.ui.graphics.ImageBitmap {
    val context = LocalContext.current
    val renderer = remember(context) { BrushPreviewRenderer(context.applicationContext) }
    return remember(spec, widthPx, heightPx) {
        renderer.render(spec, widthPx, heightPx).asImageBitmap()
    }
}

@Composable
private fun BrushInfoChip(
    label: String,
    tint: Color
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(tint.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(label, color = tint, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun presetIsFactory(preset: BrushPreset): Boolean = preset.isFactoryPreset

private fun brushShapeLabel(shape: BrushShape): String {
    return when (shape) {
        BrushShape.ROUND -> "Round"
        BrushShape.SQUARE -> "Square"
        BrushShape.CALLIGRAPHY -> "Calligraphy"
        BrushShape.MARKER -> "Marker"
        BrushShape.PENCIL -> "Pencil"
        BrushShape.AIRBRUSH -> "Airbrush"
    }
}

@Composable
private fun BrushPresetShapeIcon(
    shape: BrushShape,
    tint: Color,
    modifier: Modifier = Modifier.size(14.dp)
) {
    Canvas(modifier = modifier) {
        when (shape) {
            BrushShape.ROUND -> drawCircle(color = tint, radius = size.minDimension * 0.28f)
            BrushShape.SQUARE -> drawRect(
                color = tint,
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.25f, size.height * 0.25f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.5f, size.height * 0.5f)
            )
            BrushShape.CALLIGRAPHY -> drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.25f, size.height * 0.75f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.75f, size.height * 0.25f),
                strokeWidth = size.minDimension * 0.22f
            )
            BrushShape.MARKER -> drawRoundRect(
                color = tint,
                topLeft = androidx.compose.ui.geometry.Offset(size.width * 0.18f, size.height * 0.3f),
                size = androidx.compose.ui.geometry.Size(size.width * 0.64f, size.height * 0.4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.minDimension * 0.12f)
            )
            BrushShape.PENCIL -> drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(size.width * 0.2f, size.height * 0.8f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.8f, size.height * 0.2f),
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

@Composable
private fun BrushPresetNameDialog(
    title: String,
    confirmLabel: String,
    value: String,
    errorMessage: String?,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text(title, color = TextPrimary) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                label = { Text("Nombre", color = TextSecondary) },
                isError = errorMessage != null,
                supportingText = errorMessage?.let { message ->
                    { Text(message, color = ErrorRed) }
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = TextSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = AccentPink)
            }
        }
    )
}

@Composable
private fun CompactBrushToolPreview(
    label: String,
    previewPreset: BrushPreset,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (isActive) 1.04f else 1f,
        label = "compactBrushScale:$label"
    )
    val previewImage = rememberBrushPreviewBitmap(
        spec = BrushPreviewSpec.fromPreset(previewPreset, BrushPreviewKind.TOOLBAR_ICON),
        widthPx = 112,
        heightPx = 112
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
              .clip(CircleShape)
              .background(Color(0xFF101114))
      ) {
          Image(
              bitmap = previewImage,
              contentDescription = "Preview ${previewPreset.name}",
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize()
          )
          Box(
              modifier = Modifier
                  .align(Alignment.TopStart)
                  .padding(4.dp)
                  .size(5.dp)
                  .clip(CircleShape)
                  .background(if (isActive) browserCategoryAccent(visualBrushFamily(previewPreset)) else Color.White.copy(alpha = 0.3f))
          )
      }
  }

@Composable
private fun BrushToolbarHeroIconCanvas(
    preset: BrushPreset,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val family = visualBrushFamily(preset)
        val accent = browserCategoryAccent(family)
        drawCircle(color = Color(0xFF15171A))
        drawCircle(
            color = accent.copy(alpha = 0.24f),
            radius = size.minDimension * 0.48f,
            style = Stroke(width = size.minDimension * 0.05f)
        )
        if (preset.customTexturePath != null) {
            repeat(12) { index ->
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f + previewNoise(index + preset.id.hashCode()) * 0.09f),
                    radius = size.minDimension * 0.016f,
                    center = Offset(
                        x = size.width * (0.2f + (index % 4) * 0.2f),
                        y = size.height * (0.22f + (index / 4) * 0.22f)
                    )
                )
            }
        }
        when (family) {
            BrushBrowserCategory.SKETCHING -> {
                val path = heroStrokePath(size, 0.74f, 0.28f, 0.78f, 0.34f)
                drawPath(path = path, color = Color.White, style = Stroke(width = size.height * 0.14f, cap = StrokeCap.Round))
                repeat(22) { index ->
                    val point = pointOnHeroPath(size, index / 21f)
                    drawCircle(
                        color = Color.White.copy(alpha = 0.12f + previewNoise(index + preset.id.hashCode()) * 0.16f),
                        radius = size.minDimension * 0.02f,
                        center = point + Offset(0f, size.height * ((previewNoise(index) - 0.5f) * 0.1f))
                    )
                }
            }
            BrushBrowserCategory.CALLIGRAPHY -> {
                drawPath(path = heroRibbonPath(size, 0.62f, 0.18f), color = Color.White)
                drawPath(
                    path = heroStrokePath(size, 0.62f, 0.22f, 0.74f, 0.3f),
                    color = Color.White.copy(alpha = 0.18f),
                    style = Stroke(width = size.height * 0.04f, cap = StrokeCap.Round)
                )
            }
            BrushBrowserCategory.MARKERS -> drawPath(path = heroRibbonPath(size, 0.66f, 0.22f), color = Color.White)
            else -> {
                drawPath(
                    path = heroStrokePath(size, 0.62f, 0.4f, 0.58f, 0.36f),
                    color = Color.White,
                    style = Stroke(width = size.height * 0.11f, cap = StrokeCap.Round)
                )
                drawPath(
                    path = heroStrokePath(size, 0.68f, 0.52f, 0.64f, 0.44f),
                    color = Color.White.copy(alpha = 0.16f),
                    style = Stroke(width = size.height * 0.05f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun BrushCollectionHeader(
    title: String,
    subtitle: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BrushInfoChip(label = "$count", tint = accent)
    }
}

@Composable
private fun BrushToolButton(
    label: String,
    previewPreset: BrushPreset,
    isActive: Boolean,
    accessibilityLabel: String,
    testTag: String,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null
) {
    ToolButton(
        emoji = label,
        isActive = isActive,
        accessibilityLabel = accessibilityLabel,
        testTag = testTag,
        onClick = onClick,
        onLongPress = onLongPress,
        content = {
            CompactBrushToolPreview(
                label = label,
                previewPreset = previewPreset,
                isActive = isActive,
                modifier = Modifier.fillMaxSize()
            )
        }
    )
}

@Composable
private fun ToolButton(
    emoji: String,
    isActive: Boolean,
    enabled: Boolean = true,
    accessibilityLabel: String? = null,
    testTag: String? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var suppressNextClick by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val resolvedAccessibilityLabel = accessibilityLabel ?: remember(emoji) { stableToolButtonDescription(emoji) }
    val resolvedTestTag = testTag ?: "toolButton:$resolvedAccessibilityLabel"
    val displayEmoji = if (resolvedAccessibilityLabel == "Transform Tool") "⤢" else emoji

    LaunchedEffect(isPressed, enabled, onLongPress) {
        if (!enabled || onLongPress == null || !isPressed) return@LaunchedEffect
        delay(TOOL_LONG_PRESS_DELAY_MS)
        if (isPressed) {
            suppressNextClick = true
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongPress()
        }
    }

    Box(
        modifier = Modifier
            .size(36.dp)
            .testTag(resolvedTestTag)
            .semantics(mergeDescendants = true) {
                contentDescription = resolvedAccessibilityLabel
                role = Role.Button
                if (!enabled) {
                    disabled()
                }
            }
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
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
        if (content != null) {
            content()
        } else {
            Text(
                text = displayEmoji,
                fontSize = fontSize,
                color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
private fun BrushPresetRow(
    name: String,
    subtitle: String,
    onApply: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.62f))
            .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onApply)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(name, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(DarkSurface.copy(alpha = 0.8f))
                .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(999.dp))
                .clickable(onClick = onDelete)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("Borrar", color = TextSecondary, fontSize = 10.sp)
        }
    }
}

/**
 * Maps each toolbar emoji to a human-readable accessibility label for
 * TalkBack. The emojis are intentionally the same invisible-surrogate
 * pictographs used in [ToolButton]s (𖥅 Pen, ꗃ Fill, 𖣸 Lasso, ☚ Undo,
 * ☛ Redo, 𖠿 Home, 𖣓 Settings) so screen readers announce the
 * semantic role instead of the visual character.
 *
 * Fase 20.5: previously the lookup table was UTF-8 mojibake (`"âœŽ"`,
 * `"ð– œ"`, `"ê—ƒ"`, …) so none of the cases ever matched and the
 * `else -> emoji` fallback leaked the raw pictograph to TalkBack.
 */
private fun toolButtonDescription(emoji: String): String {
    return when (emoji) {
        "𖥅" -> "Pen Tool"
        "𖠚" -> "Brush Tool"
        "𖥋" -> "Eraser Tool"
        "ꗃ" -> "Fill Tool"
        "𖣸" -> "Lasso Tool"
        "☚" -> "Undo"
        "☛" -> "Redo"
        "𖠿" -> "Home"
        "𖣓" -> "Settings"
        else -> emoji
    }
}

private fun stableToolButtonDescription(emoji: String): String {
    return when (emoji) {
        "𖥅" -> "Pen Tool"
        "𖠚" -> "Brush Tool"
        "𖥋" -> "Eraser Tool"
        "ꗃ" -> "Fill Tool"
        "𖣸" -> "Lasso Tool"
        "☚" -> "Undo"
        "☛" -> "Redo"
        "𖠿" -> "Home"
        "𖣓" -> "Settings"
        else -> toolButtonDescription(emoji)
    }
}

@Composable
private fun ColorPickerDropdown(
    expanded: Boolean,
    currentColor: Int,
    onColorSelected: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .background(DarkSurface, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        ColorSpectrumControls(
            currentColor = currentColor,
            onColorSelected = onColorSelected
        )
    }
}



