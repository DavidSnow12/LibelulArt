package com.animation.libelulart.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.animation.libelulart.data.AppSettings
import com.animation.libelulart.ui.UiTestTags
import com.animation.libelulart.viewmodel.AnimationViewModel

/**
 * Sprint4 U-18: global settings sheet (theme / Material You / accessibility / toolbar).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsSheet(
    viewModel: AnimationViewModel,
    onDismiss: () -> Unit
) {
    val settings = viewModel.appSettings
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag(UiTestTags.APP_SETTINGS_SHEET)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Ajustes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Tema, accesibilidad y densidad de la barra",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            Text(
                "Tema",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeModeChip("Sistema", settings.themeMode == AppSettings.ThemeMode.SYSTEM) {
                    settings.updateThemeMode(AppSettings.ThemeMode.SYSTEM)
                }
                ThemeModeChip("Oscuro", settings.themeMode == AppSettings.ThemeMode.DARK) {
                    settings.updateThemeMode(AppSettings.ThemeMode.DARK)
                }
                ThemeModeChip("Claro", settings.themeMode == AppSettings.ThemeMode.LIGHT) {
                    settings.updateThemeMode(AppSettings.ThemeMode.LIGHT)
                }
            }

            SettingsSwitchRow(
                title = "Material You",
                subtitle = "Colores dinámicos del sistema (Android 12+)",
                checked = settings.dynamicColor,
                onCheckedChange = settings::updateDynamicColor
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            Text(
                "Accesibilidad",
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            SettingsSwitchRow(
                title = "Alto contraste",
                subtitle = "Más contraste en texto y bordes",
                checked = settings.highContrast,
                onCheckedChange = settings::updateHighContrast
            )
            SettingsSwitchRow(
                title = "Texto grande",
                subtitle = "Aumenta el tamaño de tipografía de la UI",
                checked = settings.fontScaleBoost > 1.05f,
                onCheckedChange = { on ->
                    settings.updateFontScaleBoost(if (on) 1.2f else 1f)
                }
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))

            SettingsSwitchRow(
                title = "Barra compacta",
                subtitle = "Reduce la densidad de la barra superior (Sprint4 U-16)",
                checked = settings.toolbarCompact,
                onCheckedChange = settings::updateToolbarCompact
            )

            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text("Cerrar")
            }
        }
    }
}

@Composable
private fun ThemeModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(
            text = label,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
            Text(
                subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
