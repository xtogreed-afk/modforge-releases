package dev.modforge.build

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

data class RemoteConfig(
    val owner: String,
    val repo: String,
    val branch: String = "main",
    val token: String,

    val createIfMissing: Boolean = false,
) {
    companion object {
        private val PART = Regex("^[A-Za-z0-9._-]{1,100}$")

        fun parseRepo(text: String): Pair<String, String>? {
            val s = text.trim().removePrefix("https://github.com/").removePrefix("github.com/").removeSuffix(".git").trim('/')
            val p = s.split('/')
            return if (p.size == 2 && PART.matches(p[0]) && PART.matches(p[1])) p[0] to p[1] else null
        }
    }
}

data class BuildOutcome(
    val success: Boolean,
    val runUrl: String,

    val jars: List<File>,

    val failure: String?,
)

enum class Level { INFO, STEP, WARN, ERROR }

data class LogLine(val text: String, val level: Level = Level.INFO, val ts: Long = 0L)

data class StepState(val name: String, val status: String, val conclusion: String? = null) {
    val done get() = status == "completed"
    val running get() = status == "in_progress"
    val failed get() = conclusion == "failure"
}

interface BuildListener {
    fun log(line: LogLine)

    fun logAll(lines: List<LogLine>)

    fun steps(steps: List<StepState>)

    fun stageProgress(fraction: Float) {}
}

object RemoteBuilder {
    private const val MAX_FILE = 25L * 1024 * 1024
    private const val MAX_TOTAL = 90L * 1024 * 1024
    internal val SKIP_DIRS = setOf(".gradle", "build", ".idea", "run", ".git", ".kotlin")
    private val SKIP_FILES = setOf(".modforge.json", ".DS_Store")
    private val LOG_TS = Regex("^\uFEFF?\\d{4}-\\d\\d-\\d\\dT[\\d:.]+Z ")

    class Item(override val path: String, val file: File) : SyncFile

    private const val CACHE_MARK = "modforge-cache"
    private val CACHE_STEP = """
      # modforge-cache: состояние проекта между сборками, чтобы неизменённые задачи показывали UP-TO-DATE
      - name: Restore build state
        uses: actions/cache@v4
        with:
          path: |
            .gradle
            build
          key: mf-§{{ runner.os }}-§{{ hashFiles('**/*.gradle*', '**/gradle.properties') }}-§{{ github.sha }}
          restore-keys: |
            mf-§{{ runner.os }}-§{{ hashFiles('**/*.gradle*', '**/gradle.properties') }}-
            mf-§{{ runner.os }}-

      # Старые jar из кэша не нужны: в итоге должна остаться только свежая версия
      - name: Clean old jars
        run: rm -f build/libs/*.jar

""".replace("§", "$")

    private val DATAGEN_STEP = """      - name: Datagen
        run: |
          if grep -qs '"fabric-datagen"' src/main/resources/fabric.mod.json; then
            if grep -qs 'configureDataGeneration' build.gradle build.gradle.kts; then
              if [ -f gradlew ]; then sh gradlew runDatagen --no-daemon --stacktrace; else gradle runDatagen --no-daemon --stacktrace; fi
            else
              echo "::warning::Есть fabric-datagen, но в build.gradle нет fabricApi.configureDataGeneration"
            fi
          fi

"""

    private fun upgradeWorkflow(project: File): Boolean {
        val f = File(project, ".github/workflows/build.yml")
        if (!f.isFile) return false
        val old = f.readText(Charsets.UTF_8)
        val marker = "      - name: Build\n"
        var text = old
        if (CACHE_MARK !in text && marker in text) text = text.replace(marker, CACHE_STEP.trimStart('\n') + marker)

        val step = Regex("(?im)^[ \\t]*- name:[ \\t]*build[ \\t]*\\r?$").find(text)
        if ("- name: Datagen" !in text && step != null) {
            text = text.substring(0, step.range.first) + DATAGEN_STEP + text.substring(step.range.first)
        }
        if (text == old) return false
        f.writeText(text, Charsets.UTF_8)
        return true
    }

