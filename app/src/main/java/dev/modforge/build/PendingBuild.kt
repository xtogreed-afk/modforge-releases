package dev.modforge.build

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import java.io.File

data class PendingBuild(
    val modId: String,
    val owner: String,
    val repo: String,
    val branch: String,
    val sha: String,
    val projectDir: String,
    val outDir: String,
    val startedAt: Long,
) {
    fun expired(now: Long) = now - startedAt > MAX_AGE

    fun save(file: File) {
        runCatching {
            val text = buildJsonObject {
                put("modId", modId); put("owner", owner); put("repo", repo); put("branch", branch); put("sha", sha)
                put("projectDir", projectDir); put("outDir", outDir); put("startedAt", startedAt)
            }.toString()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(text, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(text, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    companion object {
        private const val MAX_AGE = 24 * 60 * 60_000L

        fun file(filesDir: File) = File(filesDir, "pending_build.json")

        fun load(file: File): PendingBuild? = if (!file.isFile) null else runCatching {
            val o = Json.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
            fun s(key: String) = o.getValue(key).jsonPrimitive.content
            PendingBuild(
                s("modId"), s("owner"), s("repo"), s("branch"), s("sha"), s("projectDir"), s("outDir"),
                o.getValue("startedAt").jsonPrimitive.long,
            )
        }.getOrNull()
    }
}
