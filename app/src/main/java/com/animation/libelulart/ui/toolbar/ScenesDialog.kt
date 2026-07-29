package com.animation.libelulart.ui.toolbar

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.animation.libelulart.R
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.ErrorRed
import com.animation.libelulart.ui.theme.ErrorRedBorder
import com.animation.libelulart.ui.theme.ErrorRedDim
import com.animation.libelulart.ui.theme.PlaceholderGradientEnd
import com.animation.libelulart.ui.project.StoryboardPanel
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun ScenesDialog(
    viewModel: AnimationViewModel,
    initialGridView: Boolean = false,
    onDismiss: () -> Unit
) {
    val sceneUiVersion = viewModel.timelineVersion
    val scenes = viewModel.getScenes()
    val currentSceneId = viewModel.currentSceneId
    val frameVersion = viewModel.frameVersion
    // U-22: contentVersion forces scene thumbs to reload after canvas edits.
    val contentVersion = viewModel.contentVersion

    var isGridView by remember { mutableStateOf(initialGridView) }

    var selectedSceneId by remember(currentSceneId, scenes.size, sceneUiVersion) {
        mutableStateOf(currentSceneId ?: scenes.firstOrNull()?.id)
    }
    var draftName by remember(currentSceneId, scenes.size, sceneUiVersion) {
        mutableStateOf(viewModel.getCurrentSceneName())
    }

    LaunchedEffect(currentSceneId, scenes.size, sceneUiVersion) {
        val resolvedId = currentSceneId ?: scenes.firstOrNull()?.id
        selectedSceneId = resolvedId
        draftName = scenes.firstOrNull { it.id == resolvedId }?.name ?: viewModel.getCurrentSceneName()
    }

    val configuration = LocalConfiguration.current
    val isCompact = configuration.screenWidthDp < 760

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(if (isCompact) 0.96f else 0.92f)
                .fillMaxHeight(if (isCompact) 0.94f else 0.88f)
                .testTag(UiTestTags.SCENE_DIALOG_ROOT)
                .clip(RoundedCornerShape(24.dp))
                .background(DarkSurface.copy(alpha = 0.96f))
                .border(1.dp, DividerColor.copy(alpha = 0.35f), RoundedCornerShape(24.dp))
                .padding(if (isCompact) 14.dp else 22.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.scenes_title),
                            color = TextPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.scenes_subtitle),
                            color = TextDimmed,
                            fontSize = 12.sp
                        )
                    }

                    // View Switcher (List vs Grid)
                    Row(
                        modifier = Modifier
                            .background(DarkSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .padding(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (!isGridView) AccentPink.copy(alpha = 0.2f) else Color.Transparent)
                                .clickable { isGridView = false }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.scenes_view_list), color = if (!isGridView) AccentPink else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isGridView) AccentPink.copy(alpha = 0.2f) else Color.Transparent)
                                .clickable { isGridView = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(stringResource(R.string.scenes_view_grid), color = if (isGridView) AccentPink else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(DarkSurfaceVariant.copy(alpha = 0.5f))
                            .border(1.dp, DividerColor.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.scenes_close_symbol),
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Content Area (Responsive Row or Column)
                val contentModifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)

                if (isGridView) {
                    StoryboardPanel(
                        viewModel = viewModel,
                        showHeader = false,
                        modifier = contentModifier,
                        onClose = onDismiss
                    )
                } else if (isCompact) {
                    Column(
                        modifier = contentModifier,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            StoryboardList(
                                viewModel = viewModel,
                                scenes = scenes,
                                selectedSceneId = selectedSceneId,
                                currentSceneId = currentSceneId,
                                frameVersion = frameVersion,
                                sceneUiVersion = sceneUiVersion,
                                contentVersion = contentVersion,
                                onSelectScene = { id, name ->
                                    selectedSceneId = id
                                    draftName = name
                                }
                            )
                        }
                        InspectorPanel(
                            viewModel = viewModel,
                            scenes = scenes,
                            selectedSceneId = selectedSceneId,
                            draftName = draftName,
                            onDraftNameChange = { draftName = it },
                            onSelectScene = { id, name ->
                                selectedSceneId = id
                                draftName = name
                            },
                            isCompact = true
                        )
                    }
                } else {
                    Row(
                        modifier = contentModifier,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        Box(modifier = Modifier.weight(1.8f)) {
                            StoryboardList(
                                viewModel = viewModel,
                                scenes = scenes,
                                selectedSceneId = selectedSceneId,
                                currentSceneId = currentSceneId,
                                frameVersion = frameVersion,
                                sceneUiVersion = sceneUiVersion,
                                contentVersion = contentVersion,
                                onSelectScene = { id, name ->
                                    selectedSceneId = id
                                    draftName = name
                                }
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(260.dp)
                                .fillMaxHeight()
                        ) {
                            InspectorPanel(
                                viewModel = viewModel,
                                scenes = scenes,
                                selectedSceneId = selectedSceneId,
                                draftName = draftName,
                                onDraftNameChange = { draftName = it },
                                onSelectScene = { id, name ->
                                    selectedSceneId = id
                                    draftName = name
                                },
                                isCompact = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Footer close button (for backwards compatibility/tests)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag(UiTestTags.SCENE_DIALOG_CLOSE)
                    ) {
                        Text(stringResource(R.string.common_close), color = AccentPink)
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryboardList(
    viewModel: AnimationViewModel,
    scenes: List<com.animation.libelulart.model.Scene>,
    selectedSceneId: Long?,
    currentSceneId: Long?,
    frameVersion: Int,
    sceneUiVersion: Int,
    contentVersion: Int,
    onSelectScene: (Long, String) -> Unit
) {
    val scrollState = rememberScrollState()
    var draggedIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableStateOf(0f) }

    val cardHeight = 96.dp
    val cardSpacing = 12.dp
    val density = LocalDensity.current
    val rowStepPx = remember(density) {
        with(density) { (cardHeight + cardSpacing).toPx() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
        verticalArrangement = Arrangement.spacedBy(cardSpacing)
    ) {
        scenes.forEachIndexed { index, scene ->
            val isSelected = scene.id == selectedSceneId
            val isActive = scene.id == currentSceneId
            val isBeingDragged = draggedIndex == index

            val dragModifier = Modifier.pointerInput(index, scenes.size) {
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        draggedIndex = index
                        dragOffsetY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragOffsetY += dragAmount.y

                        if (dragOffsetY > rowStepPx / 2f && draggedIndex < scenes.lastIndex) {
                            viewModel.moveScene(draggedIndex, draggedIndex + 1)
                            draggedIndex += 1
                            dragOffsetY -= rowStepPx
                        } else if (dragOffsetY < -rowStepPx / 2f && draggedIndex > 0) {
                            viewModel.moveScene(draggedIndex, draggedIndex - 1)
                            draggedIndex -= 1
                            dragOffsetY += rowStepPx
                        }
                    },
                    onDragEnd = {
                        draggedIndex = -1
                        dragOffsetY = 0f
                    },
                    onDragCancel = {
                        draggedIndex = -1
                        dragOffsetY = 0f
                    }
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    .zIndex(if (isBeingDragged) 10f else 1f)
                    .offset {
                        if (isBeingDragged) {
                            IntOffset(0, dragOffsetY.roundToInt())
                        } else {
                            IntOffset.Zero
                        }
                    }
                    .then(dragModifier)
            ) {
                StoryboardCard(
                    scene = scene,
                    index = index,
                    isSelected = isSelected,
                    isActive = isActive,
                    isDragging = isBeingDragged,
                    frameVersion = frameVersion,
                    sceneUiVersion = sceneUiVersion,
                    contentVersion = contentVersion,
                    viewModel = viewModel,
                    onClick = {
                        onSelectScene(scene.id, scene.name)
                        viewModel.selectScene(scene.id)
                    }
                )
            }
        }
    }
}

@Composable
private fun StoryboardCard(
    scene: com.animation.libelulart.model.Scene,
    index: Int,
    isSelected: Boolean,
    isActive: Boolean,
    isDragging: Boolean,
    frameVersion: Int,
    sceneUiVersion: Int,
    contentVersion: Int,
    viewModel: AnimationViewModel,
    onClick: () -> Unit
) {
    // U-22: contentVersion keeps list thumbs in sync with canvas edits.
    val thumbKey = "scene_thumb_${scene.id}_${sceneUiVersion}_${frameVersion}_$contentVersion"
    val thumbnail by produceState<ImageBitmap?>(initialValue = null, key1 = thumbKey) {
        value = null
        value = withContext(Dispatchers.Default) {
            val bitmap = viewModel.loadSceneThumbnail(scene.id, 240, 135)
            bitmap?.asImageBitmap()
        }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag(UiTestTags.sceneDialogItem(scene.id))
            .shadow(
                elevation = if (isDragging) 8.dp else 0.dp,
                shape = RoundedCornerShape(16.dp)
            )
            .background(
                if (isSelected) AccentPink.copy(alpha = 0.12f) else DarkSurfaceVariant.copy(alpha = 0.48f),
                RoundedCornerShape(16.dp)
            )
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) AccentPink else DividerColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Scene Thumbnail Preview
        Box(
            modifier = Modifier
                .height(80.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.3f))
                .border(1.dp, DividerColor.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail!!,
                    contentDescription = stringResource(R.string.scenes_thumbnail_desc, scene.name),
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                StoryboardPlaceholder(sceneName = scene.name, index = index)
            }
        }

        // Scene Metadata
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = scene.name,
                    color = TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .testTag(UiTestTags.sceneDialogActiveBadge(scene.id))
                            .background(AccentPink.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.scenes_active_badge),
                            color = AccentPink,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.scenes_card_meta, index + 1, scene.blocks.size),
                color = TextDimmed,
                fontSize = 12.sp
            )
        }

        // Drag Handle
        Box(
            modifier = Modifier
                .size(36.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(R.string.scenes_drag_handle),
                color = if (isDragging) AccentPink else TextDimmed.copy(alpha = 0.6f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun StoryboardPlaceholder(sceneName: String, index: Int) {
    val initials = remember(sceneName) {
        sceneName
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "S${index + 1}" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        AccentPink.copy(alpha = 0.25f),
                        DarkSurfaceVariant,
                        PlaceholderGradientEnd
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = TextPrimary.copy(alpha = 0.7f),
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun InspectorPanel(
    viewModel: AnimationViewModel,
    scenes: List<com.animation.libelulart.model.Scene>,
    selectedSceneId: Long?,
    draftName: String,
    onDraftNameChange: (String) -> Unit,
    onSelectScene: (Long, String) -> Unit,
    isCompact: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isCompact) {
                    Modifier
                        .background(DarkSurfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                        .border(1.dp, DividerColor.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                        .padding(12.dp)
                } else {
                    Modifier
                        .fillMaxHeight()
                        .background(DarkSurfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                        .border(1.dp, DividerColor.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
                        .padding(16.dp)
                }
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.scenes_actions_title),
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        // Scene CRUD Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SceneActionChip(
                text = stringResource(R.string.scenes_action_new),
                testTag = UiTestTags.SCENE_DIALOG_CREATE,
                modifier = Modifier.weight(1f),
                onClick = {
                    viewModel.createScene()
                    val newScene = viewModel.getCurrentScene()
                    if (newScene != null) {
                        onSelectScene(newScene.id, newScene.name)
                    }
                }
            )
            SceneActionChip(
                text = stringResource(R.string.scenes_action_duplicate),
                testTag = UiTestTags.SCENE_DIALOG_DUPLICATE,
                modifier = Modifier.weight(1f),
                enabled = selectedSceneId != null,
                onClick = {
                    viewModel.duplicateScene(selectedSceneId)
                    val duplicated = viewModel.getCurrentScene()
                    if (duplicated != null) {
                        onSelectScene(duplicated.id, duplicated.name)
                    }
                }
            )
            SceneActionChip(
                text = stringResource(R.string.scenes_action_delete),
                testTag = UiTestTags.SCENE_DIALOG_DELETE,
                modifier = Modifier.weight(1f),
                enabled = scenes.size > 1 && selectedSceneId != null,
                danger = true,
                onClick = {
                    if (viewModel.deleteScene(selectedSceneId)) {
                        val active = viewModel.getCurrentScene()
                        if (active != null) {
                            onSelectScene(active.id, active.name)
                        }
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Rename Fields
        Text(
            text = stringResource(R.string.scenes_name_section),
            color = TextDimmed,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )

        OutlinedTextField(
            value = draftName,
            onValueChange = onDraftNameChange,
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.SCENE_DIALOG_NAME_INPUT),
            singleLine = true,
            label = { Text(stringResource(R.string.scenes_name_input_label)) }
        )

        TextButton(
            onClick = {
                selectedSceneId?.let { viewModel.renameScene(it, draftName) }
            },
            enabled = selectedSceneId != null && draftName.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(UiTestTags.SCENE_DIALOG_CONFIRM)
                .background(
                    if (selectedSceneId != null && draftName.isNotBlank()) AccentPink.copy(alpha = 0.16f) else Color.Transparent,
                    RoundedCornerShape(8.dp)
                )
                .border(
                    width = 1.dp,
                    color = if (selectedSceneId != null && draftName.isNotBlank()) AccentPink else Color.Transparent,
                    shape = RoundedCornerShape(8.dp)
                )
        ) {
            Text(stringResource(R.string.scenes_save_name_button), color = if (selectedSceneId != null && draftName.isNotBlank()) AccentPink else TextDimmed)
        }
    }
}

@Composable
private fun SceneActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val background = when {
        !enabled -> DarkSurfaceVariant.copy(alpha = 0.25f)
        danger -> ErrorRedDim
        else -> AccentPink.copy(alpha = 0.14f)
    }
    val border = when {
        !enabled -> DividerColor.copy(alpha = 0.25f)
        danger -> ErrorRedBorder
        else -> AccentPink.copy(alpha = 0.7f)
    }
    val textColor = when {
        !enabled -> TextDimmed
        danger -> ErrorRed
        else -> AccentPink
    }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .background(background, RoundedCornerShape(10.dp))
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
