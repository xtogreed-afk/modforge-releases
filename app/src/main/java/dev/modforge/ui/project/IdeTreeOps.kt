package dev.modforge.ui.project

import androidx.lifecycle.viewModelScope
import dev.modforge.tr
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun IdeViewModel.treeToast(msg: String) { viewModelScope.launch { snackbar.showSnackbar(msg) } }

internal fun IdeViewModel.treeChanged(moves: List<dev.modforge.editor.Moved> = emptyList(), deleted: List<String> = emptyList()) {
    fun gone(p: String) = deleted.any { d -> p == d || p.startsWith("$d/") }
    fun moved(p: String): String = moves.firstNotNullOfOrNull { it.remap(p) } ?: p
    val changed = docs.keys.filter { gone(it) || moved(it) != it }.map { it to docs.remove(it)!! }
    changed.filterNot { (rel, _) -> gone(rel) }.forEach { (rel, d) ->
        val to = moved(rel)
        docs[to] = d.movedTo(to, File(root, to))
    }
    val at = tabs.indexOf(active)
    val next = active?.takeUnless { gone(it) }
        ?: tabs.take(at.coerceAtLeast(0)).lastOrNull { !gone(it) }
        ?: tabs.firstOrNull { !gone(it) }
    tabs = tabs.filterNot { gone(it) }.map { moved(it) }.distinct()
    active = next?.let { moved(it) }
    pendingJump = pendingJump?.takeUnless { gone(it.first) }?.let { Triple(moved(it.first), it.second, it.third) }
    expanded = expanded.filterNot { gone(it) }.map { moved(it) }
    clip.remap(moves)
    clip.forget(deleted)
    refresh++
    indexVersion++
}

internal fun <T> IdeViewModel.treeRun(op: () -> T, failed: () -> Unit = {}, done: (T) -> Unit) {
    if (!saveAll()) return
    viewModelScope.launch {
        val r = try {
            withContext(Dispatchers.IO) { op() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed()
            snackbar.showSnackbar((e as? dev.modforge.editor.FileOpException)?.message ?: tr("Не получилось: ${e.message ?: e.javaClass.simpleName}", "Something went wrong: ${e.message ?: e.javaClass.simpleName}"))
            return@launch
        }
        done(r)
    }
}

internal fun IdeViewModel.treeNew(dir: String, name: String) {
    val path = if (dir.isEmpty()) name else "$dir/$name"
    treeRun({ dev.modforge.editor.FileOps.create(root, path, isDir = true) }) { created ->
        expanded = (expanded + parentDirs(created) + created).distinct()
        refresh++
    }
}

internal fun IdeViewModel.treeRename(rel: String, newName: String) =
    treeRun({ dev.modforge.editor.FileOps.rename(root, rel, newName) }) { m -> treeChanged(listOf(m)) }

internal fun IdeViewModel.treeDuplicate(rel: String) =
    treeRun({ dev.modforge.editor.FileOps.duplicate(root, rel) }) { m ->
        refresh++
        indexVersion++
        treeToast(tr("Создана копия: ${m.to.substringAfterLast('/')}", "Copy created: ${m.to.substringAfterLast('/')}"))
    }

internal fun IdeViewModel.treePaste(dir: String) =
    treeRun({ clip.paste(root, dir) }) { p ->
        if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
        if (p.cut) treeChanged(p.moves) else { refresh++; indexVersion++ }
        treeToast(
            when {
                p.moves.isEmpty() -> tr("Файлы уже в этой папке", "Files are already in this folder")
                p.cut -> tr("Перенесено: ${p.moves.size}", "Moved: ${p.moves.size}")
                else -> tr("Скопировано: ${p.moves.size}", "Copied: ${p.moves.size}")
            },
        )
    }

internal fun IdeViewModel.selectionToClipboard(mode: dev.modforge.editor.TreeClipboard.Mode) {
    clip.put(mode, selection.paths.toList())
    selection.clear()
    treeToast(clip.summary.orEmpty())
}

internal fun IdeViewModel.treeDelete(rels: List<String>) {
    selection.clear()
    treeRun(
        { dev.modforge.editor.Trash.of(app.filesDir, modId).put(root, rels) },
        failed = { treeChanged(deleted = rels.filterNot { File(root, it).exists() }) },
    ) { gone ->
        treeChanged(deleted = gone)
        treeToast(tr("В корзину: ${gone.size}", "Moved to Trash: ${gone.size}"))
    }
}

internal fun IdeViewModel.treeTransfer(ask: FolderAsk, dir: String) {
    selection.clear()
    treeRun(
        {
            if (ask.move) dev.modforge.editor.FileOps.move(root, ask.rels, dir)
            else dev.modforge.editor.FileOps.copy(root, ask.rels, dir)
        },
        failed = { treeChanged(deleted = ask.rels.filterNot { File(root, it).exists() }) },
    ) { done ->
        if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
        if (ask.move) treeChanged(done) else { refresh++; indexVersion++ }
        treeToast((if (ask.move) tr("Перенесено: ", "Moved: ") else tr("Скопировано: ", "Copied: ")) + done.size)
    }
}

internal fun IdeViewModel.treeDuplicateMany() {
    val rels = selection.paths.toList()
    selection.clear()
    treeRun(
        { rels.map { dev.modforge.editor.FileOps.duplicate(root, it) } },
        failed = { refresh++; indexVersion++ },
    ) { copies ->
        refresh++
        indexVersion++
        treeToast(tr("Создано копий: ${copies.size}", "Copies created: ${copies.size}"))
    }
}

internal fun IdeViewModel.treeCopyPath(text: String) {
    val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    cm.setPrimaryClip(android.content.ClipData.newPlainText("path", text))
    treeToast(tr("Скопировано: $text", "Copied: $text"))
}
