package dev.modforge.mdk

import dev.modforge.tr
import dev.modforge.editor.writeBytesSafe
import dev.modforge.data.Entry
import dev.modforge.data.LoaderDef
import dev.modforge.data.MappingOption
import dev.modforge.data.Mc
import dev.modforge.generator.ProjectConfig
import dev.modforge.generator.ProjectGenerator
import dev.modforge.generator.TemplateEngine
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import java.io.File

enum class Source(val id: String, val label: String) {
    MDK_NETWORK("mdk-network", tr("Официальный MDK, скачан сейчас", "Official MDK, just downloaded")),
    MDK_CACHE("mdk-cache", tr("Официальный MDK, сохранённая копия", "Official MDK, saved copy")),
    BUILTIN("builtin", tr("Встроенный шаблон", "Built-in template")),
}

class GenResult(val files: List<String>, val source: Source, val notes: List<String>)

class ProjectSource(
    private val generator: ProjectGenerator,
    private val rules: MdkRuleSet?,
    private val fetcher: MdkFetcher,
    private val json: Json,
) {
    private class Prepared(val files: Map<String, ByteArray>, val source: Source)

    suspend fun generate(
        cfg: ProjectConfig,
        loader: LoaderDef,
        entry: Entry,
        mapping: MappingOption?,
        outDir: File,
        useMdk: Boolean,
        onProgress: (progress: Float, label: String) -> Unit,
    ): GenResult {
        val notes = ArrayList<String>()
        if (useMdk) {
            onProgress(0f, tr("Загружаю официальный MDK…", "Downloading the official MDK…"))
            val prepared = prepareMdk(cfg, loader, entry, mapping, notes)
            if (prepared != null) {
                val written = write(prepared.files, outDir, onProgress)
                return GenResult(written, prepared.source, notes)
            }
            notes += tr("Использован встроенный шаблон.", "Used the built-in template.")
            Mc.newVersionNote(entry.mc)?.let { notes += it }
            if (loader.id == "forge" && Mc.isYearBased(entry.mc)) {
                notes += tr("Встроенный шаблон Forge для 26.x не соберётся: создайте проект заново, когда будет интернет.", "The built-in Forge template for 26.x won't build: recreate the project when you're online.")
            }
        }
        val written = generator.generate(cfg, loader, entry, mapping, outDir, onProgress)
        return GenResult(written, Source.BUILTIN, notes)
    }

    private fun prepareMdk(
        cfg: ProjectConfig,
        loader: LoaderDef,
        entry: Entry,
        mapping: MappingOption?,
        notes: MutableList<String>,
    ): Prepared? {
        val lr = rules?.loaders?.get(loader.id)
        if (lr == null) {
            notes += tr("Для ${loader.name} нет правил MDK.", "No MDK rules for ${loader.name}.")
            return null
        }
        var vars = generator.vars(cfg, loader, entry, mapping)
        if (loader.id == "fabric") vars = vars + ("ci_java" to "25")
        val urls = urlsFor(lr, vars)
        if (urls.isEmpty()) {
            notes += tr("Для ${loader.name} ${entry.mc} не удалось составить адрес MDK.", "Couldn't build the MDK URL for ${loader.name} ${entry.mc}.")
            return null
        }

        val errors = ArrayList<String>()
        val fetched = fetcher.fetch(loader.id, entry.mc, urls, errors)
        if (fetched == null) {
            notes += tr("MDK ${loader.name} ${entry.mc} недоступен", "MDK ${loader.name} ${entry.mc} is unavailable") +
                (errors.firstOrNull()?.let { " ($it)" } ?: "") + tr(" и сохранённой копии нет.", " and there is no saved copy.")
            return null
        }
        if (fetched.origin == MdkFetcher.Origin.CACHE) {
            notes += tr("Нет связи с источником${errors.firstOrNull()?.let { " ($it)" } ?: ""} — взята сохранённая копия MDK.", "Can't reach the source${errors.firstOrNull()?.let { " ($it)" } ?: ""} — using the saved MDK copy.")
        }

        val adapted = try {
            MdkAdapter(lr, json).adapt(fetched.files, vars)
        } catch (e: MdkException) {
            notes += tr("Структура MDK изменилась: ${e.message}.", "The MDK structure has changed: ${e.message}.")
            return null
        } catch (e: Exception) {
            notes += tr("Не удалось обработать MDK: ${e.message ?: e.javaClass.simpleName}.", "Couldn't process the MDK: ${e.message ?: e.javaClass.simpleName}.")
            return null
        }
        adapted.warnings.take(5).forEach { notes += it }
        if (adapted.warnings.size > 5) notes += tr("…и ещё ${adapted.warnings.size - 5} замечаний по MDK.", "…plus more MDK warnings: ${adapted.warnings.size - 5}")

        if (mapping != null) notes += tr("Маппинги определяет сам MDK — выбор «${mapping.name}» не применялся.", "The MDK defines the mappings itself — your choice “${mapping.name}” was not applied.")

        val files = LinkedHashMap<String, ByteArray>(adapted.files)
        val hasWrapper = "gradlew" in files
        for ((path, content) in generator.commonOverlay(vars, useWrapperCi = hasWrapper)) {
            if (path !in files) files[path] = content.toByteArray(Charsets.UTF_8)
        }
        val source = if (fetched.origin == MdkFetcher.Origin.NETWORK) Source.MDK_NETWORK else Source.MDK_CACHE
        return Prepared(files, source)
    }

    private fun urlsFor(lr: LoaderRules, vars: Map<String, String>): List<String> =
        lr.sources.mapNotNull { tpl ->
            try {
                TemplateEngine.render(tpl, vars)
            } catch (e: Exception) {
                null
            }
        }

    private suspend fun write(
        files: Map<String, ByteArray>,
        outDir: File,
        onProgress: (Float, String) -> Unit,
    ): List<String> {
        if (outDir.exists()) outDir.deleteRecursively()
        outDir.mkdirs()
        val root = outDir.canonicalPath + File.separator
        val written = ArrayList<String>(files.size)
        val total = files.size.coerceAtLeast(1)
        var i = 0
        for ((path, data) in files.entries.sortedBy { it.key }) {
            onProgress(i / total.toFloat(), path)
            val target = File(outDir, path)
            check(target.canonicalPath.startsWith(root)) { tr("Недопустимый путь: $path", "Invalid path: $path") }
            target.parentFile?.mkdirs()
            target.writeBytesSafe(data)
            written += path
            i++
            delay(20)
        }
        onProgress(1f, tr("Готово", "Done"))
        return written
    }
}