    private fun restoreGenerated(project: File, jars: List<File>): Int {
        fun text(path: String) = File(project, path).let { if (it.isFile) it.readText() else "" }
        if ("\"fabric-datagen\"" !in text("src/main/resources/fabric.mod.json")) return 0
        if ("configureDataGeneration" !in text("build.gradle") + text("build.gradle.kts")) return 0
        val jar = jars.firstOrNull { !it.name.endsWith("-sources.jar") } ?: return 0
        val target = File(project, "src/main/generated")
        val root = target.canonicalPath + File.separator
        java.util.zip.ZipFile(jar).use { zip ->
            val made = zip.entries().asSequence().filter { e ->
                !e.isDirectory && (e.name.startsWith("assets/") || e.name.startsWith("data/")) &&
                    !File(project, "src/main/resources/${e.name}").exists() &&
                    !File(project, "src/client/resources/${e.name}").exists()
            }.toList()
            if (made.isEmpty()) return 0

            File(target, "assets").deleteRecursively()
            File(target, "data").deleteRecursively()
            made.forEach { e ->
                val out = File(target, e.name)
                if (!out.canonicalPath.startsWith(root)) return@forEach
                out.parentFile?.mkdirs()
                zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
            }
            return made.size
        }
    }

    fun scan(project: File): List<Item> {
        val items = ArrayList<Item>()
        project.walkTopDown().onEnter { it == project || it.name !in SKIP_DIRS }.forEach { f ->
            if (f.isFile && f.name !in SKIP_FILES) items += Item(f.relativeTo(project).invariantSeparatorsPath, f)
        }
        return items.sortedBy { it.path }
    }

    fun collect(project: File): List<Item> {
        val items = ArrayList<Item>()
        var total = 0L
        project.walkTopDown().onEnter { it == project || it.name !in SKIP_DIRS }.forEach { f ->
            if (!f.isFile || f.name in SKIP_FILES) return@forEach
            if (f.length() > MAX_FILE) throw BuildException("Файл ${f.name} больше 25 МБ")
            total += f.length()
            if (total > MAX_TOTAL) throw BuildException("Проект больше 90 МБ")
            items += Item(f.relativeTo(project).invariantSeparatorsPath, f)
        }
        if (items.none { it.path == ".github/workflows/build.yml" }) {
            throw BuildException("В проекте нет .github/workflows/build.yml, собирать нечем")
        }
        return items.sortedBy { it.path }
    }

    private class Tracker(private val l: BuildListener) {
        private val before = listOf("Проверка репозитория", "Отправка файлов", "Коммит", "Запуск сборки")
        private val after = listOf("Скачивание jar")
        private var cur = 0
        private var remote: List<StepState> = emptyList()

        fun at(i: Int) { cur = i; emit() }
        fun remote(r: List<StepState>) { remote = r; emit() }

        private fun emit() {
            val list = ArrayList<StepState>()
            before.forEachIndexed { i, n -> list += local(n, i) }
            list += remote
            after.forEachIndexed { i, n -> list += local(n, before.size + 1 + i) }
            l.steps(list)
        }

        private fun local(name: String, idx: Int) = when {
            cur > idx -> StepState(name, "completed", "success")
            cur == idx -> StepState(name, "in_progress")
            else -> StepState(name, "queued")
        }
    }

    class Pushed(val sha: String, val shas: Map<String, String>, val changed: Int, val committed: Boolean)

