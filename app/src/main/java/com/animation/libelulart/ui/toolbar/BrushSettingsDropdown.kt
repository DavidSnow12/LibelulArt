package com.animation.libelulart.ui.toolbar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.animation.libelulart.model.BrushBrowserFilter
import com.animation.libelulart.model.BrushPreset
import com.animation.libelulart.model.BrushBrowserCategory
import com.animation.libelulart.model.BrushBrowserSortMode
import com.animation.libelulart.model.BrushShape
import com.animation.libelulart.model.BrushTextureEntry
import com.animation.libelulart.model.DrawingTool
import com.animation.libelulart.model.browserCategory
import com.animation.libelulart.model.browserTags
import com.animation.libelulart.model.favoriteKey
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.TextSecondary
import com.animation.libelulart.ui.theme.WarmAccent
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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
    val basePresets = remember(viewModel.brushPresets, tool) {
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
    val visiblePresets = remember(
        basePresets,
        viewModel.brushBrowserQuery,
        viewModel.brushBrowserActiveTag,
        viewModel.brushBrowserFavoritesOnly,
        viewModel.brushFavoriteKeys,
        viewModel.brushBrowserSortMode
    ) {
        BrushBrowserFilter.filterAndSortPresets(
            presets = basePresets,
            query = viewModel.brushBrowserQuery,
            activeTag = viewModel.brushBrowserActiveTag,
            favoritesOnly = viewModel.brushBrowserFavoritesOnly,
            favoriteKeys = viewModel.brushFavoriteKeys,
            mode = viewModel.brushBrowserSortMode
        )
    }
    val factoryPresets = remember(visiblePresets) { visiblePresets.filter(::presetIsFactory) }
    val userPresets = remember(visiblePresets) { visiblePresets.filterNot(::presetIsFactory) }
    val factoryPresetsUnfiltered = remember(basePresets) { basePresets.filter(::presetIsFactory) }
    val userPresetsUnfiltered = remember(basePresets) { basePresets.filterNot(::presetIsFactory) }
    val filteredTextures = remember(
        viewModel.brushTextureEntries,
        viewModel.brushBrowserQuery,
        viewModel.brushBrowserActiveTag,
        viewModel.brushBrowserFavoritesOnly,
        viewModel.brushFavoriteKeys,
        viewModel.brushBrowserSortMode
    ) {
        BrushBrowserFilter.filterAndSortTextures(
            entries = viewModel.brushTextureEntries,
            query = viewModel.brushBrowserQuery,
            activeTag = viewModel.brushBrowserActiveTag,
            favoritesOnly = viewModel.brushBrowserFavoritesOnly,
            favoriteKeys = viewModel.brushFavoriteKeys,
            mode = viewModel.brushBrowserSortMode
        )
    }
    // Keep category rail stable from unfiltered base so empty search doesn't hide rails.
    val visibleCategories = remember(
        viewModel.brushBrowserCategories,
        factoryPresetsUnfiltered,
        userPresetsUnfiltered,
        viewModel.brushTextureEntries
    ) {
        viewModel.brushBrowserCategories.filter { category ->
            when {
                category == BrushBrowserCategory.USER_BRUSHES -> userPresetsUnfiltered.isNotEmpty()
                category.isTextureCategory -> viewModel.brushTextureEntries.any { it.browserCategory() == category }
                else -> factoryPresetsUnfiltered.any { it.browserCategory() == category }
            }
        }
    }
    val categoryCounts = remember(factoryPresets, userPresets, filteredTextures) {
        BrushBrowserCategory.entries.associateWith { category ->
            when {
                category == BrushBrowserCategory.USER_BRUSHES -> userPresets.size
                category.isTextureCategory -> filteredTextures.count { it.browserCategory() == category }
                else -> factoryPresets.count { it.browserCategory() == category }
            }
        }
    }
    val availableTags = remember(
        viewModel.brushBrowserCategory,
        factoryPresetsUnfiltered,
        userPresetsUnfiltered,
        viewModel.brushTextureEntries
    ) {
        when (viewModel.brushBrowserCategory) {
            BrushBrowserCategory.TEXTURES,
            BrushBrowserCategory.IMPORTED -> {
                viewModel.brushTextureEntries
                    .filter { it.browserCategory() == viewModel.brushBrowserCategory }
                    .flatMap { it.browserTags() }
                    .distinct()
                    .sorted()
            }
            BrushBrowserCategory.USER_BRUSHES -> {
                userPresetsUnfiltered.flatMap { it.browserTags() }.distinct().sorted()
            }
            else -> {
                factoryPresetsUnfiltered
                    .filter { it.browserCategory() == viewModel.brushBrowserCategory }
                    .flatMap { it.browserTags() }
                    .distinct()
                    .sorted()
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
            // BUG-BR.7: reuse the shared normalizer so a preview built while
            // the Eraser is active reflects ERASER instead of silently
            // collapsing to PEN (the rendering hint for the live card and
            // the toolbar icon both depend on `tool`).
            tool = BrushPreset.normalizePersistableTool(tool),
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

            BrushBrowserSearchBar(
                query = viewModel.brushBrowserQuery,
                onQueryChange = viewModel::updateBrushBrowserQuery,
                favoritesOnly = viewModel.brushBrowserFavoritesOnly,
                onToggleFavorites = viewModel::toggleBrushBrowserFavoritesOnly,
                sortMode = viewModel.brushBrowserSortMode,
                onSortMode = viewModel::setBrushBrowserSortMode,
                compact = isCompactLayout
            )

            if (availableTags.isNotEmpty()) {
                BrushBrowserTagRow(
                    tags = availableTags,
                    activeTag = viewModel.brushBrowserActiveTag,
                    onSelectTag = { tag ->
                        viewModel.selectBrushBrowserTag(
                            if (viewModel.brushBrowserActiveTag == tag) null else tag
                        )
                    }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = layout.contentMinHeight, max = dropdownMaxHeight - 148.dp),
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
                                    val visibleTextures = filteredTextures.filter {
                                        it.browserCategory() == viewModel.brushBrowserCategory
                                    }
                                    BrushTextureVerticalList(
                                        title = viewModel.brushBrowserCategory.title,
                                        subtitle = viewModel.brushBrowserCategory.subtitle,
                                        entries = visibleTextures,
                                        thumbnailPaths = viewModel.brushTextureThumbnailPaths,
                                        selectedReference = activeTextureReference,
                                        favoriteKeys = viewModel.brushFavoriteKeys,
                                        onApply = { entry -> viewModel.applyBrushTextureReference(entry.reference) },
                                        onToggleFavorite = viewModel::toggleTextureFavorite,
                                        onImportTexture = onImportTexture,
                                        onClearTexture = onClearTexture,
                                        emptyMessage = if (viewModel.brushBrowserQuery.isNotBlank() ||
                                            viewModel.brushBrowserActiveTag != null ||
                                            viewModel.brushBrowserFavoritesOnly
                                        ) {
                                            "Sin texturas para este filtro."
                                        } else {
                                            "No hay texturas en esta categoria."
                                        }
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
                                        favoriteKeys = viewModel.brushFavoriteKeys,
                                        onApply = viewModel::applyPreset,
                                        onToggleFavorite = viewModel::togglePresetFavorite,
                                        onRename = { preset -> viewModel.beginRenamePreset(preset.id) },
                                        onDelete = { preset -> viewModel.requestDeletePreset(preset.id) },
                                        emptyMessage = if (viewModel.brushBrowserQuery.isNotBlank() ||
                                            viewModel.brushBrowserActiveTag != null ||
                                            viewModel.brushBrowserFavoritesOnly
                                        ) {
                                            "Sin pinceles para este filtro."
                                        } else {
                                            "Aun no tienes pinceles guardados."
                                        }
                                    )
                                }

                                else -> {
                                    val categoryPresets = factoryPresets.filter {
                                        it.browserCategory() == viewModel.brushBrowserCategory
                                    }
                                    BrushPresetVerticalList(
                                        title = viewModel.brushBrowserCategory.title,
                                        subtitle = viewModel.brushBrowserCategory.subtitle,
                                        presets = categoryPresets,
                                        thumbnailPaths = viewModel.brushPresetThumbnailPaths,
                                        selectedPresetId = viewModel.lastAppliedPresetId,
                                        selectionPulse = viewModel.brushPresetSelectionPulse,
                                        favoriteKeys = viewModel.brushFavoriteKeys,
                                        onApply = viewModel::applyPreset,
                                        onToggleFavorite = viewModel::togglePresetFavorite,
                                        onRename = { preset -> viewModel.beginRenamePreset(preset.id) },
                                        onDelete = { preset -> viewModel.requestDeletePreset(preset.id) },
                                        emptyMessage = if (viewModel.brushBrowserQuery.isNotBlank() ||
                                            viewModel.brushBrowserActiveTag != null ||
                                            viewModel.brushBrowserFavoritesOnly
                                        ) {
                                            "Sin pinceles para este filtro."
                                        } else {
                                            "No hay pinceles en esta familia para la herramienta actual."
                                        }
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
private fun BrushBrowserSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    favoritesOnly: Boolean,
    onToggleFavorites: () -> Unit,
    sortMode: BrushBrowserSortMode,
    onSortMode: (BrushBrowserSortMode) -> Unit,
    compact: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(DarkSurfaceVariant.copy(alpha = 0.55f))
                    .border(1.dp, DividerColor.copy(alpha = 0.28f), RoundedCornerShape(9.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text("Buscar pinceles…", color = TextSecondary, fontSize = 10.sp)
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 11.sp),
                    cursorBrush = SolidColor(AccentPink),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            BrushActionChip(
                label = if (favoritesOnly) "★ Fav" else "☆ Fav",
                accent = favoritesOnly,
                onClick = onToggleFavorites
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BrushBrowserSortMode.entries.forEach { mode ->
                BrushActionChip(
                    label = if (compact && mode == BrushBrowserSortMode.FAVORITES_FIRST) "★" else mode.label,
                    accent = sortMode == mode,
                    onClick = { onSortMode(mode) }
                )
            }
        }
    }
}

@Composable
private fun BrushBrowserTagRow(
    tags: List<String>,
    activeTag: String?,
    onSelectTag: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Tags", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
        tags.take(12).forEach { tag ->
            BrushActionChip(
                label = tag,
                accent = activeTag == tag,
                onClick = { onSelectTag(tag) }
            )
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
    favoriteKeys: Set<String>,
    onApply: (BrushPreset) -> Unit,
    onToggleFavorite: (BrushPreset) -> Unit,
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
                    isFavorite = preset.favoriteKey() in favoriteKeys,
                    onApply = { onApply(preset) },
                    onToggleFavorite = { onToggleFavorite(preset) },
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
    favoriteKeys: Set<String>,
    onApply: (BrushTextureEntry) -> Unit,
    onToggleFavorite: (BrushTextureEntry) -> Unit,
    onImportTexture: () -> Unit,
    onClearTexture: () -> Unit,
    emptyMessage: String = "No hay texturas en esta categoria."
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
            Text(emptyMessage, color = TextSecondary, fontSize = 10.sp)
        } else {
            entries.forEach { entry ->
                BrushTextureCard(
                    entry = entry,
                    thumbnailPath = thumbnailPaths[entry.id],
                    isSelected = if (entry.isProcedural) selectedReference == null else selectedReference == entry.reference,
                    isFavorite = entry.favoriteKey() in favoriteKeys,
                    onApply = { onApply(entry) },
                    onToggleFavorite = { onToggleFavorite(entry) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun BrushPresetCard(
    preset: BrushPreset,
    thumbnailPath: String?,
    isSelected: Boolean,
    selectionPulse: Int,
    isFavorite: Boolean,
    onApply: () -> Unit,
    onToggleFavorite: () -> Unit,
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
            BrushActionChip(
                label = if (isFavorite) "★" else "☆",
                accent = isFavorite,
                onClick = onToggleFavorite
            )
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
    isFavorite: Boolean,
    onApply: () -> Unit,
    onToggleFavorite: () -> Unit,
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
            BrushActionChip(
                label = if (isFavorite) "★" else "☆",
                accent = isFavorite,
                onClick = onToggleFavorite
            )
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
    // U-10: loop a partial-stroke animation while the card is visible.
    // Quantize to ~14 frames so we don't re-render on every display frame.
    val animKey = remember(
        preset.id,
        preset.color,
        preset.size,
        preset.opacity,
        preset.shape,
        preset.spacing,
        preset.customTexturePath,
        preset.pressureCurveX,
        preset.pressureCurveY
    ) {
        listOf(
            preset.id, preset.color, preset.size, preset.opacity, preset.shape,
            preset.spacing, preset.customTexturePath, preset.pressureCurveX, preset.pressureCurveY
        ).joinToString("|")
    }
    var strokeProgress by remember(animKey) { mutableStateOf(0f) }
    LaunchedEffect(animKey) {
        while (true) {
            val drawMs = 1_250L
            val holdMs = 650L
            val frameCount = 14
            val frameMs = drawMs / frameCount
            for (step in 0..frameCount) {
                strokeProgress = step / frameCount.toFloat()
                delay(frameMs)
            }
            strokeProgress = 1f
            delay(holdMs)
            strokeProgress = 0f
            delay(120)
        }
    }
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
            strokeProgress = strokeProgress,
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
    var image by remember(key) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(key) {
        if (thumbnailPath == null) {
            image = null
            return@LaunchedEffect
        }
        image = withContext(Dispatchers.IO) {
            runCatching {
                val file = java.io.File(thumbnailPath)
                if (!file.exists()) return@runCatching null
                val options = android.graphics.BitmapFactory.Options().apply {
                    // Disk PNGs are opaque (dark background baked in); RGB_565
                    // halves RAM for the 50+ library thumbnails open at once.
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }
                android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
                    ?.asImageBitmap()
            }.getOrNull()
        }
    }
    return image
}

@Composable
internal fun rememberBrushPreviewBitmap(
    spec: BrushPreviewSpec,
    widthPx: Int,
    heightPx: Int,
    strokeProgress: Float = 1f
): android.graphics.Bitmap? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val appContext = context.applicationContext
    // Quantize progress so small float noise doesn't thrash the cache.
    val progressStep = if (spec.previewKind == BrushPreviewKind.LIVE_PREVIEW) {
        (strokeProgress.coerceIn(0f, 1f) * 14f).roundToInt()
    } else {
        14
    }
    val key = listOf(
        spec.stableId,
        spec.size,
        spec.opacity,
        spec.shape,
        spec.color,
        spec.pressureCurveX,
        spec.pressureCurveY,
        spec.pressureSizeEnabled,
        spec.textureReference,
        "${widthPx}x${heightPx}",
        progressStep
    ).joinToString("|")
    var bitmap by remember(key) {
        mutableStateOf<android.graphics.Bitmap?>(null)
    }
    LaunchedEffect(key) {
        // Off-main-thread stamp rendering so opening the brush library / live
        // preview never blocks composition while ~70 stamps are drawn.
        val progress = progressStep / 14f
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                BrushPreviewRenderer(appContext).render(spec, widthPx, heightPx, progress)
            }.getOrNull()
        }
    }
    return bitmap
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
