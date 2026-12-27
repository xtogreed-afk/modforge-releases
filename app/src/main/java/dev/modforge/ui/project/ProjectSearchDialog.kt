package dev.modforge.ui.project

import androidx.compose.material3.ButtonDefaults
import dev.modforge.L10n
import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.editor.Hit
import dev.modforge.editor.ProjectResult
import dev.modforge.editor.ProjectSearch
import dev.modforge.editor.SearchFile
import dev.modforge.editor.SearchOptions
import dev.modforge.editor.Searcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun ProjectSearchDialog(
    root: File,
    initial: FindState,
    onBeforeSearch: () -> Unit,
    onDismiss: () -> Unit,
    onOpenHit: (hit: Hit, query: String, options: SearchOptions, replacement: String) -> Unit,
    onReplace: (files: List<SearchFile>, re: Regex, replacement: String, regexMode: Boolean) -> Unit,
) {
    var query by remember { mutableStateOf(initial.query) }
    var replacement by remember { mutableStateOf(initial.replacement) }
    var showReplace by remember { mutableStateOf(initial.showReplace) }
    var caseS by remember { mutableStateOf(initial.caseSensitive) }
    var word by remember { mutableStateOf(initial.wholeWord) }
    var regex by remember { mutableStateOf(initial.regex) }
    var mask by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ProjectResult?>(null) }
    var searching by remember { mutableStateOf(false) }
    var excluded by remember { mutableStateOf(setOf<String>()) }
    var confirm by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    val opts = SearchOptions(caseS, word, regex)
    val compiled = remember(query, caseS, word, regex) { Searcher.compile(query, SearchOptions(caseS, word, regex)) }

    LaunchedEffect(Unit) {
        onBeforeSearch()
        runCatching { focus.requestFocus() }
    }

    LaunchedEffect(compiled, mask) {
        val re = compiled.regex
        if (re == null) {
            result = null
            searching = false
            return@LaunchedEffect
        }
        delay(250)
        searching = true
        val r = withContext(Dispatchers.IO) {
            val pass = ProjectSearch.mask(mask)
            val files = editableFiles(root).filter { pass(it.rel) }
            ProjectSearch.search(files, re, cancelled = { !isActive })
        }
        result = r
        searching = false
    }

    val res = result
    val included = res?.files?.filter { it.rel !in excluded }.orEmpty()
    val includedCount = included.sumOf { it.count }
    val canReplace = showReplace && compiled.regex != null && res != null && res.error == null && includedCount > 0

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(0.94f).padding(12.dp),
        ) {
            Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Поиск по проекту", "Search in project"), style = MaterialTheme.typography.titleLargeEmphasized, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, tr("Закрыть", "Close")) }
                }
                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CompactField(
                        value = query, onValueChange = { query = it }, hint = tr("Найти", "Find"),
                        modifier = Modifier.fillMaxWidth(), isError = compiled.error != null,
                        focus = focus, imeAction = ImeAction.Search,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(selected = caseS, onClick = { caseS = !caseS }, label = { Text("Aa") })
                        FilterChip(selected = word, onClick = { word = !word }, label = { Text(tr("Слово", "Word")) })
                        FilterChip(selected = regex, onClick = { regex = !regex }, label = { Text(".*") })
                        FilterChip(selected = showReplace, onClick = { showReplace = !showReplace }, label = { Text(tr("Замена", "Replace")) })
                    }
                    CompactField(
                        value = mask, onValueChange = { mask = it }, hint = tr("Файлы: *.java, *.json, !*Test.java", "Files: *.java, *.json, !*Test.java"),
                        modifier = Modifier.fillMaxWidth(), imeAction = ImeAction.Done,
                    )
                    if (showReplace) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactField(
                                value = replacement, onValueChange = { replacement = it }, hint = tr("Заменить на", "Replace with"),
                                modifier = Modifier.weight(1f), imeAction = ImeAction.Done,
                            )
                            Button(shapes = ButtonDefaults.shapes(), onClick = { confirm = true }, enabled = canReplace) { Text(tr("Заменить ($includedCount)", "Replace ($includedCount)")) }
                        }
                    }
                }

                val status: String? = when {
                    compiled.error != null -> compiled.error
                    query.isEmpty() -> tr("Введите текст для поиска", "Enter text to search")
                    res == null -> null
                    res.error != null -> res.error
                    res.total == 0 -> tr("Ничего не найдено", "Nothing found")
                    else -> tr("Найдено: ${res.total} в ${res.files.size} ", "Found: ${res.total} in ${res.files.size} ") + filesWord(res.files.size) +
                        (if (res.shown < res.total) tr(" · показаны первые ${res.shown}", " · showing first ${res.shown}") else "") +
                        (if (res.skipped > 0) tr(" · не прочитано: ${res.skipped}", " · unread: ${res.skipped}") else "")
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (searching) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        status ?: if (searching) tr("Поиск…", "Searching…") else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (compiled.error != null || res?.error != null) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider()

                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    res?.files?.forEach { fh ->
                        item(key = "h:${fh.rel}") {
                            Row(
                                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (showReplace) {
                                    Checkbox(
                                        checked = fh.rel !in excluded,
                                        onCheckedChange = { on -> excluded = if (on) excluded - fh.rel else excluded + fh.rel },
                                    )
                                } else {
                                    Spacer(Modifier.width(8.dp))
                                }
                                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                    Text(
                                        fh.rel.substringAfterLast('/'), fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    val dir = fh.rel.substringBeforeLast('/', "")
                                    if (dir.isNotEmpty()) {
                                        Text(
                                            dir, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                            overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                Text(
                                    "${fh.count}${if (fh.capped) "+" else ""}",
                                    style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp),
                                )
                            }
                        }
                        items(fh.hits, key = { "${it.rel}:${it.start}" }) { h ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { onOpenHit(h, query, opts, replacement) }
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    h.line.toString(), fontFamily = FontFamily.Monospace, fontSize = 12.sp,
                                    textAlign = TextAlign.End, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(40.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    buildAnnotatedString {
                                        append(h.preview)
                                        addStyle(SpanStyle(background = MarkBg, fontWeight = FontWeight.Bold), h.previewStart, h.previewEnd)
                                    },
                                    fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        if (fh.hits.size < fh.count) {
                            item(key = "m:${fh.rel}") {
                                Text(
                                    if (fh.hits.isEmpty()) tr("Совпадения в этом файле не показаны: достигнут предел списка", "Matches in this file are hidden: list limit reached")
                                    else tr("…и ещё ${fh.count - fh.hits.size}", "…and ${fh.count - fh.hits.size} more"),
                                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 60.dp, top = 2.dp, bottom = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(tr("Заменить во всём проекте?", "Replace in the whole project?")) },
            text = {
                Text(
                    tr("«$query» → «$replacement»\n$includedCount ${occWord(includedCount)} в ${included.size} ${filesWord(included.size)}. ", "“$query” → “$replacement”\n$includedCount ${occWord(includedCount)} in ${included.size} ${filesWord(included.size)}. ") +
                        tr("Файлы изменятся сразу. Сразу после замены её можно отменить.", "Files change immediately. You can undo right after replacing."),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = false
                    val re = compiled.regex
                    if (re != null) {
                        onReplace(included.map { SearchFile(it.rel, File(root, it.rel)) }, re, replacement, regex)
                    }
                }) { Text(tr("Заменить", "Replace")) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

private fun filesWord(n: Int): String = plural(n, tr("файле", "file"), tr("файлах", "files"), tr("файлах", "files"))

private fun occWord(n: Int): String = plural(n, tr("вхождение", "match"), tr("вхождения", "matches"), tr("вхождений", "matches"))

private fun plural(n: Int, one: String, few: String, many: String): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        L10n.en -> if (n == 1) one else many
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && m100 !in 12..14 -> few
        else -> many
    }
}
