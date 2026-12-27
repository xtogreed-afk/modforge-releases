package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

data class OreGen(
    val name: String,
    val veinSize: Int = 8,
    val veinsPerChunk: Int = 8,
    val minY: Int = -64,
    val maxY: Int = 64,
)

data class WorldGenResult(val src: String, val mainSrc: String?, val notes: List<String>)

object WorldGenWriter {
    const val CLASS = "ModWorldGen"
    private const val BEGIN = "// modforge:begin"
    private const val END = "// modforge:end"
    private val NAME = Regex("^[a-z][a-z0-9_]{0,63}$")
    private val PACKAGE = Regex("""(?m)^\s*package\s+([\w.]+)\s*;""")
    private val MARK = Regex("""(?m)^\s*// modforge:([a-z][a-z0-9_]*)\s*$""")

    fun usesJavaHook(loaderId: String) = loaderId == "fabric" || loaderId == "quilt"

    fun supports(loaderId: String) = loaderId in setOf("fabric", "quilt", "forge", "neoforge")

    fun validate(g: OreGen): String? {
        if (!NAME.matches(g.name)) return tr("Имя: a-z, 0-9, _; начинается с буквы (до 64 символов)", "Name: a-z, 0-9, _; starts with a letter (up to 64 characters)")
        if (g.veinSize !in 1..64) return tr("Размер жилы от 1 до 64", "Vein size must be 1 to 64")
        if (g.veinsPerChunk !in 1..256) return tr("Жил на чанк от 1 до 256", "Veins per chunk must be 1 to 256")
        if (g.minY !in -64..320 || g.maxY !in -64..320) return tr("Высота от -64 до 320", "Height must be -64 to 320")
        if (g.maxY < g.minY) return tr("Максимальная высота меньше минимальной", "Max height is less than min height")
        return null
    }

    private fun base(modId: String) = "src/main/resources/data/$modId"

    fun files(modId: String, loaderId: String, g: OreGen): List<GeneratedFile> {
        val err = validate(g)
        require(err == null) { err ?: "" }
        val out = ArrayList<GeneratedFile>()
        val configured = mapOf(
            "type" to "minecraft:ore",
            "config" to mapOf(
                "discard_chance_on_air_exposure" to 0.0,
                "size" to g.veinSize,
                "targets" to listOf(
                    mapOf(
                        "state" to mapOf("Name" to "$modId:${g.name}"),
                        "target" to mapOf("predicate_type" to "minecraft:tag_match", "tag" to "minecraft:stone_ore_replaceables"),
                    ),
                ),
            ),
        )
        val placed = mapOf(
            "feature" to "$modId:${g.name}",
            "placement" to listOf(
                mapOf("type" to "minecraft:count", "count" to g.veinsPerChunk),
                mapOf("type" to "minecraft:in_square"),
                mapOf(
                    "type" to "minecraft:height_range",
                    "height" to mapOf(
                        "type" to "minecraft:uniform",
                        "min_inclusive" to mapOf("absolute" to g.minY),
                        "max_inclusive" to mapOf("absolute" to g.maxY),
                    ),
                ),
                mapOf("type" to "minecraft:biome"),
            ),
        )
        out += GeneratedFile("${base(modId)}/worldgen/configured_feature/${g.name}.json", Json.pretty(configured) + "\n")
        out += GeneratedFile("${base(modId)}/worldgen/placed_feature/${g.name}.json", Json.pretty(placed) + "\n")
        if (loaderId == "forge" || loaderId == "neoforge") {
            val ns = if (loaderId == "forge") "forge" else "neoforge"
            val modifier = mapOf(
                "type" to "$ns:add_features",
                "biomes" to "#minecraft:is_overworld",
                "features" to "$modId:${g.name}",
                "step" to "underground_ores",
            )
            out += GeneratedFile("${base(modId)}/$ns/biome_modifier/${g.name}.json", Json.pretty(modifier) + "\n")
        }
        return out
    }

    fun path(mainRel: String): String {
        val dir = mainRel.substringBeforeLast('/', "")
        return if (dir.isEmpty()) "$CLASS.java" else "$dir/$CLASS.java"
    }

