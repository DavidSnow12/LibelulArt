package com.animation.libelulart.ui.toolbar

import android.content.Intent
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.res.stringResource
import com.animation.libelulart.R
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
import com.animation.libelulart.ui.theme.TextDimmed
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
/** U-17: delay before showing a long-press tooltip bubble. */
private const val TOOL_TOOLTIP_DELAY_MS = 380L
/** U-17: how long the tooltip stays visible after release/show. */
private const val TOOL_TOOLTIP_VISIBLE_MS = 1_400L
private val TOOLBAR_TITLE_WIDTH = 280.dp
private val TOOLBAR_STATUS_HEIGHT = 18.dp
private val TOOLBAR_SCENE_TEXT_MAX_WIDTH = 210.dp

internal enum class BrushLibraryPaneMode {
    /** Phone / short landscape: one pane at a time (library or tuning). */
    STACKED,
    /** Mid tablets: library + inspector side by side. */
    SPLIT,
    /** Large tablets: wider inspector and rail. */
    WIDE
}

internal data class BrushLibraryLayoutSpec(
    val dropdownWidth: androidx.compose.ui.unit.Dp,
    val dropdownMaxHeight: androidx.compose.ui.unit.Dp,
    val menuOffsetX: androidx.compose.ui.unit.Dp,
    val contentMinHeight: androidx.compose.ui.unit.Dp,
    val railWidth: androidx.compose.ui.unit.Dp,
    val tuningPanelWidth: androidx.compose.ui.unit.Dp,
    val contentGap: androidx.compose.ui.unit.Dp,
    val paneMode: BrushLibraryPaneMode,
    val cornerRadius: androidx.compose.ui.unit.Dp
) {
    val isCompact: Boolean get() = paneMode == BrushLibraryPaneMode.STACKED
}

