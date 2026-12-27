package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class LootKind(val label: String) {
    SELF(tr("Блок выпадает сам", "Block drops itself")),
    ITEM(tr("Другой предмет", "Another item")),
    ORE(tr("Руда: шёлк даёт блок, иначе предмет с удачей", "Ore: Silk Touch drops block, else item with Fortune")),
}

data class LootDraft(
    val kind: LootKind,
    val blockName: String,
    val dropItem: String = "",
    val min: Int = 1,
    val max: Int = 1,
)

object LootWriter {
    private val NAME = Regex("^[a-z0-9_]{1,64}$")

    fun checkBlockName(name: String): String? =
        if (NAME.matches(name)) null else tr("Имя блока: a-z, 0-9, _ (до 64 символов)", "Block name: a-z, 0-9, _ (up to 64 characters)")

    fun validate(d: LootDraft): String? {
        checkBlockName(d.blockName)?.let { return it }
        if (d.kind != LootKind.SELF) {
            RecipeWriter.checkId(d.dropItem, allowTag = false)?.let { return tr("Предмет: $it", "Item: $it") }
            if (d.min !in 1..64 || d.max !in 1..64) return tr("Количество от 1 до 64", "Amount must be 1 to 64")
            if (d.max < d.min) return tr("Максимум меньше минимума", "Maximum is less than minimum")
        }
        return null
    }

    fun relativePath(modId: String, lootDir: String, blockName: String) =
        "src/main/resources/data/$modId/$lootDir/blocks/$blockName.json"

    private fun silkPredicate(mc: String): Map<String, Any?> {
        val level = mapOf("min" to 1)
        return when {
            Mc.compare(mc, "1.21") >= 0 ->
                mapOf("predicates" to mapOf("minecraft:enchantments" to listOf(mapOf("enchantments" to "minecraft:silk_touch", "levels" to level))))
            Mc.compare(mc, "1.20.5") >= 0 ->
                mapOf("predicates" to mapOf("minecraft:enchantments" to listOf(mapOf("enchantment" to "minecraft:silk_touch", "levels" to level))))
            else ->
                mapOf("enchantments" to listOf(mapOf("enchantment" to "minecraft:silk_touch", "levels" to level)))
        }
    }

    private fun setCount(min: Int, max: Int): Map<String, Any?>? = when {
        min == 1 && max == 1 -> null
        min == max -> mapOf("function" to "minecraft:set_count", "count" to min, "add" to false)
        else -> mapOf(
            "function" to "minecraft:set_count",
            "count" to mapOf("type" to "minecraft:uniform", "min" to min.toDouble(), "max" to max.toDouble()),
            "add" to false,
        )
    }

    fun build(modId: String, d: LootDraft, mc: String): String {
        val err = validate(d)
        require(err == null) { err ?: "" }
        val selfId = "$modId:${d.blockName}"
        val pool: Map<String, Any?> = when (d.kind) {
            LootKind.SELF -> mapOf(
                "rolls" to 1.0,
                "bonus_rolls" to 0.0,
                "conditions" to listOf(mapOf("condition" to "minecraft:survives_explosion")),
                "entries" to listOf(mapOf("type" to "minecraft:item", "name" to selfId)),
            )
            LootKind.ITEM -> mapOf(
                "rolls" to 1.0,
                "bonus_rolls" to 0.0,
                "conditions" to listOf(mapOf("condition" to "minecraft:survives_explosion")),
                "entries" to listOf(
                    mapOf(
                        "type" to "minecraft:item",
                        "name" to RecipeWriter.normalize(d.dropItem),
                        "functions" to listOfNotNull(setCount(d.min, d.max)),
                    ).filterValues { it !is List<*> || it.isNotEmpty() },
                ),
            )
            LootKind.ORE -> mapOf(
                "rolls" to 1.0,
                "bonus_rolls" to 0.0,
                "entries" to listOf(
                    mapOf(
                        "type" to "minecraft:alternatives",
                        "children" to listOf(
                            mapOf(
                                "type" to "minecraft:item",
                                "conditions" to listOf(mapOf("condition" to "minecraft:match_tool", "predicate" to silkPredicate(mc))),
                                "name" to selfId,
                            ),
                            mapOf(
                                "type" to "minecraft:item",
                                "functions" to listOfNotNull(
                                    setCount(d.min, d.max),
                                    mapOf("function" to "minecraft:apply_bonus", "enchantment" to "minecraft:fortune", "formula" to "minecraft:ore_drops"),
                                    mapOf("function" to "minecraft:explosion_decay"),
                                ),
                                "name" to RecipeWriter.normalize(d.dropItem),
                            ),
                        ),
                    ),
                ),
            )
        }
        val root = mapOf(
            "type" to "minecraft:block",
            "pools" to listOf(pool),
            "random_sequence" to "$modId:blocks/${d.blockName}",
        )
        return Json.pretty(root) + "\n"
    }
}

object Json {
    private fun q(s: String): String {
        val sb = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u%04x".format(c.code))
                else -> sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    fun pretty(v: Any?, indent: Int = 0): String {
        val pad = "  ".repeat(indent)
        val pad2 = "  ".repeat(indent + 1)
        return when (v) {
            null -> "null"
            is String -> q(v)
            is Boolean, is Int, is Long, is Double -> v.toString()
            is Map<*, *> -> if (v.isEmpty()) "{}" else
                v.entries.joinToString(",\n", "{\n", "\n$pad}") { "$pad2${q(it.key.toString())}: ${pretty(it.value, indent + 1)}" }
            is List<*> -> if (v.isEmpty()) "[]" else
                v.joinToString(",\n", "[\n", "\n$pad]") { "$pad2${pretty(it, indent + 1)}" }
            else -> error(tr("Неподдерживаемый тип ${v::class}", "Unsupported type ${v::class}"))
        }
    }
}
