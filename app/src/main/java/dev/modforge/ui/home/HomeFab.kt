package dev.modforge.ui.home

import dev.modforge.ui.components.tourTarget
import dev.modforge.tr
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeFab(onNew: () -> Unit, onImport: () -> Unit, onTemplates: () -> Unit, modifier: Modifier = Modifier, buttonModifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    BackHandler(expanded) { expanded = false }
    val haptic = LocalHapticFeedback.current
    FloatingActionButtonMenu(
        expanded = expanded,
        modifier = modifier,
        button = {
            ToggleFloatingActionButton(checked = expanded, modifier = buttonModifier, onCheckedChange = {
                haptic.performHapticFeedback(if (it) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                expanded = it
            }) {
                val icon by remember {
                    derivedStateOf { if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add }
                }
                Icon(
                    painter = rememberVectorPainter(icon),
                    contentDescription = if (expanded) tr("Закрыть меню", "Close menu") else tr("Добавить", "Add"),
                    modifier = Modifier.animateIcon({ checkedProgress }),
                )
            }
        },
    ) {
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; onNew() },
            modifier = Modifier.tourTarget("new_project"),
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text(tr("Новый проект", "New project")) },
        )
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; onImport() },
            icon = { Icon(Icons.Rounded.Download, null) },
            text = { Text(tr("Импорт из .zip", "Import from .zip")) },
        )
        FloatingActionButtonMenuItem(
            onClick = { expanded = false; onTemplates() },
            icon = { Icon(Icons.Rounded.Star, null) },
            text = { Text(tr("Из шаблона", "From template")) },
        )
    }
}
