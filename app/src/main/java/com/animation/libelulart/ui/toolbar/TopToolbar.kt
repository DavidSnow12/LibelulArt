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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.export.ExportDestinationKind
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.DrawingTool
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
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.delay
import java.io.File

private const val TOOL_LONG_PRESS_DELAY_MS = 500L
private val TOOLBAR_TITLE_WIDTH = 280.dp
private val TOOLBAR_STATUS_HEIGHT = 18.dp
private val TOOLBAR_SCENE_TEXT_MAX_WIDTH = 210.dp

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
                    viewModel.isExporting -> Text(
                        text = "Exportando...",
                        color = TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    viewModel.lastExportLabel != null -> Text(
                        text = "Exportado: ${viewModel.lastExportLabel}",
                        color = AccentPink,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    viewModel.exportError != null -> Text(
                        text = viewModel.exportError ?: "Error de export",
                        color = Color(0xFFFF8A80),
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    viewModel.brushPresetFeedbackMessage != null -> Text(
                        text = viewModel.brushPresetFeedbackMessage ?: "",
                        color = if (viewModel.brushPresetFeedbackIsError) Color(0xFFFF8A80) else AccentPink,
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
                    Text("Borrar", color = Color(0xFFFF8A80))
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
    onDismiss: () -> Unit
) {
    val presetBaseName = remember(tool, viewModel.brushPresets.size) { viewModel.getSuggestedBrushPresetName() }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .width(320.dp)
            .heightIn(max = 520.dp)
            .background(DarkSurface, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 496.dp)
                .verticalScroll(rememberScrollState())
        ) {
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

                    HorizontalDivider(color = DarkSurfaceVariant)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Mis Pinceles", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Toque para aplicar", color = TextSecondary, fontSize = 10.sp)
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(AccentPink.copy(alpha = 0.18f))
                                .border(1.dp, AccentPink, CircleShape)
                                .clickable {
                                    viewModel.saveCurrentAsPreset(presetBaseName)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("+", color = AccentPink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (viewModel.brushPresets.isEmpty()) {
                        Text(
                            text = "Aun no tienes presets guardados.",
                            color = TextSecondary,
                            fontSize = 11.sp
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            viewModel.brushPresets
                                .filter { preset -> preset.tool == tool }
                                .ifEmpty { viewModel.brushPresets }
                                .forEach { preset ->
                                    BrushPresetRow(
                                        name = preset.name,
                                        subtitle = "${preset.shape.name.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }} · ${(preset.size).toInt()} px · ${(preset.opacity * 100f).toInt()}%",
                                        onApply = { viewModel.applyPreset(preset) },
                                        onDelete = { viewModel.deletePreset(preset.id) }
                                    )
                                }
                        }
                    }
        }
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
    val activePreset = remember(viewModel.lastAppliedPresetId, viewModel.brushPresets) {
        viewModel.brushPresets.firstOrNull { it.id == viewModel.lastAppliedPresetId }
    }
    val textureName = remember(viewModel.brushSettings.customTexturePath) {
        viewModel.brushSettings.customTexturePath?.let { File(it).name }
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .width(360.dp)
            .heightIn(max = 560.dp)
            .background(DarkSurface, RoundedCornerShape(16.dp))
            .padding(12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 536.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = if (tool == DrawingTool.PEN) "Pencil Pro" else "Brush Pro",
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text("Presion S-Pen", color = TextSecondary, fontSize = 11.sp)

            Crossfade(
                targetState = activePreset?.name ?: "Sin preset aplicado",
                label = "activePresetSummary"
            ) { activeName ->
                Text(
                    text = "Activo: $activeName",
                    color = if (activePreset != null) AccentPink else TextSecondary,
                    fontSize = 10.sp
                )
            }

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

            HorizontalDivider(color = DarkSurfaceVariant)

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

            HorizontalDivider(color = DarkSurfaceVariant)

            Text("Brush shape", color = TextSecondary, fontSize = 11.sp)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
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
                    BrushShapeButton(
                        label = "Calligraphy",
                        shape = BrushShape.CALLIGRAPHY,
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
                        shape = BrushShape.MARKER,
                        selected = viewModel.brushSettings.shape == BrushShape.MARKER,
                        onClick = { viewModel.setBrushShape(BrushShape.MARKER) },
                        modifier = Modifier.weight(1f)
                    )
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

            HorizontalDivider(color = DarkSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Textura", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        textureName ?: "Usando punta procedural",
                        color = if (textureName != null) AccentPink else TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrushActionChip(label = "Importar textura", onClick = onImportTexture)
                    if (textureName != null) {
                        BrushActionChip(label = "Quitar textura", onClick = onClearTexture)
                    }
                }
            }

            HorizontalDivider(color = DarkSurfaceVariant)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Biblioteca", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Seleccion por ultimo preset aplicado", color = TextSecondary, fontSize = 10.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrushActionChip(label = "Import", onClick = onImportPresets)
                    BrushActionChip(label = "Export", onClick = onExportPresets)
                    BrushActionChip(label = "Guardar", accent = true, onClick = viewModel::showSaveBrushPresetDialog)
                }
            }

            if (visiblePresets.isEmpty()) {
                Text(
                    text = "Aun no tienes presets guardados.",
                    color = TextSecondary,
                    fontSize = 11.sp
                )
            } else {
                BrushPresetCardGrid(
                    presets = visiblePresets,
                    selectedPresetId = viewModel.lastAppliedPresetId,
                    selectionPulse = viewModel.brushPresetSelectionPulse,
                    onApply = viewModel::applyPreset,
                    onRename = { preset -> viewModel.beginRenamePreset(preset.id) },
                    onDelete = { preset -> viewModel.requestDeletePreset(preset.id) }
                )
            }
        }
    }
}

