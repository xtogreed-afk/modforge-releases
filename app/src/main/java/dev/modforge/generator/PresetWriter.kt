package dev.modforge.generator

import dev.modforge.data.Mc

enum class PresetKind(val label: String, val isBlock: Boolean, val hint: String) {
    ORE("Руда с генерацией в мире", true, "Блок руды, лут (шёлк даёт блок, иначе предмет с удачей), плавка и генерация в мире"),
    SLAB("Плита", true, "Блок-плита с blockstate (низ, верх, двойная), лут (двойная даёт 2), рецепт и камнерез"),
    STAIRS("Лестница", true, "Блок-лестница с blockstate на 40 вариантов, лут, рецепт и камнерез"),
    FOOD("Еда", false, "Предмет с сытностью и насыщением, модель"),
}

data class PresetDraft(
    val kind: PresetKind,
    val name: String,

    val base: String = "",

    val dropItem: String = "",
    val dropMin: Int = 1,
    val dropMax: Int = 1,
    val veinSize: Int = 8,
    val veinsPerChunk: Int = 8,
    val minY: Int = -64,
    val maxY: Int = 64,
    val nutrition: Int = 4,
    val saturation: Float = 0.3f,
    val alwaysEdible: Boolean = false,
)

data class PresetPlan(
    val reg: RegDraft,
    val files: List<GeneratedFile>,
    val oreGen: OreGen?,
    val langKind: LangKind,
    val needsTexture: List<String>,
    val notes: List<String>,
)

object PresetWriter {
    private val NAME = Regex("^[a-z][a-z0-9_]{0,63}$")

    fun checkName(name: String): String? =
        if (NAME.matches(name)) null else "Имя: a-z, 0-9, _; начинается с буквы (до 64 символов)"

    fun validate(d: PresetDraft): String? {
        checkName(d.name)?.let { return it }
        when (d.kind) {
            PresetKind.ORE -> {
                RecipeWriter.checkId(d.dropItem, allowTag = false)?.let { return "Что выпадает: $it" }
                if (d.dropMin !in 1..64 || d.dropMax !in 1..64) return "Количество от 1 до 64"
                if (d.dropMax < d.dropMin) return "Максимум меньше минимума"
                WorldGenWriter.validate(OreGen(d.name, d.veinSize, d.veinsPerChunk, d.minY, d.maxY))?.let { return it }
            }
            PresetKind.SLAB, PresetKind.STAIRS -> {
                RecipeWriter.checkId(d.base, allowTag = false)?.let { return "Основа: $it" }
                val path = RecipeWriter.normalize(d.base).substringAfter(':')
                if (!Regex("^[a-z0-9_]+$").matches(path)) return "Основа: имя блока без «/» и точек"
                if (path == d.name) return "Имя не может совпадать с основой"
            }
            PresetKind.FOOD -> {
                if (d.nutrition !in 0..20) return "Сытность от 0 до 20"
                if (!(d.saturation in 0f..10f)) return "Насыщение от 0 до 10"
            }
        }
        return null
    }

    private fun assets(modId: String) = "src/main/resources/assets/$modId"
    private fun data(modId: String) = "src/main/resources/data/$modId"

    private fun file(path: String, v: Any?) = GeneratedFile(path, Json.pretty(v) + "\n")

    fun blockRef(modId: String, base: String): String {
        val n = RecipeWriter.normalize(base)
        return "${n.substringBefore(':')}:block/${n.substringAfter(':')}"
    }

    private fun recipe(modId: String, mc: String, kind: RecipeKind, cells: List<String>, result: String, count: Int, fileName: String, exp: Double = 0.0): GeneratedFile {
        val padded = cells + List(9 - cells.size) { "" }
        val draft = RecipeDraft(kind, padded, result, count, exp)
        return GeneratedFile(RecipeWriter.relativePath(modId, Mc.recipesDir(mc), fileName), RecipeWriter.build(draft, mc))
    }

    private fun lootFile(modId: String, mc: String, name: String, text: String) =
        GeneratedFile(LootWriter.relativePath(modId, Mc.lootDir(mc), name), text)

    fun paths(modId: String, mc: String, loaderId: String, d: PresetDraft): List<String> = build(modId, mc, loaderId, d).files.map { it.path }

    fun build(modId: String, mc: String, loaderId: String, d: PresetDraft): PresetPlan {
        val err = validate(d)
        require(err == null) { err ?: "" }
        return when (d.kind) {
            PresetKind.ORE -> ore(modId, mc, loaderId, d)
            PresetKind.SLAB -> slab(modId, mc, d)
            PresetKind.STAIRS -> stairs(modId, mc, d)
            PresetKind.FOOD -> food(modId, mc, d)
        }
    }

