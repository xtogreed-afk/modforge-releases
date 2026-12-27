package dev.modforge.editor

import dev.modforge.tr
import dev.modforge.data.ProjectMeta
import dev.modforge.generator.ProjectConfig
import dev.modforge.generator.Validators
import dev.modforge.generator.ZipExporter
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object ProjectTransfer {
    private const val MAX_FILES = 20_000
    private const val MAX_BYTES = 512L * 1024 * 1024
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = true }

    class Result(val added: List<String>, val skipped: List<String>)

    fun export(project: File, out: OutputStream): Int = export(listOf(project), out)

    fun export(projects: List<File>, out: OutputStream): Int {
        var count = 0
        ZipOutputStream(out.buffered()).use { zip ->
            projects.forEach { project ->
                project.walkTopDown()
                    .onEnter { it == project || (!Files.isSymbolicLink(it.toPath()) && !(it.parentFile == project && it.name in Backup.SKIP)) }
                    .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                    .forEach { f ->
                        zip.putNextEntry(ZipEntry("${project.name}/${f.relativeTo(project).invariantSeparatorsPath}"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
            }
        }
        return count
    }

    fun import(input: InputStream, projectsRoot: File, tempParent: File): Result {
        val temp = File(tempParent, "import-${System.nanoTime()}")
        try {
            unzip(input, temp)
            val roots = ArrayList<File>()
            temp.walkTopDown()
                .onEnter { dir ->
                    val root = isProject(dir)
                    if (root) roots += dir
                    !root
                }
                .forEach { _ -> }
            if (roots.isEmpty()) throw IOException(tr("в архиве нет проекта (нужен build.gradle)", "no project in the archive (build.gradle required)"))
            val added = ArrayList<String>()
            val skipped = ArrayList<String>()
            for (dir in roots) {
                val meta = try {
                    readMeta(dir) ?: guessMeta(dir)
                } catch (e: Exception) {
                    skipped += "${dir.name}: ${e.message}"
                    continue
                }
                val id = meta.config.modId
                val target = File(projectsRoot, id)
                if (Validators.modId(id) != null) {
                    skipped += tr("$id: неподходящий ID мода", "$id: invalid mod ID")
                } else if (target.exists()) {
                    skipped += tr("$id: такой проект уже есть", "$id: project already exists")
                } else {
                    Backup.SKIP.forEach { File(dir, it).deleteRecursively() }
                    val files = dir.walkTopDown().count { it.isFile && it.name != ZipExporter.META_FILE }
                    File(dir, ZipExporter.META_FILE).writeText(json.encodeToString(meta.copy(fileCount = files)))
                    projectsRoot.mkdirs()
                    if (dir.renameTo(target)) added += id else skipped += tr("$id: не удалось сохранить", "$id: couldn't save")
                }
            }
            return Result(added, skipped)
        } finally {
            temp.deleteRecursively()
        }
    }

    private fun isProject(dir: File) =
        File(dir, ZipExporter.META_FILE).isFile || File(dir, "build.gradle").isFile || File(dir, "build.gradle.kts").isFile

    private fun unzip(input: InputStream, into: File) {
        into.mkdirs()
        val base = into.canonicalPath + File.separator
        var files = 0
        var bytes = 0L
        val buffer = ByteArray(64 * 1024)
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val file = File(into, entry.name)
                if (!file.canonicalPath.startsWith(base)) throw IOException(tr("небезопасный путь в архиве", "unsafe path in archive"))
                if (entry.isDirectory) continue
                if (++files > MAX_FILES) throw IOException(tr("слишком много файлов", "too many files"))
                file.parentFile?.mkdirs()
                file.outputStream().use { out ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        bytes += n
                        if (bytes > MAX_BYTES) throw IOException(tr("архив слишком большой", "archive is too large"))
                        out.write(buffer, 0, n)
                    }
                }
            }
        }
    }

    private fun readMeta(dir: File): ProjectMeta? {
        val file = File(dir, ZipExporter.META_FILE)
        return if (file.isFile) json.decodeFromString<ProjectMeta>(file.readText()) else null
    }

    private fun guessMeta(dir: File): ProjectMeta {
        val props = Properties()
        File(dir, "gradle.properties").takeIf { it.isFile }?.reader()?.use { props.load(it) }
        fun prop(vararg keys: String) = keys.firstNotNullOfOrNull { props.getProperty(it)?.trim()?.ifEmpty { null } }
        val res = File(dir, "src/main/resources")
        val quilt = File(res, "quilt.mod.json")
        val fabric = File(res, "fabric.mod.json")
        val neo = File(res, "META-INF/neoforge.mods.toml")
        val forge = File(res, "META-INF/mods.toml")
        val (loaderId, loaderName) = when {
            quilt.isFile -> "quilt" to "Quilt"
            fabric.isFile -> "fabric" to "Fabric"
            neo.isFile || prop("neo_version") != null -> "neoforge" to "NeoForge"
            forge.isFile -> "forge" to "Forge"
            else -> throw IOException(tr("не понял, какой это загрузчик", "couldn't identify the loader"))
        }
        val mc = prop("minecraft_version") ?: throw IOException(tr("в gradle.properties нет minecraft_version", "no minecraft_version in gradle.properties"))
        val fabricJson = if (fabric.isFile) runCatching { json.parseToJsonElement(fabric.readText()) as JsonObject }.getOrNull() else null
        fun field(name: String) = (fabricJson?.get(name) as? JsonPrimitive)?.content
        val id = prop("mod_id", "archives_base_name") ?: field("id") ?: throw IOException(tr("не найден ID мода", "mod ID not found"))
        fun clean(s: String) = s.filter { it >= ' ' && it != '"' && it != '\\' && it != '$' }.trim().take(64)
        val config = ProjectConfig(
            loaderId = loaderId,
            mcVersion = mc,
            modId = id,
            modName = clean(prop("mod_name") ?: field("name") ?: id).ifEmpty { id },
            packageName = prop("mod_group_id", "maven_group") ?: "com.example.$id",
            version = prop("mod_version") ?: "1.0.0",
            author = clean(prop("mod_authors") ?: "").ifEmpty { "Unknown" },
        )
        return ProjectMeta(config, loaderName, System.currentTimeMillis(), 0)
    }
}
