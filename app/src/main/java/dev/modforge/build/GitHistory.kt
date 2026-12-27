package dev.modforge.build

import dev.modforge.tr
import dev.modforge.editor.writeBytesSafe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.File
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class HistoryItem(val sha: String, val title: String, val time: String, val ok: Boolean?, val url: String?)

class RestoreReport(val written: Int, val removed: Int, val safetyZip: File?)

object GitHistory {
    const val BACKUP_BRANCH = "modforge-backup"
    private const val KEEP_SAFETY = 5

    private fun repo(cfg: RemoteConfig) = "/repos/${cfg.owner}/${cfg.repo}"
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    private fun ensureOk(r: GitHubApi.Response) {
        when {
            r.code == 401 -> throw AuthExpiredException()
            r.code == 404 -> throw BuildException(tr("Репозиторий не найден или токен не видит его", "Repository not found or the token has no access to it") + GitHubConfig.accessHint())
            !r.ok -> throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
        }
    }

    suspend fun runs(cfg: RemoteConfig, limit: Int = 10): List<HistoryItem> = withContext(Dispatchers.IO) {
        val r = GitHubApi(cfg.token).request("GET", "${repo(cfg)}/actions/runs?branch=${enc(cfg.branch)}&per_page=$limit")
        ensureOk(r)
        r.json()["workflow_runs"]?.jsonArray.orEmpty().mapNotNull { e ->
            val o = e.jsonObject
            val sha = o.str("head_sha") ?: return@mapNotNull null
            val title = (o["head_commit"] as? JsonObject)?.str("message")?.lineSequence()?.firstOrNull().orEmpty()
            val concl = o.str("conclusion")
            val ok = when {
                o.str("status") != "completed" -> null
                concl == "success" -> true
                else -> false
            }
            HistoryItem(sha, title.ifBlank { tr("без названия", "untitled") }, o.str("created_at").orEmpty(), ok, o.str("html_url"))
        }
    }

    suspend fun backups(cfg: RemoteConfig, limit: Int = 10): List<HistoryItem> = withContext(Dispatchers.IO) {
        val r = GitHubApi(cfg.token).request("GET", "${repo(cfg)}/commits?sha=${enc(BACKUP_BRANCH)}&per_page=$limit")
        if (r.code == 404 || r.code == 409) return@withContext emptyList()
        ensureOk(r)
        Json.parseToJsonElement(r.body).jsonArray.mapNotNull { e ->
            val o = e.jsonObject
            val sha = o.str("sha") ?: return@mapNotNull null
            val c = o["commit"] as? JsonObject
            val msg = c?.str("message")?.lineSequence()?.firstOrNull().orEmpty()
            val date = (c?.get("committer") as? JsonObject)?.str("date").orEmpty()
            HistoryItem(sha, msg.removePrefix("ModForge: ").replace(" [skip ci]", "").ifBlank { tr("копия", "backup") }, date, true, o.str("html_url"))
        }
    }

    private fun ensureBackupBranch(cfg: RemoteConfig) {
        val api = GitHubApi(cfg.token)
        val have = api.request("GET", "${repo(cfg)}/git/ref/heads/$BACKUP_BRANCH")
        when {
            have.ok -> return
            have.code == 401 -> throw AuthExpiredException()
            have.code != 404 && have.code != 409 -> throw BuildException(tr("GitHub ответил ${have.code}", "GitHub returned ${have.code}"))
        }
        val main = api.request("GET", "${repo(cfg)}/git/ref/heads/${cfg.branch}")
        if (main.code == 401) throw AuthExpiredException()
        if (!main.ok) throw BuildException(tr("Сначала отправьте проект в ветку ${cfg.branch}: копии создаются от неё", "Push the project to the ${cfg.branch} branch first: backups are created from it"))
        val sha = (main.json()["object"] as? JsonObject)?.str("sha")
            ?: throw BuildException(tr("GitHub не назвал коммит ветки ${cfg.branch}", "GitHub didn't return the commit of branch ${cfg.branch}"))
        val c = api.request("POST", "${repo(cfg)}/git/refs", buildJsonObject {
            put("ref", "refs/heads/$BACKUP_BRANCH")
            put("sha", sha)
        })
        if (c.code == 401) throw AuthExpiredException()
        if (!c.ok) throw BuildException(tr("Не создалась ветка $BACKUP_BRANCH (${c.code})", "Couldn't create branch $BACKUP_BRANCH (${c.code})"))
    }