    private fun ore(modId: String, mc: String, loaderId: String, d: PresetDraft): PresetPlan {
        val files = ArrayList<GeneratedFile>()
        files += ModelWriter.build(modId, d.name, ModelKind.BLOCK_ALL, mc)
        files += lootFile(
            modId, mc, d.name,
            LootWriter.build(modId, LootDraft(LootKind.ORE, d.name, RecipeWriter.normalize(d.dropItem), d.dropMin, d.dropMax), mc),
        )
        val self = "$modId:${d.name}"
        val drop = RecipeWriter.normalize(d.dropItem)
        files += recipe(modId, mc, RecipeKind.SMELTING, listOf(self), drop, 1, "${d.name}_to_${drop.substringAfter(':').replace('/', '_')}_from_smelting", 0.7)
        files += recipe(modId, mc, RecipeKind.BLASTING, listOf(self), drop, 1, "${d.name}_to_${drop.substringAfter(':').replace('/', '_')}_from_blasting", 0.7)
        val gen = OreGen(d.name, d.veinSize, d.veinsPerChunk, d.minY, d.maxY)
        files += WorldGenWriter.files(modId, loaderId, gen)
        val notes = mutableListOf<String>()
        if (loaderId == "quilt") notes += "Quilt: генерация подключена через Fabric API (BiomeModifications). Если в сборке нет biome-api, подключите quilt-biome-api."
        notes += "Руда заменяет только камень (тег stone_ore_replaceables). Глубинный сланец и нижний мир потребуют второй цели в configured_feature."
        return PresetPlan(
            reg = RegDraft(RegKind.BLOCK, d.name, hardness = 3.0f, resistance = 3.0f, requiresTool = true),
            files = files,
            oreGen = gen,
            langKind = LangKind.BLOCK,
            needsTexture = ModelWriter.textures(modId, d.name, ModelKind.BLOCK_ALL),
            notes = notes,
        )
    }

    private fun slab(modId: String, mc: String, d: PresetDraft): PresetPlan {
        val files = ArrayList<GeneratedFile>()
        val tex = blockRef(modId, d.base)
        val n = d.name
        files += file(
            "${assets(modId)}/blockstates/$n.json",
            mapOf(
                "variants" to linkedMapOf(
                    "type=bottom" to mapOf("model" to "$modId:block/$n"),
                    "type=double" to mapOf("model" to tex),
                    "type=top" to mapOf("model" to "$modId:block/${n}_top"),
                ),
            ),
        )
        val textures = mapOf("bottom" to tex, "top" to tex, "side" to tex)
        files += file("${assets(modId)}/models/block/$n.json", mapOf("parent" to "minecraft:block/slab", "textures" to textures))
        files += file("${assets(modId)}/models/block/${n}_top.json", mapOf("parent" to "minecraft:block/slab_top", "textures" to textures))
        files += itemModel(modId, n, mc)
        files += lootFile(modId, mc, n, slabLoot(modId, n))
        val baseId = RecipeWriter.normalize(d.base)
        files += recipe(modId, mc, RecipeKind.SHAPED, listOf(baseId, baseId, baseId), "$modId:$n", 6, n)
        files += recipe(modId, mc, RecipeKind.STONECUTTING, listOf(baseId), "$modId:$n", 2, "${n}_from_${baseId.substringAfter(':')}_stonecutting")
        return PresetPlan(
            reg = RegDraft(RegKind.BLOCK, n, hardness = 2.0f, resistance = 6.0f, blockClass = BlockClass.SLAB),
            files = files,
            oreGen = null,
            langKind = LangKind.BLOCK,
            needsTexture = emptyList(),
            notes = baseNotes(modId, d.base),
        )
    }

    private fun slabLoot(modId: String, name: String): String {
        val id = "$modId:$name"
        val root = mapOf(
            "type" to "minecraft:block",
            "pools" to listOf(
                mapOf(
                    "rolls" to 1.0,
                    "bonus_rolls" to 0.0,
                    "entries" to listOf(
                        mapOf(
                            "type" to "minecraft:item",
                            "name" to id,
                            "functions" to listOf(
                                mapOf(
                                    "function" to "minecraft:set_count",
                                    "add" to false,
                                    "count" to 2.0,
                                    "conditions" to listOf(
                                        mapOf(
                                            "condition" to "minecraft:block_state_property",
                                            "block" to id,
                                            "properties" to mapOf("type" to "double"),
                                        ),
                                    ),
                                ),
                                mapOf("function" to "minecraft:explosion_decay"),
                            ),
                        ),
                    ),
                ),
            ),
            "random_sequence" to "$modId:blocks/$name",
        )
        return Json.pretty(root) + "\n"
    }