    private suspend fun push(
        project: File, modId: String, cfg: RemoteConfig, api: GitHubApi, repoPath: String,
        commitMessage: String, skipIfSame: Boolean,
        listener: BuildListener, t: Tracker, sayFn: (String, Level) -> Unit,
    ): Pushed {
        fun say(text: String, level: Level = Level.INFO) = sayFn(text, level)

        t.at(0)
        say("Проверяю репозиторий ${cfg.owner}/${cfg.repo}")
        var repo = api.request("GET", repoPath)
        if (repo.code == 404 && cfg.createIfMissing) {
            say("Репозитория нет, создаю приватный ${cfg.repo}")
            val created = api.request("POST", "/user/repos", buildJsonObject {
                put("name", cfg.repo)
                put("private", true)
                put("description", "Мод, собранный в ModForge")
            })
            if (!created.ok) throw BuildException("Не удалось создать репозиторий (${created.code}): ${message(created)}")
            repo = api.request("GET", repoPath)
        }
        when {
            repo.code == 401 -> throw AuthExpiredException()
            repo.code == 404 -> throw BuildException("Репозиторий не найден или токен не видит его")
            !repo.ok -> throw BuildException("GitHub ответил ${repo.code}")
        }
        val canPush = repo.json()["permissions"]?.jsonObject?.get("push")?.jsonPrimitive?.contentOrNull
        if (canPush == "false") throw BuildException("У токена нет права записи в репозиторий")

        if (upgradeWorkflow(project)) say("Workflow обновлён: кэш сборки и датаген")
        val items = collect(project)

        say("Определяю ветку ${cfg.branch}")
        var head = headSha(api, repoPath, cfg.branch)
        if (head == null) {

            say("Репозиторий пуст, создаю первый коммит")
            val seed = api.request(
                "PUT", "$repoPath/contents/.modforge-seed",
                buildJsonObject {
                    put("message", "ModForge: начальный коммит")
                    put("content", Base64.getEncoder().encodeToString("seed\n".toByteArray()))
                    put("branch", cfg.branch)
                },
            )
            if (!seed.ok) throw BuildException("Не удалось создать первый коммит (${seed.code}): ${message(seed)}")
            head = headSha(api, repoPath, cfg.branch) ?: throw BuildException("Ветка ${cfg.branch} не появилась")
        }
        val parent: String = head

        t.at(1)

        say("Сверяю проект с репозиторием: файлов ${items.size}")
        val remote = remoteTree(api, repoPath, parent)
        val shas = HashMap<String, String>(items.size * 2)
        for (item in items) {
            coroutineContext.ensureActive()
            shas[item.path] = GitSync.blobSha(item.file)
        }
        var changedCount = -1
        val upload = GitSync.toUpload(items, shas, remote)
        if (remote == null) {
            say("Состав репозитория получить не удалось, отправляю все файлы")
        } else {
            val preview = GitSync.diffChanges(items, shas, remote)
            val changed = preview.count { it.sha != null }
            val removed = preview.count { it.sha == null }
            changedCount = changed + removed
            say("Изменено или новых: $changed, без изменений: ${items.size - changed}" + if (removed > 0) ", будет удалено: $removed" else "")
        }

        val doomed = remote?.let { r -> GitSync.diffChanges(items, shas, r).filter { it.sha == null && it.path != ".modforge-seed" }.map { it.path } }
        if (doomed == null || doomed.isNotEmpty()) {
            say("Жду подтверждения удаления файлов в репозитории", Level.WARN)
            if (!DeleteConfirm.ask("${cfg.owner}/${cfg.repo}", doomed.orEmpty())) throw BuildException("Отправка отменена: файлы в репозитории не тронуты")
        }
        if (upload.isNotEmpty()) say("Отправляю файлы: ${upload.size}")
        upload.forEachIndexed { i, item ->
            coroutineContext.ensureActive()
            val bytes = item.file.readBytes()
            val blob = api.request(
                "POST", "$repoPath/git/blobs",
                buildJsonObject {
                    put("content", Base64.getEncoder().encodeToString(bytes))
                    put("encoding", "base64")
                },
                timeoutMs = 60_000,
            )
            if (blob.code == 401) throw AuthExpiredException()
            if (!blob.ok) throw BuildException("Не загрузился ${item.path} (${blob.code}): ${message(blob)}")

            shas[item.path] = blob.json()["sha"]!!.jsonPrimitive.content
            if ((i + 1) % 20 == 0 || i + 1 == upload.size) say("Файлы: ${i + 1} из ${upload.size}")
            listener.stageProgress((i + 1f) / upload.size)
        }
        if (upload.isEmpty()) listener.stageProgress(1f)

        t.at(2)
        say("Создаю коммит")
        fun entry(c: TreeChange) = buildJsonObject {
            put("path", c.path)
            put("mode", c.mode)
            put("type", c.type)
            put("sha", c.sha?.let { JsonPrimitive(it) } ?: JsonNull)
        }
        var treeSha: String? = null
        if (remote != null) {
            val diff = GitSync.diffChanges(items, shas, remote)
            if (diff.isEmpty()) {
                if (skipIfSame) {
                    say("Репозиторий уже совпадает с проектом, коммит не нужен")
                    return Pushed(parent, shas, 0, false)
                }

                treeSha = remote.sha
            } else {
                val tr = api.request("POST", "$repoPath/git/trees", buildJsonObject {
                    put("base_tree", remote.sha)
                    put("tree", JsonArray(diff.map(::entry)))
                }, timeoutMs = 60_000)
                if (tr.code == 401) throw AuthExpiredException()
                if (tr.ok) treeSha = tr.json()["sha"]!!.jsonPrimitive.content
                else say("Дерево из различий не создалось (${tr.code}), отправляю полное", Level.WARN)
            }
        }
        if (treeSha == null) {

            val tree = api.request("POST", "$repoPath/git/trees", buildJsonObject {
                put("tree", JsonArray(GitSync.fullTree(items, shas).map(::entry)))
            }, timeoutMs = 60_000)
            if (tree.code == 401) throw AuthExpiredException()
            if (!tree.ok) throw BuildException("Не создалось дерево (${tree.code}): ${message(tree)}")
            treeSha = tree.json()["sha"]!!.jsonPrimitive.content
        }
        val finalTree: String = treeSha
        val commit = api.request("POST", "$repoPath/git/commits", buildJsonObject {
            put("message", commitMessage)
            put("tree", finalTree)
            put("parents", buildJsonArray { add(parent) })
        })
        if (!commit.ok) throw BuildException("Не создался коммит (${commit.code}): ${message(commit)}")
        val sha = commit.json()["sha"]!!.jsonPrimitive.content
        val ref = api.request("PATCH", "$repoPath/git/refs/heads/${cfg.branch}", buildJsonObject {
            put("sha", sha)
            put("force", false)
        })
        if (ref.code == 401) throw AuthExpiredException()
        if (!ref.ok) throw BuildException("Не обновилась ветка (${ref.code}): ${message(ref)}")
        say("Коммит ${sha.take(7)} отправлен в ${cfg.branch}", Level.STEP)
        return Pushed(sha, shas, changedCount, true)
    }

