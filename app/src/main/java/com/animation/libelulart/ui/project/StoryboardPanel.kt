package com.animation.libelulart.ui.project

import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.animation.libelulart.model.Scene
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.*
import com.animation.libelulart.viewmodel.AnimationViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StoryboardPanel(
    viewModel: AnimationViewModel,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    onClose: () -> Unit = {}
) {
    val scenes = viewModel.getScenes()
    val currentSceneId = viewModel.currentSceneId
    val timelineVersion = viewModel.timelineVersion
    val frameVersion = viewModel.frameVersion

    val gridState = rememberLazyGridState()

    // Drag and drop state
    var draggedIndex by remember { mutableIntStateOf(-1) }
    var dragOffset by remember { mutableStateOf(OffsetZero) }

    // Rename dialog state
    var renameSceneId by remember { mutableStateOf<Long?>(null) }
    var renameSceneName by remember { mutableStateOf("") }

    val configuration = LocalConfiguration.current
    val columns = when {
        configuration.screenWidthDp < 600 -> 2
        configuration.screenWidthDp < 900 -> 3
        else -> 4
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground.copy(alpha = 0.95f))
            .padding(16.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            if (showHeader) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Storyboard Visual",
                            color = TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = "Mantén pulsado y arrastra para reordenar las escenas.",
                            color = TextSecondary,
                            fontSize = 12.sp
                        )
                    }

                    // Add scene button
                    Button(
                        onClick = {
                            viewModel.createScene()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentPink),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text("+ Nueva Escena", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    // Close button
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(36.dp)
                            .background(DarkSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                    ) {
                        Text("✕", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Grid of Scenes
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(bottom = 80.dp)
            ) {
                itemsIndexed(
                    items = scenes,
                    key = { _, scene -> scene.id }
                ) { index, scene ->
                    val isSelected = scene.id == currentSceneId
                    val isBeingDragged = draggedIndex == index

                    val scale by animateFloatAsState(
                        targetValue = if (isBeingDragged) 1.05f else 1.0f,
                        label = "cardScale"
                    )

                    val elevation = if (isBeingDragged) 8.dp else 2.dp

                    Box(
                        modifier = Modifier
                            .animateItem()
                            .zIndex(if (isBeingDragged) 10f else 1f)
                            .scale(scale)
                            .shadow(elevation, RoundedCornerShape(16.dp))
                            .offset {
                                if (isBeingDragged) {
                                    IntOffset(dragOffset.x.roundToInt(), dragOffset.y.roundToInt())
                                } else {
                                    IntOffset.Zero
                                }
                            }
                            .pointerInput(index, scenes.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        draggedIndex = index
                                        dragOffset = OffsetZero
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        dragOffset += Offset(dragAmount.x, dragAmount.y)

                                        // Simple target detection based on current grid items positions
                                        val layoutInfo = gridState.layoutInfo
                                        val draggedItemInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.index == draggedIndex }
                                        if (draggedItemInfo != null) {
                                            val currentItemCenter = Offset(
                                                x = draggedItemInfo.offset.x + draggedItemInfo.size.width / 2f + dragOffset.x,
                                                y = draggedItemInfo.offset.y + draggedItemInfo.size.height / 2f + dragOffset.y
                                            )

                                            val targetItem = layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                                item.index != draggedIndex &&
                                                        currentItemCenter.x >= item.offset.x &&
                                                        currentItemCenter.x <= item.offset.x + item.size.width &&
                                                        currentItemCenter.y >= item.offset.y &&
                                                        currentItemCenter.y <= item.offset.y + item.size.height
                                            }

                                            if (targetItem != null) {
                                                val targetIndex = targetItem.index
                                                viewModel.moveScene(draggedIndex, targetIndex)
                                                
                                                // Adjust the offset to keep the dragged item under the pointer
                                                val diffX = draggedItemInfo.offset.x - targetItem.offset.x
                                                val diffY = draggedItemInfo.offset.y - targetItem.offset.y
                                                dragOffset += Offset(diffX.toFloat(), diffY.toFloat())
                                                
                                                draggedIndex = targetIndex
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        draggedIndex = -1
                                        dragOffset = OffsetZero
                                    },
                                    onDragCancel = {
                                        draggedIndex = -1
                                        dragOffset = OffsetZero
                                    }
                                )
                            }
                    ) {
                        SceneCard(
                            scene = scene,
                            index = index,
                            isSelected = isSelected,
                            frameVersion = frameVersion,
                            timelineVersion = timelineVersion,
                            viewModel = viewModel,
                            onRename = {
                                renameSceneId = scene.id
                                renameSceneName = scene.name
                            },
                            onDuplicate = {
                                viewModel.duplicateScene(scene.id)
                            },
                            onDelete = {
                                viewModel.deleteScene(scene.id)
                            },
                            onClick = {
                                viewModel.selectScene(scene.id)
                            }
                        )
                    }
                }

                // Quick add button card at the end of the grid
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(DarkSurfaceVariant.copy(alpha = 0.2f))
                            .border(1.dp, DividerColor.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                            .clickable {
                                viewModel.createScene()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "+",
                                color = AccentPink,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Light
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Añadir Escena",
                                color = TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Rename dialog overlay
        if (renameSceneId != null) {
            AlertDialog(
                onDismissRequest = { renameSceneId = null },
                title = { Text("Renombrar escena", color = TextPrimary) },
                text = {
                    OutlinedTextField(
                        value = renameSceneName,
                        onValueChange = { renameSceneName = it },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = DarkSurfaceVariant,
                            unfocusedContainerColor = DarkSurfaceVariant,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth().testTag(UiTestTags.SCENE_DIALOG_NAME_INPUT)
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            renameSceneId?.let { id ->
                                if (renameSceneName.isNotBlank()) {
                                    viewModel.renameScene(id, renameSceneName)
                                }
                            }
                            renameSceneId = null
                        },
                        modifier = Modifier.testTag(UiTestTags.SCENE_DIALOG_CONFIRM)
                    ) {
                        Text("Guardar", color = AccentPink)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { renameSceneId = null }) {
                        Text("Cancelar", color = TextSecondary)
                    }
                },
                containerColor = DarkSurface,
                shape = RoundedCornerShape(16.dp)
            )
        }
    }
}

@Composable
private fun SceneCard(
    scene: Scene,
    index: Int,
    isSelected: Boolean,
    frameVersion: Int,
    timelineVersion: Int,
    viewModel: AnimationViewModel,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit
) {
    val thumbKey = "scene_thumb_grid_${scene.id}_${timelineVersion}_$frameVersion"
    var thumbnail by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(thumbKey) {
        withContext(Dispatchers.Default) {
            val bitmap = viewModel.loadSceneThumbnail(scene.id, 320, 180)
            if (bitmap != null) {
                thumbnail = bitmap.asImageBitmap()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DarkSurfaceVariant.copy(alpha = 0.4f))
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) AccentPink else DividerColor.copy(alpha = 0.35f),
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
    ) {
        // Thumbnail preview container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .background(Color.Black.copy(alpha = 0.2f))
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail!!,
                    contentDescription = scene.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    AccentPink.copy(alpha = 0.15f),
                                    DarkSurfaceVariant
                                )
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Escena ${index + 1}",
                        color = TextSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Top overlay with index and active badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "#${index + 1}",
                        color = TextPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .background(AccentPink, RoundedCornerShape(4.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Activa",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Scene metadata and actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            Text(
                text = scene.name,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${scene.blocks.size} bloques",
                color = TextSecondary,
                fontSize = 11.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Rename button
                IconButton(
                    onClick = onRename,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .background(DarkSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                ) {
                    Text("✎", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Duplicate button
                IconButton(
                    onClick = onDuplicate,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .background(DarkSurfaceVariant.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                ) {
                    Text("⧉", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Delete button
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                        .background(Color(0x33FF8A80), RoundedCornerShape(6.dp))
                ) {
                    Text("✗", color = Color(0xFFFF8A80), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// Immutable Offset class to avoid depending on graphics-geometry Offset in pure layout if needed
data class Offset(val x: Float, val y: Float) {
    operator fun plus(other: Offset) = Offset(x + other.x, y + other.y)
}
private val OffsetZero = Offset(0f, 0f)
