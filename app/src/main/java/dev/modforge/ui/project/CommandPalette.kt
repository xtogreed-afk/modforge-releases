package dev.modforge.ui.project

import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.editor.CommandSearch
import dev.modforge.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal class PaletteAction(val title: String, val keywords: String, val run: () -> Unit)

private class PaletteRow(val title: String, val detail: String, val file: Boolean, val run: () -> Unit)

@Composable
internal fun CommandPalette(
    root: File,
    opened: List<String>,
    actions: List<PaletteAction>,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val files by produceState(emptyList<String>(), root) {
        value = withContext(Dispatchers.IO) { runCatching { allFiles(root).map { it.rel } }.getOrDefault(emptyList()) }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }

    fun fileRow(rel: String) = PaletteRow(rel.substringAfterLast('/'), rel, true) { onOpen(rel) }
    fun actionRow(a: PaletteAction) = PaletteRow(a.title, a.keywords, false, a.run)

    val rows = if (query.isBlank()) {
        opened.map { fileRow(it) } + actions.map { actionRow(it) }
    } else {
        val all = actions.map { actionRow(it) } + files.map { fileRow(it) }
        CommandSearch.rank(query, all, { it.title }, { it.detail })
    }

    fun pick(row: PaletteRow) {
        onClose()
        row.run()
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Поиск и команды", "Search and commands"), onClose) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true, shape = CircleShape,
                    placeholder = { Text(tr("Файл или команда", "File or command")) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { rows.firstOrNull()?.let(::pick) }),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.l).focusRequester(focus),
                )
                if (rows.isEmpty()) {
                    Text(tr("Ничего не найдено", "Nothing found"), Modifier.padding(Spacing.xl), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(rows) { row ->
                        Row(
                            Modifier.fillMaxWidth().clickable { pick(row) }.padding(horizontal = Spacing.xl, vertical = Spacing.m),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                if (row.file) Icons.Rounded.Description else Icons.Rounded.Bolt, null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.width(Spacing.l))
                            Column(Modifier.weight(1f)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium)
                                if (row.file) Text(
                                    row.detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
