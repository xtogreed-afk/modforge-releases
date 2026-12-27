package dev.modforge.launcher

import dev.modforge.tr
import rikka.shizuku.Shizuku
import java.io.File
import java.io.IOException
import java.lang.reflect.InvocationTargetException

class ShizukuFiles {

    private class Result(val code: Int, val out: ByteArray, val err: String)

    private fun checked(path: String): String {
        val root = ZalithLayout.DATA_ROOT
        val ok = (path == root || path.startsWith("$root/")) &&
            path.split('/').none { it == ".." || it == "." } && '\u0000' !in path
        if (!ok) throw IOException(tr("Путь вне Android/data: $path", "Path is outside Android/data: $path"))
        return path
    }

    private fun exec(cmd: List<String>, input: File? = null, maxOut: Int = Int.MAX_VALUE): Result {
        val process = try {
            NEW_PROCESS.invoke(null, cmd.toTypedArray(), null, null) as Process
        } catch (e: InvocationTargetException) {
            throw IOException(e.targetException.message ?: e.targetException.javaClass.simpleName)
        }
        try {
            var err = ""
            val errThread = Thread { err = process.errorStream.use { it.readBytes() }.toString(Charsets.UTF_8) }.apply { start() }
            var writeError: IOException? = null
            val writer = if (input != null) Thread {
                try {
                    process.outputStream.use { out -> input.inputStream().use { it.copyTo(out) } }
                } catch (e: IOException) {
                    writeError = e
                }
            }.apply { start() } else {
                process.outputStream.close()
                null
            }
            val out = process.inputStream.use { it.readLimited(maxOut) }
            writer?.join()
            errThread.join()
            val code = process.waitFor()
            writeError?.let { throw it }
            return Result(code, out, err.trim())
        } finally {
            process.destroy()
        }
    }

    private fun java.io.InputStream.readLimited(max: Int): ByteArray {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        while (true) {
            val n = read(chunk)
            if (n < 0) break
            if (buf.size() < max) buf.write(chunk, 0, minOf(n, max - buf.size()))
        }
        return buf.toByteArray()
    }

    fun list(dir: String): List<String> {
        val r = exec(listOf("/system/bin/ls", "-1Ap", "--", checked(dir)))
        if (r.code != 0) return emptyList()
        return r.out.toString(Charsets.UTF_8).lines().filter { it.isNotEmpty() }
    }

    fun readText(path: String, maxBytes: Int): String? {
        val r = exec(listOf("/system/bin/head", "-c", maxBytes.coerceIn(1, 2 shl 20).toString(), "--", checked(path)))
        return if (r.code == 0) r.out.toString(Charsets.UTF_8) else null
    }

    fun readTail(path: String, maxBytes: Int): String? {
        val r = exec(listOf("/system/bin/tail", "-c", maxBytes.toString(), "--", checked(path)))
        return if (r.code == 0) r.out.toString(Charsets.UTF_8) else null
    }

    fun mkdirs(dir: String) {
        val r = exec(listOf("/system/bin/mkdir", "-p", "--", checked(dir)))
        if (r.code != 0) throw IOException(tr("Не удалось создать папку $dir: ${r.err}", "Couldn't create folder $dir: ${r.err}"))
    }

    fun delete(path: String) {
        val r = exec(listOf("/system/bin/rm", "-f", "--", checked(path)))
        if (r.code != 0) throw IOException(tr("Не удалось удалить $path: ${r.err}", "Couldn't delete $path: ${r.err}"))
    }

    fun write(src: File, dst: String) {
        val script = """cat > "${'$'}1.part" && { chmod 666 "${'$'}1.part" 2>/dev/null; mv -f "${'$'}1.part" "${'$'}1" && [ -s "${'$'}1" ]; } || { rm -f "${'$'}1.part"; exit 1; }"""
        val r = exec(listOf("/system/bin/sh", "-c", script, "sh", checked(dst)), input = src)
        if (r.code != 0) throw IOException(tr("Не удалось записать ${dst.substringAfterLast('/')}: ${r.err.ifEmpty { "код ${r.code}" }}", "Couldn't write ${dst.substringAfterLast('/')}: ${r.err.ifEmpty { "code ${r.code}" }}"))
    }

    private companion object {
        val NEW_PROCESS by lazy {
            Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
                .apply { isAccessible = true }
        }
    }
}
