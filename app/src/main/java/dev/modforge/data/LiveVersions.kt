package dev.modforge.data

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
        val quilt = async { runCatching { quilt(base.loader("quilt")) } }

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
            pick("Quilt", quilt.await(), base.loader("quilt")),
        )
        val live = warnings.size < 4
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
        requireNotNull(base) { "нет описания загрузчика" }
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
            ?: error("нет стабильного загрузчика")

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
            ?: base.entries.firstOrNull()?.vars?.get("loom_version") ?: error("не найден Loom")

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
                    if (y == null) "Для этой версии нет Yarn: используются маппинги Mojang." else null,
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
        require(entries.isNotEmpty()) { "пустой список версий" }
        base.copy(entries = entries)
    }

    private suspend fun forge(base: LoaderDef?): LoaderDef {
        requireNotNull(base) { "нет описания загрузчика" }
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
                    if (rec[mc] == null) "У этой версии нет «рекомендованной» сборки Forge — взята последняя." else null,
                    if (!pack.second) "pack_format подставлен приблизительно — проверьте pack.mcmeta." else null,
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
        require(entries.isNotEmpty()) { "пустой список версий" }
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
        requireNotNull(base) { "нет описания загрузчика" }
        val list = async { fetch("https://maven.neoforged.net/api/maven/versions/releases/net/neoforged/neoforge") }
        val mdg = async {
            runCatching {
                fetch("https://maven.neoforged.net/releases/net/neoforged/moddev/net.neoforged.moddev.gradle.plugin/maven-metadata.xml")
            }.getOrNull()
        }

        val versions = Regex("\"(\\d+\\.\\d+\\.\\d+(?:\\.\\d+)?[^\"]*)\"").findAll(list.await()).map { it.groupValues[1] }.toList()
        val moddev = mdg.await()?.let { xmlTag(it, "release") }
            ?: base.entries.firstOrNull()?.vars?.get("moddev_version") ?: error("не найден ModDevGradle")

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
                    if (isBeta) "Для этой версии у NeoForge пока только бета-сборки." else null,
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
        require(entries.isNotEmpty()) { "пустой список версий" }
        base.copy(entries = entries)
    }

    private suspend fun quilt(base: LoaderDef?): LoaderDef = coroutineScope {
        requireNotNull(base) { "нет описания загрузчика" }
        val games = async { arr(fetch("https://meta.quiltmc.org/v3/versions/game")) }
        val loaders = async { arr(fetch("https://meta.quiltmc.org/v3/versions/loader")) }
        val qsl = async {
            arr(fetch("https://api.modrinth.com/v2/project/qsl/version?loaders=%5B%22quilt%22%5D"))
        }
        val maps = async {
            runCatching {
                fetch("https://maven.quiltmc.org/repository/release/org/quiltmc/quilt-mappings/maven-metadata.xml")
            }.getOrNull()
        }
        val loom = async {
            runCatching { fetch("https://maven.quiltmc.org/repository/release/org/quiltmc/loom/maven-metadata.xml") }
                .getOrNull()
        }

        val stableGames = games.await().map { it.jsonObject }
            .filter { it["stable"]?.jsonPrimitive?.booleanOrNull == true }
            .mapNotNull { it.str("version") }
            .filter { Mc.isRelease(it) && Mc.compare(it, "1.20.1") >= 0 }.toSet()

        val loaderVersions = loaders.await().mapNotNull { it.jsonObject.str("version") }
        val loaderVersion = loaderVersions.firstOrNull { !it.contains('-') } ?: loaderVersions.firstOrNull()
            ?: error("нет загрузчика")

        val qfapi = HashMap<String, String>()
        for (e in qsl.await().map { it.jsonObject }) {
            val vn = e.str("version_number") ?: continue
            for (g in e["game_versions"]?.jsonArray.orEmpty()) {
                val mc = g.jsonPrimitive.contentOrNull ?: continue
                if (mc in stableGames && mc !in qfapi) qfapi[mc] = vn
            }
        }

        val bestMap = HashMap<String, Pair<Int, String>>()
        maps.await()?.let { xml ->
            for (v in xmlVersions(xml)) {
                val mc = v.substringBefore('+')
                val b = v.substringAfter("build.", "").toIntOrNull() ?: continue
                if (bestMap[mc]?.first?.let { it < b } != false) bestMap[mc] = b to v
            }
        }

        val loomVersion = loom.await()?.let { xmlTag(it, "release") }
            ?: base.entries.firstOrNull()?.vars?.get("loom_version") ?: "1.9.+"

        val entries = qfapi.keys.sortedWith { a, b -> Mc.compare(b, a) }.map { mc ->
            val qm = bestMap[mc]?.second
            Entry(
                mc = mc,
                java = Mc.java(mc),
                note = joinNotes(
                    "Quilt: версии берутся из официальных API, но шаблон Quilt наименее надёжен.",
                    Mc.newVersionNote(mc),
                    if (qm == null) "Для этой версии нет Quilt Mappings: используются маппинги Mojang." else null,
                ),
                isNew = Mc.beyondTested(mc),
                vars = mapOf(
                    "gradle_version" to "8.14.3",
                    "recipes_dir" to Mc.recipesDir(mc),
                    "loot_dir" to Mc.lootDir(mc),
                    "loader_version" to loaderVersion,
                    "loom_version" to loomVersion,
                    "qfapi_version" to qfapi.getValue(mc),
                    "quilt_mappings" to (qm ?: ""),
                ),
                mappings = buildList {
                    if (qm != null) add(
                        MappingOption(
                            "quilt", "Quilt Mappings",
                            "mappings loom.layered { addLayer(quiltMappings.mappings(\"org.quiltmc:quilt-mappings:\${project.quilt_mappings}:v2\")) }",
                        ),
                    )
                    add(MappingOption("mojmap", "Mojang (official)", "mappings loom.officialMojangMappings()"))
                },
            )
        }
        require(entries.isNotEmpty()) { "пустой список версий" }
        base.copy(entries = entries)
    }
}
