package dev.modforge.editor

import dev.modforge.tr
import java.io.File

class Trash(private val dir: File) {
    class Entry(val id: String, val rel: String, val deletedAt: Long, val isDir: Boolean, val size: Long)

    fun put(root: File, rels: List<String>): List<String> = FileOps.delete(root, rels) { file, rel ->
        val slot = freshSlot()
        File(slot, FROM).writeText(rel, Charsets.UTF_8)
        if (!file.renameTo(File(slot, ITEM))) {
            slot.deleteRecursively()
            throw FileOpException(tr("Не удалось перенести «${file.name}» в корзину", "Couldn't move \"${file.name}\" to Trash"))
        }
    }

    fun list(): List<Entry> = dir.listFiles().orEmpty().mapNotNull { slot ->
        val item = File(slot, ITEM)
        val from = File(slot, FROM)
        if (!item.exists() || !from.isFile) return@mapNotNull null
        Entry(
            slot.name, from.readText(Charsets.UTF_8), slot.name.substringBefore('-').toLongOrNull() ?: 0L,
            item.isDirectory, item.walkBottomUp().filter { it.isFile }.sumOf { it.length() },
        )
    }.sortedByDescending { it.id }

    fun restore(id: String, root: File): String {
        val slot = File(dir, id)
        val item = File(slot, ITEM)
        if (!item.exists()) throw FileOpException(tr("В корзине этого уже нет", "This is no longer in Trash"))
        val rel = FileOps.restore(root, File(slot, FROM).readText(Charsets.UTF_8), item)
        slot.deleteRecursively()
        return rel
    }

    fun remove(id: String) {
        File(dir, id).deleteRecursively()
    }

    fun clear() {
        dir.deleteRecursively()
    }

    private fun freshSlot(): File {
        val now = System.currentTimeMillis()
        var n = 0
        while (true) {
            val slot = File(dir, "$now-${n++}")
            if (!slot.exists() && slot.mkdirs()) return slot
            if (n > 10_000) throw FileOpException(tr("Не удалось создать папку в корзине", "Couldn't create a folder in Trash"))
        }
    }

    companion object {
        private const val FROM = "from"
        private const val ITEM = "item"

        fun of(filesDir: File, modId: String) = Trash(File(File(filesDir, "trash"), modId))

        fun mods(filesDir: File): List<String> =
            File(filesDir, "trash").listFiles().orEmpty().filter { it.list().orEmpty().isNotEmpty() }.map { it.name }.sorted()
    }
}
