package com.animation.libelulart.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.project.ProjectSummary
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.AccentPinkLight
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.viewmodel.AnimationViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class ResolutionPreset(
    val label: String,
    val width: Int,
    val height: Int
)

private val defaultResolutionPresets = listOf(
    ResolutionPreset("1920 x 1080", 1920, 1080),
    ResolutionPreset("1080 x 1920", 1080, 1920),
    ResolutionPreset("1280 x 720", 1280, 720),
    ResolutionPreset("2048 x 2048", 2048, 2048)
)

@Composable
fun HomeScreen(
    viewModel: AnimationViewModel,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var fpsTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Tus proyectos",
                    color = TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Organiza y abre tus animaciones rapido.",
                    color = TextDimmed,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = "LibelulArt",
                color = AccentPink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionChip(
                text = "+ Nuevo proyecto",
                onClick = { showCreateSheet = true }
            )
            ActionChip(
                text = "Recargar",
                onClick = { viewModel.refreshProjectList() },
                emphasized = false
            )
        }

        if (viewModel.availableProjects.isEmpty()) {
            EmptyProjectsState(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 24.dp)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 168.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(viewModel.availableProjects, key = { it.id }) { project ->
                    ProjectCard(
                        project = project,
                        isCurrent = project.id == viewModel.currentProjectId,
                        loadThumbnail = {
                            viewModel.loadProjectThumbnail(
                                projectId = project.id,
                                updatedAt = project.updatedAt
                            )
                        },
                        onOpen = {
                            viewModel.loadProject(project.id)
                            onOpenEditor()
                        },
                        onRename = { renameTarget = project },
                        onChangeFps = { fpsTarget = project },
                        onDelete = { deleteTarget = project }
                    )
                }
            }
        }
    }

    if (showCreateSheet) {
        CreateProjectSheet(
            onDismiss = { showCreateSheet = false },
            onCreate = { name, fps, width, height ->
                viewModel.createNewProject(
                    name = name.ifBlank { "Nuevo Proyecto" },
                    fps = fps,
                    projectWidth = width,
                    projectHeight = height
                )
                showCreateSheet = false
                onOpenEditor()
            }
        )
    }

    renameTarget?.let { project ->
        var name by remember(project.id) { mutableStateOf(project.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Renombrar proyecto") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nombre") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameProjectById(project.id, name.ifBlank { project.name })
                    renameTarget = null
                }) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    fpsTarget?.let { project ->
        var fps by remember(project.id) { mutableStateOf(project.fps.toString()) }
        AlertDialog(
            onDismissRequest = { fpsTarget = null },
            title = { Text("Cambiar FPS") },
            text = {
                OutlinedTextField(
                    value = fps,
                    onValueChange = { fps = it.filter(Char::isDigit) },
                    label = { Text("FPS (1-60)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateProjectFpsById(project.id, fps.toIntOrNull() ?: project.fps)
                    fpsTarget = null
                }) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { fpsTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    deleteTarget?.let { project ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Borrar proyecto") },
            text = { Text("Se borrara '${project.name}' junto con todas sus escenas y frames.") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteProjectById(project.id)
                    deleteTarget = null
                }) {
                    Text("Borrar", color = Color(0xFFFF8A80))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun EmptyProjectsState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .background(DarkPanel, RoundedCornerShape(20.dp))
            .border(1.dp, DividerColor, RoundedCornerShape(20.dp))
            .padding(24.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Aun no tienes proyectos",
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )
            Text(
                text = "Crea uno nuevo para empezar a animar con una vista en cuadricula.",
                color = TextDimmed,
                fontSize = 13.sp
            )
        }
    }
}

@Composable
private fun ProjectCard(
    project: ProjectSummary,
    isCurrent: Boolean,
    loadThumbnail: () -> ImageBitmap?,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onChangeFps: () -> Unit,
    onDelete: () -> Unit
) {
    var showMenu by remember(project.id) { mutableStateOf(false) }
    val date = remember(project.updatedAt) {
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date(project.updatedAt))
    }
    val thumbnail by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = project.id,
        key2 = project.updatedAt
    ) {
        value = withContext(Dispatchers.IO) { loadThumbnail() }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(DarkSurface)
            .border(
                width = 1.dp,
                color = if (isCurrent) AccentPink.copy(alpha = 0.9f) else DividerColor,
                shape = RoundedCornerShape(22.dp)
            )
            .clickable(onClick = onOpen)
            .padding(10.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(18.dp))
                .background(DarkPanel)
                .border(
                    width = if (isCurrent) 1.5.dp else 1.dp,
                    color = if (isCurrent) AccentPink.copy(alpha = 0.65f) else DividerColor.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp)
                )
        ) {
            if (thumbnail != null) {
                Image(
                    bitmap = thumbnail!!,
                    contentDescription = "Miniatura del proyecto ${project.name}",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                ProjectThumbnailPlaceholder(project = project)
            }

            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .background(AccentPink.copy(alpha = 0.92f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "Actual",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = project.name,
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.canvasWidth}x${project.canvasHeight} | ${project.fps} FPS",
                    color = TextDimmed,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                Text(
                    text = "Actualizado: $date",
                    color = TextDimmed,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(DarkPanel)
                        .border(1.dp, DividerColor, CircleShape)
                        .clickable { showMenu = true },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "...",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Renombrar") },
                        onClick = {
                            showMenu = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Cambiar FPS") },
                        onClick = {
                            showMenu = false
                            onChangeFps()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Borrar") },
                        onClick = {
                            showMenu = false
                            onDelete()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectThumbnailPlaceholder(project: ProjectSummary) {
    val initials = remember(project.name) {
        project.name
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { "LA" }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        AccentPink.copy(alpha = 0.35f),
                        DarkPanel,
                        Color(0xFF131316)
                    )
                )
            )
            .padding(14.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.BottomStart),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .background(Color.Black.copy(alpha = 0.18f), CircleShape)
                    .border(1.dp, AccentPink.copy(alpha = 0.35f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }
            Text(
                text = "${project.canvasWidth}x${project.canvasHeight}",
                color = TextPrimary.copy(alpha = 0.92f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateProjectSheet(
    onDismiss: () -> Unit,
    onCreate: (name: String, fps: Int, width: Int, height: Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("Nuevo Proyecto") }
    var fps by remember { mutableStateOf("8") }
    var width by remember { mutableStateOf(defaultResolutionPresets.first().width.toString()) }
    var height by remember { mutableStateOf(defaultResolutionPresets.first().height.toString()) }
    var selectedPreset by remember { mutableStateOf(defaultResolutionPresets.first().label) }

    val parsedWidth = width.toIntOrNull()
    val parsedHeight = height.toIntOrNull()
    val parsedFps = fps.toIntOrNull()
    val isValid = parsedWidth != null &&
        parsedHeight != null &&
        parsedWidth > 0 &&
        parsedHeight > 0 &&
        parsedFps != null &&
        parsedFps in 1..60

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DarkSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Crear proyecto",
                    color = TextPrimary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Define nombre, resolucion y FPS antes de entrar al editor.",
                    color = TextDimmed,
                    fontSize = 13.sp
                )
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Nombre") },
                singleLine = true
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Resolucion",
                    color = TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )

                defaultResolutionPresets.chunked(2).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            PresetChip(
                                text = preset.label,
                                selected = selectedPreset == preset.label,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    selectedPreset = preset.label
                                    width = preset.width.toString()
                                    height = preset.height.toString()
                                }
                            )
                        }
                        if (rowPresets.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = width,
                    onValueChange = {
                        width = it.filter(Char::isDigit)
                        selectedPreset = ""
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("Ancho") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
                OutlinedTextField(
                    value = height,
                    onValueChange = {
                        height = it.filter(Char::isDigit)
                        selectedPreset = ""
                    },
                    modifier = Modifier.weight(1f),
                    label = { Text("Alto") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true
                )
            }

            OutlinedTextField(
                value = fps,
                onValueChange = { fps = it.filter(Char::isDigit) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("FPS (1-60)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true
            )

            Text(
                text = if (isValid) {
                    "Proyecto: ${parsedWidth}x${parsedHeight} a ${parsedFps} FPS"
                } else {
                    "Ingresa una resolucion valida y un FPS entre 1 y 60."
                },
                color = if (isValid) TextDimmed else Color(0xFFFF8A80),
                fontSize = 12.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ActionChip(
                    text = "Cancelar",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    emphasized = false
                )
                ActionChip(
                    text = "Crear",
                    onClick = {
                        if (isValid) {
                            onCreate(
                                name,
                                parsedFps ?: 8,
                                parsedWidth ?: 1920,
                                parsedHeight ?: 1080
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = isValid
                )
            }
        }
    }
}

@Composable
private fun PresetChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) AccentPink.copy(alpha = 0.18f) else DarkPanel)
            .border(
                width = 1.dp,
                color = if (selected) AccentPink else DividerColor,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (selected) AccentPinkLight else TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    emphasized: Boolean = true,
    enabled: Boolean = true
) {
    val background = when {
        !enabled -> DarkPanel.copy(alpha = 0.45f)
        emphasized -> AccentPink.copy(alpha = 0.14f)
        else -> DarkPanel
    }
    val borderColor = when {
        !enabled -> DividerColor.copy(alpha = 0.35f)
        emphasized -> AccentPink.copy(alpha = 0.7f)
        else -> DividerColor
    }
    val textColor = when {
        !enabled -> TextDimmed
        emphasized -> AccentPink
        else -> TextPrimary
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