    suspend fun pushOnly(
        project: File,
        modId: String,
        cfg: RemoteConfig,
        listener: BuildListener,
        onPushed: (Map<String, String>) -> Unit = {},
        commitMessage: String = "ModForge: отправка проекта $modId [skip ci]",
    ): Pushed = withContext(Dispatchers.IO) {
        val api = GitHubApi(cfg.token)
        val repoPath = "/repos/${cfg.owner}/${cfg.repo}"
        val t = Tracker(listener)
        val p = push(project, modId, cfg, api, repoPath, commitMessage, true, listener, t) { text, level ->
            listener.log(LogLine(text, level, System.currentTimeMillis()))
        }
        onPushed(HashMap(p.shas))
        p
    }

    suspend fun build(
        project: File,
        modId: String,
        cfg: RemoteConfig,
        outDir: File,
        listener: BuildListener,

        onPushed: (Map<String, String>) -> Unit = {},
    ): BuildOutcome = withContext(Dispatchers.IO) {
        val api = GitHubApi(cfg.token)
        val repoPath = "/repos/${cfg.owner}/${cfg.repo}"
        val t = Tracker(listener)
        fun say(text: String, level: Level = Level.INFO) = listener.log(LogLine(text, level, System.currentTimeMillis()))

        val pushed = push(project, modId, cfg, api, repoPath, "ModForge: сборка проекта $modId", false, listener, t) { text, level -> say(text, level) }
        onPushed(HashMap(pushed.shas))
        val sha = pushed.sha

        t.at(3)
        say("Жду запуск сборки на GitHub")
        var run: JsonObject? = null
        for (attempt in 0 until 24) {
            coroutineContext.ensureActive()
            val r = api.request("GET", "$repoPath/actions/runs?head_sha=$sha&event=push")
            run = r.takeIf { it.ok }?.json()?.get("workflow_runs")?.jsonArray?.firstOrNull()?.jsonObject
            if (run != null) break
            delay(5_000)
        }
        val runObj = run ?: throw BuildException("Сборка не запустилась. Проверьте, что Actions включены в репозитории и у токена есть право Workflows")
        val runId = runObj["id"]!!.jsonPrimitive.content
        val runUrl = runObj["html_url"]?.jsonPrimitive?.contentOrNull ?: "https://github.com/${cfg.owner}/${cfg.repo}/actions/runs/$runId"
        say("Сборка запущена: $runUrl")

        t.at(4)
        var conclusion: String? = null
        var jobId: String? = null
        var failedStep: String? = null
        var lastRunning: String? = null
        val started = System.currentTimeMillis()
        try {
            while (System.currentTimeMillis() - started < 30 * 60_000L) {
                coroutineContext.ensureActive()
                val jobs = api.request("GET", "$repoPath/actions/runs/$runId/jobs")
                if (jobs.ok) {
                    val job = jobs.json()["jobs"]?.jsonArray?.firstOrNull()?.jsonObject
                    if (job != null) {
                        jobId = job["id"]?.jsonPrimitive?.contentOrNull
                        val steps = job["steps"]?.jsonArray?.map {
                            val o = it.jsonObject
                            StepState(
                                o["name"]?.jsonPrimitive?.contentOrNull ?: "?",
                                o["status"]?.jsonPrimitive?.contentOrNull ?: "queued",
                                o["conclusion"]?.jsonPrimitive?.contentOrNull,
                            )
                        }.orEmpty()
                        t.remote(steps)
                        steps.firstOrNull { it.running }?.name?.let { if (it != lastRunning) { lastRunning = it; say("Шаг: $it", Level.STEP) } }
                        failedStep = steps.firstOrNull { it.failed }?.name
                    }
                }
                val r = api.request("GET", "$repoPath/actions/runs/$runId")
                if (r.ok) {
                    val o = r.json()
                    if (o["status"]?.jsonPrimitive?.contentOrNull == "completed") {
                        conclusion = o["conclusion"]?.jsonPrimitive?.contentOrNull
                        break
                    }
                }
                delay(8_000)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { api.request("POST", "$repoPath/actions/runs/$runId/cancel") }
                say("Сборка на GitHub отменена", Level.WARN)
            }
            throw e
        }
        if (conclusion == null) throw BuildException("Сборка идёт дольше 30 минут, смотрите её на GitHub: $runUrl")

        val finalJobs = api.request("GET", "$repoPath/actions/runs/$runId/jobs")
        if (finalJobs.ok) {
            finalJobs.json()["jobs"]?.jsonArray?.firstOrNull()?.jsonObject?.let { job ->
                jobId = job["id"]?.jsonPrimitive?.contentOrNull ?: jobId
                val steps = job["steps"]?.jsonArray?.map {
                    val o = it.jsonObject
                    StepState(o["name"]?.jsonPrimitive?.contentOrNull ?: "?", o["status"]?.jsonPrimitive?.contentOrNull ?: "completed", o["conclusion"]?.jsonPrimitive?.contentOrNull)
                }.orEmpty()
                t.remote(steps)
                failedStep = steps.firstOrNull { it.failed }?.name ?: failedStep
            }
        }
        say("Сборка на GitHub завершилась: $conclusion", if (conclusion == "success") Level.STEP else Level.ERROR)
        jobId?.let { id ->
            runCatching { api.download("$repoPath/actions/jobs/$id/logs", 8 * 1024 * 1024) }.getOrNull()
                ?.let { listener.logAll(parseLog(String(it, Charsets.UTF_8))) }
        }
        if (conclusion != "success") {
            return@withContext BuildOutcome(false, runUrl, emptyList(), "Сборка завершилась: $conclusion" + (failedStep?.let { ". Упал шаг: $it" } ?: ""))
        }

        t.at(5)
        say("Скачиваю jar")
        val jars = downloadJars(api, repoPath, runId, sha, modId, outDir) { text, level -> say(text, level) }
        runCatching { restoreGenerated(project, jars) }
            .onSuccess { if (it > 0) say("Файлы датагена сохранены в src/main/generated: $it") }
            .onFailure { say("Не удалось сохранить файлы датагена: ${it.message}", Level.WARN) }
        t.at(6)
        say("Готово: ${jars.joinToString { it.name }}", Level.STEP)
        BuildOutcome(true, runUrl, jars, null)
    }

