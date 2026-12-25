package dev.modforge.mdk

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
    MDK_NETWORK("mdk-network", "Официальный MDK, скачан сейчас"),
    MDK_CACHE("mdk-cache", "Официальный MDK, сохранённая копия"),
    BUILTIN("builtin", "Встроенный шаблон"),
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
            onProgress(0f, "Загружаю официальный MDK…")
            val prepared = prepareMdk(cfg, loader, entry, mapping, notes)
            if (prepared != null) {
                val written = write(prepared.files, outDir, onProgress)
                return GenResult(written, prepared.source, notes)
            }
            notes += "Использован встроенный шаблон."
            Mc.newVersionNote(entry.mc)?.let { notes += it }
            if (loader.id == "forge" && Mc.isYearBased(entry.mc)) {
                notes += "Встроенный шаблон Forge для 26.x не соберётся: создайте проект заново, когда будет интернет."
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
            notes += "Для ${loader.name} нет правил MDK."
            return null
        }
        var vars = generator.vars(cfg, loader, entry, mapping)

        if (loader.id == "fabric") vars = vars + ("ci_java" to "25")
        val urls = urlsFor(lr, vars)
        if (urls.isEmpty()) {
            notes += "Для ${loader.name} ${entry.mc} не удалось составить адрес MDK."
            return null
        }

        val errors = ArrayList<String>()
        val fetched = fetcher.fetch(loader.id, entry.mc, urls, errors)
        if (fetched == null) {
            notes += "MDK ${loader.name} ${entry.mc} недоступен" +
                (errors.firstOrNull()?.let { " ($it)" } ?: "") + " и сохранённой копии нет."
            return null
        }
        if (fetched.origin == MdkFetcher.Origin.CACHE) {
            notes += "Нет связи с источником${errors.firstOrNull()?.let { " ($it)" } ?: ""} — взята сохранённая копия MDK."
        }

        val adapted = try {
            MdkAdapter(lr, json).adapt(fetched.files, vars)
        } catch (e: MdkException) {
            notes += "Структура MDK изменилась: ${e.message}."
            return null
        } catch (e: Exception) {
            notes += "Не удалось обработать MDK: ${e.message ?: e.javaClass.simpleName}."
            return null
        }
        adapted.warnings.take(5).forEach { notes += it }
        if (adapted.warnings.size > 5) notes += "…и ещё ${adapted.warnings.size - 5} замечаний по MDK."

        if (mapping != null) notes += "Маппинги определяет сам MDK — выбор «${mapping.name}» не применялся."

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
            check(target.canonicalPath.startsWith(root)) { "Недопустимый путь: $path" }
            target.parentFile?.mkdirs()
            target.writeBytes(data)
            written += path
            i++
            delay(20)
        }
        onProgress(1f, "Готово")
        return written
    }
}
