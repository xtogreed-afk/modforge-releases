package dev.modforge.generator

import dev.modforge.assetText
import dev.modforge.tr
import dev.modforge.editor.writeTextSafe
import android.content.res.AssetManager
import dev.modforge.data.Entry
import dev.modforge.data.LoaderDef
import dev.modforge.data.Mc
import dev.modforge.data.MappingOption
import dev.modforge.data.TemplateFile
import dev.modforge.data.TemplateManifest
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar

class ProjectGenerator(
    private val assets: AssetManager,
    private val manifest: TemplateManifest,
) {
    data class Planned(val from: String, val to: String)

    fun vars(cfg: ProjectConfig, loader: LoaderDef, entry: Entry, mapping: MappingOption?): Map<String, String> {
        val base = mapOf(
            "mod_id" to cfg.modId,
            "mod_name" to cfg.modName.trim(),
            "mod_version" to cfg.version,
            "package" to cfg.packageName,
            "package_path" to cfg.packageName.replace('.', '/'),
            "author" to cfg.author.trim(),
            "description" to cfg.description.trim().ifBlank { tr("Мод ${cfg.modName.trim()}", "${cfg.modName.trim()} mod") },
            "license" to cfg.license.trim(),
            "class_name" to Naming.className(cfg.modName, cfg.modId),
            "loader_id" to loader.id,
            "loader_name" to loader.name,
            "mc_version" to entry.mc,
            "java_version" to entry.java.toString(),
            "mappings_id" to (mapping?.id ?: ""),
            "mappings_name" to (mapping?.name ?: ""),
            "mappings_gradle" to (mapping?.snippet ?: ""),
            "year" to Calendar.getInstance().get(Calendar.YEAR).toString(),
        )
        return base + entry.vars + toolchainVars(loader.id, entry, base.getValue("mappings_gradle"))
    }

    private fun toolchainVars(loaderId: String, entry: Entry, mappings: String): Map<String, String> {
        val yearBased = Mc.isYearBased(entry.mc)
        val newLoom = loaderId == "fabric" && Mc.compareLoose(entry.vars["loom_version"].orEmpty(), "1.14") >= 0
        return mapOf(
            "loom_plugin" to when {
                yearBased -> "net.fabricmc.fabric-loom"
                newLoom -> "net.fabricmc.fabric-loom-remap"
                else -> "fabric-loom"
            },
            "fabric_dep" to if (yearBased) "implementation" else "modImplementation",
            "mappings_gradle" to if (yearBased) "" else mappings,
            "neo_meta" to if (Mc.compare(entry.mc, "1.20.5") >= 0) "neoforge.mods.toml" else "mods.toml",
            "ci_java" to if (newLoom) "25" else entry.java.toString(),
        )
    }

    private fun files(loaderId: String): List<TemplateFile> {
        val own = manifest.loaders[loaderId]
            ?: error(tr("В manifest.json нет шаблонов для загрузчика «$loaderId»", "manifest.json has no templates for loader “$loaderId”"))
        return manifest.common + own
    }

    fun commonOverlay(vars: Map<String, String>, useWrapperCi: Boolean): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (f in manifest.common) {
            val from = if (useWrapperCi && f.from == "common/github_build.yml.tpl") "common/github_build_wrapper.yml.tpl" else f.from
            out[TemplateEngine.render(f.to, vars)] = TemplateEngine.render(readTemplate(from), vars)
        }
        return out
    }

    fun plan(loader: LoaderDef, vars: Map<String, String>): List<Planned> =
        files(loader.id).map { Planned(it.from, TemplateEngine.render(it.to, vars)) }

    fun readTemplate(from: String): String =
        assets.open("templates/$from").bufferedReader(Charsets.UTF_8).use { it.readText() }
            .let { if (from.endsWith("lang_ru_ru.json.tpl")) it else assetText(it) }

    suspend fun generate(
        cfg: ProjectConfig,
        loader: LoaderDef,
        entry: Entry,
        mapping: MappingOption?,
        outDir: File,
        onProgress: (progress: Float, label: String) -> Unit,
    ): List<String> {
        val vars = vars(cfg, loader, entry, mapping)
        val plan = plan(loader, vars)

        if (outDir.exists()) outDir.deleteRecursively()
        outDir.mkdirs()
        val root = outDir.canonicalPath + File.separator

        val written = ArrayList<String>(plan.size)
        plan.forEachIndexed { i, p ->
            onProgress(i / plan.size.toFloat(), p.to)
            val target = File(outDir, p.to)
            check(target.canonicalPath.startsWith(root)) { tr("Недопустимый путь: ${p.to}", "Invalid path: ${p.to}") }
            target.parentFile?.mkdirs()
            target.writeTextSafe(TemplateEngine.render(readTemplate(p.from), vars))
            written += p.to
            delay(28)
        }
        onProgress(1f, tr("Готово", "Done"))
        return written
    }

    fun selfCheck(loader: LoaderDef, entry: Entry): List<String> {
        val cfg = ProjectConfig(
            loaderId = loader.id, mcVersion = entry.mc, mappingId = entry.mappings.firstOrNull()?.id,
            modId = "selfcheck", modName = "Self Check", packageName = "com.example.selfcheck",
            author = "tester",
        )
        val vars = vars(cfg, loader, entry, entry.mappings.firstOrNull())
        val errors = ArrayList<String>()
        for (f in files(loader.id)) {
            try {
                TemplateEngine.render(f.to, vars)
                TemplateEngine.render(readTemplate(f.from), vars)
            } catch (e: MissingVariableException) {
                errors += "${loader.id}/${entry.mc}: ${f.from} → ${e.message}"
            } catch (e: java.io.IOException) {
                errors += tr("${loader.id}/${entry.mc}: нет файла templates/${f.from}", "${loader.id}/${entry.mc}: file templates/${f.from} is missing")
            }
        }
        return errors
    }
}

fun formatTree(paths: List<String>): List<String> {
    val seen = HashSet<String>()
    val lines = ArrayList<String>()
    for (p in paths.sorted()) {
        val parts = p.split('/')
        var acc = ""
        parts.forEachIndexed { i, part ->
            acc = if (acc.isEmpty()) part else "$acc/$part"
            val indent = "  ".repeat(i)
            if (i == parts.lastIndex) lines += indent + part
            else if (seen.add(acc)) lines += "$indent$part/"
        }
    }
    return lines
}
