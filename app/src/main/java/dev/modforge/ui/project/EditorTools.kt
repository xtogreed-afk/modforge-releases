package dev.modforge.ui.project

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
        Icon(Icons.AutoMirrored.Rounded.Undo, "Отменить")
    }
    IconButton(onClick = { doc.redo() }, enabled = doc.canRedo) {
        Icon(Icons.AutoMirrored.Rounded.Redo, "Повторить")
    }
    IconButton(onClick = { haptic.performHapticFeedback(HapticFeedbackType.Confirm); onSave() }, enabled = doc.dirty) {
        Icon(Icons.Rounded.Save, "Сохранить")
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorToolbar(doc: DocState, onSave: () -> Unit, onFind: () -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(expanded = true, modifier = modifier) {
        HistoryButtons(doc, onSave)
        IconButton(onClick = onFind) { Icon(Icons.Rounded.Search, "Найти и заменить в файле") }
    }
}
