package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import dev.modforge.editor.FileOps
import java.io.File

class NameAsk(val rel: String?, val dir: String)

@Composable
fun NameDialog(
    title: String,
    label: String,
    initial: String,
    confirm: String,
    hint: String?,
    validate: (String) -> String?,
    onDismiss: () -> Unit,
    onOk: (String) -> Unit,
    selectLength: Int = initial.length,
) {
    var field by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, selectLength))) }
    var tried by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val value = field.text.trim()
    val error = if (tried || value != initial) validate(value) else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = field, onValueChange = { field = it },
                label = { Text(label) }, singleLine = true, isError = error != null,
                supportingText = { Text(error ?: hint.orEmpty()) },
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = {
            TextButton(onClick = {
                if (validate(value) != null) tried = true else onOk(value)
            }) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
fun DeleteDialog(root: File, rels: List<String>, onDismiss: () -> Unit, onOk: () -> Unit) {
    val dirs = remember(rels) { rels.filter { File(root, it).isDirectory }.toSet() }
    fun name(rel: String) = rel.substringAfterLast('/') + if (rel in dirs) "/" else ""
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (rels.size == 1) tr("Удалить «${name(rels[0])}»?", "Delete “${name(rels[0])}”?") else tr("Удалить выбранное (${rels.size})?", "Delete selected (${rels.size})?")) },
        text = {
            Column(
                Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rels.forEach { rel ->
                    Column {
                        Text(name(rel))
                        val parent = FileOps.parentOf(rel)
                        if (parent.isNotEmpty()) Text(
                            parent, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    (if (dirs.isNotEmpty()) tr("Папки удаляются вместе со всем содержимым. ", "Folders are deleted with all their contents. ") else "") +
                        tr("Вернуть можно из корзины в «Настройках».", "You can restore from Trash in Settings."),
                )
            }
        },
        confirmButton = { TextButton(onClick = onOk) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}
