package dev.modforge.build

import dev.modforge.tr
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

open class BuildException(message: String) : Exception(message)

class AuthExpiredException : BuildException(tr("Сессия GitHub истекла или доступ отозван. Войдите снова.", "GitHub session expired or access was revoked. Sign in again."))

class GitHubApi(private val token: String, private val base: String = "https://api.github.com") {
    class Response(val code: Int, val body: String, val location: String?) {
        val ok get() = code in 200..299
        fun json(): JsonObject = (Json.parseToJsonElement(body) as? JsonObject) ?: throw BuildException(tr("GitHub вернул не JSON-объект", "GitHub returned a non-object JSON response"))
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
        val url = if (path.startsWith("http")) path else "$base$path"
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
            throw NetworkException(tr("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}", "Can't reach GitHub: ${e.message ?: e.javaClass.simpleName}"))
        } finally {
            c.disconnect()
        }
    }

    fun download(path: String, maxBytes: Int = 128 * 1024 * 1024): ByteArray {
        val first = open("GET", "$base$path", true, "application/vnd.github+json", 60_000)
        val target: String
        try {
            val code = first.responseCode
            if (code !in 300..399) {
                if (code in 200..299) return readLimited(first, maxBytes)
                throw failed(code, tr("GitHub ответил $code на $path", "GitHub returned $code for $path"))
            }
            target = first.getHeaderField("Location") ?: throw BuildException(tr("Редирект без адреса", "Redirect without a location"))
        } catch (e: IOException) {
            throw NetworkException(tr("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}", "Can't reach GitHub: ${e.message ?: e.javaClass.simpleName}"))
        } finally {
            first.disconnect()
        }
        val c = open("GET", target, false, "*/*", 120_000)
        try {
            val code = c.responseCode
            if (code !in 200..299) throw failed(code, tr("Скачивание: HTTP $code", "Download: HTTP $code"))
            return readLimited(c, maxBytes)
        } catch (e: IOException) {
            throw NetworkException(tr("Скачивание прервано: ${e.message ?: e.javaClass.simpleName}", "Download interrupted: ${e.message ?: e.javaClass.simpleName}"))
        } finally {
            c.disconnect()
        }
    }

    private fun failed(code: Int, text: String) =
        if (NetRetry.temporary(code)) NetworkException(text) else BuildException(text)

    private fun readLimited(c: HttpURLConnection, maxBytes: Int): ByteArray {
        if (c.contentLengthLong > maxBytes) throw BuildException(tr("Файл слишком большой", "File is too large"))
        val out = ByteArrayOutputStream()
        c.inputStream.use { input ->
            val buf = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > maxBytes) throw BuildException(tr("Файл слишком большой", "File is too large"))
                out.write(buf, 0, n)
            }
        }
        return out.toByteArray()
    }
}
