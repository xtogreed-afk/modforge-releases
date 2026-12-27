package dev.modforge.data

import dev.modforge.tr
import dev.modforge.Stats
import dev.modforge.editor.writeTextSafe
import android.app.Application
import dev.modforge.editor.AutoBackup
import dev.modforge.editor.Trash
import dev.modforge.build.BuildController
import dev.modforge.build.GitHubBackup
import dev.modforge.build.PendingBuild
import dev.modforge.build.SyncSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import dev.modforge.generator.ProjectConfig
import dev.modforge.generator.ProjectGenerator
import dev.modforge.generator.ZipExporter
import dev.modforge.mdk.GenResult
import dev.modforge.mdk.MdkFetcher
import dev.modforge.mdk.MdkRuleSet
import dev.modforge.mdk.ProjectSource
import dev.modforge.mdk.Source
import dev.modforge.notify.Notifications
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.OutputStream

class Repository(private val app: Application) {

    val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    val bundled: VersionMatrix by lazy { readAsset("version_matrix.json") }
    val manifest: TemplateManifest by lazy { readAsset("templates/manifest.json") }
    val generator: ProjectGenerator by lazy { ProjectGenerator(app.assets, manifest) }

    private val mdkFetcher by lazy { MdkFetcher(File(app.filesDir, "mdk_cache")) }

    val mdkRules: MdkRuleSet? by lazy { runCatching { readAsset<MdkRuleSet>("mdk_rules.json") }.getOrNull() }

    private val projectSource by lazy { ProjectSource(generator, mdkRules, mdkFetcher, json) }

    suspend fun generateProject(
        cfg: ProjectConfig,
        loader: LoaderDef,
        entry: Entry,
        mapping: MappingOption?,
        useMdk: Boolean,
        onProgress: (Float, String) -> Unit,
    ): GenResult {
        if (projectExists(cfg.modId)) withContext(Dispatchers.IO) { AutoBackup.beforeOverwrite(app) }
        if (useMdk) Notifications.mdkProgress(app, 0, 0, "${loader.name} ${entry.mc}")
        var downloaded = false
        try {
            val result = projectSource.generate(cfg, loader, entry, mapping, projectDir(cfg.modId), useMdk, onProgress)
            downloaded = result.source == Source.MDK_NETWORK
            Stats.event(app, "project_created", "loader" to loader.id, "mc_version" to entry.mc)
            return result
        } finally {
            if (downloaded) Notifications.mdkDone(app, tr("Скачан MDK ${loader.name} ${entry.mc}", "MDK downloaded: ${loader.name} ${entry.mc}"))
            else if (useMdk) Notifications.mdkCancel(app)
        }
    }

    fun cachedMdkCount(): Int = mdkFetcher.cachedCount()

    class PrefetchResult(val ok: Int, val failed: Int)

    fun prefetchMdks(perLoader: Int = 3, onProgress: (done: Int, total: Int, label: String) -> Unit): PrefetchResult {
        val rules = mdkRules ?: return PrefetchResult(0, 0)
        val jobs = matrix.loaders.flatMap { l -> l.entries.take(perLoader).map { l to it } }
            .filter { (l, _) -> rules.loaders.containsKey(l.id) }
        var ok = 0
        var failed = 0
        jobs.forEachIndexed { i, (loader, entry) ->
            onProgress(i, jobs.size, "${loader.name} ${entry.mc}")
            Notifications.mdkProgress(app, i, jobs.size, "${loader.name} ${entry.mc}")
            val vars = entry.vars + ("mc_version" to entry.mc)
            val urls = rules.loaders.getValue(loader.id).sources.mapNotNull {
                runCatching { dev.modforge.generator.TemplateEngine.render(it, vars) }.getOrNull()
            }
            val got = mdkFetcher.fetch(loader.id, entry.mc, urls, ArrayList())
            if (got != null && got.origin == MdkFetcher.Origin.NETWORK) ok++ else failed++
        }
        onProgress(jobs.size, jobs.size, tr("Готово", "Done"))
        Notifications.mdkDone(app, if (failed == 0) tr("Скачано: $ok", "Downloaded: $ok") else tr("Скачано $ok, не удалось $failed", "Downloaded $ok, failed $failed"))
        return PrefetchResult(ok, failed)
    }