    fun registered(src: String?): List<String> =
        if (src == null) emptyList()
        else MARK.findAll(src).map { it.groupValues[1] }.filter { it != "begin" && it != "end" }.toList()

    private fun skeleton(c: RegContext, pkg: String): String {
        val yarn = c.mappingId != "mojmap"
        val imports = if (yarn) listOf(
            "net.fabricmc.fabric.api.biome.v1.BiomeModifications",
            "net.fabricmc.fabric.api.biome.v1.BiomeSelectors",
            "net.minecraft.registry.RegistryKey",
            "net.minecraft.registry.RegistryKeys",
            "net.minecraft.util.Identifier",
            "net.minecraft.world.gen.GenerationStep",
        ) else listOf(
            "net.fabricmc.fabric.api.biome.v1.BiomeModifications",
            "net.fabricmc.fabric.api.biome.v1.BiomeSelectors",
            "net.minecraft.core.registries.Registries",
            "net.minecraft.resources.ResourceKey",
            "net.minecraft.resources.${Mc.idClass(c.mcVersion)}",
            "net.minecraft.world.level.levelgen.GenerationStep",
        )
        return "package $pkg;\n\n" + imports.sorted().joinToString("\n") { "import $it;" } + "\n\n" +
            "public final class $CLASS {\n    private static final String NS = \"${c.modId}\";\n\n" +
            "    private $CLASS() {\n    }\n\n" +
            tr("    /** Вызывается из главного класса: добавляет сгенерированные руды в биомы. */\n", "    /** Called from the main class: adds the generated ores to biomes. */\n") +
            "    public static void init() {\n        $BEGIN\n        $END\n    }\n}\n"
    }

    private fun entry(c: RegContext, name: String): String {
        val yarn = c.mappingId != "mojmap"
        val v121 = Mc.compare(c.mcVersion, "1.21") >= 0
        val tag = "        // modforge:$name\n"
        return if (yarn) {
            val id = if (v121) "Identifier.of(NS, \"$name\")" else "new Identifier(NS, \"$name\")"
            tag + "        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),\n" +
                "                GenerationStep.Feature.UNDERGROUND_ORES,\n" +
                "                RegistryKey.of(RegistryKeys.PLACED_FEATURE, $id));\n"
        } else {
            val id = if (v121) "${Mc.idClass(c.mcVersion)}.fromNamespaceAndPath(NS, \"$name\")" else "new ResourceLocation(NS, \"$name\")"
            tag + "        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(),\n" +
                "                GenerationStep.Decoration.UNDERGROUND_ORES,\n" +
                "                ResourceKey.create(Registries.PLACED_FEATURE, $id));\n"
        }
    }

    fun apply(c: RegContext, g: OreGen, mainClass: String, mainSrc: String, src: String?): WorldGenResult {
        require(usesJavaHook(c.loaderId)) { tr("Для ${c.loaderId} Java-код не нужен", "${c.loaderId} needs no Java code") }
        validate(g)?.let { throw IllegalArgumentException(it) }
        val pkg = PACKAGE.find(mainSrc)?.groupValues?.get(1)
            ?: throw IllegalArgumentException(tr("В главном классе нет строки package", "The main class has no package line"))
        if (src != null && "// modforge:${g.name}\n" in src.replace("\r\n", "\n")) {
            throw IllegalArgumentException(tr("Генерация «${g.name}» уже есть в $CLASS.java", "Generation “${g.name}” already exists in $CLASS.java"))
        }
        val base = src ?: skeleton(c, pkg)
        val i = base.indexOf(END)
        if (i < 0) throw IllegalArgumentException(tr("В $CLASS.java нет строки $END. Верните её или удалите файл, чтобы создать заново", "$CLASS.java has no $END line. Restore it or delete the file to recreate it"))
        val lineStart = base.lastIndexOf('\n', i) + 1
        val out = base.substring(0, lineStart) + entry(c, g.name) + base.substring(lineStart)
        val (newMain, note) = RegistryWriter.patchMain(mainSrc, c, mainClass, CLASS)
        return WorldGenResult(out, newMain, listOfNotNull(note))
    }
}