internal fun brushLibraryLayoutSpec(
    screenWidthDp: Int,
    screenHeightDp: Int
): BrushLibraryLayoutSpec {
    val widthDp = screenWidthDp.dp
    val heightDp = screenHeightDp.dp
    val maxHeight = (heightDp - 56.dp).coerceAtLeast(220.dp)
    return when {
        screenWidthDp < 840 || screenHeightDp < 460 -> {
            val dropdownWidth = (widthDp - 16.dp).coerceIn(300.dp, 760.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.88f).coerceAtMost(maxHeight),
                menuOffsetX = (-dropdownWidth * 0.26f).coerceIn((-200).dp, (-36).dp),
                contentMinHeight = 168.dp,
                railWidth = 0.dp,
                tuningPanelWidth = dropdownWidth,
                contentGap = 8.dp,
                paneMode = BrushLibraryPaneMode.STACKED,
                cornerRadius = 16.dp
            )
        }

        screenWidthDp < 1200 -> {
            val dropdownWidth = (widthDp * 0.84f).coerceIn(640.dp, 980.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.82f).coerceAtMost(maxHeight),
                menuOffsetX = (-dropdownWidth * 0.32f).coerceIn((-300).dp, (-140).dp),
                contentMinHeight = 260.dp,
                railWidth = 112.dp,
                tuningPanelWidth = 292.dp,
                contentGap = 8.dp,
                paneMode = BrushLibraryPaneMode.SPLIT,
                cornerRadius = 16.dp
            )
        }

        else -> {
            val dropdownWidth = (widthDp * 0.78f).coerceIn(860.dp, 1180.dp)
            BrushLibraryLayoutSpec(
                dropdownWidth = dropdownWidth,
                dropdownMaxHeight = (heightDp * 0.80f).coerceAtMost(maxHeight),
                menuOffsetX = (-dropdownWidth * 0.34f).coerceIn((-380).dp, (-200).dp),
                contentMinHeight = 300.dp,
                railWidth = 120.dp,
                tuningPanelWidth = 312.dp,
                contentGap = 10.dp,
                paneMode = BrushLibraryPaneMode.WIDE,
                cornerRadius = 18.dp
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
    var showEyedropperSampleMenu by remember { mutableStateOf(false) }
    var showPenPanel by remember { mutableStateOf(false) }
    var showBrushPanel by remember { mutableStateOf(false) }
    var showReferencePanel by remember { mutableStateOf(false) }
    var showSettingsMenu by remember { mutableStateOf(false) }
    var showAppSettingsSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showCreateProjectSheet by remember { mutableStateOf(false) }
    var showProjectSettingsSheet by remember { mutableStateOf(false) }
    var showScenesDialog by remember { mutableStateOf(false) }
    var preparedExport by remember { mutableStateOf<PreparedExportRequest?>(null) }
    val context = LocalContext.current

    val webpDocumentLauncher = rememberLauncherForActivityResult(CreateDocument("image/webp")) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }
    val spriteDocumentLauncher = rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }
    val lottieDocumentLauncher = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri ->
        val pending = preparedExport
        preparedExport = null
        if (uri != null && pending != null) {
            viewModel.startExport(pending, uri)
        } else {
            viewModel.onExportDestinationCancelled()
        }
    }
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

    val referenceImageImportLauncher = rememberLauncherForActivityResult(OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importReferenceImage(uri)
        }
    }

    fun closeProPanels() {
        showPenPanel = false
        showBrushPanel = false
        showReferencePanel = false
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

    // Sprint4 U-16: compact density from AppSettings
    val compactToolbar = viewModel.appSettings.toolbarCompact
    val toolbarVPad = if (compactToolbar) 4.dp else 8.dp
    val toolbarHPad = if (compactToolbar) 10.dp else 16.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .testTag(UiTestTags.TOOLBAR_ROOT)
            .padding(horizontal = toolbarHPad, vertical = toolbarVPad),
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
                    viewModel.lastExportLabel != null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Exportado: ${viewModel.lastExportLabel}",
                            color = AccentPink,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        // Sprint3 E-23: share to Drive / cloud apps via system sheet
                        if (viewModel.offerShareAfterExport || viewModel.lastExportOutputUri != null) {
                            Text(
                                text = stringResource(R.string.export_share_cloud),
                                color = AccentPink,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .testTag(UiTestTags.EXPORT_SHARE_BUTTON)
                                    .clickable {
                                        val intent = viewModel.buildShareLastExportIntent()
                                        if (intent != null) {
                                            context.startActivity(
                                                Intent.createChooser(
                                                    intent,
                                                    context.getString(R.string.export_share_chooser_title)
                                                )
                                            )
                                            viewModel.dismissShareOffer()
                                        }
                                    }
                            )
                        }
                    }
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
                        // A bit to the right of scene controls: camera frame silhouette.
                        val hasCameraKeys =
                            viewModel.getCameraKeyframesForCurrentScene().isNotEmpty()
                        if (viewModel.isCameraPerformMode || hasCameraKeys) {
                            Spacer(modifier = Modifier.width(4.dp))
                            val silhouetteOn = viewModel.onionSkinSettings.showCameraSilhouette
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (silhouetteOn) Color(0xFF4FC3F7).copy(alpha = 0.92f)
                                        else DarkSurface
                                    )
                                    .border(
                                        1.dp,
                                        if (silhouetteOn) Color.White.copy(alpha = 0.35f)
                                        else DividerColor.copy(alpha = 0.7f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .clickable { viewModel.toggleShowCameraSilhouette() }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                                    .testTag(UiTestTags.TIMELINE_CAMERA_LANE + ":silhouetteToggle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (silhouetteOn) "Marco" else "Marco",
                                    color = if (silhouetteOn) Color.White else TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        // Sprint0 U-13: live canvas/editing status line.
                        // Mirrors the After Effects / Procreate info bar at
                        // the top of the editor: canvas dimensions, project
                        // FPS, the current frame index, and the current
                        // timeline timecode (mode-aware via T-3). Kept short
                        // so it fits between the scene stepper and the right
                        // side of the toolbar; falls back gracefully on
                        // ellipsis when the device is too narrow.
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${viewModel.canvasWidth}×${viewModel.canvasHeight} · ${viewModel.project.fps} FPS · ${viewModel.getTimestamp()}",
                            color = TextDimmed,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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

            if (viewModel.lastVectorStroke != null) {
                ToolButton(
                    emoji = "↺",
                    isActive = viewModel.showVectorStrokeEditor,
                    accessibilityLabel = stringResource(com.animation.libelulart.R.string.toolbar_vector_reedit),
                    shortcutHint = "V",
                    testTag = UiTestTags.TOOLBAR_VECTOR_REEDIT,
                    onClick = {
                        closeProPanels()
                        viewModel.openVectorStrokeEditor()
                    }
                )
            }

            // Fill tool
            ToolButton(
                emoji = "ꗃ",
                isActive = viewModel.currentTool == DrawingTool.FILL,
                accessibilityLabel = "Fill",
                shortcutHint = "G",
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.FILL)
                }
            )

            ToolButton(
                emoji = "≋",
                isActive = viewModel.currentTool == DrawingTool.SMUDGE,
                accessibilityLabel = "Smudge",
                shortcutHint = "S",
                testTag = UiTestTags.TOOLBAR_SMUDGE_TOOL,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.SMUDGE)
                }
            )

            ToolButton(
                emoji = "✳",
                isActive = viewModel.currentTool == DrawingTool.MAGIC_WAND,
                accessibilityLabel = "Magic Wand",
                shortcutHint = "W",
                testTag = UiTestTags.TOOLBAR_MAGIC_WAND_TOOL,
                onClick = {
                    closeProPanels()
                    viewModel.selectTool(DrawingTool.MAGIC_WAND)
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

            // Fase 17: Text / Speech-bubble tool
            ToolButton(
                emoji = "🅣",
                isActive = false,
                accessibilityLabel = "Text Tool (Fase 17)",
                testTag = UiTestTags.TOOLBAR_TEXT_TOOL,
                onClick = {
                    closeProPanels()
                    viewModel.openTextLayerDialog()
                }
            )

            // U-11: Reference image (tracing overlay)
            Box {
                ToolButton(
                    emoji = "⬚",
                    isActive = showReferencePanel || viewModel.referenceImageEnabled,
                    accessibilityLabel = "Reference image",
                    testTag = UiTestTags.TOOLBAR_REFERENCE,
                    onClick = {
                        closeProPanels()
                        showReferencePanel = !showReferencePanel
                    }
                )
                DropdownMenu(
                    expanded = showReferencePanel,
                    onDismissRequest = { showReferencePanel = false },
                    modifier = Modifier
                        .widthIn(min = 220.dp, max = 280.dp)
                        .background(DarkSurface)
                        .testTag(UiTestTags.TOOLBAR_REFERENCE_PANEL)
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Imagen de referencia",
                            color = TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (viewModel.referenceImagePath != null) {
                                "Capa Referencia · no se exporta"
                            } else {
                                "Importa una foto o sketch de guía"
                            },
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                referenceImageImportLauncher.launch(
                                    arrayOf("image/png", "image/jpeg", "image/webp", "image/*")
                                )
                            }) {
                                Text("Importar", color = AccentPink, fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = viewModel::toggleReferenceImageEnabled,
                                enabled = viewModel.referenceImagePath != null
                            ) {
                                Text(
                                    if (viewModel.referenceImageEnabled) "Ocultar" else "Mostrar",
                                    color = TextPrimary,
                                    fontSize = 11.sp
                                )
                            }
                            TextButton(
                                onClick = viewModel::clearReferenceImage,
                                enabled = viewModel.referenceImagePath != null
                            ) {
                                Text("Eliminar", color = TextSecondary, fontSize = 11.sp)
                            }
                        }
                        Text("Modo de visualización", color = TextSecondary, fontSize = 10.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val floatOn = viewModel.referenceDisplayMode ==
                                com.animation.libelulart.model.ReferenceDisplayMode.FLOATING
                            val canvasOn = viewModel.referenceDisplayMode ==
                                com.animation.libelulart.model.ReferenceDisplayMode.CANVAS
                            TextButton(
                                onClick = {
                                    viewModel.updateReferenceDisplayMode(
                                        com.animation.libelulart.model.ReferenceDisplayMode.FLOATING
                                    )
                                },
                                enabled = viewModel.referenceImagePath != null,
                                modifier = Modifier.testTag(UiTestTags.TOOLBAR_REFERENCE_MODE_FLOAT)
                            ) {
                                Text(
                                    "Ventana",
                                    color = if (floatOn) AccentPink else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (floatOn) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                            TextButton(
                                onClick = {
                                    viewModel.updateReferenceDisplayMode(
                                        com.animation.libelulart.model.ReferenceDisplayMode.CANVAS
                                    )
                                },
                                enabled = viewModel.referenceImagePath != null,
                                modifier = Modifier.testTag(UiTestTags.TOOLBAR_REFERENCE_MODE_CANVAS)
                            ) {
                                Text(
                                    "Lienzo",
                                    color = if (canvasOn) AccentPink else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = if (canvasOn) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                        Text(
                            text = if (viewModel.referenceDisplayMode ==
                                com.animation.libelulart.model.ReferenceDisplayMode.FLOATING
                            ) {
                                "Ventana: arrastra barra · pellizca zoom · esquina redimensiona"
                            } else {
                                "Lienzo: selecciona «Referencia» en capas · arrastra / pellizca"
                            },
                            color = TextSecondary,
                            fontSize = 9.sp
                        )
                        Text(
                            text = "Opacidad ${(viewModel.referenceImageOpacity * 100f).toInt()}%",
                            color = TextSecondary,
                            fontSize = 10.sp
                        )
                        Slider(
                            value = viewModel.referenceImageOpacity,
                            onValueChange = viewModel::updateReferenceImageOpacity,
                            valueRange = 0.05f..1f,
                            enabled = viewModel.referenceImagePath != null,
                            colors = SliderDefaults.colors(
                                thumbColor = AccentPink,
                                activeTrackColor = AccentPink
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.TOOLBAR_REFERENCE_OPACITY)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    enabled = viewModel.referenceImagePath != null &&
                                        viewModel.referenceDisplayMode ==
                                        com.animation.libelulart.model.ReferenceDisplayMode.CANVAS
                                ) {
                                    viewModel.updateReferenceImageOnTop(!viewModel.referenceImageOnTop)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Encima del dibujo (lienzo)", color = TextPrimary, fontSize = 11.sp)
                            Text(
                                text = if (viewModel.referenceImageOnTop) "Sí" else "No (calcar)",
                                color = if (viewModel.referenceImageOnTop) AccentPink else TextSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // Undo button
            ToolButton(
                emoji = "☚",
                isActive = false,
                enabled = viewModel.canUndo,
                accessibilityLabel = "Deshacer",
                shortcutHint = "Ctrl+Z",
                testTag = UiTestTags.TOOLBAR_UNDO,
                onClick = { viewModel.undo() },
                fontSize = 30.sp
            )

            // Redo button
            ToolButton(
                emoji = "☛",
                isActive = false,
                enabled = viewModel.canRedo,
                accessibilityLabel = "Rehacer",
                shortcutHint = "Ctrl+Y",
                testTag = UiTestTags.TOOLBAR_REDO,
                onClick = { viewModel.redo() },
                fontSize = 30.sp
            )

            // U-12: radial quick menu (also: two-finger hold on canvas)
            ToolButton(
                emoji = "◎",
                isActive = false,
                accessibilityLabel = "Menú radial",
                shortcutHint = "2 dedos hold",
                testTag = UiTestTags.TOOLBAR_QUICK_RADIAL,
                onClick = {
                    closeProPanels()
                    showColorPicker = false
                    viewModel.requestQuickRadialMenu()
                }
            )

            // U-14 / D-25 / D-26: eyedropper + loupe; long-press cycles sample size
            Box {
                ToolButton(
                    emoji = "⊕",
                    isActive = viewModel.isEyedropperActive,
                    accessibilityLabel = "Gotero ${viewModel.eyedropperSampleSize}×${viewModel.eyedropperSampleSize}",
                    shortcutHint = "I",
                    testTag = UiTestTags.TOOLBAR_EYEDROPPER,
                    onClick = {
                        closeProPanels()
                        showColorPicker = false
                        showEyedropperSampleMenu = false
                        viewModel.toggleEyedropper()
                    },
                    onLongPress = {
                        closeProPanels()
                        showColorPicker = false
                        showEyedropperSampleMenu = true
                        if (!viewModel.isEyedropperActive) {
                            viewModel.eyedropperActive(true)
                        }
                    }
                )
                // D-25: sample size chips
                DropdownMenu(
                    expanded = showEyedropperSampleMenu,
                    onDismissRequest = { showEyedropperSampleMenu = false },
                    modifier = Modifier
                        .background(DarkSurface)
                        .testTag(UiTestTags.TOOLBAR_EYEDROPPER_SAMPLE_MENU)
                ) {
                    Text(
                        "Tamaño de muestra",
                        color = TextSecondary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    com.animation.libelulart.model.ColorSample.SAMPLE_SIZES.forEach { size ->
                        val selected = viewModel.eyedropperSampleSize == size
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "${size}×${size}",
                                    color = if (selected) AccentPink else TextPrimary,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                viewModel.updateEyedropperSampleSize(size)
                                showEyedropperSampleMenu = false
                                viewModel.eyedropperActive(true)
                            },
                            modifier = Modifier.testTag(UiTestTags.eyedropperSampleSize(size))
                        )
                    }
                }
            }

            // Color picker button
            Box {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .testTag(UiTestTags.TOOLBAR_BRUSH_COLOR)
                        .semantics { contentDescription = "Brush Color" }
                        .clip(CircleShape)
                        .background(Color(viewModel.brushSettings.color))
                        .border(
                            2.dp,
                            when {
                                viewModel.isEyedropperActive -> AccentPink
                                showColorPicker -> AccentPink
                                else -> Color.White.copy(alpha = 0.3f)
                            },
                            CircleShape
                        )
                        .clickable {
                            if (viewModel.isEyedropperActive) {
                                viewModel.eyedropperActive(false)
                            }
                            showColorPicker = !showColorPicker
                        }
                )
                ColorPickerDropdown(
                    expanded = showColorPicker,
                    currentColor = viewModel.brushSettings.color,
                    onColorSelected = { color ->
                        viewModel.setBrushColor(color)
                    },
                    onDismiss = { showColorPicker = false },
                    onEyedropper = {
                        showColorPicker = false
                        viewModel.eyedropperActive(true)
                    },
                    paletteColors = viewModel.paletteColors,
                    recentColors = viewModel.recentColors,
                    onAddToPalette = { viewModel.addColorToPalette(viewModel.brushSettings.color) },
                    onRemoveFromPalette = { color -> viewModel.removeColorFromPalette(color) },
                    onApplyHarmony = { type ->
                        viewModel.applyHarmonyToPalette(viewModel.brushSettings.color, type)
                    }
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
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_APP_SETTINGS),
                    text = { Text("Ajustes de la app…", color = TextPrimary) },
                    onClick = {
                        showSettingsMenu = false
                        showAppSettingsSheet = true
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
                DropdownMenuItem(
                    modifier = Modifier.testTag(UiTestTags.TOOLBAR_SHOW_ONBOARDING),
                    text = {
                        Text(
                            text = stringResource(com.animation.libelulart.R.string.onboarding_menu_show),
                            color = TextPrimary
                        )
                    },
                    onClick = {
                        showSettingsMenu = false
                        viewModel.showEditorOnboardingTutorial()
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
                            ExportFormat.MP4_H264,
                            ExportFormat.VIDEO_ALPHA_EXPERIMENTAL ->
                                mp4DocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.GIF -> gifDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.WEBP_ANIMATED ->
                                webpDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.SPRITE_SHEET ->
                                spriteDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.LOTTIE_JSON ->
                                lottieDocumentLauncher.launch(prepared.suggestedName)
                            ExportFormat.PNG_SEQUENCE,
                            ExportFormat.EXPORT_BUNDLE -> Unit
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

    if (showAppSettingsSheet) {
        com.animation.libelulart.ui.settings.AppSettingsSheet(
            viewModel = viewModel,
            onDismiss = { showAppSettingsSheet = false }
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
        // v2: doubled for crisp round-toolbar preview on xxxhdpi screens.
        widthPx = 224,
        heightPx = 224
    )?.asImageBitmap()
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
               bitmap = previewImage ?: androidx.compose.ui.graphics.ImageBitmap(1, 1),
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
    /** U-17: optional shortcut hint shown under the tooltip title (e.g. "Ctrl+Z"). */
    shortcutHint: String? = null,
    testTag: String? = null,
    onClick: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    fontSize: androidx.compose.ui.unit.TextUnit = 20.sp,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    var suppressNextClick by remember { mutableStateOf(false) }
    // U-17: transient long-press tooltip (title + optional shortcut).
    var showTooltip by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val resolvedAccessibilityLabel = accessibilityLabel ?: remember(emoji) { stableToolButtonDescription(emoji) }
    val resolvedTestTag = testTag ?: "toolButton:$resolvedAccessibilityLabel"
    val displayEmoji = if (resolvedAccessibilityLabel == "Transform Tool") "\u2922" else emoji
    val tooltipText = buildString {
        append(resolvedAccessibilityLabel)
        if (!shortcutHint.isNullOrBlank()) {
            append(" · ")
            append(shortcutHint)
        }
    }

    LaunchedEffect(isPressed, enabled, onLongPress) {
        if (!enabled || !isPressed) {
            showTooltip = false
            return@LaunchedEffect
        }
        // Brief hold shows the tooltip; full hold (if any) still fires onLongPress.
        delay(TOOL_TOOLTIP_DELAY_MS)
        if (isPressed) {
            showTooltip = true
        }
        if (onLongPress == null) return@LaunchedEffect
        val remaining = (TOOL_LONG_PRESS_DELAY_MS - TOOL_TOOLTIP_DELAY_MS).coerceAtLeast(0L)
        delay(remaining)
        if (isPressed) {
            suppressNextClick = true
            showTooltip = false
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onLongPress()
        }
    }

    LaunchedEffect(showTooltip) {
        if (!showTooltip) return@LaunchedEffect
        delay(TOOL_TOOLTIP_VISIBLE_MS)
        showTooltip = false
    }

    Box(contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .testTag(resolvedTestTag)
                .semantics(mergeDescendants = true) {
                    contentDescription = tooltipText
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

        if (showTooltip) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(top = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(DarkSurface.copy(alpha = 0.96f))
                    .border(1.dp, DividerColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag(UiTestTags.TOOLBAR_TOOLTIP)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = resolvedAccessibilityLabel,
                        color = TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    if (!shortcutHint.isNullOrBlank()) {
                        Text(
                            text = shortcutHint,
                            color = AccentPink,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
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
    onDismiss: () -> Unit,
    onEyedropper: (() -> Unit)? = null,
    paletteColors: List<Int> = emptyList(),
    recentColors: List<Int> = emptyList(),
    onAddToPalette: (() -> Unit)? = null,
    onRemoveFromPalette: ((Int) -> Unit)? = null,
    onApplyHarmony: ((com.animation.libelulart.model.ColorHarmonyType) -> Unit)? = null
) {
    var harmonyType by remember {
        mutableStateOf(com.animation.libelulart.model.ColorHarmonyType.COMPLEMENTARY)
    }
    val harmonyColors = remember(currentColor, harmonyType) {
        com.animation.libelulart.model.ColorHarmony.generate(currentColor, harmonyType)
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 260.dp, max = 320.dp)
            .background(DarkSurface, RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (onEyedropper != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Color", color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    TextButton(onClick = onEyedropper) {
                        Text("Gotero ⊕", color = AccentPink, fontSize = 11.sp)
                    }
                }
            }
            ColorSpectrumControls(
                currentColor = currentColor,
                onColorSelected = onColorSelected
            )

            if (recentColors.isNotEmpty()) {
                ColorSwatchRow(
                    title = "Recientes",
                    colors = recentColors,
                    selectedColor = currentColor,
                    onSelect = onColorSelected
                )
            }

            ColorSwatchRow(
                title = "Paleta",
                colors = paletteColors,
                selectedColor = currentColor,
                onSelect = onColorSelected,
                onLongPress = onRemoveFromPalette
            )

            if (onAddToPalette != null) {
                BrushActionChip(
                    label = "Añadir a paleta",
                    accent = true,
                    onClick = onAddToPalette
                )
            }

            Text(
                text = "Armonías",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HarmonyTypeChip(
                    label = "Comp",
                    selected = harmonyType == com.animation.libelulart.model.ColorHarmonyType.COMPLEMENTARY,
                    onClick = { harmonyType = com.animation.libelulart.model.ColorHarmonyType.COMPLEMENTARY }
                )
                HarmonyTypeChip(
                    label = "Anál",
                    selected = harmonyType == com.animation.libelulart.model.ColorHarmonyType.ANALOGOUS,
                    onClick = { harmonyType = com.animation.libelulart.model.ColorHarmonyType.ANALOGOUS }
                )
                HarmonyTypeChip(
                    label = "Tríada",
                    selected = harmonyType == com.animation.libelulart.model.ColorHarmonyType.TRIADIC,
                    onClick = { harmonyType = com.animation.libelulart.model.ColorHarmonyType.TRIADIC }
                )
                HarmonyTypeChip(
                    label = "Split",
                    selected = harmonyType == com.animation.libelulart.model.ColorHarmonyType.SPLIT_COMPLEMENTARY,
                    onClick = { harmonyType = com.animation.libelulart.model.ColorHarmonyType.SPLIT_COMPLEMENTARY }
                )
            }

            // Sprint4 U-4: hue-gradient strip of harmony colors for quick pick
            HarmonyHueStrip(
                colors = harmonyColors,
                selectedColor = currentColor,
                onSelect = onColorSelected
            )

            ColorSwatchRow(
                title = null,
                colors = harmonyColors,
                selectedColor = currentColor,
                onSelect = onColorSelected
            )

            if (onApplyHarmony != null) {
                BrushActionChip(
                    label = "Aplicar armonía a paleta",
                    onClick = { onApplyHarmony(harmonyType) }
                )
            }
        }
    }
}

/** Sprint4 U-4: full-width gradient strip built from harmony swatches. */
@Composable
private fun HarmonyHueStrip(
    colors: List<Int>,
    selectedColor: Int,
    onSelect: (Int) -> Unit
) {
    if (colors.isEmpty()) return
    val brushColors = remember(colors) {
        colors.map { Color(it) } + listOf(Color(colors.first()))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.horizontalGradient(brushColors))
            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
            .pointerInput(colors) {
                detectTapGestures { offset ->
                    val t = (offset.x / size.width).coerceIn(0f, 0.999f)
                    val index = (t * colors.size).toInt().coerceIn(0, colors.lastIndex)
                    onSelect(colors[index])
                }
            }
    ) {
        // Selection marker
        val selectedIndex = colors.indexOf(selectedColor).takeIf { it >= 0 }
        if (selectedIndex != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(fraction = (selectedIndex + 0.5f) / colors.size.coerceAtLeast(1))
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun ColorSwatchRow(
    title: String?,
    colors: List<Int>,
    selectedColor: Int,
    onSelect: (Int) -> Unit,
    onLongPress: ((Int) -> Unit)? = null
) {
    if (colors.isEmpty() && title == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (title != null) {
            Text(title, color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            colors.take(12).forEach { color ->
                val selected = color == selectedColor
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(color))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) AccentPink else Color.White.copy(alpha = 0.25f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(color) }
                        .then(
                            if (onLongPress != null) {
                                Modifier.pointerInput(color) {
                                    detectTapGestures(onLongPress = { onLongPress(color) })
                                }
                            } else Modifier
                        )
                )
            }
        }
    }
}

@Composable
private fun HarmonyTypeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Text(
        text = label,
        color = if (selected) Color.White else TextSecondary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentPink.copy(alpha = 0.35f) else DarkSurfaceVariant)
            .border(
                1.dp,
                if (selected) AccentPink else DividerColor.copy(alpha = 0.3f),
                RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}



