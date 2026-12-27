package dev.modforge.data

import dev.modforge.tr
import dev.modforge.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LiveVersions(private val json: Json) {

    data class Result(val matrix: VersionMatrix, val warnings: List<String>)

    private fun obj(s: String): JsonObject = json.parseToJsonElement(s).jsonObject
    private fun arr(s: String): JsonArray = json.parseToJsonElement(s).jsonArray
    private fun JsonObject.str(k: String): String? = this[k]?.jsonPrimitive?.contentOrNull
    private fun xmlVersions(xml: String): List<String> =
        Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }.toList()
    private fun xmlTag(xml: String, tag: String): String? =
        Regex("<$tag>([^<]+)</$tag>").find(xml)?.groupValues?.get(1)

    private suspend fun fetch(url: String): String = withContext(Dispatchers.IO) { Http.get(url) }

    suspend fun fetch(base: VersionMatrix): Result = coroutineScope {
        val gradleLive = async {
            runCatching { obj(fetch("https://services.gradle.org/versions/current")).str("version") }.getOrNull()
        }
        val fabric = async { runCatching { fabric(base.loader("fabric"), gradleLive.await()) } }
        val forge = async { runCatching { forge(base.loader("forge")) } }
        val neo = async { runCatching { neoforge(base.loader("neoforge")) } }

        val warnings = ArrayList<String>()
        fun pick(name: String, r: kotlin.Result<LoaderDef>, old: LoaderDef?): LoaderDef? {
            return r.getOrElse {
                warnings += "$name: ${it.message ?: it::class.simpleName}"
                old
            }
        }
        val loaders = listOfNotNull(
            pick("Fabric", fabric.await(), base.loader("fabric")),
            pick("Forge", forge.await(), base.loader("forge")),
            pick("NeoForge", neo.await(), base.loader("neoforge")),
        )
        val live = warnings.size < 3
        Result(
            VersionMatrix(
                schema = base.schema,
                snapshot = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()),
                loaders = loaders,
                source = if (live) "live" else base.source,
                updatedAt = if (live) System.currentTimeMillis() else base.updatedAt,
            ),
            warnings,
        )
    }

    private fun VersionMatrix.loader(id: String) = loaders.firstOrNull { it.id == id }

    private fun joinNotes(vararg n: String?) = n.filterNotNull().joinToString(" ").ifBlank { null }

    private suspend fun fabric(base: LoaderDef?, gradleLive: String?): LoaderDef = coroutineScope {
        requireNotNull(base) { tr("нет описания загрузчика", "no loader description") }
        val games = async { arr(fetch("https://meta.fabricmc.net/v2/versions/game")) }
        val loaders = async { arr(fetch("https://meta.fabricmc.net/v2/versions/loader")) }
        val yarn = async { arr(fetch("https://meta.fabricmc.net/v2/versions/yarn")) }
        val api = async { fetch("https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/maven-metadata.xml") }
        val loom = async {
            runCatching { fetch("https://maven.fabricmc.net/net/fabricmc/fabric-loom/maven-metadata.xml") }.getOrNull()
        }

        val stableGames = games.await().map { it.jsonObject }
            .filter { it["stable"]?.jsonPrimitive?.booleanOrNull == true }
            .mapNotNull { it.str("version") }
            .filter { Mc.isRelease(it) && Mc.compare(it, "1.18.2") >= 0 }
            .toSet()

        val loaderVersion = loaders.await().map { it.jsonObject }
            .firstOrNull { it["stable"]?.jsonPrimitive?.booleanOrNull == true }?.str("version")
            ?: error(tr("нет стабильного загрузчика", "no stable loader"))

        val bestYarn = HashMap<String, Pair<Int, String>>()
        for (e in yarn.await().map { it.jsonObject }) {
            val g = e.str("gameVersion") ?: continue
            val v = e.str("version") ?: continue
            val b = e["build"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0
            if (bestYarn[g]?.first?.let { it < b } != false) bestYarn[g] = b to v
        }

        val bestApi = HashMap<String, String>()
        for (v in xmlVersions(api.await())) {
            val mc = v.substringAfter('+', "")
            if (mc.isEmpty() || mc !in stableGames) continue
            if (bestApi[mc]?.let { Mc.compareLoose(it, v) < 0 } != false) bestApi[mc] = v
        }

        val loomVersion = loom.await()?.let { xmlTag(it, "release") }
            ?: base.entries.firstOrNull()?.vars?.get("loom_version") ?: error(tr("не найден Loom", "Loom not found"))

        val entries = bestApi.keys.sortedWith { a, b -> Mc.compare(b, a) }.map { mc ->
            val y = bestYarn[mc]?.second
            val mappings = buildList {
                if (y != null) add(MappingOption("yarn", "Yarn", "mappings \"net.fabricmc:yarn:\${project.yarn_mappings}:v2\""))
                add(MappingOption("mojmap", "Mojang (official)", if (Mc.isYearBased(mc)) "" else "mappings loom.officialMojangMappings()"))
            }
            Entry(
                mc = mc,
                java = Mc.java(mc),
                note = joinNotes(
                    Mc.newVersionNote(mc),
                    if (y == null) tr("Для этой версии нет Yarn: используются маппинги Mojang.", "No Yarn for this version: using Mojang mappings.") else null,
                ),
                isNew = Mc.beyondTested(mc),
                vars = mapOf(
                    "gradle_version" to (gradleLive ?: "8.14.3"),
                    "recipes_dir" to Mc.recipesDir(mc),
                    "loot_dir" to Mc.lootDir(mc),
                    "loader_version" to loaderVersion,
                    "loom_version" to loomVersion,
                    "fabric_version" to bestApi.getValue(mc),
                    "yarn_mappings" to (y ?: ""),
                ),
                mappings = mappings,
            )
        }
        require(entries.isNotEmpty()) { tr("пустой список версий", "empty version list") }
        base.copy(entries = entries)
    }

    private suspend fun forge(base: LoaderDef?): LoaderDef {
        requireNotNull(base) { tr("нет описания загрузчика", "no loader description") }
        val promosRoot = obj(fetch("https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json"))
        val promos = promosRoot["promos"]!!.jsonObject
        val rec = HashMap<String, String>()
        val latest = HashMap<String, String>()
        for ((k, v) in promos) {
            val mc = k.substringBeforeLast('-')
            val value = v.jsonPrimitive.contentOrNull ?: continue
            when (k.substringAfterLast('-')) {
                "recommended" -> rec[mc] = value
                "latest" -> latest[mc] = value
            }
        }
        val mcs = (rec.keys + latest.keys).filter { Mc.isRelease(it) && Mc.compare(it, "1.20.1") >= 0 }
        val entries = mcs.sortedWith { a, b -> Mc.compare(b, a) }.map { mc ->
            val ver = rec[mc] ?: latest.getValue(mc)
            val major = ver.substringBefore('.')
            val pack = Mc.packFormat(mc)
            Entry(
                mc = mc,
                java = Mc.java(mc),
                note = joinNotes(
                    Mc.newVersionNote(mc),
                    if (rec[mc] == null) tr("У этой версии нет «рекомендованной» сборки Forge — взята последняя.", "This version has no \"recommended\" Forge build, so the latest one was used.") else null,
                    if (!pack.second) tr("pack_format подставлен приблизительно — проверьте pack.mcmeta.", "pack_format is approximate. Check pack.mcmeta.") else null,
                ),
                isNew = Mc.beyondTested(mc),
                vars = mapOf(
                    "gradle_version" to "8.8",
                    "recipes_dir" to Mc.recipesDir(mc),
                    "loot_dir" to Mc.lootDir(mc),
                    "forge_version" to ver,
                    "fg_plugin" to "[6.0.24,6.2)",
                    "loader_range" to "[$major,)",
                    "forge_range" to "[$major,)",
                    "mc_range" to "[$mc,${Mc.nextMinor(mc)})",
                    "pack_format" to pack.first.toString(),
                ),
                mappings = listOf(MappingOption("official", "Mojang (official)")),
            )
        }
        require(entries.isNotEmpty()) { tr("пустой список версий", "empty version list") }
        return base.copy(entries = entries)
    }

    private fun neoToMc(v: String): String? {
        val core = v.substringBefore('-').substringBefore('+')
        val p = core.split('.').map { it.toIntOrNull() ?: return null }
        if (p.size < 2) return null
        return when (p[0]) {
            in 26..39 -> {
                val patch = p.getOrElse(2) { 0 }
                if (patch != 0) "${p[0]}.${p[1]}.$patch" else "${p[0]}.${p[1]}"
            }
            in 20..25 -> if (p[1] != 0) "1.${p[0]}.${p[1]}" else "1.${p[0]}"
            else -> null
        }
    }

    private suspend fun neoforge(base: LoaderDef?): LoaderDef = coroutineScope {
        requireNotNull(base) { tr("нет описания загрузчика", "no loader description") }
        val list = async { fetch("https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge") }
        val mdg = async {
            runCatching {
                fetch("https://maven.neoforged.net/releases/net/neoforged/moddev/net.neoforged.moddev.gradle.plugin/maven-metadata.xml")
            }.getOrNull()
        }
        val versions = Regex("\"(\\d+\\.\\d+\\.\\d+(?:\\.\\d+)?[^\"]*)\"").findAll(list.await()).map { it.groupValues[1] }.toList()
        val moddev = mdg.await()?.let { xmlTag(it, "release") }
            ?: base.entries.firstOrNull()?.vars?.get("moddev_version") ?: error(tr("не найден ModDevGradle", "ModDevGradle not found"))

        val byMc = HashMap<String, MutableList<String>>()
        for (v in versions) {
            val mc = neoToMc(v) ?: continue
            if (Mc.isRelease(mc) && Mc.compare(mc, "1.20.2") >= 0) byMc.getOrPut(mc) { ArrayList() }.add(v)
        }
        val entries = byMc.keys.sortedWith { a, b -> Mc.compare(b, a) }.map { mc ->
            val all = byMc.getValue(mc)
            val stable = all.filter { !it.contains('-') }
            val chosen = (stable.ifEmpty { all }).maxWithOrNull { a, b -> Mc.compareLoose(a, b) }!!
            val isBeta = chosen.contains('-')
            val p = Mc.parts(chosen.substringBefore('-'))
            val neoRange = if (p[0] >= 26) "[${p[0]}.${p[1]},)" else "[${p[0]}.${p[1]},)"
            Entry(
                mc = mc,
                java = Mc.java(mc),
                note = joinNotes(
                    Mc.newVersionNote(mc),
                    if (isBeta) tr("Для этой версии у NeoForge пока только бета-сборки.", "NeoForge only has beta builds for this version so far.") else null,
                ),
                isNew = Mc.beyondTested(mc),
                vars = mapOf(
                    "gradle_version" to if (Mc.isYearBased(mc)) "9.2.1" else "8.14.3",
                    "recipes_dir" to Mc.recipesDir(mc),
                    "loot_dir" to Mc.lootDir(mc),
                    "neo_version" to chosen,
                    "moddev_version" to moddev,
                    "loader_range" to "[1,)",
                    "neo_range" to neoRange,
                    "mc_range" to "[$mc,${Mc.nextMinor(mc)})",
                ),
                mappings = listOf(MappingOption("official", "Mojang (official)")),
            )
        }
        require(entries.isNotEmpty()) { tr("пустой список версий", "empty version list") }
        base.copy(entries = entries)
    }
}
