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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.R
import com.animation.libelulart.data.project.ProjectSummary
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.project.ProjectSettingsMode
import com.animation.libelulart.ui.project.ProjectSettingsSheet
import com.animation.libelulart.ui.project.RestoreDialog
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkBackground
import com.animation.libelulart.ui.theme.DarkPanel
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.ui.theme.ErrorRed
import com.animation.libelulart.viewmodel.AnimationViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.zIndex
import com.animation.libelulart.ui.dnd.DroppedFileKind
import com.animation.libelulart.ui.dnd.FileDropHoverBanner
import com.animation.libelulart.ui.dnd.fileDropTarget

@Composable
fun HomeScreen(
    viewModel: AnimationViewModel,
    onOpenEditor: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var showCreateSheet by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var isFileDropHover by remember { mutableStateOf(false) }

    var exportProjectId by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val id = exportProjectId ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            coroutineScope.launch {
                val resolver = context.contentResolver
                val success = resolver.openOutputStream(uri)?.use { out ->
                    viewModel.exportProject(id, out)
                } ?: false
                if (success) {
                    Toast.makeText(context, context.getString(R.string.home_export_success), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, context.getString(R.string.home_export_error), Toast.LENGTH_SHORT).show()
                }
                exportProjectId = null
            }
        } else {
            exportProjectId = null
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val resolver = context.contentResolver
                val success = resolver.openInputStream(uri)?.use { input ->
                    viewModel.importProject(input)
                } ?: false
                if (success) {
                    Toast.makeText(context, context.getString(R.string.home_import_success), Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, context.getString(R.string.home_import_error), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBackground)
            .testTag(UiTestTags.HOME_ROOT)
            .fileDropTarget(
                acceptedKinds = setOf(DroppedFileKind.PROJECT_PACKAGE),
                onHoverChange = { isFileDropHover = it },
                onDrop = { files ->
                    val project = files.firstOrNull { it.kind == DroppedFileKind.PROJECT_PACKAGE }
                        ?: return@fileDropTarget false
                    coroutineScope.launch {
                        val resolver = context.contentResolver
                        val success = resolver.openInputStream(project.uri)?.use { input ->
                            viewModel.importProject(input)
                        } ?: false
                        if (success) {
                            Toast.makeText(
                                context,
                                context.getString(R.string.home_import_success),
                                Toast.LENGTH_SHORT
                            ).show()
                            viewModel.refreshProjectList()
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.home_import_error),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    true
                }
            )
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = stringResource(R.string.home_title),
                    color = TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.home_subtitle),
                    color = TextDimmed,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = stringResource(R.string.home_app_name),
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
                text = stringResource(R.string.home_new_project_button),
                testTag = UiTestTags.HOME_CREATE_BUTTON,
                onClick = { showCreateSheet = true }
            )
            ActionChip(
                text = stringResource(R.string.home_import_button),
                testTag = "home:importProjectButton",
                onClick = { importLauncher.launch("*/*") },
                emphasized = false
            )
            ActionChip(
                text = stringResource(R.string.home_reload_button),
                testTag = UiTestTags.HOME_REFRESH_BUTTON,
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
                        loadFrames = {
                            viewModel.loadProjectFrames(
                                projectId = project.id,
                                updatedAt = project.updatedAt
                            )
                        },
                        onOpen = {
                            // 20.9: previously HomeScreen called viewModel.loadProject(project.id)
                            // (synchronous, runs persistence on the Main thread — blocks
                            // the UI thread for the duration of the disk read + JSON parse
                            // + bitmap load). Now route through loadProjectAsync which
                            // defers to persistenceCoordinator.loadProjectAsync
                            // (Dispatchers.IO) and only advances to the editor once the
                            // load has completed successfully.
                            viewModel.loadProjectAsync(project.id) { success ->
                                if (success && viewModel.pendingRestoreProjectInfo == null) {
                                    onOpenEditor()
                                }
                            }
                        },
                        onEdit = { editTarget = project },
                        onDelete = { deleteTarget = project },
                        onExport = {
                            exportProjectId = project.id
                            exportLauncher.launch("${project.name}.libelulart")
                        }
                    )
                }
            }
        }
    }

    FileDropHoverBanner(
        visible = isFileDropHover,
        label = "Suelta el proyecto (.libelulart / .zip)",
        modifier = Modifier
            .fillMaxSize()
            .zIndex(10f)
            .testTag(UiTestTags.HOME_FILE_DROP_BANNER)
    )
    } // Box root (U-15 drop target)

    if (showCreateSheet) {
        val defaultProjectName = stringResource(R.string.home_new_project_default)
        ProjectSettingsSheet(
            mode = ProjectSettingsMode.CREATE,
            initialName = defaultProjectName,
            initialFps = 8,
            onDismiss = { showCreateSheet = false },
            onSubmit = { name, fps, width, height, canvasColor ->
                viewModel.createNewProject(
                    name = name.ifBlank { defaultProjectName },
                    fps = fps,
                    projectWidth = width ?: 1920,
                    projectHeight = height ?: 1080,
                    canvasColor = canvasColor
                )
                showCreateSheet = false
                onOpenEditor()
            }
        )
    }

    editTarget?.let { project ->
        ProjectSettingsSheet(
            mode = ProjectSettingsMode.EDIT,
            initialName = project.name,
            initialFps = project.fps,
            initialCanvasColor = project.canvasColor,
            onDismiss = { editTarget = null },
            onSubmit = { name, fps, _, _, canvasColor ->
                viewModel.updateProjectSettingsById(project.id, name, fps, canvasColor)
                editTarget = null
            }
        )
    }

    deleteTarget?.let { project ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(stringResource(R.string.home_delete_title)) },
            text = { Text(stringResource(R.string.home_delete_message, project.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteProjectById(project.id)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag(UiTestTags.HOME_DELETE_CONFIRM)
                ) {
                    Text(stringResource(R.string.home_delete_confirm), color = ErrorRed)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { deleteTarget = null },
                    modifier = Modifier.testTag(UiTestTags.HOME_DELETE_CANCEL)
                ) {
                    Text(stringResource(R.string.home_delete_cancel))
                }
            }
        )
    }

    viewModel.pendingRestoreProjectInfo?.let { info ->
        RestoreDialog(
            projectName = info.projectName,
            onRestore = {
                viewModel.restoreProjectAutosave(info.projectId)
                if (!info.isStartupRestore) {
                    onOpenEditor()
                }
            },
            onDiscard = {
                viewModel.discardProjectAutosave(info.projectId)
                if (!info.isStartupRestore) {
                    onOpenEditor()
                }
            }
        )
    }
}

