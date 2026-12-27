package dev.modforge.ui.project

import dev.modforge.tr
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.editor.FileOps
import dev.modforge.editor.TreeSelection
import java.io.File

private class Entry(val rel: String, val name: String, val isDir: Boolean, val info: String)

private fun size(bytes: Long): String = when {
    bytes < 1024 -> tr("$bytes Б", "$bytes B")
    bytes < 1024 * 1024 -> tr("${bytes / 1024} КБ", "${bytes / 1024} KB")
    else -> tr("%.1f МБ", "%.1f MB").format(bytes / 1048576.0)
}

private fun entries(root: File, dir: String, hidden: Set<String>): List<Entry> =
    File(root, dir).listFiles().orEmpty()
        .filter { it.name !in hidden }
        .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        .map { f ->
            val rel = if (dir.isEmpty()) f.name else "$dir/${f.name}"
            val info = if (f.isDirectory) tr("Элементов: ${f.list().orEmpty().count { it !in hidden }}", "Items: ${f.list().orEmpty().count { it !in hidden }}") else size(f.length())
            Entry(rel, f.name, f.isDirectory, info)
        }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileManagerScreen(
    root: File,
    dir: String,
    refreshKey: Int,
    hidden: Set<String>,
    title: String,
    tree: TreeActions,
    selection: TreeSelection,
    selectionActions: SelectionActions,
    snackbar: SnackbarHostState,
    onDir: (String) -> Unit,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
) {
    var menuRel by remember { mutableStateOf<String?>(null) }
    val list = remember(dir, refreshKey) { entries(root, dir, hidden) }

    LaunchedEffect(dir, refreshKey) {
        var d = dir
        while (d.isNotEmpty() && !File(root, d).isDirectory) d = FileOps.parentOf(d)
        if (d != dir) onDir(d)
    }

    fun up() = if (dir.isEmpty()) onClose() else onDir(FileOps.parentOf(dir))
    BackHandler { if (selection.active) selection.clear() else up() }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.fillMaxSize()) {
                if (selection.active) {
                    TreeSelectionBar(
                        selection.count,
                        SelectionActions(
                            onClose = selectionActions.onClose,
                            onSelectAll = { selection.selectAll(list.map { it.rel }.filterNot(FileOps::isService)) },
                            onCut = selectionActions.onCut,
                            onCopy = selectionActions.onCopy,
                            onDuplicate = selectionActions.onDuplicate,
                            onDelete = selectionActions.onDelete,
                            onMoveTo = selectionActions.onMoveTo,
                            onCopyTo = selectionActions.onCopyTo,
                            onExport = selectionActions.onExport,
                            onExportAll = selectionActions.onExportAll,
                        ),
                    )
                } else {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = ::up) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, if (dir.isEmpty()) tr("Закрыть", "Close") else tr("На папку выше", "Up one folder"))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(tr("Файлы", "Files"), style = MaterialTheme.typography.titleMediumEmphasized)
                            Text(
                                if (dir.isEmpty()) title else "$title/$dir",
                                style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            )
                        }
                        TextButton(onClick = onClose) { Text(tr("Закрыть", "Close")) }
                    }
                    if (dir.isNotEmpty() && FileOps.isService(dir)) Text(
                        tr("Служебная папка: только просмотр", "System folder: read-only"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
                        IconButton(onClick = { tree.onNew(dir, false) }) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, tr("Новый файл", "New file")) }
                        IconButton(onClick = { tree.onNew(dir, true) }) { Icon(Icons.Rounded.CreateNewFolder, tr("Новая папка", "New folder")) }
                        if (tree.clipSummary() != null) {
                            IconButton(onClick = { tree.onPaste(dir) }) { Icon(Icons.Rounded.ContentPaste, tr("Вставить", "Paste")) }
                        }
                        TextButton(onClick = { tree.onImport(dir) }) {
                            Icon(Icons.Rounded.FileDownload, null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Импорт", "Import"))
                        }
                        TextButton(onClick = { if (dir.isEmpty()) selectionActions.onExportAll() else tree.onExport(dir) }) {
                            Icon(Icons.Rounded.FileUpload, null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Экспорт в папку", "Export to folder"))
                        }
                    }
                }
                HorizontalDivider()
                val motion = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = dir,
                    modifier = Modifier.fillMaxSize(),
                    transitionSpec = {
                        val side = if (targetState.length > initialState.length) 1 else -1
                        (slideInHorizontally(motion.defaultSpatialSpec()) { side * it / 4 } + fadeIn(motion.defaultEffectsSpec())) togetherWith
                            (slideOutHorizontally(motion.defaultSpatialSpec()) { -side * it / 4 } + fadeOut(motion.fastEffectsSpec()))
                    },
                    label = "dir",
                ) { shownDir ->
                    val list = remember(shownDir, refreshKey) { entries(root, shownDir, hidden) }
                    if (list.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(tr("Папка пуста", "Folder is empty"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else LazyColumn(Modifier.fillMaxSize()) {
                        items(list, key = { it.rel }) { e ->
                            val selecting = selection.active
                            val covered = selecting && selection.covered(e.rel)
                            val checked = covered || e.rel in selection.paths
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
                                    .combinedClickable(
                                        onClick = {
                                            if (selecting) selection.toggle(e.rel)
                                            else if (e.isDir) onDir(e.rel) else onOpen(e.rel)
                                        },
                                        onLongClick = { if (selecting) selection.toggle(e.rel) else menuRel = e.rel },
                                    )
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (selecting && !FileOps.isService(e.rel)) {
                                    Icon(
                                        if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                        if (checked) tr("Выбрано", "Selected") else tr("Не выбрано", "Not selected"),
                                        Modifier.size(20.dp),
                                        tint = if (checked && !covered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    )
                                    Spacer(Modifier.width(12.dp))
                                }
                                if (e.isDir) FolderIcon(
                                    e.rel,
                                    (if (selecting) Modifier.combinedClickable(onClick = { onDir(e.rel) }) else Modifier).size(28.dp),
                                    description = if (selecting) tr("Открыть папку", "Open folder") else null,
                                ) else Icon(
                                    Icons.Rounded.Description, null, Modifier.size(28.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(e.info, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (menuRel == e.rel) TreeMenu(e.rel, e.isDir, tree) { menuRel = null }
                            }
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}
