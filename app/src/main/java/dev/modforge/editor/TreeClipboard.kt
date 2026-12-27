package dev.modforge.editor

import dev.modforge.L10n
import dev.modforge.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

class Pasted(val moves: List<Moved>, val cut: Boolean)

class TreeClipboard {
    enum class Mode { COPY, CUT }

    var mode by mutableStateOf<Mode?>(null)
        private set

    var paths by mutableStateOf<List<String>>(emptyList())
        private set

    val isEmpty: Boolean get() = mode == null || paths.isEmpty()

    val summary: String?
        get() {
            if (isEmpty) return null
            val n = paths.size
            val word = when {
                L10n.en -> if (n == 1) "item" else "items"
                n % 10 == 1 && n % 100 != 11 -> tr("элемент", "item")
                n % 10 in 2..4 && n % 100 !in 12..14 -> tr("элемента", "items")
                else -> tr("элементов", "items")
            }
            return (if (mode == Mode.CUT) tr("Вырезано", "Cut") else tr("Скопировано", "Copied")) + ": $n $word"
        }

    fun put(mode: Mode, rels: List<String>) {
        val list = rels.map { it.trim().trim('/') }.filter { it.isNotEmpty() }.distinct()
        if (list.isEmpty()) return
        this.mode = mode
        paths = list
    }

    fun clear() {
        mode = null
        paths = emptyList()
    }

    fun targetFor(rel: String?, isDir: Boolean): String = when {
        rel == null -> ""
        isDir -> rel
        else -> FileOps.parentOf(rel)
    }

    fun paste(root: File, destDir: String): Pasted {
        val m = mode
        if (m == null || paths.isEmpty()) throw FileOpException(tr("Буфер обмена пуст", "Clipboard is empty"))
        val alive = paths.filter { File(root, it).exists() }
        if (alive.isEmpty()) {
            clear()
            throw FileOpException(tr("Скопированных файлов больше нет в проекте", "The copied files are no longer in the project"))
        }
        val cut = m == Mode.CUT
        val moves = if (cut) FileOps.move(root, alive, destDir, Conflict.FAIL)
        else FileOps.copy(root, alive, destDir, Conflict.KEEP_BOTH)
        if (cut) clear()
        return Pasted(moves, cut)
    }

    fun remap(moves: List<Moved>) {
        if (paths.isEmpty() || moves.isEmpty()) return
        paths = paths.map { p -> moves.firstNotNullOfOrNull { it.remap(p) } ?: p }
    }

    fun forget(deleted: List<String>) {
        if (paths.isEmpty() || deleted.isEmpty()) return
        paths = paths.filter { p -> deleted.none { d -> p == d || p.startsWith("$d/") } }
        if (paths.isEmpty()) mode = null
    }
}
