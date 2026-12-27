package dev.modforge.net

import dev.modforge.tr
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Http {
    private const val UA = "ModForge/0.1 (Android; mod development assistant)"

    @Throws(IOException::class)
    fun getBytes(url: String, maxBytes: Int = 64 * 1024 * 1024, timeoutMs: Int = 30_000): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/zip, application/octet-stream, */*")
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            if (c.contentLengthLong > maxBytes) throw IOException(tr("файл слишком большой", "file is too large"))
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > maxBytes) throw IOException(tr("файл слишком большой", "file is too large"))
                    out.write(buf, 0, n)
                }
            }
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    @Throws(IOException::class)
    fun get(url: String, timeoutMs: Int = 20_000): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", UA)
            c.setRequestProperty("Accept", "application/json, application/xml, text/xml, */*")
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code: $url")
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            c.disconnect()
        }
    }

    @Throws(IOException::class)
    fun download(url: String, dest: java.io.File, timeoutMs: Int = 30_000, onProgress: (Long, Long) -> Unit = { _, _ -> }) {
        dest.parentFile?.mkdirs()
        val part = java.io.File(dest.parentFile, dest.name + ".part")
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", UA)
            val code = c.responseCode
            if (code !in 200..299) throw IOException("HTTP $code: $url")
            val total = c.contentLengthLong
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress(done, total)
                    }
                }
            }
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        } catch (e: Throwable) {
            part.delete()
            throw e
        } finally {
            c.disconnect()
        }
    }
}
