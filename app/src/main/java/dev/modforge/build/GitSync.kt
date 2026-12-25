package dev.modforge.build

import java.io.File
import java.security.MessageDigest

interface SyncFile { val path: String }

class RemoteEntry(val mode: String, val type: String, val sha: String)

class RemoteTree(val sha: String, val entries: Map<String, RemoteEntry>)

class TreeChange(val path: String, val mode: String, val type: String, val sha: String?)

object GitSync {
    const val FILE_MODE = "100644"

    fun blobSha(file: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${file.length()}\u0000".toByteArray(Charsets.US_ASCII))
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return hex(md.digest())
    }

    fun blobSha(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${bytes.size}\u0000".toByteArray(Charsets.US_ASCII))
        md.update(bytes)
        return hex(md.digest())
    }

    private fun hex(d: ByteArray): String = d.joinToString("") { "%02x".format(it) }

    fun <T : SyncFile> toUpload(items: List<T>, shas: Map<String, String>, remote: RemoteTree?): List<T> {
        val known = HashSet<String>()
        remote?.entries?.values?.forEach { if (it.type == "blob") known += it.sha }
        val out = ArrayList<T>()
        for (item in items) {
            val sha = shas.getValue(item.path)
            if (sha !in known) {
                known += sha
                out += item
            }
        }
        return out
    }

    fun diffChanges(items: List<SyncFile>, shas: Map<String, String>, remote: RemoteTree): List<TreeChange> {
        val out = ArrayList<TreeChange>()
        val local = HashSet<String>(items.size * 2)
        for (item in items) {
            local += item.path
            val sha = shas.getValue(item.path)
            val r = remote.entries[item.path]
            if (r != null && r.type == "blob" && r.sha == sha && r.mode == FILE_MODE) continue
            out += TreeChange(item.path, FILE_MODE, "blob", sha)
        }
        for ((path, r) in remote.entries) {
            if (path !in local) out += TreeChange(path, r.mode, r.type, null)
        }
        return out
    }

    fun fullTree(items: List<SyncFile>, shas: Map<String, String>): List<TreeChange> =
        items.map { TreeChange(it.path, FILE_MODE, "blob", shas.getValue(it.path)) }
}
