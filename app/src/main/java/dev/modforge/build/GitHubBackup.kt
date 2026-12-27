package dev.modforge.build

import dev.modforge.tr
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.util.Base64
import dev.modforge.editor.AutoBackup
import dev.modforge.notify.Notifications
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread

object GitHubBackup {
    private const val NAME = "modforge-backup"
    private const val PERIOD = 20 * 60_000L
    private const val JOB_ID = 4402
    private const val LIMIT = 50 * 1024 * 1024
    private val SKIP = setOf(".gradle", "build", ".idea", "run", ".kotlin", ".git")

    var declined = false

    @Volatile
    private var visible = false

    fun onVisible(context: Context, shown: Boolean) {
        visible = shown
        if (shown) prefs(context).edit().remove("told_in_background").apply()
    }

    private fun quiet(context: Context) = !visible && prefs(context).getBoolean("told_in_background", false)

    private fun tell(context: Context, text: String) {
        if (quiet(context)) return
        Notifications.backupDone(context, text)
        if (!visible) prefs(context).edit().putBoolean("told_in_background", true).apply()
    }

    class Remote(val modId: String, val name: String, val sha: String)

    private fun prefs(context: Context) = context.getSharedPreferences("github_backup", Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", true)

    fun setEnabled(context: Context, on: Boolean) = prefs(context).edit().putBoolean("enabled", on).apply()

    fun lastTime(context: Context) = prefs(context).getLong("last", 0)

    private fun projects(context: Context) = File(context.filesDir, "projects")

    fun forget(context: Context, modId: String) {
        val prefs = prefs(context)
        val edit = prefs.edit()
        prefs.all.keys.filter { (it.startsWith("name_") || it.startsWith("stamp_")) && it.substringAfterLast('/') == modId }
            .forEach { edit.remove(it) }
        edit.apply()
    }

    fun start(context: Context) {
        val app = context.applicationContext
        val scheduler = app.getSystemService(JobScheduler::class.java)
        if (scheduler.getPendingJob(JOB_ID) == null) {
            scheduler.schedule(
                JobInfo.Builder(JOB_ID, ComponentName(app, BackupJob::class.java))
                    .setPeriodic(PERIOD)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build(),
            )
        }
        kotlin.concurrent.timer(daemon = true, initialDelay = PERIOD, period = PERIOD) { run(app) }
    }

    private fun files(dir: File) = dir.walkTopDown()
        .onEnter { it == dir || !(it.parentFile == dir && it.name in SKIP) }
        .filter { it.isFile }.toList()

    private fun stamp(files: List<File>) = "${files.size}:${files.sumOf { it.length() }}:${files.maxOfOrNull { it.lastModified() }}"

    private fun list(api: GitHubApi, repo: String): List<Remote> {
        val r = api.request("GET", "/repos/$repo/contents/projects")
        if (r.code == 404) return emptyList()
        if (!r.ok) throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
        return Json.parseToJsonElement(r.body).jsonArray.map { it.jsonObject }.mapNotNull {
            val name = it.getValue("name").jsonPrimitive.content
            if (!name.endsWith(".zip")) null
            else name.removeSuffix(".zip").let { n -> Remote(n.substringBefore('~'), n, it.getValue("sha").jsonPrimitive.content) }
        }
    }

    private fun ensureRepo(api: GitHubApi, repo: String) {
        var r = api.request("GET", "/repos/$repo")
        if (r.code == 404) {
            r = api.request("POST", "/user/repos", buildJsonObject {
                put("name", NAME); put("private", true); put("auto_init", true)
            })
        }
        if (!r.ok) throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}") + GitHubConfig.accessHint())
        if (!r.json().getValue("private").jsonPrimitive.boolean) throw BuildException(tr("Репозиторий $NAME открыт всем: сделайте его приватным", "Repository $NAME is public: make it private"))
    }

