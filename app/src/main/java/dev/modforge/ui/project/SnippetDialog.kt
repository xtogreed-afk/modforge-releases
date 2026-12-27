package dev.modforge.ui.project

import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.Snippet
import dev.modforge.generator.SnippetCtx
import dev.modforge.generator.SnippetLibrary

private val ALL = tr("Все", "All")

private fun preview(s: Snippet, ctx: SnippetCtx): String =
    SnippetLibrary.fill(s.body, ctx)
        .replace("{{cursor}}", "")
        .replace("{{selection}}", "…")
        .lines().take(3).joinToString("\n")

@Composable
fun SnippetDialog(
    snippets: List<Snippet>,
    ctx: SnippetCtx,
    selection: String,
    onInsert: (Snippet) -> Unit,
    onSaveUser: (String, String) -> String?,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ALL) }
    var creating by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newBody by remember { mutableStateOf(selection) }
    var error by remember { mutableStateOf<String?>(null) }

    val q = query.trim()
    val shown = snippets.filter { s ->
        (category == ALL || s.category == category) &&
            (q.isEmpty() || s.title.contains(q, ignoreCase = true) || s.body.contains(q, ignoreCase = true))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Сниппеты", "Snippets"), onDismiss) { insets ->
            Column(Modifier.fillMaxSize().padding(insets).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {

                if (creating) {
                    OutlinedTextField(
                        value = newTitle, onValueChange = { newTitle = it; error = null },
                        label = { Text(tr("Название", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = newBody, onValueChange = { newBody = it; error = null },
                        label = { Text(tr("Текст", "Text")) },
                        supportingText = { Text(tr("{{cursor}} — где поставить курсор, {{mod_id}} и {{package}} подставятся сами, import-строки сверху подключатся", "{{cursor}} sets the cursor position, {{mod_id}} and {{package}} are filled in, import lines at the top are added")) },
                        textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp),
                        minLines = 4,
                        maxLines = 10,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { creating = false; error = null }) { Text(tr("Назад", "Back")) }
                        TextButton(onClick = {
                            val e = onSaveUser(newTitle, newBody)
                            if (e == null) { creating = false; newTitle = ""; newBody = ""; category = SnippetLibrary.CAT_USER } else error = e
                        }) { Text(tr("Сохранить", "Save")) }
                    }
                } else {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        label = { Text(tr("Поиск", "Search")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf(ALL) + SnippetLibrary.CATEGORIES).forEach { c ->
                            FilterChip(selected = c == category, onClick = { category = c }, label = { Text(c) })
                        }
                    }
                    if (selection.isNotBlank()) {
                        Text(tr("Выделено символов: ${selection.length}. Встроенный сниппет «Обернуть…» использует это выделение.", "Characters selected: ${selection.length}. The built-in “Wrap…” snippet uses this selection."), style = MaterialTheme.typography.bodySmall)
                    }

                    if (shown.isEmpty()) {
                        Text(
                            if (category == SnippetLibrary.CAT_USER && q.isEmpty()) tr("Своих сниппетов пока нет", "No custom snippets yet") else tr("Ничего не найдено", "Nothing found"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(shown, key = { it.id }) { s ->
                            Column(
                                Modifier.fillMaxWidth()
                                    .clip(MaterialTheme.shapes.small)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .clickable { onInsert(s) }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(s.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    if (category == ALL) Text(s.category, style = MaterialTheme.typography.labelSmall)
                                }
                                Text(
                                    preview(s, ctx),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    maxLines = 3,
                                )
                                if (s.note.isNotEmpty()) {
                                    Text(SnippetLibrary.fill(s.note, ctx), style = MaterialTheme.typography.bodySmall)
                                }
                                if (s.user) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { onDelete(s.id) }) { Text(tr("Удалить", "Delete")) }
                                    }
                                }
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { newBody = selection; creating = true }) {
                            Text(if (selection.isNotBlank()) tr("Сохранить выделенное…", "Save selection…") else tr("Новый сниппет…", "New snippet…"))
                        }
                        TextButton(onClick = onDismiss) { Text(tr("Закрыть", "Close")) }
                    }
                }
            }
        }
    }
}