@Composable
private fun BrushPresetCardGrid(
    presets: List<BrushPreset>,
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
    val animatedValue by animateFloatAsState(
        targetValue = normalizedValue,
        label = "brushSliderValue:$label"
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(String.format("%.0f%%", animatedValue * 100f), color = TextSecondary, fontSize = 11.sp)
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
            .padding(horizontal = 10.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (accent) AccentPink else TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BrushPresetCard(
    preset: BrushPreset,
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
            isSelected -> AccentPink.copy(alpha = 0.16f)
            presetIsFactory(preset) -> Color(0xFF8CCB9B).copy(alpha = 0.14f)
            else -> DarkSurfaceVariant.copy(alpha = 0.62f)
        },
        label = "presetBackground:${preset.id}"
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isSelected -> AccentPink
            presetIsFactory(preset) -> Color(0xFF8CCB9B)
            else -> DividerColor.copy(alpha = 0.28f)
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
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .border(1.2.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onApply)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrushPresetShapeIcon(
                shape = preset.shape,
                tint = if (isSelected) AccentPink else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = preset.name,
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 2
            )
            if (isSelected || presetIsFactory(preset)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (isSelected) AccentPink.copy(alpha = 0.22f)
                            else Color(0xFF8CCB9B).copy(alpha = 0.22f)
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        if (isSelected) "Activo" else "De fabrica",
                        color = if (isSelected) AccentPink else Color(0xFF8CCB9B),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(Color(preset.color))
                    .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
            )
            Text("${preset.size.toInt()} px", color = TextSecondary, fontSize = 10.sp)
            Text("${(preset.opacity * 100f).toInt()}%", color = TextSecondary, fontSize = 10.sp)
            if (presetIsFactory(preset)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF8CCB9B).copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("De fabrica", color = Color(0xFF8CCB9B), fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (preset.customTexturePath != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AccentPink.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text("Textura", color = AccentPink, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        Text(
            text = preset.shape.name.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() },
            color = TextSecondary,
            fontSize = 10.sp
        )

        if (!presetIsFactory(preset)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushActionChip(label = "Renombrar", onClick = onRename)
                BrushActionChip(label = "Borrar", onClick = onDelete)
            }
        }
    }
}

private fun presetIsFactory(preset: BrushPreset): Boolean = preset.isFactoryPreset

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
                    { Text(message, color = Color(0xFFFF8A80)) }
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
private fun ToolButton(
    emoji: String,
    isActive: Boolean,
    enabled: Boolean = true,
    accessibilityLabel: String? = null,
    testTag: String? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp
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
            text = displayEmoji,
            fontSize = fontSize,
            color = if (enabled) Color.White else Color.White.copy(alpha = 0.35f)
        )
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

private fun toolButtonDescription(emoji: String): String {
    return when (emoji) {
        "âœŽ" -> "Pen Tool"
        "ð– œ" -> "Brush Tool"
        "ð–¥…" -> "Eraser Tool"
        "ê—ƒ" -> "Fill Tool"
        "ð–£¸" -> "Lasso Tool"
        "â˜š" -> "Undo"
        "â˜›" -> "Redo"
        "ð– ¿" -> "Home"
        "ð–£“" -> "Settings"
        else -> emoji
    }
}

private fun stableToolButtonDescription(emoji: String): String {
    return when (emoji) {
        "âœŽ" -> "Pen Tool"
        "ð– œ" -> "Brush Tool"
        "ð–¥…" -> "Eraser Tool"
        "ê—ƒ" -> "Fill Tool"
        "ð–£¸" -> "Lasso Tool"
        "â˜š" -> "Undo"
        "â˜›" -> "Redo"
        "ð– ¿" -> "Home"
        "ð–£“" -> "Settings"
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