    private val FACINGS = listOf("east", "south", "west", "north")
    private val SHAPES = listOf("straight", "inner_left", "inner_right", "outer_left", "outer_right")

    private fun stairVariant(modId: String, name: String, facing: String, half: String, shape: String): Map<String, Any?> {
        val straightY = FACINGS.indexOf(facing) * 90
        val bottom = half == "bottom"
        val y = when {
            shape == "straight" || shape.endsWith("_right") -> straightY
            bottom -> (straightY + 270) % 360
            else -> (straightY + 90) % 360
        }
        val model = when {
            shape == "straight" -> "$modId:block/$name"
            shape.startsWith("inner") -> "$modId:block/${name}_inner"
            else -> "$modId:block/${name}_outer"
        }
        val v = LinkedHashMap<String, Any?>()
        if (!bottom) v["x"] = 180
        if (y != 0) v["y"] = y

        if (!bottom || y != 0) v["uvlock"] = true
        v["model"] = model
        return v
    }

    fun stairVariants(modId: String, name: String): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (facing in FACINGS) for (half in listOf("bottom", "top")) for (shape in SHAPES) {
            out["facing=$facing,half=$half,shape=$shape"] = stairVariant(modId, name, facing, half, shape)
        }
        return out
    }

    private fun stairs(modId: String, mc: String, d: PresetDraft): PresetPlan {
        val files = ArrayList<GeneratedFile>()
        val tex = blockRef(modId, d.base)
        val n = d.name
        files += file("${assets(modId)}/blockstates/$n.json", mapOf("variants" to stairVariants(modId, n)))
        val textures = mapOf("bottom" to tex, "top" to tex, "side" to tex)
        files += file("${assets(modId)}/models/block/$n.json", mapOf("parent" to "minecraft:block/stairs", "textures" to textures))
        files += file("${assets(modId)}/models/block/${n}_inner.json", mapOf("parent" to "minecraft:block/inner_stairs", "textures" to textures))
        files += file("${assets(modId)}/models/block/${n}_outer.json", mapOf("parent" to "minecraft:block/outer_stairs", "textures" to textures))
        files += itemModel(modId, n, mc)
        files += lootFile(modId, mc, n, LootWriter.build(modId, LootDraft(LootKind.SELF, n), mc))
        val baseId = RecipeWriter.normalize(d.base)
        files += recipe(
            modId, mc, RecipeKind.SHAPED,
            listOf(baseId, "", "", baseId, baseId, "", baseId, baseId, baseId), "$modId:$n", 4, n,
        )
        files += recipe(modId, mc, RecipeKind.STONECUTTING, listOf(baseId), "$modId:$n", 1, "${n}_from_${baseId.substringAfter(':')}_stonecutting")
        return PresetPlan(
            reg = RegDraft(RegKind.BLOCK, n, hardness = 2.0f, resistance = 6.0f, blockClass = BlockClass.STAIRS, baseBlock = baseId),
            files = files,
            oreGen = null,
            langKind = LangKind.BLOCK,
            needsTexture = emptyList(),
            notes = baseNotes(modId, d.base),
        )
    }

    private fun itemModel(modId: String, name: String, mc: String): GeneratedFile =
        if (ModelWriter.usesItemsDir(mc)) {
            file("${assets(modId)}/items/$name.json", mapOf("model" to mapOf("type" to "minecraft:model", "model" to "$modId:block/$name")))
        } else {
            file("${assets(modId)}/models/item/$name.json", mapOf("parent" to "$modId:block/$name"))
        }

    private fun baseNotes(modId: String, base: String): List<String> {
        val n = RecipeWriter.normalize(base)
        return if (n.substringBefore(':') == modId) {
            listOf("Текстура и вид двойной плиты берутся у блока «${n.substringAfter(':')}»: у него должна быть модель block/${n.substringAfter(':')}.")
        } else {
            listOf("Текстура взята у «$n». Подходит для блоков с одной текстурой на все грани; для брёвен и подобных нужна своя.")
        }
    }

    private fun food(modId: String, mc: String, d: PresetDraft): PresetPlan {
        val files = ModelWriter.build(modId, d.name, ModelKind.ITEM, mc)
        return PresetPlan(
            reg = RegDraft(RegKind.ITEM, d.name, food = FoodSpec(d.nutrition, d.saturation, d.alwaysEdible)),
            files = files,
            oreGen = null,
            langKind = LangKind.ITEM,
            needsTexture = ModelWriter.textures(modId, d.name, ModelKind.ITEM),
            notes = emptyList(),
        )
    }
}