    @Synchronized
    fun run(context: Context, manual: Boolean = false) {
        runCatching { AutoBackup.daily(context) }
        try {
            val settings = BuildSettings(context)
            if (!settings.signedIn || (!manual && !enabled(context))) return
            val prefs = prefs(context)
            val repo = "${settings.login}/$NAME"
            val changed = projects(context).listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { dir ->
                val files = files(dir)
                val stamp = stamp(files)
                if (files.isEmpty() || prefs.getString("stamp_$repo/${dir.name}", null) == stamp) null
                else Triple(dir, files, stamp)
            }
            if (changed.isEmpty()) return
            val api = GitHubApi(settings.token)
            ensureRepo(api, repo)
            val remote = list(api, repo).associateBy { it.name }
            var saved = 0
            changed.forEachIndexed { i, (dir, files, stamp) ->
                if (!quiet(context)) Notifications.backupProgress(context, i, changed.size, dir.name)
                val bytes = ByteArrayOutputStream().also { out ->
                    ZipOutputStream(out).use { zip ->
                        files.forEach { f ->
                            zip.putNextEntry(ZipEntry(f.relativeTo(dir).invariantSeparatorsPath))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }.toByteArray()
                if (bytes.size > LIMIT) return@forEachIndexed
                val key = "name_$repo/${dir.name}"
                val name = prefs.getString(key, null)
                    ?: if (dir.name in remote) "${dir.name}~${System.currentTimeMillis()}" else dir.name
                val r = api.request("PUT", "/repos/$repo/contents/projects/$name.zip", buildJsonObject {
                    put("message", tr("Бэкап ${dir.name}", "Backup ${dir.name}"))
                    put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
                    remote[name]?.let { put("sha", it.sha) }
                }, timeoutMs = 120_000)
                if (!r.ok) throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
                prefs.edit().putString(key, name).putString("stamp_$repo/${dir.name}", stamp).apply()
                saved++
            }
            prefs.edit().remove("error").putLong("last", System.currentTimeMillis()).apply()
            tell(context, tr("Сохранено проектов: $saved из ${changed.size}", "Projects saved: $saved of ${changed.size}"))
        } catch (e: Exception) {
            if (prefs(context).getString("error", null) != e.message) {
                prefs(context).edit().putString("error", e.message).apply()
                tell(context, tr("Бэкап не удался: ${e.message}", "Backup failed: ${e.message}"))
            }
        }
    }

    fun missing(context: Context): List<Remote> {
        val settings = BuildSettings(context)
        if (!settings.signedIn) return emptyList()
        return list(GitHubApi(settings.token), "${settings.login}/$NAME")
            .filter { !File(projects(context), it.modId).exists() }
            .groupBy { it.modId }.map { (_, copies) -> copies.maxBy { it.name } }
    }

    fun restore(context: Context, items: List<Remote>): Int {
        val settings = BuildSettings(context)
        val api = GitHubApi(settings.token)
        val repo = "${settings.login}/$NAME"
        var done = 0
        items.forEachIndexed { i, item ->
            Notifications.backupProgress(context, i, items.size, item.modId)
            val temp = File(context.cacheDir, "restore-${item.name}")
            try {
                require(item.modId.matches(Regex("[a-z0-9_]+")))
                val target = File(projects(context), item.modId)
                if (target.exists()) return@forEachIndexed
                val r = api.request("GET", "/repos/$repo/git/blobs/${item.sha}", timeoutMs = 120_000)
                if (!r.ok) throw BuildException(tr("GitHub ответил ${r.code}", "GitHub returned ${r.code}"))
                val bytes = Base64.decode(r.json().getValue("content").jsonPrimitive.content, Base64.DEFAULT)
                temp.deleteRecursively()
                temp.mkdirs()
                ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        val file = File(temp, entry.name)
                        require(file.canonicalPath.startsWith(temp.canonicalPath + File.separator))
                        file.parentFile?.mkdirs()
                        file.outputStream().use { zip.copyTo(it) }
                    }
                }
                projects(context).mkdirs()
                if (temp.renameTo(target)) {
                    done++
                    prefs(context).edit()
                        .putString("name_$repo/${item.modId}", item.name)
                        .putString("stamp_$repo/${item.modId}", stamp(files(target)))
                        .apply()
                }
            } catch (e: Exception) {
            } finally {
                temp.deleteRecursively()
            }
        }
        Notifications.backupDone(context, tr("Перенесено проектов: $done из ${items.size}", "Projects transferred: $done of ${items.size}"))
        return done
    }

    fun restoreAsync(context: Context, items: List<Remote>, onDone: () -> Unit) {
        val app = context.applicationContext
        thread {
            restore(app, items)
            android.os.Handler(app.mainLooper).post(onDone)
        }
    }
}

class BackupJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            GitHubBackup.run(applicationContext)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false
}
