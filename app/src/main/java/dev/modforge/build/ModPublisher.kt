package dev.modforge.build

import dev.modforge.tr
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class PublishSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("mod_publish", Context.MODE_PRIVATE)
    private val crypto = BuildSettings(context)

    fun token(site: String): String =
        prefs.getString("token_$site", null)?.let { runCatching { crypto.decrypt(it) }.getOrNull() }.orEmpty()

    fun project(site: String, modId: String): String = prefs.getString("project_${site}_$modId", "").orEmpty()

    fun save(site: String, modId: String, token: String, project: String) {
        prefs.edit()
            .putString("token_$site", if (token.isBlank()) null else crypto.encrypt(token.trim()))
            .putString("project_${site}_$modId", project.trim())
            .apply()
    }
}

class ModRelease(
    val jar: File,
    val fileName: String,
    val modName: String,
    val version: String,
    val changelog: String,
    val channel: String,
    val loaderId: String,
    val mcVersion: String,
    val needsFabricApi: Boolean,
)

class NewProject(val title: String, val summary: String, val license: String)

class PublishTarget(
    val site: String,
    val token: String,
    val project: String,
    val create: NewProject? = null,
    val onCreated: (String) -> Unit = {},
)

object ModPublisher {
    var busy by mutableStateOf(false)
        private set
    var report by mutableStateOf("")
        private set

    fun clear() {
        if (!busy) report = ""
    }

    @Synchronized
    fun publish(release: ModRelease, targets: List<PublishTarget>) {
        if (busy) return
        busy = true
        report = ""
        thread {
            try {
                for (t in targets) {
                    val name = if (t.site == "modrinth") "Modrinth" else "CurseForge"
                    report += tr("$name: отправляю…\n", "$name: uploading…\n")
                    val line = try {
                        if (t.site == "modrinth") modrinth(release, t) else curseForge(release, t)
                        tr("$name: опубликовано", "$name: published")
                    } catch (e: Exception) {
                        "$name: ${e.message ?: e.javaClass.simpleName}"
                    }
                    report = report.replace(tr("$name: отправляю…", "$name: uploading…"), line)
                }
            } finally {
                busy = false
            }
        }
    }

    private fun modrinth(r: ModRelease, t: PublishTarget) {
        val auth = mapOf("Authorization" to t.token)
        val id = if (t.create != null) createModrinth(r, t, t.create, auth) else {
            val slug = URLEncoder.encode(t.project, "UTF-8")
            call("https://api.modrinth.com/v2/project/$slug", auth).jsonObject.getValue("id").jsonPrimitive.content
        }
        val data = buildJsonObject {
            put("name", "${r.modName} ${r.version}")
            put("version_number", r.version)
            put("changelog", r.changelog)
            putJsonArray("dependencies") {
                if (r.needsFabricApi) addJsonObject { put("project_id", "P7dR8mSH"); put("dependency_type", "required") }
            }
            putJsonArray("game_versions") { add(r.mcVersion) }
            put("version_type", r.channel)
            putJsonArray("loaders") { add(r.loaderId) }
            put("featured", false)
            put("project_id", id)
            putJsonArray("file_parts") { add("file") }
            put("primary_file", "file")
        }
        upload("https://api.modrinth.com/v2/version", auth, "data", data, r)
    }

    private fun createModrinth(r: ModRelease, t: PublishTarget, p: NewProject, auth: Map<String, String>): String {
        val data = buildJsonObject {
            put("slug", t.project)
            put("title", p.title)
            put("description", p.summary)
            put("body", p.summary)
            put("project_type", "mod")
            putJsonArray("categories") {}
            put("client_side", "required")
            put("server_side", "required")
            put("license_id", p.license)
            put("is_draft", true)
            putJsonArray("initial_versions") {}
        }
        val answer = upload("https://api.modrinth.com/v2/project", auth, "data", data, null)
        val id = answer.jsonObject.getValue("id").jsonPrimitive.content
        t.onCreated(id)
        report += tr("Modrinth: черновик проекта создан\n", "Modrinth: draft project created\n")
        return id
    }

    private fun curseForge(r: ModRelease, t: PublishTarget) {
        if (t.project.toLongOrNull() == null) throw IOException(tr("нужен числовой ID проекта", "a numeric project ID is required"))
        val base = "https://minecraft.curseforge.com/api"
        val auth = mapOf("X-Api-Token" to t.token)
        val types = call("$base/game/version-types", auth).jsonArray.map { it.jsonObject }
        val versions = call("$base/game/versions", auth).jsonArray.map { it.jsonObject }
        fun JsonObject.str(key: String) = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
        val mcTypes = types.filter { it.str("slug").startsWith("minecraft") }.map { it.str("id") }.toSet()
        fun find(name: String, typeOk: (String) -> Boolean = { true }) =
            versions.firstOrNull { it.str("name").equals(name, true) && typeOk(it.str("gameVersionTypeID")) }
                ?.str("id")?.toIntOrNull()
        val game = find(r.mcVersion) { it in mcTypes } ?: throw IOException(tr("CurseForge не знает версию ${r.mcVersion}", "CurseForge doesn't recognize version ${r.mcVersion}"))
        val loader = find(r.loaderId) ?: throw IOException(tr("CurseForge не знает загрузчик ${r.loaderId}", "CurseForge doesn't recognize loader ${r.loaderId}"))
        val data = buildJsonObject {
            put("changelog", r.changelog)
            put("changelogType", "markdown")
            put("displayName", "${r.modName} ${r.version}")
            put("releaseType", r.channel)
            putJsonArray("gameVersions") {
                (listOfNotNull(game, loader, find("Client"), find("Server"))).forEach { add(it) }
            }
            if (r.needsFabricApi) putJsonObject("relations") {
                putJsonArray("projects") { addJsonObject { put("slug", "fabric-api"); put("type", "requiredDependency") } }
            }
        }
        upload("$base/projects/${t.project}/upload-file", auth, "metadata", data, r)
    }

    private fun call(url: String, headers: Map<String, String>): JsonElement = request(url, headers, null, null)

    private fun upload(url: String, headers: Map<String, String>, field: String, data: JsonObject, r: ModRelease?): JsonElement {
        val boundary = "modforge-${System.nanoTime()}"
        val body = ByteArrayOutputStream()
        fun text(s: String) = body.write(s.toByteArray(Charsets.UTF_8))
        text("--$boundary\r\nContent-Disposition: form-data; name=\"$field\"\r\nContent-Type: application/json\r\n\r\n$data\r\n")
        if (r != null) {
            val fileName = r.fileName.filter { it != '"' && it >= ' ' }
            text("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\nContent-Type: application/java-archive\r\n\r\n")
            r.jar.inputStream().use { it.copyTo(body) }
            text("\r\n")
        }
        text("--$boundary--\r\n")
        return request(url, headers, body.toByteArray(), "multipart/form-data; boundary=$boundary")
    }

    private fun request(url: String, headers: Map<String, String>, body: ByteArray?, type: String?): JsonElement {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 30_000
            c.readTimeout = 120_000
            c.setRequestProperty("User-Agent", "xtogreed-afk/ModForge (Android)")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setRequestProperty("Content-Type", type)
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val answer = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().take(300)
                throw IOException(tr("ошибка $code. $answer", "error $code. $answer"))
            }
            return Json.parseToJsonElement(c.inputStream.bufferedReader().use { it.readText() })
        } finally {
            c.disconnect()
        }
    }
}
