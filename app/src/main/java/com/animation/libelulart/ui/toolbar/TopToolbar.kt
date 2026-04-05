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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import com.animation.libelulart.data.brush.brushSizeFromSlider
import com.animation.libelulart.data.brush.brushSizeToSlider
import com.animation.libelulart.data.brush.resolveTexturePreviewSubtype
import com.animation.libelulart.data.brush.resolveVisualBrushFamily
import com.animation.libelulart.export.ExportDestinationKind
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.export.PreparedExportRequest
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushLibraryLayoutMode
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.BrushToolGroup
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.model.effectiveBrushTipReference
import com.animation.libelulart.model.effectivePaperTextureReference
import com.animation.libelulart.model.resolvedToolGroup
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
import android.graphics.BitmapFactory
import java.io.File
import kotlin.math.sin

private const val TOOL_LONG_PRESS_DELAY_MS = 500L
private val TOOLBAR_TITLE_WIDTH = 280.dp
private val TOOLBAR_STATUS_HEIGHT = 18.dp
private val TOOLBAR_SCENE_TEXT_MAX_WIDTH = 210.dp

private enum class ToolbarAction(
    val accessibilityLabel: String,
    val defaultTestTag: String? = null
) {
    PEN("Pen Tool"),
    BRUSH("Brush Tool"),
    ERASER("Eraser Tool"),
    FILL("Fill Tool"),
    LASSO("Lasso Tool", UiTestTags.TOOLBAR_LASSO_TOOL),
    TRANSFORM("Transform Tool", UiTestTags.TOOLBAR_TRANSFORM_TOOL),
    UNDO("Undo", UiTestTags.TOOLBAR_UNDO),
    REDO("Redo", UiTestTags.TOOLBAR_REDO),
    HOME("Home", UiTestTags.TOOLBAR_HOME),
    SETTINGS("Settings", UiTestTags.TOOLBAR_SETTINGS)
}

private data class BrushLibraryLayoutSpec(
    val mode: BrushLibraryLayoutMode,
    val dropdownWidth: androidx.compose.ui.unit.Dp,
    val dropdownMaxHeight: androidx.compose.ui.unit.Dp,
    val menuOffsetX: androidx.compose.ui.unit.Dp,
    val contentMinHeight: androidx.compose.ui.unit.Dp,
    val railWidth: androidx.compose.ui.unit.Dp,
    val tuningPanelWidth: androidx.compose.ui.unit.Dp,
    val contentGap: androidx.compose.ui.unit.Dp
)

private fun resolveBrushLibraryLayoutMode(screenWidthDp: Int): BrushLibraryLayoutMode {
    return when {
        screenWidthDp >= 1400 -> BrushLibraryLayoutMode.WIDE
        screenWidthDp >= 840 -> BrushLibraryLayoutMode.TABLET_COMPACT
        else -> BrushLibraryLayoutMode.PHONE
    }
}

