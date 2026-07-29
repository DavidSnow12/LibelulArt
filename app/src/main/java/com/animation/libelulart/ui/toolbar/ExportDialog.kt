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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.R
import com.animation.libelulart.export.AlphaVideoCapability
import com.animation.libelulart.export.ExportBackgroundMode
import com.animation.libelulart.export.ExportBitrateMode
import com.animation.libelulart.export.ExportColorSpace
import com.animation.libelulart.export.ExportFormat
import com.animation.libelulart.export.ExportQualityPreset
import com.animation.libelulart.export.ExportQuickPreset
import com.animation.libelulart.export.ExportSceneScope
import com.animation.libelulart.export.ExportSettingsResolver
import com.animation.libelulart.export.PendingExportRequest
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.ui.theme.ErrorRed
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
    var fpsText by remember(viewModel.currentProjectId, viewModel.project.fps) { mutableStateOf(viewModel.project.fps.toString()) }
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
    var lockFrameSize by remember { mutableStateOf(false) }
    var spriteColumnsText by remember { mutableStateOf("0") }
    var colorSpace by remember { mutableStateOf(ExportColorSpace.SRGB) }
    var bitrateMode by remember { mutableStateOf(ExportBitrateMode.VBR) }
    var metaAuthor by remember { mutableStateOf(viewModel.project.metadata.author) }
    var metaLicense by remember { mutableStateOf(viewModel.project.metadata.license) }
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
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(
                modifier = Modifier
                    .testTag(UiTestTags.EXPORT_DIALOG_ROOT)
                    .heightIn(max = 720.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.export_resolution_label, viewModel.project.canvasWidth, viewModel.project.canvasHeight),
                    color = TextSecondary,
                    fontSize = 12.sp
                )

                ExportSectionTitle(stringResource(R.string.export_section_format))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_mp4),
                        selected = selectedFormat == ExportFormat.MP4_H264,
                        testTag = UiTestTags.exportDialogFormat("mp4"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.MP4_H264
                        localError = null
                    }
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_mp4_transparent),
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
                        label = stringResource(R.string.export_format_gif),
                        selected = selectedFormat == ExportFormat.GIF,
                        testTag = UiTestTags.exportDialogFormat("gif"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.GIF
                        localError = null
                    }
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_png),
                        selected = selectedFormat == ExportFormat.PNG_SEQUENCE,
                        testTag = UiTestTags.exportDialogFormat("png"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.PNG_SEQUENCE
                        localError = null
                    }
                }
                // Sprint3 E-13 / E-14 / E-10
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_webp),
                        selected = selectedFormat == ExportFormat.WEBP_ANIMATED,
                        testTag = UiTestTags.exportDialogFormat("webp"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.WEBP_ANIMATED
                        localError = null
                    }
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_sprite),
                        selected = selectedFormat == ExportFormat.SPRITE_SHEET,
                        testTag = UiTestTags.exportDialogFormat("sprite"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.SPRITE_SHEET
                        localError = null
                    }
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_bundle),
                        selected = selectedFormat == ExportFormat.EXPORT_BUNDLE,
                        testTag = UiTestTags.exportDialogFormat("bundle"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.EXPORT_BUNDLE
                        localError = null
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExportChoiceChip(
                        label = stringResource(R.string.export_format_lottie),
                        selected = selectedFormat == ExportFormat.LOTTIE_JSON,
                        testTag = UiTestTags.exportDialogFormat("lottie"),
                        modifier = Modifier.weight(1f)
                    ) {
                        selectedFormat = ExportFormat.LOTTIE_JSON
                        localError = null
                    }
                    Spacer(modifier = Modifier.weight(2f))
                }

                when (alphaVideoCapability) {
                    AlphaVideoCapability.Checking -> Text(
                        text = stringResource(R.string.export_alpha_checking),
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
                                text = stringResource(R.string.export_alpha_experimental_note),
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }
                    }
                    AlphaVideoCapability.Unknown -> Unit
                }

                when (selectedFormat) {
                    ExportFormat.MP4_H264 -> Text(
                        text = stringResource(R.string.export_mp4_compatible_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    ExportFormat.WEBP_ANIMATED -> Text(
                        text = stringResource(R.string.export_webp_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    ExportFormat.SPRITE_SHEET -> Text(
                        text = stringResource(R.string.export_sprite_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    ExportFormat.EXPORT_BUNDLE -> Text(
                        text = stringResource(R.string.export_bundle_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    ExportFormat.LOTTIE_JSON -> Text(
                        text = stringResource(R.string.export_lottie_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    else -> Unit
                }
                // Sprint3 E-23: cloud/Drive hint for SAF folder picker
                if (selectedFormat == ExportFormat.PNG_SEQUENCE ||
                    selectedFormat == ExportFormat.EXPORT_BUNDLE
                ) {
                    Text(
                        text = stringResource(R.string.export_cloud_hint),
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }
                if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                    alphaVideoCapability is AlphaVideoCapability.Supported
                ) {
                    Text(
                        text = stringResource(R.string.export_mp4_transparent_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                ExportSectionTitle(stringResource(R.string.export_section_scenes))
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

                ExportSectionTitle(stringResource(R.string.export_section_background))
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
                        text = stringResource(R.string.export_mp4_no_alpha_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                if (selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
                    Text(
                        text = if (selectedBackgroundMode == ExportBackgroundMode.TRANSPARENT) {
                            stringResource(R.string.export_alpha_transparent_attempt)
                        } else {
                            stringResource(R.string.export_alpha_solid_fallback)
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                if (selectedBackgroundMode == ExportBackgroundMode.TRANSPARENT) {
                    Text(
                        text = if (selectedFormat == ExportFormat.GIF) {
                            stringResource(R.string.export_gif_transparency_note)
                        } else {
                            stringResource(R.string.export_png_transparency_note)
                        },
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                    if (selectedFormat == ExportFormat.GIF) {
                        Text(
                            text = stringResource(R.string.export_gif_partial_alpha_note),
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
                                text = stringResource(R.string.export_background_color_label),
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
                    label = { Text(stringResource(R.string.export_fps_label)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.EXPORT_DIALOG_FPS_INPUT)
                )

                if (selectedFormat != ExportFormat.PNG_SEQUENCE) {
                    ExportSectionTitle(stringResource(R.string.export_section_quality))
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
                    ExportSectionTitle(stringResource(R.string.export_section_range))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExportChoiceChip(
                            label = stringResource(R.string.export_range_all),
                            selected = exportAllFrames,
                            testTag = UiTestTags.EXPORT_DIALOG_ALL_RANGE,
                            modifier = Modifier.weight(1f)
                        ) {
                            exportAllFrames = true
                            startFrameText = "1"
                            endFrameText = totalFrames.toString()
                        }
                        ExportChoiceChip(
                            label = stringResource(R.string.export_range_manual),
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
                                label = { Text(stringResource(R.string.export_range_start_label)) },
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
                                label = { Text(stringResource(R.string.export_range_end_label)) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(UiTestTags.EXPORT_DIALOG_END_INPUT)
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.export_all_scenes_full_note),
                        color = TextSecondary,
                        fontSize = 11.sp
                    )
                }

                Text(
                    text = when {
                        selectedFormat == ExportFormat.PNG_SEQUENCE &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            stringResource(R.string.export_png_sequence_folder_note)
                        }
                        selectedFormat == ExportFormat.EXPORT_BUNDLE -> {
                            stringResource(R.string.export_bundle_note)
                        }
                        selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            stringResource(R.string.export_alpha_all_scenes_note)
                        }
                        selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL -> {
                            stringResource(R.string.export_alpha_current_scene_note)
                        }
                        selectedFormat == ExportFormat.PNG_SEQUENCE -> {
                            stringResource(R.string.export_png_folder_picker_note)
                        }
                        selectedFormat == ExportFormat.MP4_H264 &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            stringResource(R.string.export_mp4_all_scenes_note)
                        }
                        selectedFormat == ExportFormat.GIF &&
                            selectedSceneScope == ExportSceneScope.ALL_SCENES -> {
                            stringResource(R.string.export_gif_all_scenes_note)
                        }
                        selectedFormat == ExportFormat.MP4_H264 -> {
                            stringResource(R.string.export_mp4_current_scene_note)
                        }
                        selectedFormat == ExportFormat.WEBP_ANIMATED -> {
                            stringResource(R.string.export_webp_note)
                        }
                        selectedFormat == ExportFormat.SPRITE_SHEET -> {
                            stringResource(R.string.export_sprite_note)
                        }
                        else -> {
                            stringResource(R.string.export_gif_file_picker_note)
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
                        text = stringResource(R.string.export_advanced_section),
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
                        // GIF / WebP loop count
                        if (selectedFormat == ExportFormat.GIF || selectedFormat == ExportFormat.WEBP_ANIMATED) {
                            ExportSectionTitle(stringResource(R.string.export_gif_loop_section))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val infiniteLabel = stringResource(R.string.export_gif_loop_infinite)
                                val loopPresets = listOf(0 to infiniteLabel, 1 to "1x", 2 to "2x", 3 to "3x", 5 to "5x", 10 to "10x")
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
                        // Sprint3 E-14: sprite columns (0 = auto)
                        if (selectedFormat == ExportFormat.SPRITE_SHEET) {
                            ExportSectionTitle("Columnas sprite (0 = auto)")
                            OutlinedTextField(
                                value = spriteColumnsText,
                                onValueChange = { spriteColumnsText = it.filter { ch -> ch.isDigit() }.take(3) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        // Sprint3 E-19: lock frame size
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { lockFrameSize = !lockFrameSize }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.export_lock_frame_size),
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                            Text(
                                text = if (lockFrameSize) "ON" else "OFF",
                                color = if (lockFrameSize) AccentPink else TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        // Sprint3 E-17 / E-18: color space + bitrate mode (MP4 family)
                        if (selectedFormat == ExportFormat.MP4_H264 ||
                            selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL
                        ) {
                            ExportSectionTitle(stringResource(R.string.export_color_space_section))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ExportColorSpace.entries.forEach { space ->
                                    ExportChoiceChip(
                                        label = space.label,
                                        selected = colorSpace == space,
                                        testTag = "export_color_${space.name}",
                                        modifier = Modifier.weight(1f)
                                    ) { colorSpace = space }
                                }
                            }
                            ExportSectionTitle(stringResource(R.string.export_bitrate_mode_section))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ExportBitrateMode.entries.forEach { mode ->
                                    ExportChoiceChip(
                                        label = mode.label,
                                        selected = bitrateMode == mode,
                                        testTag = "export_bitrate_mode_${mode.name}",
                                        modifier = Modifier.weight(1f)
                                    ) { bitrateMode = mode }
                                }
                            }
                        }
                        // Sprint3 E-24: export metadata
                        ExportSectionTitle(stringResource(R.string.export_metadata_section))
                        OutlinedTextField(
                            value = metaAuthor,
                            onValueChange = { metaAuthor = it },
                            label = { Text(stringResource(R.string.export_metadata_author)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = metaLicense,
                            onValueChange = { metaLicense = it },
                            label = { Text(stringResource(R.string.export_metadata_license)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        // Bitrate (for MP4 and Alpha Video)
                        if (selectedFormat == ExportFormat.MP4_H264 || selectedFormat == ExportFormat.VIDEO_ALPHA_EXPERIMENTAL) {
                            ExportSectionTitle(stringResource(R.string.export_bitrate_section))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ExportChoiceChip(
                                    label = stringResource(R.string.export_bitrate_auto),
                                    selected = !manualBitrateEnabled,
                                    testTag = "export_bitrate_auto",
                                    modifier = Modifier.weight(1f)
                                ) { manualBitrateEnabled = false }
                                ExportChoiceChip(
                                    label = stringResource(R.string.export_bitrate_manual),
                                    selected = manualBitrateEnabled,
                                    testTag = "export_bitrate_manual",
                                    modifier = Modifier.weight(1f)
                                ) { manualBitrateEnabled = true }
                            }
                            if (manualBitrateEnabled) {
                                Text(
                                    text = stringResource(R.string.export_bitrate_value, bitrateSliderValue.toInt()),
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

                        // Output Resolution / Sprint3 E-7 quick presets
                        ExportSectionTitle(stringResource(R.string.export_output_resolution_section))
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
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("IG 1080²", "YT 4K60", "GIF 480", "Proxy").forEach { preset ->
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
                        color = ErrorRed,
                        fontSize = 11.sp,
                        modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_ERROR)
                    )
                }
            }
        },
        confirmButton = {
            val invalidFpsError = stringResource(R.string.export_error_invalid_fps)
            val startFrameError = stringResource(R.string.export_error_start_frame_positive)
            val endFrameError = stringResource(R.string.export_error_end_frame_positive)
            TextButton(
                onClick = {
                    val fps = fpsText.toIntOrNull()
                    if (fps == null) {
                        localError = invalidFpsError
                        return@TextButton
                    }

                    val start = if (selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames) {
                        0
                    } else {
                        val parsed = startFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = startFrameError
                            return@TextButton
                        }
                        parsed - 1
                    }

                    val end = if (selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames) {
                        totalFrames - 1
                    } else {
                        val parsed = endFrameText.toIntOrNull()
                        if (parsed == null || parsed <= 0) {
                            localError = endFrameError
                            return@TextButton
                        }
                        parsed - 1
                    }

                    // Resolve output resolution from preset (Sprint3 E-7)
                    val canvasW = viewModel.project.canvasWidth
                    val canvasH = viewModel.project.canvasHeight
                    val quick = when (selectedResolutionPreset) {
                        "720p" -> ExportQuickPreset.HD_720
                        "1080p" -> ExportQuickPreset.FULL_HD
                        "4K" -> ExportQuickPreset.UHD_4K
                        "IG 1080²" -> ExportQuickPreset.INSTAGRAM_SQUARE
                        "YT 4K60" -> ExportQuickPreset.YOUTUBE_4K60
                        "GIF 480" -> ExportQuickPreset.GIF_COMPACT
                        "Proxy" -> ExportQuickPreset.MP4_PROXY
                        else -> ExportQuickPreset.ORIGINAL
                    }
                    val resolved = ExportSettingsResolver.applyQuickPreset(quick, canvasW, canvasH)
                    val outW = resolved.outputWidth
                    val outH = resolved.outputHeight
                    val exportFps = resolved.fpsOverride ?: fps
                    val exportQuality = if (quick != ExportQuickPreset.ORIGINAL) resolved.quality else selectedQuality

                    onConfirm(
                        PendingExportRequest(
                            format = selectedFormat,
                            projectName = viewModel.project.name,
                            sceneScope = selectedSceneScope,
                            backgroundMode = selectedBackgroundMode,
                            backgroundColor = selectedBackgroundColor,
                            fps = exportFps,
                            width = canvasW,
                            height = canvasH,
                            quality = exportQuality,
                            exportAllFrames = selectedSceneScope == ExportSceneScope.ALL_SCENES || exportAllFrames,
                            rangeStart = start,
                            rangeEnd = end,
                            spriteColumns = spriteColumnsText.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            lockFrameSize = lockFrameSize,
                            colorSpace = colorSpace,
                            bitrateMode = bitrateMode,
                            metadataAuthor = metaAuthor.trim(),
                            metadataLicense = metaLicense.trim(),
                            metadataTitle = viewModel.project.metadata.title.ifBlank {
                                viewModel.project.name
                            },
                            gifLoopCount = if (
                                selectedFormat == ExportFormat.GIF ||
                                selectedFormat == ExportFormat.WEBP_ANIMATED
                            ) gifLoopCount else 0,
                            manualBitrate = if (manualBitrateEnabled) (bitrateSliderValue.toInt() * 1_000_000) else null,
                            outputWidth = outW,
                            outputHeight = outH,
                            // Sprint3 E-4: mandatory project id for audio resolution
                            audioProjectIdHint = viewModel.currentProjectId.ifBlank {
                                viewModel.project.id.toString()
                            },
                            quickPreset = quick,
                            sourceFps = viewModel.project.fps
                        )
                    )
                },
                modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_CONFIRM)
            ) { Text(stringResource(R.string.export_confirm_button)) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(UiTestTags.EXPORT_DIALOG_CANCEL)
            ) { Text(stringResource(R.string.export_cancel_button)) }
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
