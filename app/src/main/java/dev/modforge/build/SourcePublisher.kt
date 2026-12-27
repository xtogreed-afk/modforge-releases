package dev.modforge.build

import dev.modforge.tr
import android.content.Context
import android.util.Base64
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import java.nio.ByteBuffer
import java.util.zip.ZipInputStream

object SourcePublisher {
    fun run(context: Context, api: GitHubApi, repo: String, version: String) {
        if ("source.zip" !in context.assets.list("").orEmpty()) return
        fun send(method: String, path: String, body: kotlinx.serialization.json.JsonElement? = null) =
            api.request(method, "/repos/$repo/$path", body, timeoutMs = 120_000).also {
                if (!it.ok) throw BuildException(tr("GitHub ответил ${it.code} на $path", "GitHub returned ${it.code} for $path"))
            }.json()

        fun sha(o: kotlinx.serialization.json.JsonObject) = o.getValue("sha").jsonPrimitive.content

        val files = mutableListOf<Pair<String, ByteArray>>()
        ZipInputStream(context.assets.open("source.zip")).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory) files.add(entry.name to zip.readBytes())
            }
        }
        val entries = buildJsonArray {
            files.forEach { (path, bytes) ->
                val text = runCatching { Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString() }.getOrNull()
                val blob = if (text != null) null else sha(send("POST", "git/blobs", buildJsonObject {
                    put("content", Base64.encodeToString(bytes, Base64.NO_WRAP)); put("encoding", "base64")
                }))
                add(buildJsonObject {
                    put("path", path); put("mode", "100644"); put("type", "blob")
                    if (text != null) put("content", text) else put("sha", blob)
                })
            }
        }
        val head = send("GET", "git/ref/heads/main").getValue("object").jsonObject
        val tree = sha(send("POST", "git/trees", buildJsonObject { put("tree", entries) }))
        val commit = sha(send("POST", "git/commits", buildJsonObject {
            put("message", "ModForge $version")
            put("tree", tree)
            put("parents", buildJsonArray { add(sha(head)) })
        }))
        send("PATCH", "git/refs/heads/main", buildJsonObject { put("sha", commit) })
    }
}