private fun brushLibraryLayoutSpec(
    screenWidthDp: Int,
    screenHeightDp: Int
): BrushLibraryLayoutSpec {
    val widthDp = screenWidthDp.dp
    val heightDp = screenHeightDp.dp
    return when (resolveBrushLibraryLayoutMode(screenWidthDp)) {
        BrushLibraryLayoutMode.WIDE -> {
            val dropdownWidth = (widthDp * 0.36f).coerceIn(560.dp, 620.dp)
            BrushLibraryLayoutSpec(
                mode = BrushLibraryLayoutMode.WIDE,
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.54f).coerceIn(460.dp, 520.dp),
                menuOffsetX = (dropdownWidth * -0.3f).coerceIn((-300).dp, (-220).dp),
                contentMinHeight = 240.dp,
                railWidth = 100.dp,
                tuningPanelWidth = 164.dp,
                contentGap = 5.dp
            )
        }

        BrushLibraryLayoutMode.TABLET_COMPACT -> {
            val dropdownWidth = (widthDp * 0.56f).coerceIn(500.dp, 560.dp)
            BrushLibraryLayoutSpec(
                mode = BrushLibraryLayoutMode.TABLET_COMPACT,
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.62f).coerceIn(420.dp, 484.dp),
                menuOffsetX = (dropdownWidth * -0.26f).coerceIn((-230).dp, (-150).dp),
                contentMinHeight = 214.dp,
                railWidth = 84.dp,
                tuningPanelWidth = 144.dp,
                contentGap = 4.dp
            )
        }

        BrushLibraryLayoutMode.PHONE -> {
            val dropdownWidth = (widthDp - 24.dp).coerceIn(320.dp, 500.dp)
            BrushLibraryLayoutSpec(
                mode = BrushLibraryLayoutMode.PHONE,
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.7f).coerceIn(400.dp, 480.dp),
                menuOffsetX = (dropdownWidth * -0.22f).coerceIn((-160).dp, (-92).dp),
                contentMinHeight = 200.dp,
                railWidth = 96.dp,
                tuningPanelWidth = 148.dp,
                contentGap = 5.dp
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
                flow = viewModel.brushSettings.flow,
                hardness = viewModel.brushSettings.hardness,
                textureStrength = viewModel.brushSettings.textureStrength,
                pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
                pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
                stabilization = viewModel.brushSettings.stabilization,
                smoothing = viewModel.brushSettings.smoothing,
                shape = viewModel.brushSettings.shape,
                spacing = viewModel.brushSettings.spacing,
                customTexturePath = viewModel.brushSettings.customTexturePath,
                brushTipReference = viewModel.brushSettings.brushTipReference,
                paperTextureReference = viewModel.brushSettings.paperTextureReference,
                textureApplicationMode = viewModel.brushSettings.textureApplicationMode,
                textureBlendMode = viewModel.brushSettings.textureBlendMode,
                tipDensity = viewModel.brushSettings.tipDensity,
                tiltResponseProfile = viewModel.brushSettings.tiltResponseProfile,
                adjustDensityByGap = viewModel.brushSettings.adjustDensityByGap,
                textureDensity = viewModel.brushSettings.textureDensity,
                textureEmphasizeDensity = viewModel.brushSettings.textureEmphasizeDensity,
                textureBrightness = viewModel.brushSettings.textureBrightness,
                textureContrast = viewModel.brushSettings.textureContrast,
                textureScaleRatio = viewModel.brushSettings.textureScaleRatio,
                textureRotationAngle = viewModel.brushSettings.textureRotationAngle,
                strokeIntervalMode = viewModel.brushSettings.strokeIntervalMode,
                fixedStrokeInterval = viewModel.brushSettings.fixedStrokeInterval,
                continuousSpraying = viewModel.brushSettings.continuousSpraying,
                tipAngleMode = viewModel.brushSettings.tipAngleMode,
                tipRepeatMethod = viewModel.brushSettings.tipRepeatMethod,
                engineProfile = viewModel.brushSettings.engineProfile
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
                flow = viewModel.brushSettings.flow,
                hardness = viewModel.brushSettings.hardness,
                textureStrength = viewModel.brushSettings.textureStrength,
                pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
                pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
                stabilization = viewModel.brushSettings.stabilization,
                smoothing = viewModel.brushSettings.smoothing,
                shape = viewModel.brushSettings.shape,
                spacing = viewModel.brushSettings.spacing,
                customTexturePath = viewModel.brushSettings.customTexturePath,
                brushTipReference = viewModel.brushSettings.brushTipReference,
                paperTextureReference = viewModel.brushSettings.paperTextureReference,
                textureApplicationMode = viewModel.brushSettings.textureApplicationMode,
                textureBlendMode = viewModel.brushSettings.textureBlendMode,
                tipDensity = viewModel.brushSettings.tipDensity,
                tiltResponseProfile = viewModel.brushSettings.tiltResponseProfile,
                adjustDensityByGap = viewModel.brushSettings.adjustDensityByGap,
                textureDensity = viewModel.brushSettings.textureDensity,
                textureEmphasizeDensity = viewModel.brushSettings.textureEmphasizeDensity,
                textureBrightness = viewModel.brushSettings.textureBrightness,
                textureContrast = viewModel.brushSettings.textureContrast,
                textureScaleRatio = viewModel.brushSettings.textureScaleRatio,
                textureRotationAngle = viewModel.brushSettings.textureRotationAngle,
                strokeIntervalMode = viewModel.brushSettings.strokeIntervalMode,
                fixedStrokeInterval = viewModel.brushSettings.fixedStrokeInterval,
                continuousSpraying = viewModel.brushSettings.continuousSpraying,
                tipAngleMode = viewModel.brushSettings.tipAngleMode,
                tipRepeatMethod = viewModel.brushSettings.tipRepeatMethod,
                engineProfile = viewModel.brushSettings.engineProfile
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
                    onImportTexture = {
                        brushTextureImportLauncher.launch(arrayOf("image/png"))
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
                    onImportTexture = {
                        brushTextureImportLauncher.launch(arrayOf("image/png"))
                    },
                    onClearTexture = viewModel::clearBrushTexture,
                    onDismiss = { showBrushPanel = false }
                )
            }

            // Eraser tool
            ToolButton(
                action = ToolbarAction.ERASER,
                isActive = viewModel.currentTool == DrawingTool.ERASER,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.ERASER)
                }
            )

            // Fill tool
            ToolButton(
                action = ToolbarAction.FILL,
                isActive = viewModel.currentTool == DrawingTool.FILL,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.FILL)
                }
            )

            // Lasso selection tool
            ToolButton(
                action = if (viewModel.currentTool == DrawingTool.TRANSFORM) ToolbarAction.TRANSFORM else ToolbarAction.LASSO,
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
                action = ToolbarAction.UNDO,
                isActive = false,
                enabled = viewModel.canUndo,
                accessibilityLabel = "Undo",
                testTag = UiTestTags.TOOLBAR_UNDO,
                onClick = { viewModel.undo() },
                iconSize = 22.dp
            )

            // Redo button
            ToolButton(
                action = ToolbarAction.REDO,
                isActive = false,
                enabled = viewModel.canRedo,
                accessibilityLabel = "Redo",
                testTag = UiTestTags.TOOLBAR_REDO,
                onClick = { viewModel.redo() },
                iconSize = 22.dp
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
                    action = ToolbarAction.HOME,
                    isActive = false,
                    testTag = UiTestTags.TOOLBAR_HOME,
                    onClick = onHomeClick
                )
            }

            Box {
                ToolButton(
                    action = ToolbarAction.SETTINGS,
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
                                val label = if (summary.id == viewModel.currentProjectId) {
                                    "Actual: ${summary.name}"
                                } else {
                                    "Cargar: ${summary.name}"
                                }
                                Text(label, color = TextSecondary)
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
    val layoutMode = layout.mode
    val isTabletCompact = layoutMode == BrushLibraryLayoutMode.TABLET_COMPACT
    LaunchedEffect(layoutMode) {
        viewModel.updateBrushLibraryLayoutMode(layoutMode)
    }
    val visiblePresets = remember(viewModel.visibleBrushLibraryPresets) {
        viewModel.visibleBrushLibraryPresets
    }
    val activePreset = remember(viewModel.lastAppliedPresetId, visiblePresets, tool) {
        visiblePresets.firstOrNull { it.id == viewModel.lastAppliedPresetId }
            ?: visiblePresets.firstOrNull { it.tool == tool }
            ?: visiblePresets.firstOrNull()
    }
    val textureLabel = remember(viewModel.brushSettings) {
        brushTextureLabel(viewModel.brushSettings.effectiveBrushTipReference())
    }
    val livePreviewPreset = remember(
        tool,
        viewModel.brushSettings,
        activePreset?.name
    ) {
        BrushPreset(
            id = "live-preview",
            name = activePreset?.name ?: "Brush Preview",
            color = viewModel.brushSettings.color,
            tool = if (tool == DrawingTool.BRUSH) DrawingTool.BRUSH else DrawingTool.PEN,
            size = viewModel.brushSettings.size,
            opacity = viewModel.brushSettings.opacity,
            flow = viewModel.brushSettings.flow,
            hardness = viewModel.brushSettings.hardness,
            textureStrength = viewModel.brushSettings.textureStrength,
            pressureSizeEnabled = viewModel.brushSettings.pressureSizeEnabled,
            pressureOpacityEnabled = viewModel.brushSettings.pressureOpacityEnabled,
            stabilization = viewModel.brushSettings.stabilization,
            smoothing = viewModel.brushSettings.smoothing,
            shape = viewModel.brushSettings.shape,
            spacing = viewModel.brushSettings.spacing,
            customTexturePath = viewModel.brushSettings.customTexturePath,
            brushTipReference = viewModel.brushSettings.brushTipReference,
            paperTextureReference = viewModel.brushSettings.paperTextureReference,
            textureApplicationMode = viewModel.brushSettings.textureApplicationMode,
            textureBlendMode = viewModel.brushSettings.textureBlendMode,
            tipDensity = viewModel.brushSettings.tipDensity,
            tiltResponseProfile = viewModel.brushSettings.tiltResponseProfile,
            adjustDensityByGap = viewModel.brushSettings.adjustDensityByGap,
            textureDensity = viewModel.brushSettings.textureDensity,
            textureEmphasizeDensity = viewModel.brushSettings.textureEmphasizeDensity,
            textureBrightness = viewModel.brushSettings.textureBrightness,
            textureContrast = viewModel.brushSettings.textureContrast,
            textureScaleRatio = viewModel.brushSettings.textureScaleRatio,
            textureRotationAngle = viewModel.brushSettings.textureRotationAngle,
            strokeIntervalMode = viewModel.brushSettings.strokeIntervalMode,
            fixedStrokeInterval = viewModel.brushSettings.fixedStrokeInterval,
            continuousSpraying = viewModel.brushSettings.continuousSpraying,
            tipAngleMode = viewModel.brushSettings.tipAngleMode,
            tipRepeatMethod = viewModel.brushSettings.tipRepeatMethod,
            engineProfile = viewModel.brushSettings.engineProfile
        )
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        offset = DpOffset(menuOffsetX, 8.dp),
        modifier = Modifier
            .width(dropdownWidth)
            .heightIn(max = dropdownMaxHeight)
            .background(DarkSurface, RoundedCornerShape(14.dp))
            .padding(6.dp)
            .testTag(UiTestTags.BRUSH_LIBRARY_ROOT)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(if (isTabletCompact) 6.dp else 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = dropdownMaxHeight - 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Brush Library",
                        color = TextPrimary,
                        fontSize = if (isTabletCompact) 15.sp else 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "6 pinceles esenciales con PNG real para punta o papel",
                        color = TextSecondary,
                        fontSize = if (isTabletCompact) 9.sp else 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BrushInfoChip(label = "${visiblePresets.size}", tint = AccentPink)
            }

            Crossfade(targetState = activePreset?.name ?: "Sin preset aplicado", label = "activePresetSummary") { activeName ->
                Text(
                    text = "Activo: $activeName${viewModel.lastImportedBrushTextureReference?.let { " · PNG listo" } ?: ""}",
                    color = if (activePreset != null) AccentPink else TextSecondary,
                    fontSize = 9.sp
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = layout.contentMinHeight, max = dropdownMaxHeight - 86.dp),
                horizontalArrangement = Arrangement.spacedBy(layout.contentGap)
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .background(DarkSurfaceVariant.copy(alpha = 0.36f))
                        .border(1.dp, DividerColor.copy(alpha = 0.24f), RoundedCornerShape(12.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF2D2E31))
                            .border(1.dp, DividerColor.copy(alpha = 0.2f), RoundedCornerShape(12.dp))
                            .padding(8.dp)
                            .testTag(UiTestTags.BRUSH_LIBRARY_LIST)
                    ) {
                        BrushPresetVerticalList(
                            title = "Pinceles esenciales",
                            subtitle = "6 slots editables con preview real",
                            presets = visiblePresets,
                            thumbnailPaths = viewModel.brushPresetThumbnailPaths,
                            selectedPresetId = viewModel.lastAppliedPresetId,
                            selectionPulse = viewModel.brushPresetSelectionPulse,
                            onApply = viewModel::applyPreset,
                            onRename = { },
                            onDelete = { },
                            emptyMessage = "No hay pinceles disponibles.",
                            compact = isTabletCompact
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .width(tuningPanelWidth)
                        .fillMaxHeight()
                        .testTag(UiTestTags.BRUSH_LIBRARY_TUNING),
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
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit,
    modifier: Modifier = Modifier
) {
    val importedPngLabel = remember(viewModel.lastImportedBrushTextureReference) {
        viewModel.lastImportedBrushTextureReference?.let(::brushTextureLabel)
    }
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
            if (tool == DrawingTool.PEN) "6 slots base editables con punta y papel PNG" else "Configura el slot activo con PNG real y dinamica",
            color = TextSecondary,
            fontSize = 9.sp
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushActionChip(label = "Importar PNG", onClick = onImportTexture)
                BrushActionChip(label = "Restablecer", accent = true, onClick = viewModel::resetActiveBrushLibraryPreset)
            }
            if (importedPngLabel != null) {
                Text(
                    text = "PNG listo: $importedPngLabel",
                    color = AccentPink,
                    fontSize = 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BrushActionChip(label = "Usar como punta", onClick = viewModel::applyImportedTextureAsBrushTip)
                    BrushActionChip(label = "Usar como papel", onClick = viewModel::applyImportedTextureAsPaperTexture)
                }
            }
            if (
                viewModel.brushSettings.customTexturePath != null ||
                viewModel.brushSettings.brushTipReference != null ||
                viewModel.brushSettings.paperTextureReference != null
            ) {
                BrushActionChip(label = "Procedural", onClick = onClearTexture)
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
            BrushSliderRow(
                label = "Flow",
                value = viewModel.brushSettings.flow,
                onValueChange = viewModel::updateBrushFlow
            )
            BrushSliderRow(
                label = "Hardness",
                value = viewModel.brushSettings.hardness,
                onValueChange = viewModel::updateBrushHardness
            )
            BrushSliderRow(
                label = "Texture Strength",
                value = viewModel.brushSettings.textureStrength,
                onValueChange = viewModel::updateBrushTextureStrength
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
    compact: Boolean,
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
                compact = compact,
                onClick = { onSelectCategory(category) },
                modifier = Modifier.testTag(UiTestTags.brushLibraryCategory(category.name))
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
    compact: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.02f else 1f,
        label = "brushRailScale:$title"
    )
    Row(
        modifier = modifier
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
            .padding(horizontal = if (compact) 5.dp else 6.dp, vertical = if (compact) 5.dp else 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 18.dp else 20.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(accent.copy(alpha = if (selected) 0.2f else 0.12f))
                .border(1.dp, accent.copy(alpha = if (selected) 0.8f else 0.24f), RoundedCornerShape(9.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(iconLabel, color = if (selected) accent else TextSecondary, fontSize = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.Bold)
        }
        Text(title, color = if (selected) accent else TextPrimary, fontSize = if (compact) 8.sp else 9.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text(
            text = count.toString(),
            color = if (selected) accent else TextSecondary,
            fontSize = if (compact) 6.sp else 7.sp,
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
    onToggleFavorite: (BrushPreset) -> Unit = {},
    onRename: (BrushPreset) -> Unit,
    onDelete: (BrushPreset) -> Unit,
    emptyMessage: String,
    compact: Boolean = false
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
            accent = if (presets.any(::presetIsFactory)) Color(0xFF8CCB9B) else Color(0xFF89C2FF),
            compact = compact
        )
        if (presets.isEmpty()) {
            Text(emptyMessage, color = TextSecondary, fontSize = if (compact) 9.sp else 10.sp)
        } else {
            presets.forEach { preset ->
                BrushPresetCard(
                    preset = preset,
                    thumbnailPath = thumbnailPaths[preset.id],
                    isSelected = preset.id == selectedPresetId,
                    selectionPulse = selectionPulse,
                    onApply = { onApply(preset) },
                    onToggleFavorite = { onToggleFavorite(preset) },
                    onRename = { onRename(preset) },
                    onDelete = { onDelete(preset) },
                    compact = compact,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BrushFavoritesVerticalList(
    presets: List<BrushPreset>,
    textures: List<BrushTextureEntry>,
    presetThumbnailPaths: Map<String, String>,
    textureThumbnailPaths: Map<String, String>,
    selectedPresetId: String?,
    selectionPulse: Int,
    selectedTextureReference: String?,
    onApplyPreset: (BrushPreset) -> Unit,
    onTogglePresetFavorite: (BrushPreset) -> Unit,
    onRenamePreset: (BrushPreset) -> Unit,
    onDeletePreset: (BrushPreset) -> Unit,
    onApplyTexture: (BrushTextureEntry) -> Unit,
    onToggleTextureFavorite: (BrushTextureEntry) -> Unit,
    compact: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BrushCollectionHeader(
            title = BrushBrowserCategory.FAVORITES.title,
            subtitle = "Presets y texturas fijados",
            count = presets.size + textures.size,
            accent = browserCategoryAccent(BrushBrowserCategory.FAVORITES),
            compact = compact
        )
        if (presets.isEmpty() && textures.isEmpty()) {
            Text("Todavia no marcaste favoritos.", color = TextSecondary, fontSize = if (compact) 9.sp else 10.sp)
        } else {
            presets.forEach { preset ->
                BrushPresetCard(
                    preset = preset,
                    thumbnailPath = presetThumbnailPaths[preset.id],
                    isSelected = preset.id == selectedPresetId,
                    selectionPulse = selectionPulse,
                    onApply = { onApplyPreset(preset) },
                    onToggleFavorite = { onTogglePresetFavorite(preset) },
                    onRename = { onRenamePreset(preset) },
                    onDelete = { onDeletePreset(preset) },
                    compact = compact,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            textures.forEach { entry ->
                BrushTextureCard(
                    entry = entry,
                    thumbnailPath = textureThumbnailPaths[entry.id],
                    isSelected = if (entry.isProcedural) selectedTextureReference == null else selectedTextureReference == entry.reference,
                    onApply = { onApplyTexture(entry) },
                    onToggleFavorite = { onToggleTextureFavorite(entry) },
                    compact = compact,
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
    onToggleFavorite: (BrushTextureEntry) -> Unit,
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit,
    compact: Boolean = false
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
                accent = Color(0xFFE1A36C),
                compact = compact,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BrushActionChip(label = "Importar", compact = compact, onClick = onImportTexture)
                if (selectedReference != null) {
                    BrushActionChip(label = "Procedural", compact = compact, onClick = onClearTexture)
                }
            }
        }

        if (entries.isEmpty()) {
            Text("No hay texturas disponibles todavia.", color = TextSecondary, fontSize = if (compact) 9.sp else 10.sp)
        } else {
            entries.forEach { entry ->
                BrushTextureCard(
                    entry = entry,
                    thumbnailPath = thumbnailPaths[entry.id],
                    isSelected = if (entry.isProcedural) selectedReference == null else selectedReference == entry.reference,
                    onApply = { onApply(entry) },
                    onToggleFavorite = { onToggleFavorite(entry) },
                    compact = compact,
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
    onToggleFavorite: (BrushPreset) -> Unit,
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
                        onToggleFavorite = { onToggleFavorite(preset) },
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
    compact: Boolean = false,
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
            .padding(horizontal = if (compact) 7.dp else 9.dp, vertical = if (compact) 3.dp else 4.dp)
    ) {
        Text(
            text = label,
            color = if (accent) AccentPink else TextPrimary,
            fontSize = if (compact) 8.sp else 9.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun FavoriteToggleChip(
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (active) Color(0xFFFFC457).copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.72f)
            )
            .border(
                1.dp,
                if (active) Color(0xFFFFC457) else DividerColor.copy(alpha = 0.28f),
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp)
    ) {
        Text(
            text = if (active) "Fav" else "+Fav",
            color = if (active) Color(0xFFFFC457) else TextSecondary,
            fontSize = 8.sp,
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
    onToggleFavorite: () -> Unit = {},
    onRename: () -> Unit,
    onDelete: () -> Unit,
    compact: Boolean = false,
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
            .padding(horizontal = if (compact) 8.dp else 9.dp, vertical = if (compact) 6.dp else 7.dp)
            .testTag(UiTestTags.brushLibraryPresetCard(preset.id)),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = preset.name,
                    color = Color.White,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (compact) compactPresetSubtitle(preset) else brushPreviewCaption(preset),
                    color = Color.White.copy(alpha = 0.74f),
                    fontSize = if (compact) 8.sp else 9.sp,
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
            thumbnailHeight = when {
                compact && isSelected -> 42.dp
                compact -> 34.dp
                isSelected -> 48.dp
                else -> 40.dp
            },
            modifier = Modifier.fillMaxWidth()
        )

        if (isSelected || !presetIsFactory(preset) || compact) {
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
                BrushActionChip(label = "Renombrar", compact = compact, onClick = onRename)
                BrushActionChip(label = "Borrar", compact = compact, onClick = onDelete)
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
    onToggleFavorite: () -> Unit,
    compact: Boolean = false,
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
            .padding(horizontal = if (compact) 8.dp else 9.dp, vertical = if (compact) 6.dp else 7.dp)
            .testTag(UiTestTags.brushLibraryTextureCard(entry.id)),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = entry.name,
                    color = Color.White,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (compact) compactTextureSubtitle(entry) else entry.subtitle,
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = if (compact) 8.sp else 9.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                FavoriteToggleChip(
                    active = entry.isFavorite,
                    onClick = onToggleFavorite
                )
                BrushInfoChip(
                    label = if (isSelected) "Activa" else textureSourceLabel(entry),
                    tint = if (isSelected) Color.White else textureSourceTint(entry)
                )
            }
        }

        BrushTextureThumbnail(
            entry = entry,
            thumbnailPath = thumbnailPath,
            isSelected = isSelected,
            previewKind = BrushPreviewKind.LIBRARY_TEXTURE,
            compact = compact,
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
            thumbnailHeight = if (compact) 44.dp else 72.dp,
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
    compact: Boolean = false,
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
            .height(
                when {
                    compact && isSelected -> 42.dp
                    compact -> 34.dp
                    isSelected -> 48.dp
                    else -> 40.dp
                }
            )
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
                colors = listOf(Color(0xFF3A3A3C), Color(0xFF2C2C2E))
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
                colors = listOf(Color(0xFF3A3A3C), Color(0xFF2C2C2E))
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
        BrushBrowserCategory.FAVORITES -> Color(0xFFFFC457)
        BrushBrowserCategory.SKETCHING -> Color(0xFFC0AA76)
        BrushBrowserCategory.INKING -> Color(0xFF5798FF)
        BrushBrowserCategory.CALLIGRAPHY -> Color(0xFFAD88F6)
        BrushBrowserCategory.MARKERS -> Color(0xFFF09A54)
        BrushBrowserCategory.TEXTURES -> Color(0xFF5798FF)
        BrushBrowserCategory.IMPORTED -> Color(0xFFF09A54)
        BrushBrowserCategory.USER_BRUSHES -> Color(0xFF63C7D6)
    }
}

private fun brushToolGroupAccent(group: BrushToolGroup): Color {
    return when (group) {
        BrushToolGroup.BOCETO -> Color(0xFFC8B07B)
        BrushToolGroup.INKING -> Color(0xFF6EA6FF)
        BrushToolGroup.MARKERS -> Color(0xFFF09A54)
        BrushToolGroup.TEXTURAS -> Color(0xFF9B89F3)
        BrushToolGroup.IMPORTADAS -> Color(0xFF63C7D6)
        BrushToolGroup.FAVORITOS -> Color(0xFFFFC457)
        BrushToolGroup.MIS_PINCELES -> Color(0xFF7ED0A0)
    }
}

private fun compactPresetSubtitle(preset: BrushPreset): String {
    val character = brushPreviewCaptionLead(preset)
    val material = brushPreviewMaterialLabel(preset)
    val family = preset.resolvedToolGroup()?.title ?: preset.browserCategory().title
    return listOfNotNull(family, character, material).joinToString(" · ")
}

private fun compactTextureSubtitle(entry: BrushTextureEntry): String {
    return listOfNotNull(
        entry.subtitle.takeIf { it.isNotBlank() },
        entry.license.takeIf { it.isNotBlank() },
        entry.attribution?.takeIf { it.isNotBlank() }
    ).joinToString(" · ").ifBlank { textureSourceLabel(entry) }
}

private fun visualBrushFamily(preset: BrushPreset): BrushBrowserCategory {
    return resolveVisualBrushFamily(preset)
}

private fun brushPreviewAccent(preset: BrushPreset): Color {
    return browserCategoryAccent(visualBrushFamily(preset))
}

private fun brushPreviewCaption(preset: BrushPreset): String {
    val lead = brushPreviewCaptionLead(preset)
    val material = brushPreviewMaterialLabel(preset) ?: "procedural"
    return "$lead - $material"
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
    sketchPresetCharacter(preset)?.let { return it }
    return when (visualBrushFamily(preset)) {
        BrushBrowserCategory.FAVORITES -> "Favorite"
        BrushBrowserCategory.SKETCHING -> "Sketch"
        BrushBrowserCategory.INKING -> "Monoline"
        BrushBrowserCategory.CALLIGRAPHY -> "Calligraphy"
        BrushBrowserCategory.MARKERS -> "Marker"
        BrushBrowserCategory.USER_BRUSHES -> "Custom"
        else -> "Brush"
    }
}

private fun brushPreviewCaptionLead(preset: BrushPreset): String {
    sketchPresetCharacter(preset)?.let { return it.lowercase() }
    return when (preset.factoryKey) {
        "clean_liner" -> "ink default"
        "technical_pen" -> "constant nib"
        "g_pen" -> "spring nib"
        "turnip_pen" -> "rounded nib"
        "brush_pen" -> "flex ink"
        "studio_brush" -> "textured ink"
        "script_nib" -> "ribbon nib"
        "marker_fill" -> "opaque fill"
        "dry_marker" -> "dry fill"
        else -> when (visualBrushFamily(preset)) {
            BrushBrowserCategory.FAVORITES -> "signature"
            BrushBrowserCategory.SKETCHING -> "graphite"
            BrushBrowserCategory.INKING -> "ink stroke"
            BrushBrowserCategory.CALLIGRAPHY -> "ribbon nib"
            BrushBrowserCategory.MARKERS -> "marker fill"
            BrushBrowserCategory.USER_BRUSHES -> "custom"
            else -> "stroke"
        }
    }
}

private fun brushPreviewMaterialLabel(preset: BrushPreset): String? {
    if (visualBrushFamily(preset) == BrushBrowserCategory.SKETCHING) {
        val tip = sketchTipLabel(preset)
        val paper = sketchPaperLabel(preset)
        return listOfNotNull(tip, paper).joinToString(" · ").ifBlank { null }
    }
    return brushTextureLabel(preset.effectiveBrushTipReference() ?: preset.customTexturePath)
}

private fun sketchPresetCharacter(preset: BrushPreset): String? {
    return when (preset.factoryKey ?: preset.engineProfile.name) {
        "hb_sketch", "HB_SKETCH" -> "Fine Graphite"
        "draft_2b", "DRAFT_2B" -> "Soft Graphite"
        "real_pencil", "REAL_PENCIL" -> "Real Pencil"
        "dry_pencil", "DRY_PENCIL" -> "Dry Grain"
        "charcoal_edge", "CHARCOAL" -> "Charcoal Edge"
        else -> null
    }
}

private fun sketchTipLabel(preset: BrushPreset): String? {
    return when (preset.effectiveBrushTipReference()?.substringAfterLast('/')) {
        "graphite_sharp_tip.png" -> "fine graphite"
        "graphite_soft_tip.png" -> "soft graphite"
        "graphite_hybrid_tip.png" -> "hybrid graphite"
        "dry_edge_tip.png" -> "dry grain"
        "charcoal_powder_tip.png" -> "charcoal edge"
        else -> brushTextureLabel(preset.effectiveBrushTipReference())
    }
}

private fun sketchPaperLabel(preset: BrushPreset): String? {
    return when (preset.effectivePaperTextureReference()?.substringAfterLast('/')) {
        "paper_tooth_fine.png" -> "fine tooth"
        "paper_tooth_mid.png" -> "mid tooth"
        "paper_tooth_rough.png" -> "rough tooth"
        else -> brushTextureLabel(preset.effectivePaperTextureReference())
    }
}

private fun brushTextureModeShortLabel(preset: BrushPreset): String {
    return if (preset.effectiveBrushTipReference() != null) "TXT" else "PRO"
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
        else -> Color(0xFFE1A36C)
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
        "import" in normalized -> Color(0xFFE1A36C)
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
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
            .padding(horizontal = if (compact) 7.dp else 8.dp, vertical = if (compact) 5.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = if (compact) 10.sp else 11.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = TextSecondary, fontSize = if (compact) 8.sp else 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
        action = if (accessibilityLabel == "Brush Tool") ToolbarAction.BRUSH else ToolbarAction.PEN,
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
    action: ToolbarAction,
    isActive: Boolean,
    enabled: Boolean = true,
    accessibilityLabel: String? = null,
    testTag: String? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    iconSize: Dp = 20.dp,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var suppressNextClick by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val resolvedAccessibilityLabel = accessibilityLabel ?: action.accessibilityLabel
    val resolvedTestTag = testTag ?: action.defaultTestTag ?: "toolButton:$resolvedAccessibilityLabel"
    val buttonBackground by animateColorAsState(
        if (isActive) AccentPink.copy(alpha = 0.18f) else DarkSurfaceVariant.copy(alpha = 0.42f),
        label = "toolbarButtonBackground"
    )
    val buttonBorder by animateColorAsState(
        if (isActive) AccentPink.copy(alpha = 0.92f) else Color.White.copy(alpha = 0.10f),
        label = "toolbarButtonBorder"
    )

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
                buttonBackground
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
                Modifier.border(1.2.dp, buttonBorder, CircleShape)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (content != null) {
            content()
        } else {
            ToolbarActionGlyph(
                action = action,
                isActive = isActive,
                enabled = enabled,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
private fun ToolbarActionGlyph(
    action: ToolbarAction,
    isActive: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val tint by animateColorAsState(
        when {
            !enabled -> Color.White.copy(alpha = 0.35f)
            isActive -> Color(0xFFFF6B9A)
            else -> Color.White.copy(alpha = 0.94f)
        },
        label = "toolbarIconTint"
    )
    val accent = tint.copy(alpha = if (isActive) 0.30f else 0.14f)
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.085f
        val softStroke = strokeWidth * 1.45f
        val center = Offset(size.width / 2f, size.height / 2f)
        when (action) {
            ToolbarAction.ERASER -> {
                withTransform({
                    rotate(-28f, center)
                }) {
                    drawRoundRect(
                        color = accent,
                        topLeft = Offset(size.width * 0.22f, size.height * 0.34f),
                        size = Size(size.width * 0.56f, size.height * 0.28f),
                        cornerRadius = CornerRadius(strokeWidth, strokeWidth)
                    )
                    drawRoundRect(
                        color = tint,
                        topLeft = Offset(size.width * 0.22f, size.height * 0.34f),
                        size = Size(size.width * 0.56f, size.height * 0.28f),
                        cornerRadius = CornerRadius(strokeWidth, strokeWidth),
                        style = Stroke(width = strokeWidth)
                    )
                    drawLine(
                        color = tint,
                        start = Offset(size.width * 0.28f, size.height * 0.48f),
                        end = Offset(size.width * 0.70f, size.height * 0.48f),
                        strokeWidth = strokeWidth * 0.9f,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = tint,
                        start = Offset(size.width * 0.18f, size.height * 0.64f),
                        end = Offset(size.width * 0.84f, size.height * 0.64f),
                        strokeWidth = strokeWidth * 0.78f,
                        cap = StrokeCap.Round
                    )
                }
            }

            ToolbarAction.FILL -> {
                val bucket = Path().apply {
                    moveTo(size.width * 0.34f, size.height * 0.24f)
                    lineTo(size.width * 0.62f, size.height * 0.24f)
                    lineTo(size.width * 0.76f, size.height * 0.42f)
                    lineTo(size.width * 0.48f, size.height * 0.42f)
                    close()
                }
                withTransform({
                    rotate(-18f, center)
                }) {
                    drawPath(bucket, color = accent)
                    drawPath(bucket, color = tint, style = Stroke(width = strokeWidth))
                }
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.24f, size.height * 0.74f),
                    end = Offset(size.width * 0.76f, size.height * 0.74f),
                    strokeWidth = strokeWidth * 0.85f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = tint,
                    radius = strokeWidth * 0.62f,
                    center = Offset(size.width * 0.64f, size.height * 0.56f)
                )
            }

            ToolbarAction.LASSO -> {
                val loop = Path().apply {
                    moveTo(size.width * 0.28f, size.height * 0.42f)
                    cubicTo(
                        size.width * 0.26f, size.height * 0.18f,
                        size.width * 0.74f, size.height * 0.18f,
                        size.width * 0.72f, size.height * 0.48f
                    )
                    cubicTo(
                        size.width * 0.70f, size.height * 0.76f,
                        size.width * 0.26f, size.height * 0.78f,
                        size.width * 0.28f, size.height * 0.42f
                    )
                }
                drawPath(loop, color = tint, style = Stroke(width = softStroke, cap = StrokeCap.Round))
                drawPath(loop, color = accent, style = Stroke(width = strokeWidth * 0.5f, cap = StrokeCap.Round))
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.60f, size.height * 0.64f),
                    end = Offset(size.width * 0.82f, size.height * 0.86f),
                    strokeWidth = softStroke,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = accent,
                    radius = strokeWidth * 0.42f,
                    center = Offset(size.width * 0.60f, size.height * 0.64f)
                )
            }

            ToolbarAction.TRANSFORM -> {
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.18f, center.y),
                    end = Offset(size.width * 0.82f, center.y),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = tint,
                    start = Offset(center.x, size.height * 0.18f),
                    end = Offset(center.x, size.height * 0.82f),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
                drawCircle(color = accent, radius = size.minDimension * 0.11f, center = center)
                drawLine(tint, Offset(size.width * 0.18f, center.y), Offset(size.width * 0.30f, size.height * 0.38f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.18f, center.y), Offset(size.width * 0.30f, size.height * 0.62f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.82f, center.y), Offset(size.width * 0.70f, size.height * 0.38f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.82f, center.y), Offset(size.width * 0.70f, size.height * 0.62f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(center.x, size.height * 0.18f), Offset(size.width * 0.38f, size.height * 0.30f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(center.x, size.height * 0.18f), Offset(size.width * 0.62f, size.height * 0.30f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(center.x, size.height * 0.82f), Offset(size.width * 0.38f, size.height * 0.70f), strokeWidth, cap = StrokeCap.Round)
                drawLine(tint, Offset(center.x, size.height * 0.82f), Offset(size.width * 0.62f, size.height * 0.70f), strokeWidth, cap = StrokeCap.Round)
            }

            ToolbarAction.UNDO -> {
                val path = Path().apply {
                    moveTo(size.width * 0.76f, size.height * 0.34f)
                    cubicTo(
                        size.width * 0.52f, size.height * 0.16f,
                        size.width * 0.24f, size.height * 0.32f,
                        size.width * 0.24f, size.height * 0.56f
                    )
                    cubicTo(
                        size.width * 0.24f, size.height * 0.72f,
                        size.width * 0.42f, size.height * 0.80f,
                        size.width * 0.64f, size.height * 0.74f
                    )
                }
                drawPath(path, color = tint, style = Stroke(width = softStroke))
                drawPath(path, color = accent, style = Stroke(width = strokeWidth * 0.46f))
                drawLine(tint, Offset(size.width * 0.24f, size.height * 0.56f), Offset(size.width * 0.40f, size.height * 0.42f), softStroke * 0.84f, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.24f, size.height * 0.56f), Offset(size.width * 0.42f, size.height * 0.68f), softStroke * 0.84f, cap = StrokeCap.Round)
            }

            ToolbarAction.REDO -> {
                val path = Path().apply {
                    moveTo(size.width * 0.24f, size.height * 0.34f)
                    cubicTo(
                        size.width * 0.48f, size.height * 0.16f,
                        size.width * 0.76f, size.height * 0.32f,
                        size.width * 0.76f, size.height * 0.56f
                    )
                    cubicTo(
                        size.width * 0.76f, size.height * 0.72f,
                        size.width * 0.58f, size.height * 0.80f,
                        size.width * 0.36f, size.height * 0.74f
                    )
                }
                drawPath(path, color = tint, style = Stroke(width = softStroke))
                drawPath(path, color = accent, style = Stroke(width = strokeWidth * 0.46f))
                drawLine(tint, Offset(size.width * 0.76f, size.height * 0.56f), Offset(size.width * 0.60f, size.height * 0.42f), softStroke * 0.84f, cap = StrokeCap.Round)
                drawLine(tint, Offset(size.width * 0.76f, size.height * 0.56f), Offset(size.width * 0.58f, size.height * 0.68f), softStroke * 0.84f, cap = StrokeCap.Round)
            }

            ToolbarAction.HOME -> {
                val house = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.50f)
                    lineTo(center.x, size.height * 0.24f)
                    lineTo(size.width * 0.78f, size.height * 0.50f)
                    lineTo(size.width * 0.78f, size.height * 0.78f)
                    lineTo(size.width * 0.22f, size.height * 0.78f)
                    close()
                }
                drawPath(house, color = accent)
                drawPath(house, color = tint, style = Stroke(width = strokeWidth))
                drawLine(
                    color = tint,
                    start = Offset(center.x, size.height * 0.78f),
                    end = Offset(center.x, size.height * 0.58f),
                    strokeWidth = strokeWidth * 0.92f,
                    cap = StrokeCap.Round
                )
            }

            ToolbarAction.SETTINGS -> {
                drawCircle(color = accent, radius = size.minDimension * 0.18f, center = center)
                drawCircle(color = tint, radius = size.minDimension * 0.16f, center = center, style = Stroke(width = strokeWidth))
                repeat(6) { index ->
                    val angle = Math.toRadians((index * 60.0) - 90.0)
                    val inner = Offset(
                        x = center.x + (size.minDimension * 0.24f * kotlin.math.cos(angle)).toFloat(),
                        y = center.y + (size.minDimension * 0.24f * kotlin.math.sin(angle)).toFloat()
                    )
                    val outer = Offset(
                        x = center.x + (size.minDimension * 0.38f * kotlin.math.cos(angle)).toFloat(),
                        y = center.y + (size.minDimension * 0.38f * kotlin.math.sin(angle)).toFloat()
                    )
                    drawLine(tint, inner, outer, strokeWidth, cap = StrokeCap.Round)
                    drawCircle(color = tint, radius = strokeWidth * 0.34f, center = outer)
                }
            }

            ToolbarAction.PEN,
            ToolbarAction.BRUSH -> Unit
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






