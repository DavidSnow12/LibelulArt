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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.ui.theme.AccentPink
import com.animation.libelulart.ui.theme.DarkSurface
import com.animation.libelulart.ui.theme.DarkSurfaceVariant
import com.animation.libelulart.ui.theme.DividerColor
import com.animation.libelulart.ui.theme.TextDimmed
import com.animation.libelulart.ui.theme.TextPrimary
import com.animation.libelulart.viewmodel.AnimationViewModel

@Composable
fun ScenesDialog(
    viewModel: AnimationViewModel,
    onDismiss: () -> Unit
) {
    val sceneUiVersion = viewModel.timelineVersion
    val scenes = viewModel.getScenes()
    val currentSceneId = viewModel.currentSceneId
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escenas") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(UiTestTags.SCENE_DIALOG_ROOT)
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SceneActionChip(
                        text = "Nueva",
                        testTag = UiTestTags.SCENE_DIALOG_CREATE,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            viewModel.createScene()
                            val newScene = viewModel.getCurrentScene()
                            selectedSceneId = newScene?.id
                            draftName = newScene?.name ?: draftName
                        }
                    )
                    SceneActionChip(
                        text = "Duplicar",
                        testTag = UiTestTags.SCENE_DIALOG_DUPLICATE,
                        modifier = Modifier.weight(1f),
                        enabled = selectedSceneId != null,
                        onClick = {
                            viewModel.duplicateScene(selectedSceneId)
                            val duplicated = viewModel.getCurrentScene()
                            selectedSceneId = duplicated?.id
                            draftName = duplicated?.name ?: draftName
                        }
                    )
                    SceneActionChip(
                        text = "Borrar",
                        testTag = UiTestTags.SCENE_DIALOG_DELETE,
                        modifier = Modifier.weight(1f),
                        enabled = scenes.size > 1 && selectedSceneId != null,
                        danger = true,
                        onClick = {
                            if (viewModel.deleteScene(selectedSceneId)) {
                                val active = viewModel.getCurrentScene()
                                selectedSceneId = active?.id
                                draftName = active?.name ?: draftName
                            }
                        }
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    scenes.forEachIndexed { index, scene ->
                        val isSelected = scene.id == selectedSceneId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(UiTestTags.sceneDialogItem(scene.id))
                                .background(
                                    if (isSelected) AccentPink.copy(alpha = 0.16f) else DarkSurfaceVariant.copy(alpha = 0.48f),
                                    RoundedCornerShape(12.dp)
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) AccentPink else DividerColor.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable {
                                    selectedSceneId = scene.id
                                    draftName = scene.name
                                    viewModel.selectScene(scene.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = scene.name,
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                )
                                Text(
                                    text = "Escena ${index + 1} · ${scene.blocks.size} bloques",
                                    color = TextDimmed,
                                    fontSize = 11.sp
                                )
                            }
                            if (scene.id == currentSceneId) {
                                Box(
                                    modifier = Modifier
                                        .testTag(UiTestTags.sceneDialogActiveBadge(scene.id))
                                        .background(AccentPink.copy(alpha = 0.2f), RoundedCornerShape(999.dp))
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "Activa",
                                        color = AccentPink,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(UiTestTags.SCENE_DIALOG_NAME_INPUT),
                    singleLine = true,
                    label = { Text("Nombre de la escena") }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    selectedSceneId?.let { viewModel.renameScene(it, draftName) }
                },
                modifier = Modifier.testTag(UiTestTags.SCENE_DIALOG_CONFIRM)
            ) {
                Text("Guardar nombre")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(UiTestTags.SCENE_DIALOG_CLOSE)
            ) {
                Text("Cerrar")
            }
        },
        containerColor = DarkSurface,
        titleContentColor = TextPrimary,
        textContentColor = TextPrimary
    )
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
        danger -> Color(0x33FF8A80)
        else -> AccentPink.copy(alpha = 0.14f)
    }
    val border = when {
        !enabled -> DividerColor.copy(alpha = 0.25f)
        danger -> Color(0x66FF8A80)
        else -> AccentPink.copy(alpha = 0.7f)
    }
    val textColor = when {
        !enabled -> TextDimmed
        danger -> Color(0xFFFF8A80)
        else -> AccentPink
    }

    Box(
        modifier = modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .background(background, RoundedCornerShape(10.dp))
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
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
