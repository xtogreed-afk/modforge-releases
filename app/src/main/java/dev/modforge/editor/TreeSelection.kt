package dev.modforge.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class TreeSelection {
    var paths by mutableStateOf<Set<String>>(emptySet())
        private set

    val active: Boolean get() = paths.isNotEmpty()
    val count: Int get() = paths.size

    fun covered(rel: String): Boolean = paths.any { rel.startsWith("$it/") }

    fun toggle(rel: String) {
        if (covered(rel) || FileOps.isService(rel)) return
        paths = if (rel in paths) paths - rel
        else paths.filterNot { it.startsWith("$rel/") }.toSet() + rel
    }

    fun selectAll(rels: List<String>) {
        paths = rels.toSet()
    }

    fun clear() {
        paths = emptySet()
    }

    fun retain(exists: (String) -> Boolean) {
        val left = paths.filter(exists).toSet()
        if (left.size != paths.size) paths = left
    }
}