    private val cacheFile get() = File(app.filesDir, "version_matrix_live.json")

    private val _matrix = MutableStateFlow(loadMatrix())

    val matrixFlow: StateFlow<VersionMatrix> = _matrix.asStateFlow()
    val matrix: VersionMatrix get() = _matrix.value

    private inline fun <reified T> readAsset(name: String): T =
        json.decodeFromString(app.assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() })

    private fun loadMatrix(): VersionMatrix {
        val cached = runCatching { json.decodeFromString<VersionMatrix>(cacheFile.readText(Charsets.UTF_8)) }.getOrNull()
        if (cached == null || cached.schema != bundled.schema) return bundled
        val known = bundled.loaders.map { it.id }.toSet()
        val loaders = cached.loaders.filter { it.id in known }
        return if (loaders.isNotEmpty()) cached.copy(loaders = loaders) else bundled
    }

    suspend fun refreshVersions(): LiveVersions.Result {
        val result = try {
            LiveVersions(json).fetch(matrix)
        } catch (e: Exception) {
            return LiveVersions.Result(matrix, listOf(e.message ?: e.toString()))
        }
        if (result.matrix.source == "live") {
            runCatching { cacheFile.writeTextSafe(json.encodeToString(result.matrix)) }
            _matrix.value = result.matrix
            Notifications.onMatrix(app, result.matrix)
        }
        return result
    }

    val projectsRoot: File
        get() = File(app.filesDir, "projects").also { it.mkdirs() }

    fun projectDir(modId: String) = File(projectsRoot, modId)

    fun projectExists(modId: String) = projectDir(modId).isDirectory

    fun deleteProjects(ids: List<String>) {
        if (BuildController.running && BuildController.modId in ids) {
            throw IOException(tr("идёт сборка ${BuildController.modId}, дождитесь конца", "${BuildController.modId} is building, wait for it to finish"))
        }
        AutoBackup.beforeOverwrite(app)
        val pending = PendingBuild.file(app.filesDir)
        if (PendingBuild.load(pending)?.modId in ids) pending.delete()
        ids.forEach { id ->
            if (!projectDir(id).deleteRecursively()) throw IOException(tr("не удалось удалить $id", "couldn't delete $id"))
            Trash.of(app.filesDir, id).clear()
            SyncSnapshot.file(app.filesDir, id).delete()
            GitHubBackup.forget(app, id)
        }
    }

    fun saveMeta(meta: ProjectMeta) {
        File(projectDir(meta.config.modId), ZipExporter.META_FILE)
            .writeTextSafe(json.encodeToString(meta))
    }

    fun loadMeta(modId: String): ProjectMeta? = runCatching {
        json.decodeFromString<ProjectMeta>(File(projectDir(modId), ZipExporter.META_FILE).readText(Charsets.UTF_8))
    }.getOrNull()

    fun listProjects(): List<ProjectMeta> =
        projectsRoot.listFiles { f -> f.isDirectory }.orEmpty()
            .mapNotNull { dir ->
                runCatching {
                    json.decodeFromString<ProjectMeta>(File(dir, ZipExporter.META_FILE).readText(Charsets.UTF_8))
                }.getOrNull()
            }
            .sortedByDescending { it.createdAt }

    fun exportZip(modId: String, out: OutputStream): Int = ZipExporter.zip(projectDir(modId), out)

    fun selfCheck(): List<String> =
        bundled.loaders.flatMap { loader ->
            loader.entries.take(1).flatMap { generator.selfCheck(loader, it) }
        }
}
