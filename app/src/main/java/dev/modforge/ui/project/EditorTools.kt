package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

@Composable
internal fun HistoryButtons(doc: DocState, onSave: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    IconButton(onClick = { doc.undo() }, enabled = doc.canUndo) {
        Icon(Icons.AutoMirrored.Rounded.Undo, tr("Отменить", "Undo"))
    }
    IconButton(onClick = { doc.redo() }, enabled = doc.canRedo) {
        Icon(Icons.AutoMirrored.Rounded.Redo, tr("Повторить", "Redo"))
    }
    IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.Confirm); onSave() }, enabled = doc.dirty) {
        Icon(Icons.Rounded.Save, tr("Сохранить", "Save"))
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorToolbar(doc: DocState, onSave: () -> Unit, onFind: () -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
        HistoryButtons(doc, onSave)
        IconButton(onClick = onFind) { Icon(Icons.Rounded.Search, tr("Найти и заменить в файле", "Find and replace in file")) }
    }
}
