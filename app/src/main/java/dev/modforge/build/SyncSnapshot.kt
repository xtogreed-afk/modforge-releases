package dev.modforge.build

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

class SyncDiff(val added: Int, val modified: Int, val removed: Int, val total: Int, val everSent: Boolean) {
    val changed: Int get() = added + modified + removed
}

object SyncSnapshot {
    fun file(filesDir: File, modId: String): File = File(File(filesDir, "sync"), "$modId.json")

    fun save(file: File, shas: Map<String, String>) {
        runCatching {
            file.parentFile?.mkdirs()
            val text = buildJsonObject { shas.toSortedMap().forEach { (path, sha) -> put(path, sha) } }.toString()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun load(file: File): Map<String, String>? {
        if (!file.isFile) return null
        return runCatching {
            Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
                .mapValues { it.value.jsonPrimitive.content }
        }.getOrNull()
    }

    fun diff(project: File, snapshot: File): SyncDiff {
        val items = RemoteBuilder.scan(project)
        val old = load(snapshot) ?: return SyncDiff(0, 0, 0, items.size, everSent = false)
        var added = 0
        var modified = 0
        val seen = HashSet<String>(items.size * 2)
        for (item in items) {
            seen += item.path
            val prev = old[item.path]
            if (prev == null) {
                added++
            } else if (prev != runCatching { GitSync.blobSha(item.file) }.getOrNull()) {
                modified++
            }
        }
        val removed = old.keys.count { it !in seen }
        return SyncDiff(added, modified, removed, items.size, everSent = true)
    }
}