    internal fun downloadJars(
        api: GitHubApi, repoPath: String, runId: String, sha: String, modId: String, outDir: File,
        say: (String, Level) -> Unit,
    ): List<File> {
        val arts = api.request("GET", "$repoPath/actions/runs/$runId/artifacts")
        val list = arts.takeIf { it.ok }?.json()?.get("artifacts")?.jsonArray?.map { it.jsonObject }.orEmpty()
            .filter { it["expired"]?.jsonPrimitive?.contentOrNull != "true" }

        val art = list.firstOrNull { it["name"]?.jsonPrimitive?.contentOrNull == "$modId-jar" } ?: list.firstOrNull()
            ?: throw BuildException("Сборка прошла, но артефактов нет: шаг загрузки не нашёл jar в build/libs")
        if (art["name"]?.jsonPrimitive?.contentOrNull != "$modId-jar") say("Артефакт назван ${art["name"]?.jsonPrimitive?.contentOrNull}, беру его", Level.WARN)
        val zip = api.download("$repoPath/actions/artifacts/${art["id"]!!.jsonPrimitive.content}/zip")
        outDir.mkdirs()
        val jars = ArrayList<File>()
        ZipInputStream(ByteArrayInputStream(zip)).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val name = e.name.substringAfterLast('/')

                if (e.isDirectory || !name.endsWith(".jar") || name.isEmpty()) continue
                val dest = File(outDir, "${sha.take(7)}-$name")
                val tmp = File(outDir, "${dest.name}.part")
                tmp.outputStream().use { zis.copyTo(it) }
                dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }
                jars += dest
            }
        }
        if (jars.isEmpty()) throw BuildException("В артефакте нет jar-файлов")
        return jars
    }

    private fun remoteTree(api: GitHubApi, repoPath: String, commitSha: String): RemoteTree? {
        val c = api.request("GET", "$repoPath/git/commits/$commitSha")
        if (c.code == 401) throw AuthExpiredException()
        if (!c.ok) return null
        val treeSha: String = (try {
            c.json()["tree"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: BuildException) {
            null
        }) ?: return null
        val t = api.request("GET", "$repoPath/git/trees/$treeSha?recursive=1", timeoutMs = 60_000)
        if (t.code == 401) throw AuthExpiredException()
        if (!t.ok) return null
        return try {
            val j = t.json()
            if (j["truncated"]?.jsonPrimitive?.contentOrNull == "true") return null
            val entries = HashMap<String, RemoteEntry>()
            for (e in j["tree"]?.jsonArray.orEmpty()) {
                val o = e.jsonObject
                val type = o["type"]?.jsonPrimitive?.contentOrNull ?: continue
                if (type == "tree") continue
                val path = o["path"]?.jsonPrimitive?.contentOrNull ?: continue
                val sha = o["sha"]?.jsonPrimitive?.contentOrNull ?: continue
                entries[path] = RemoteEntry(o["mode"]?.jsonPrimitive?.contentOrNull.orEmpty(), type, sha)
            }
            RemoteTree(treeSha, entries)
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: BuildException) {
            null
        }
    }

    private fun headSha(api: GitHubApi, repoPath: String, branch: String): String? {
        val r = api.request("GET", "$repoPath/git/ref/heads/$branch")
        return when {
            r.ok -> r.json()["object"]?.jsonObject?.get("sha")?.jsonPrimitive?.contentOrNull

            r.code == 409 -> null
            r.code == 404 -> {
                val info = api.request("GET", repoPath)
                if (info.ok && (info.json()["size"]?.jsonPrimitive?.int ?: 0) == 0) null
                else throw BuildException("Ветки $branch нет в репозитории: создайте её на GitHub или укажите существующую")
            }
            else -> throw BuildException("GitHub ответил ${r.code}: ${message(r)}")
        }
    }

    private fun message(r: GitHubApi.Response): String =
        runCatching { r.json()["message"]?.jsonPrimitive?.contentOrNull }.getOrNull() ?: r.body.take(200)

    fun parseLog(text: String): List<LogLine> {
        val out = ArrayList<LogLine>()
        for (raw in text.lineSequence()) {
            val l = raw.replace(LOG_TS, "").trimEnd()
            if (l.isBlank() || l.startsWith("##[endgroup]")) continue
            out += when {
                l.startsWith("##[group]") -> LogLine(l.removePrefix("##[group]"), Level.STEP)
                l.startsWith("##[error]") -> LogLine(l.removePrefix("##[error]"), Level.ERROR)
                l.startsWith("##[warning]") -> LogLine(l.removePrefix("##[warning]"), Level.WARN)
                l.startsWith("warning:") || l.contains(" warning:") || l.startsWith("w: ") -> LogLine(l, Level.WARN)
                l.contains("error:") || l.startsWith("e: ") || l.contains("BUILD FAILED") || l.startsWith("FAILURE:") -> LogLine(l, Level.ERROR)
                else -> LogLine(l)
            }
        }
        return if (out.size > 5000) out.takeLast(5000) else out
    }
}
