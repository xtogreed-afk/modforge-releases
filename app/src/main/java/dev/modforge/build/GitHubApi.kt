package dev.modforge.build

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

open class BuildException(message: String) : Exception(message)

class AuthExpiredException : BuildException("Сессия GitHub истекла или доступ отозван. Войдите снова.")

class GitHubApi(private val token: String) {
    class Response(val code: Int, val body: String, val location: String?) {
        val ok get() = code in 200..299
        fun json(): JsonObject = (Json.parseToJsonElement(body) as? JsonObject) ?: throw BuildException("GitHub вернул не JSON-объект")
    }

    private fun open(method: String, url: String, auth: Boolean, accept: String, timeoutMs: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs

        c.instanceFollowRedirects = false
        c.requestMethod = method
        c.setRequestProperty("User-Agent", "ModForge/0.1 (Android)")
        c.setRequestProperty("Accept", accept)
        if (auth) {
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        return c
    }

    fun request(method: String, path: String, body: JsonElement? = null, timeoutMs: Int = 30_000): Response {
        val url = if (path.startsWith("http")) path else "https://api.github.com$path"
        val c = open(method, url, true, "application/vnd.github+json", timeoutMs)
        try {
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return Response(code, text, c.getHeaderField("Location"))
        } catch (e: IOException) {
            throw BuildException("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            c.disconnect()
        }
    }

    fun download(path: String, maxBytes: Int = 128 * 1024 * 1024): ByteArray {
        val first = open("GET", "https://api.github.com$path", true, "application/vnd.github+json", 60_000)
        val target: String
        try {
            val code = first.responseCode
            if (code !in 300..399) {
                if (code in 200..299) return readLimited(first, maxBytes)
                throw BuildException("GitHub ответил $code на $path")
            }
            target = first.getHeaderField("Location") ?: throw BuildException("Редирект без адреса")
        } catch (e: IOException) {
            throw BuildException("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            first.disconnect()
        }
        val c = open("GET", target, false, "*/*", 120_000)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw BuildException("Скачивание: HTTP $code")
            return readLimited(c, maxBytes)
        } catch (e: IOException) {
            throw BuildException("Скачивание прервано: ${e.message ?: e.javaClass.simpleName}")
        } finally {
            c.disconnect()
        }
    }

    private fun readLimited(c: HttpURLConnection, maxBytes: Int): ByteArray {
        if (c.contentLengthLong > maxBytes) throw BuildException("Файл слишком большой")
        val out = ByteArrayOutputStream()
        c.inputStream.use { input ->
            val buf = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) throw BuildException("Файл слишком большой")
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }
}