    suspend fun backup(project: File, modId: String, cfg: RemoteConfig, listener: BuildListener): RemoteBuilder.Pushed {
        withContext(Dispatchers.IO) { ensureBackupBranch(cfg) }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        return RemoteBuilder.pushOnly(
            project, modId, cfg.copy(branch = BACKUP_BRANCH, createIfMissing = false), listener,
            commitMessage = tr("ModForge: резервная копия $modId $stamp [skip ci]", "ModForge: backup $modId $stamp [skip ci]"),
        )
    }

    suspend fun restore(cfg: RemoteConfig, sha: String, project: File, modId: String, safetyDir: File): RestoreReport =
        withContext(Dispatchers.IO) {
            val zip = try {
                GitHubApi(cfg.token).download("${repo(cfg)}/zipball/$sha")
            } catch (e: AuthExpiredException) {
                throw e
            } catch (e: BuildException) {
                if (e.message?.contains(" 401 ") == true) throw AuthExpiredException()
                throw e
            }
            safetyDir.mkdirs()
            val stage = File(safetyDir, "stage-${System.nanoTime()}")
            try {
                val incoming = unpack(ZipInputStream(ByteArrayInputStream(zip)), stage, stripRoot = true)
                if (incoming.isEmpty()) throw BuildException(tr("В архиве коммита нет файлов", "The commit archive has no files"))
                val safety = makeSafetyCopy(project, modId, safetyDir)
                applyStage(project, stage, incoming, safety)
            } finally {
                stage.deleteRecursively()
            }
        }

    suspend fun undo(project: File, safetyZip: File, safetyDir: File): RestoreReport = withContext(Dispatchers.IO) {
        safetyDir.mkdirs()
        val stage = File(safetyDir, "stage-${System.nanoTime()}")
        try {
            val incoming = safetyZip.inputStream().buffered().use { unpack(ZipInputStream(it), stage, stripRoot = false) }
            if (incoming.isEmpty()) throw BuildException(tr("Копия пуста", "The backup is empty"))
            applyStage(project, stage, incoming, null)
        } finally {
            stage.deleteRecursively()
        }
    }

    private fun unpack(zis: ZipInputStream, stage: File, stripRoot: Boolean): Set<String> {
        val out = LinkedHashSet<String>()
        zis.use {
            while (true) {
                val e = zis.nextEntry ?: break
                if (e.isDirectory) continue
                val rel = if (stripRoot) e.name.substringAfter('/', "") else e.name
                if (rel.isEmpty() || rel.split('/').any { it == ".." || it.isEmpty() }) continue
                val dest = File(stage, rel)
                dest.parentFile?.mkdirs()
                dest.outputStream().use { zis.copyTo(it) }
                out += rel
            }
        }
        return out
    }

    private fun makeSafetyCopy(project: File, modId: String, safetyDir: File): File {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val zip = File(safetyDir, "$modId-$stamp.zip")
        ZipOutputStream(zip.outputStream().buffered()).use { z ->
            for (item in RemoteBuilder.scan(project)) {
                z.putNextEntry(ZipEntry(item.path))
                item.file.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
        }
        safetyDir.listFiles { f -> f.name.startsWith("$modId-") && f.name.endsWith(".zip") }.orEmpty()
            .sortedByDescending { it.lastModified() }.drop(KEEP_SAFETY).forEach { it.delete() }
        return zip
    }

    private fun applyStage(project: File, stage: File, incoming: Set<String>, safety: File?): RestoreReport {
        try {
            var removed = 0
            for (item in RemoteBuilder.scan(project)) {
                if (item.path !in incoming && item.file.delete()) removed++
            }
            var written = 0
            for (rel in incoming) {
                val dest = File(project, rel)
                dest.parentFile?.mkdirs()
                dest.writeBytesSafe(File(stage, rel).readBytes())
                written++
            }
            project.walkTopDown().onEnter { it == project || it.name !in RemoteBuilder.SKIP_DIRS }
                .filter { it.isDirectory && it != project }.toList().asReversed()
                .forEach { if (it.list().isNullOrEmpty()) it.delete() }
            return RestoreReport(written, removed, safety)
        } catch (e: java.io.IOException) {
            val hint = if (safety != null) tr(" Копия проекта до возврата: ${safety.name}", " Project backup from before the restore: ${safety.name}") else ""
            throw BuildException(tr("Возврат прервался: ${e.message ?: e.javaClass.simpleName}.$hint", "Restore interrupted: ${e.message ?: e.javaClass.simpleName}.$hint"))
        }
    }
}