@Composable
private fun EmptyProjectsState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .testTag(UiTestTags.HOME_EMPTY_STATE)
            .background(DarkPanel, RoundedCornerShape(20.dp))
            .border(1.dp, DividerColor, RoundedCornerShape(20.dp))
            .padding(24.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.home_empty_title),
                color = TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 18.sp
            )
            Text(
                text = stringResource(R.string.home_empty_subtitle),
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
    loadFrames: () -> List<ImageBitmap>,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onExport: () -> Unit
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

    val frames by produceState<List<ImageBitmap>>(
        initialValue = emptyList(),
        key1 = project.id,
        key2 = project.updatedAt
    ) {
        value = withContext(Dispatchers.IO) { loadFrames() }
    }

    var currentFrameIndex by remember { mutableStateOf(0) }
    // 20.10: ProjectCard preview animation now honours window focus so
    // it stops cycling frames while the user has the app on background
    // (or the activity is partially covered). The previous loop ran
    // `while (true) { delay(delayMs); currentFrameIndex = (currentFrameIndex + 1) % frames.size }`
    // unconditionally, draining battery even when the activity was paused
    // and the user wasn't looking at the home screen.
    val view = LocalView.current
    var isWindowFocused by remember { mutableStateOf(view.hasWindowFocus()) }
    DisposableEffect(view) {
        // 20.10: window-focus listener so we suspend the preview animation
        // when the user backgrounds the activity or the home card is
        // obscured by a dialog. The listener lives on the ViewTreeObserver
        // (not on View itself; android.view.View does not expose
        // addOnWindowFocusChangeListener directly).
        val observer = view.viewTreeObserver
        val listener = object : android.view.ViewTreeObserver.OnWindowFocusChangeListener {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                isWindowFocused = hasFocus
            }
        }
        observer.addOnWindowFocusChangeListener(listener)
        onDispose {
            // Use a fresh observer in case the view has been re-attached
            // to a different window during the lifecycle.
            if (!view.viewTreeObserver.isAlive) return@onDispose
            view.viewTreeObserver.removeOnWindowFocusChangeListener(listener)
        }
    }
    if (frames.size > 1) {
        LaunchedEffect(frames, isWindowFocused) {
            if (!isWindowFocused) return@LaunchedEffect
            val delayMs = (1000L / project.fps).coerceIn(50L, 1000L)
            while (true) {
                kotlinx.coroutines.delay(delayMs)
                currentFrameIndex = (currentFrameIndex + 1) % frames.size
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(UiTestTags.homeProjectCard(project.id))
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
            val displayBitmap = if (frames.isNotEmpty()) frames.getOrNull(currentFrameIndex) else thumbnail
            if (displayBitmap != null) {
                Image(
                    bitmap = displayBitmap,
                    contentDescription = stringResource(R.string.home_thumbnail_desc, project.name),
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
                        text = stringResource(R.string.home_active_badge),
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                    .border(1.dp, DividerColor.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp)
            ) {
                Text(
                    text = if (project.sceneCount == 1) stringResource(R.string.home_scene_count_singular) else stringResource(R.string.home_scene_count_plural, project.sceneCount),
                    color = TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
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
                    text = stringResource(R.string.home_project_meta, project.canvasWidth, project.canvasHeight, project.fps),
                    color = TextDimmed,
                    fontSize = 12.sp,
                    maxLines = 1
                )
                Text(
                    text = stringResource(R.string.home_active_scene, project.activeSceneName),
                    color = AccentPink.copy(alpha = 0.88f),
                    fontSize = 11.sp,
                    modifier = Modifier.testTag(UiTestTags.homeProjectActiveScene(project.id)),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.home_updated_label, date),
                    color = TextDimmed,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .testTag(UiTestTags.homeProjectMenuButton(project.id))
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
                        modifier = Modifier.testTag(UiTestTags.homeProjectEditAction(project.id)),
                        text = { Text(stringResource(R.string.home_edit_project)) },
                        onClick = {
                            showMenu = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        modifier = Modifier.testTag("homeProjectExportAction_${project.id}"),
                        text = { Text(stringResource(R.string.home_export_button)) },
                        onClick = {
                            showMenu = false
                            onExport()
                        }
                    )
                    DropdownMenuItem(
                        modifier = Modifier.testTag(UiTestTags.homeProjectDeleteAction(project.id)),
                        text = { Text(stringResource(R.string.home_delete_confirm)) },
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
            Text(
                text = if (project.sceneCount == 1) "1 escena" else "${project.sceneCount} escenas",
                color = TextPrimary.copy(alpha = 0.82f),
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun ActionChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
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
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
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
