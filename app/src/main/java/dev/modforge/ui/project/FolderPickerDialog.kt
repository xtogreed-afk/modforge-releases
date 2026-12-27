package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.editor.FileOps
import java.io.File

class FolderAsk(val rels: List<String>, val move: Boolean)

private class Folder(val rel: String, val name: String, val depth: Int, val hasDirs: Boolean)

private fun folders(root: File, expanded: Set<String>, hidden: Set<String>): List<Folder> {
    fun subDirs(dir: File) = dir.listFiles().orEmpty()
        .filter { it.isDirectory && it.name !in hidden }
        .sortedBy { it.name.lowercase() }

    val out = arrayListOf(Folder("", tr("Корень проекта", "Project root"), 0, false))
    fun walk(dir: File, rel: String, depth: Int) {
        for (d in subDirs(dir)) {
            val r = if (rel.isEmpty()) d.name else "$rel/${d.name}"
            out += Folder(r, d.name, depth, subDirs(d).isNotEmpty())
            if (r in expanded) walk(d, r, depth + 1)
        }
    }
    walk(root, "", 1)
    return out
}

private fun chain(dir: String): List<String> =
    if (dir.isEmpty()) emptyList() else dir.split('/').let { p -> p.indices.map { p.take(it + 1).joinToString("/") } }

@Composable
fun FolderPickerDialog(root: File, ask: FolderAsk, hidden: Set<String>, onDismiss: () -> Unit, onOk: (dir: String) -> Unit) {
    val start = remember(ask) { FileOps.parentOf(ask.rels.first()) }
    var picked by remember(ask) { mutableStateOf(start) }
    var expanded by remember(ask) { mutableStateOf(chain(start).toSet() + chain("src/main")) }
    val list = remember(expanded) { folders(root, expanded, hidden) }
    val error = remember(ask, picked) { FileOps.checkTarget(root, ask.rels, picked, ask.move) }
    val state = rememberLazyListState((list.indexOfFirst { it.rel == start } - 2).coerceAtLeast(0))
    val what = if (ask.rels.size == 1) "«${ask.rels[0].substringAfterLast('/')}»" else tr("выбранное (${ask.rels.size})", "selected (${ask.rels.size})")
    val verb = if (ask.move) tr("Переместить", "Move") else tr("Копировать", "Copy")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("$verb $what в…", "$verb $what to…")) },
        text = {
            Column {
                LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 320.dp), state = state) {
                    items(list, key = { it.rel }) { f ->
                        Row(
                            Modifier
                                .animateItem(
                                    fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                    fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                    placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                                )
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(if (f.rel == picked) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable {
                                    picked = f.rel
                                    if (f.hasDirs) expanded = expanded + f.rel
                                }
                                .padding(start = (f.depth * 12).dp, top = 4.dp, bottom = 4.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (f.hasDirs) {
                                val open = f.rel in expanded
                                FolderChevron(
                                    open,
                                    description = if (open) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"),
                                    modifier = Modifier.clip(MaterialTheme.shapes.small)
                                        .clickable { expanded = if (open) expanded - f.rel else expanded + f.rel }
                                        .size(28.dp),
                                )
                            } else Spacer(Modifier.size(28.dp))
                            FolderIcon(f.rel, Modifier.size(20.dp), open = f.hasDirs && f.rel in expanded)
                            Spacer(Modifier.width(8.dp))
                            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Text(
                    error ?: if (picked.isEmpty()) tr("В корень проекта", "To project root") else picked,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onOk(picked) }, enabled = error == null) { Text(verb) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}
