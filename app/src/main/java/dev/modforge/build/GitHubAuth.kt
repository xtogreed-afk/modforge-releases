package dev.modforge.build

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

object GitHubConfig {

    const val CLIENT_ID = ""
    const val SCOPE = "repo workflow"
}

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
            throw BuildException("Нет связи с GitHub: ${e.message ?: e.javaClass.simpleName}")
        } catch (e: IllegalArgumentException) {
            throw BuildException("GitHub вернул неожиданный ответ")
        } finally {
            c.disconnect()
        }
    }

    suspend fun start(clientId: String = GitHubConfig.CLIENT_ID): DeviceCode = withContext(Dispatchers.IO) {
        val o = postForm("https://github.com/login/device/code", mapOf("client_id" to clientId, "scope" to GitHubConfig.SCOPE))
        o["error"]?.jsonPrimitive?.contentOrNull?.let { throw BuildException("GitHub: ${o["error_description"]?.jsonPrimitive?.contentOrNull ?: it}") }
        DeviceCode(
            o["device_code"]!!.jsonPrimitive.content,
            o["user_code"]!!.jsonPrimitive.content,
            o["verification_uri"]!!.jsonPrimitive.content,
            o["interval"]?.jsonPrimitive?.int ?: 5,
            o["expires_in"]?.jsonPrimitive?.int ?: 900,
        )
    }

    suspend fun awaitToken(dc: DeviceCode, clientId: String = GitHubConfig.CLIENT_ID): String = withContext(Dispatchers.IO) {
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
                "expired_token" -> throw BuildException("Код истёк, начните вход заново")
                "access_denied" -> throw BuildException("Вход отклонён на GitHub")
                else -> throw BuildException("GitHub: ${o["error_description"]?.jsonPrimitive?.contentOrNull ?: err ?: "неизвестная ошибка"}")
            }
        }
        throw BuildException("Код истёк, начните вход заново")
    }

    suspend fun login(token: String): String = withContext(Dispatchers.IO) {
        val r = GitHubApi(token).request("GET", "/user")
        when {
            r.code == 401 -> throw BuildException("Токен не принят (401)")
            !r.ok -> throw BuildException("GitHub ответил ${r.code}")
        }
        r.json()["login"]?.jsonPrimitive?.contentOrNull ?: throw BuildException("GitHub не вернул логин")
    }
}
