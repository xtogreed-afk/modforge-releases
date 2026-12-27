package dev.modforge.mdk

import dev.modforge.tr
import dev.modforge.net.Http
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.zip.ZipInputStream

class MdkFetcher(private val cacheDir: File) {

    enum class Origin { NETWORK, CACHE }

    class Fetched(val files: Map<String, ByteArray>, val origin: Origin, val url: String)

    private fun cacheFile(loaderId: String, mc: String): File {
        val safe = "$loaderId-$mc".replace(Regex("[^A-Za-z0-9._-]"), "_")
        return File(cacheDir, "$safe.zip")
    }

    fun hasCache(loaderId: String, mc: String) = cacheFile(loaderId, mc).isFile

    fun cachedCount(): Int = cacheDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }?.size ?: 0

    fun fetch(loaderId: String, mc: String, urls: List<String>, errors: MutableList<String>): Fetched? {
        val cache = cacheFile(loaderId, mc)
        for (url in urls) {
            try {
                val bytes = Http.getBytes(url)
                val files = unzip(bytes)
                cacheDir.mkdirs()
                val tmp = File(cacheDir, cache.name + ".tmp")
                tmp.writeBytes(bytes)
                if (!tmp.renameTo(cache)) {
                    cache.delete()
                    tmp.renameTo(cache)
                }
                return Fetched(files, Origin.NETWORK, url)
            } catch (e: Exception) {
                errors += "${hostOf(url)}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        if (cache.isFile) {
            try {
                return Fetched(unzip(cache.readBytes()), Origin.CACHE, cache.name)
            } catch (e: Exception) {
                errors += tr("кэш повреждён: ${e.message}", "cache is corrupted: ${e.message}")
                cache.delete()
            }
        }
        return null
    }

    private fun hostOf(url: String): String = runCatching { URL(url).host }.getOrDefault(url)

    companion object {
        private const val MAX_TOTAL = 80L * 1024 * 1024
        private const val MAX_FILES = 5000

        fun unzip(bytes: ByteArray): Map<String, ByteArray> {
            val raw = LinkedHashMap<String, ByteArray>()
            var total = 0L
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                while (true) {
                    val e = zis.nextEntry ?: break
                    if (e.isDirectory) continue
                    val name = e.name.replace('\\', '/')
                    if (name.startsWith("/") || name.split('/').any { it == ".." }) {
                        throw IOException(tr("небезопасный путь в архиве: $name", "unsafe path in archive: $name"))
                    }
                    val data = zis.readBytes()
                    total += data.size
                    if (total > MAX_TOTAL || raw.size >= MAX_FILES) throw IOException(tr("архив слишком большой", "archive is too large"))
                    raw[name] = data
                }
            }
            if (raw.isEmpty()) throw IOException(tr("архив пуст или это не zip", "archive is empty or not a zip"))

            val tops = raw.keys.map { it.substringBefore('/') }.toSet()
            if (raw.keys.all { it.contains('/') } && tops.size == 1 && tops.first() != "src") {
                val prefix = tops.first() + "/"
                val stripped = LinkedHashMap<String, ByteArray>()
                for ((k, v) in raw) stripped[k.removePrefix(prefix)] = v
                return stripped
            }
            return raw
        }
    }
}
