package dev.modforge.editor

import dev.modforge.tr
import dev.modforge.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext

object IndexBuilder {
    private const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
    private val json = Json { ignoreUnknownKeys = true }
    private val KEEP_PREFIXES = listOf("net/minecraft/", "com/mojang/")
    private val ANON = Regex("""\$\d+""")

    class Unsupported(msg: String) : Exception(msg)

    fun target(filesDir: File, key: String) = File(File(filesDir, "index"), "$key.json")

    suspend fun build(
        filesDir: File,
        cacheDir: File,
        loaderId: String,
        mc: String,
        mappingId: String?,
        onProgress: (String, Float) -> Unit,
    ): Int = withContext(Dispatchers.IO) {
        val job = coroutineContext[Job]
        val key = ClassIndex.key(loaderId, mc, mappingId)
        val work = File(cacheDir, "index-build").apply { mkdirs() }

        fun check() { job?.ensureActive() }

        onProgress(tr("Ищу версию $mc", "Looking up version $mc"), 0.01f)
        val manifest = json.parseToJsonElement(Http.get(MANIFEST)).jsonObject
        val versionUrl = manifest["versions"]!!.jsonArray
            .map { it.jsonObject }
            .firstOrNull { it["id"]?.jsonPrimitive?.content == mc }
            ?.get("url")?.jsonPrimitive?.content
            ?: throw Unsupported(tr("Версия $mc не найдена в списке Mojang", "Version $mc not found in Mojang's list"))
        check()
        val downloads = json.parseToJsonElement(Http.get(versionUrl)).jsonObject["downloads"]!!.jsonObject
        val clientUrl = downloads["client"]!!.jsonObject["url"]!!.jsonPrimitive.content
        val mojangMapUrl = downloads["client_mappings"]?.jsonObject?.get("url")?.jsonPrimitive?.content

        val names: NameMap = when (mappingId) {
            "official", "mojmap", null -> {
                if (mojangMapUrl == null) IdentityMap
                else {
                    onProgress(tr("Скачиваю маппинги Mojang", "Downloading Mojang mappings"), 0.05f)
                    val f = File(work, "mojang-$mc.txt")
                    if (!f.isFile || f.length() == 0L) Http.download(mojangMapUrl, f) { _, _ -> check() }
                    check()
                    onProgress(tr("Читаю маппинги", "Reading mappings"), 0.12f)
                    ProguardMap.parse(f.readText(Charsets.UTF_8))
                }
            }
            "yarn" -> {
                onProgress(tr("Ищу Yarn для $mc", "Looking for Yarn for $mc"), 0.05f)
                val arr = json.parseToJsonElement(Http.get("https://meta.fabricmc.net/v2/versions/yarn/$mc")).jsonArray
                val ver = arr.firstOrNull()?.jsonObject?.get("version")?.jsonPrimitive?.content
                    ?: throw Unsupported(tr("Для $mc нет маппингов Yarn", "No Yarn mappings for $mc"))
                val jar = File(work, "yarn-$ver.jar")
                onProgress(tr("Скачиваю маппинги Yarn", "Downloading Yarn mappings"), 0.08f)
                if (!jar.isFile || jar.length() == 0L) {
                    Http.download("https://maven.fabricmc.net/net/fabricmc/yarn/$ver/yarn-$ver-mergedv2.jar", jar) { _, _ -> check() }
                }
                check()
                onProgress(tr("Читаю маппинги", "Reading mappings"), 0.12f)
                val text = ZipFile(jar).use { z ->
                    val e = z.getEntry("mappings/mappings.tiny") ?: throw Unsupported(tr("В архиве Yarn нет mappings.tiny", "The Yarn archive has no mappings.tiny"))
                    z.getInputStream(e).bufferedReader(Charsets.UTF_8).readText()
                }
                TinyMap.parse(text)
            }
            else -> throw Unsupported(tr("Для маппингов «$mappingId» индекс пока не поддерживается", "Indexing isn't supported for \"$mappingId\" mappings yet"))
        }
        check()

        val clientJar = File(work, "client-$mc.jar")
        if (!clientJar.isFile || clientJar.length() == 0L) {
            Http.download(clientUrl, clientJar) { done, total ->
                check()
                val frac = if (total > 0) done.toFloat() / total else 0.5f
                onProgress(tr("Скачиваю Minecraft $mc", "Downloading Minecraft $mc"), 0.15f + 0.45f * frac)
            }
        }
        check()

        onProgress(tr("Разбираю классы", "Parsing classes"), 0.62f)
        val raws = ArrayList<RawClass>()
        val total = ZipFile(clientJar).use { it.size() }.coerceAtLeast(1)
        var seen = 0
        ZipInputStream(clientJar.inputStream().buffered()).use { zin ->
            while (true) {
                val e = zin.nextEntry ?: break
                seen++
                if (seen % 400 == 0) {
                    check()
                    onProgress(tr("Разбираю классы", "Parsing classes"), 0.62f + 0.25f * (seen.toFloat() / total).coerceAtMost(1f))
                }
                if (e.isDirectory || !e.name.endsWith(".class") || e.name.startsWith("META-INF/")) continue
                val raw = ClassFileReader.read(zin.readBytes()) ?: continue
                val mapped = names.cls(raw.name)
                if (KEEP_PREFIXES.none { mapped.startsWith(it) }) continue
                if (ANON.containsMatchIn(mapped)) continue
                if (raw.access and 0x1000 != 0) continue
                if (mapped.endsWith("package-info") || mapped.endsWith("module-info")) continue
                raws += raw
            }
        }
        check()

        onProgress(tr("Собираю индекс", "Building index"), 0.9f)
        onProgress(tr("Добавляю API загрузчика", "Adding loader API"), 0.93f)
        val apiRaws = LoaderIndex.read(loaderId, mc, work)
        check()
        val apiNames = if ((loaderId == "fabric" || loaderId == "quilt") && names !== IdentityMap) {
            runCatching { LoaderIndex.intermediary(mc, work, names) }.getOrDefault(IdentityMap)
        } else IdentityMap
        val api = apiRaws.map { raw ->
            val c = toInfo(raw, apiNames)
            c.copy(
                fields = c.fields.filter { "class_" !in it.type },
                methods = c.methods.filter { m -> "class_" !in m.returns && m.params.none { "class_" in it } },
            )
        }
        val classes = (raws.map { toInfo(it, names) } + api).distinctBy { it.name }.sortedBy { it.name }
        val file = IndexFile(mc = mc, loader = loaderId, mapping = mappingId ?: "default", sample = false, classes = classes)
        val out = target(filesDir, key)
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".tmp")
        tmp.writeText(json.encodeToString(IndexFile.serializer(), file), Charsets.UTF_8)
        check()
        if (!tmp.renameTo(out)) { tmp.copyTo(out, overwrite = true); tmp.delete() }
        onProgress(tr("Готово", "Done"), 1f)
        classes.size
    }

    private fun display(t: String) = t.replace('$', '.')

    private fun toInfo(c: RawClass, names: NameMap): ClassInfo {
        val mappedName = names.cls(c.name)
        val kind = when {
            c.access and 0x2000 != 0 -> "a"
            c.access and 0x200 != 0 -> "i"
            c.access and 0x4000 != 0 -> "e"
            else -> "c"
        }
        val supers = (listOfNotNull(c.superName) + c.interfaces)
            .map { display(names.cls(it).replace('/', '.')) }
            .filter { it != "java.lang.Object" && it != "java.lang.Enum" && it != "java.lang.Record" }

        val fields = c.fields
            .filter { it.access and 0x1000 == 0 && (it.access and 0x1 != 0 || it.access and 0x4 != 0) }
            .map {
                FieldInfo(
                    name = names.field(c.name, it.name, it.desc),
                    type = display(Descriptors.field(it.desc, names::cls)),
                    static = it.access and 0x8 != 0,
                )
            }

        val methods = c.methods
            .filter {
                it.access and 0x1000 == 0 && it.access and 0x40 == 0 &&
                    (it.access and 0x1 != 0 || it.access and 0x4 != 0) &&
                    !it.name.startsWith("<") && !it.name.startsWith("lambda$")
            }
            .map {
                val p = Descriptors.parse(it.desc, names::cls)
                MethodInfo(
                    name = names.method(c.name, it.name, it.desc),
                    params = paramNames(p.params.map(::display)),
                    returns = display(p.ret),
                    static = it.access and 0x8 != 0,
                )
            }
            .distinctBy { it.name + it.params.joinToString(",") }

        return ClassInfo(display(mappedName.replace('/', '.')), kind, supers, fields, methods)
    }

    private fun paramNames(types: List<String>): List<String> {
        val used = HashMap<String, Int>()
        return types.map { t ->
            val simple = t.substringAfterLast('.').removeSuffix("[]")
            val arr = t.endsWith("[]")
            val base = when (t.removeSuffix("[]")) {
                "int" -> "i"; "long" -> "l"; "float" -> "f"; "double" -> "d"
                "boolean" -> "flag"; "byte" -> "b"; "short" -> "s"; "char" -> "c"
                else -> simple.replaceFirstChar { it.lowercase() }
            } + if (arr) "s" else ""
            val n = used.merge(base, 1, Int::plus)!!
            val name = if (n == 1) base else "$base$n"
            "$t $name"
        }
    }
}
