package dev.modforge.build

import dev.modforge.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

class DeviceCode(val deviceCode: String, val userCode: String, val verificationUri: String, val intervalSec: Int, val expiresInSec: Int)

object GitHubAuth {
    private fun postForm(url: String, fields: Map<String, String>): JsonObject {
        val body = fields.entries.joinToString("&") { "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}" }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20_000
            c.readTimeout = 20_000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            c.setRequestProperty("User-Agent", "ModForge/0.1 (Android)")
            c.outputStream.use { it.write(body.toByteArray()) }
            val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return Json.parseToJsonElement(text).jsonObject
        } catch (e: IOException) {
            throw BuildException(tr("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}", "Can't reach GitHub: ${e.message ?: e.javaClass.simpleName}"))
        } catch (e: IllegalArgumentException) {
            throw BuildException(tr("GitHub вернул неожиданный ответ", "GitHub returned an unexpected response"))
        } finally {
            c.disconnect()
        }
    }

    suspend fun start(clientId: String = GitHubConfig.clientId): DeviceCode = withContext(Dispatchers.IO) {
        val o = postForm("https://github.com/login/device/code", if (GitHubConfig.useApp) mapOf("client_id" to clientId) else mapOf("client_id" to clientId, "scope" to GitHubConfig.SCOPE))
        o["error"]?.jsonPrimitive?.contentOrNull?.let { throw BuildException("GitHub: ${o["error_description"]?.jsonPrimitive?.contentOrNull ?: it}") }
        DeviceCode(
            o["device_code"]!!.jsonPrimitive.content,
            o["user_code"]!!.jsonPrimitive.content,
            o["verification_uri"]!!.jsonPrimitive.content,
            o["interval"]?.jsonPrimitive?.int ?: 5,
            o["expires_in"]?.jsonPrimitive?.int ?: 900,
        )
    }

    suspend fun awaitToken(dc: DeviceCode, clientId: String = GitHubConfig.clientId): String = withContext(Dispatchers.IO) {
        var interval = dc.intervalSec.coerceAtLeast(5)
        val deadline = System.currentTimeMillis() + dc.expiresInSec * 1000L
        while (System.currentTimeMillis() < deadline) {
            coroutineContext.ensureActive()
            delay(interval * 1000L)
            val o = postForm(
                "https://github.com/login/oauth/access_token",
                mapOf(
                    "client_id" to clientId,
                    "device_code" to dc.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                ),
            )
            o["access_token"]?.jsonPrimitive?.contentOrNull?.let { return@withContext it }
            when (val err = o["error"]?.jsonPrimitive?.contentOrNull) {
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "expired_token" -> throw BuildException(tr("Код истёк, начните вход заново", "The code expired, start signing in again"))
                "access_denied" -> throw BuildException(tr("Вход отклонён на GitHub", "Sign-in was denied on GitHub"))
                else -> throw BuildException(tr("GitHub: ${o["error_description"]?.jsonPrimitive?.contentOrNull ?: err ?: "неизвестная ошибка"}", "GitHub: ${o["error_description"]?.jsonPrimitive?.contentOrNull ?: err ?: "unknown error"}"))
            }
        }
        throw BuildException(tr("Код истёк, начните вход заново", "The code expired, start signing in again"))
    }

    suspend fun installed(token: String): Boolean = withContext(Dispatchers.IO) {
        val r = GitHubApi(token).request("GET", "/user/installations")
        if (!r.ok) throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
        (r.json()["total_count"]?.jsonPrimitive?.int ?: 0) > 0
    }

    suspend fun login(token: String): String = withContext(Dispatchers.IO) {
        val r = GitHubApi(token).request("GET", "/user")
        when {
            r.code == 401 -> throw BuildException(tr("Токен не принят (401)", "Token rejected (401)"))
            !r.ok -> throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
        }
        r.json()["login"]?.jsonPrimitive?.contentOrNull ?: throw BuildException(tr("GitHub не вернул логин", "GitHub didn't return a username"))
    }
}
