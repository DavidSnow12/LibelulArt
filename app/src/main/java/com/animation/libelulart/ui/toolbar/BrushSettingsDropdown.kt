package com.animation.libelulart.ui.toolbar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.brush.BrushPresetRepository
import com.animation.libelulart.data.brush.BrushPreviewKind
import com.animation.libelulart.data.brush.BrushPreviewRenderer
import com.animation.libelulart.data.brush.BrushPreviewSpec
import com.animation.libelulart.data.brush.resolveVisualBrushFamily
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.ui.theme.WarmAccent
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.delay

@Composable
internal fun BrushSettingsDropdown(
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
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrushCollectionHeader(
                title = title,
                subtitle = subtitle,
                count = presets.size,
                accent = if (presets.any(::presetIsFactory)) Color(0xFF8CCB9B) else Color(0xFF89C2FF),
                modifier = Modifier.weight(1f)
            )
        }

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
internal fun BrushLivePreviewCard(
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
internal fun rememberBrushPresetThumbnail(
    thumbnailPath: String?
): androidx.compose.ui.graphics.ImageBitmap? {
    val key = thumbnailPath ?: "procedural"
    return remember<androidx.compose.ui.graphics.ImageBitmap?>(key) {
        runCatching {
            if (thumbnailPath != null) {
                val file = java.io.File(thumbnailPath)
                if (file.exists()) {
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath)
                        ?.asImageBitmap()
                } else null
            } else null
        }.getOrNull()
    }
}

@Composable
internal fun rememberBrushPreviewBitmap(
    spec: BrushPreviewSpec,
    widthPx: Int,
    heightPx: Int
): android.graphics.Bitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val key = "${spec.stableId}_${spec.size}_${spec.opacity}_${spec.shape}_${spec.textureReference}_${widthPx}x${heightPx}"
    return remember<android.graphics.Bitmap?>(key) {
        runCatching {
            BrushPreviewRenderer(context).render(spec, widthPx, heightPx)
        }.getOrNull()
    }
}

@Composable
internal fun BrushInfoChip(
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Text(
        text = label,
        color = tint,
        fontSize = 9.sp,
        fontWeight = FontWeight.Normal,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.5f))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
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
