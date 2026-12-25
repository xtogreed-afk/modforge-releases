package dev.modforge.generator

import dev.modforge.data.Mc

enum class RecipeKind(val label: String, val type: String, val cooking: Boolean = false, val defaultTime: Int = 0) {
    SHAPED("Верстак по форме", "minecraft:crafting_shaped"),
    SHAPELESS("Верстак без формы", "minecraft:crafting_shapeless"),
    SMELTING("Печь", "minecraft:smelting", true, 200),
    BLASTING("Плавильная печь", "minecraft:blasting", true, 100),
    SMOKING("Коптильня", "minecraft:smoking", true, 100),
    CAMPFIRE("Костёр", "minecraft:campfire_cooking", true, 600),
    STONECUTTING("Камнерез", "minecraft:stonecutting"),
    SMITHING("Кузнечный стол", "minecraft:smithing_transform");

    val usesGrid: Boolean get() = this == SHAPED || this == SHAPELESS

    val slots: Int get() = when {
        usesGrid -> 9
        this == SMITHING -> 3
        else -> 1
    }
}

data class RecipeDraft(
    val kind: RecipeKind,
    val cells: List<String>,
    val result: String,
    val count: Int = 1,
    val experience: Double = 0.0,
    val cookingTime: Int = kind.defaultTime,
) {
    init {
        require(cells.size == 9) { "cells должен содержать 9 элементов" }
    }

    fun filledCells(): List<String> = cells.take(kind.slots).filter { it.isNotBlank() }
}

object RecipeWriter {
    private val ITEM_ID = Regex("^[a-z0-9_.-]+:[a-z0-9_./-]+$")
    private val FILE_NAME = Regex("^[a-z0-9_]{1,64}$")

    fun normalize(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        val tag = t.startsWith("#")
        val body = t.removePrefix("#").trim()
        val full = if (body.contains(':')) body else "minecraft:$body"
        return if (tag) "#$full" else full
    }

    fun checkId(raw: String, allowTag: Boolean): String? {
        val n = normalize(raw)
        if (n.isEmpty()) return "Пусто"
        val tag = n.startsWith("#")
        if (tag && !allowTag) return "Здесь тег нельзя, нужен предмет"
        if (!ITEM_ID.matches(n.removePrefix("#"))) return "Формат namespace:name, только a-z 0-9 _ . - /"
        return null
    }

    fun checkFileName(name: String): String? =
        if (FILE_NAME.matches(name)) null else "Имя файла: a-z, 0-9, _ (до 64 символов)"

    fun validate(d: RecipeDraft): String? {
        checkId(d.result, allowTag = false)?.let { return "Результат: $it" }
        if (d.count !in 1..64) return "Количество от 1 до 64"
        val filled = d.filledCells()
        if (filled.isEmpty()) return "Добавьте хотя бы один ингредиент"
        if (d.kind == RecipeKind.SMITHING && filled.size != 3) return "Нужны шаблон, основа и добавка"
        for (c in filled) checkId(c, allowTag = true)?.let { return "Ингредиент «$c»: $it" }
        if (d.kind.cooking) {
            if (d.experience < 0.0 || d.experience > 100.0) return "Опыт от 0 до 100"
            if (d.cookingTime !in 1..72000) return "Время готовки от 1 до 72000 тиков"
        }
        return null
    }

    fun defaultFileName(d: RecipeDraft): String {
        val base = normalize(d.result).substringAfter(':').substringAfterLast('/')
            .lowercase().replace(Regex("[^a-z0-9_]"), "_").trim('_').take(48)
        if (base.isEmpty()) return ""
        return when (d.kind) {
            RecipeKind.SHAPED, RecipeKind.SHAPELESS -> base
            RecipeKind.SMELTING -> "${base}_from_smelting"
            RecipeKind.BLASTING -> "${base}_from_blasting"
            RecipeKind.SMOKING -> "${base}_from_smoking"
            RecipeKind.CAMPFIRE -> "${base}_from_campfire"
            RecipeKind.STONECUTTING -> "${base}_from_stonecutting"
            RecipeKind.SMITHING -> "${base}_smithing"
        }
    }

    fun relativePath(modId: String, recipesDir: String, fileName: String) =
        "src/main/resources/data/$modId/$recipesDir/$fileName.json"

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun ingredient(raw: String, mc: String): String {
        val n = normalize(raw)
        val tag = n.startsWith("#")
        val id = n.removePrefix("#")
        return when {
            Mc.compare(mc, "1.21.2") >= 0 -> q(n)
            tag -> "{ \"tag\": ${q(id)} }"
            else -> "{ \"item\": ${q(id)} }"
        }
    }

    private fun itemStack(id: String, count: Int, mc: String): String {
        val n = normalize(id)
        val key = if (Mc.compare(mc, "1.20.5") >= 0) "id" else "item"
        val c = if (count > 1 || key == "id") ", \"count\": $count" else ""
        return "{ ${q(key)}: ${q(n)}$c }"
    }

    private fun cookingResult(id: String, mc: String): String {
        val n = normalize(id)
        return if (Mc.compare(mc, "1.20.5") >= 0) "{ \"id\": ${q(n)} }" else q(n)
    }

    private fun letters(distinct: List<String>): Map<String, Char> {
        val used = HashSet<Char>()
        val out = LinkedHashMap<String, Char>()
        for (id in distinct) {
            val first = id.removePrefix("#").substringAfter(':').firstOrNull { it.isLetter() }?.uppercaseChar()
            val c = if (first != null && first in 'A'..'Z' && used.add(first)) first
            else ('A'..'Z').first { used.add(it) }
            out[id] = c
        }
        return out
    }

    fun build(d: RecipeDraft, mc: String): String {
        val err = validate(d)
        require(err == null) { err ?: "" }
        return when (d.kind) {
            RecipeKind.SHAPED -> shaped(d, mc)
            RecipeKind.SHAPELESS -> shapeless(d, mc)
            RecipeKind.STONECUTTING -> stonecutting(d, mc)
            RecipeKind.SMITHING -> smithing(d, mc)
            else -> cooking(d, mc)
        }
    }

    private fun shaped(d: RecipeDraft, mc: String): String {
        val grid = d.cells.map { normalize(it) }
        val rows = (0..2).filter { r -> (0..2).any { c -> grid[r * 3 + c].isNotEmpty() } }
        val cols = (0..2).filter { c -> (0..2).any { r -> grid[r * 3 + c].isNotEmpty() } }
        val map = letters(grid.filter { it.isNotEmpty() }.distinct())
        val pattern = rows.map { r ->
            cols.map { c -> grid[r * 3 + c].let { if (it.isEmpty()) ' ' else map.getValue(it) } }.joinToString("")
        }
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"type\": ${q(d.kind.type)},\n")
        sb.append("  \"pattern\": [\n")
        sb.append(pattern.joinToString(",\n") { "    ${q(it)}" })
        sb.append("\n  ],\n")
        sb.append("  \"key\": {\n")
        sb.append(map.entries.joinToString(",\n") { "    ${q(it.value.toString())}: ${ingredient(it.key, mc)}" })
        sb.append("\n  },\n")
        sb.append("  \"result\": ${itemStack(d.result, d.count, mc)}\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun shapeless(d: RecipeDraft, mc: String): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"type\": ${q(d.kind.type)},\n")
        sb.append("  \"ingredients\": [\n")
        sb.append(d.filledCells().joinToString(",\n") { "    ${ingredient(it, mc)}" })
        sb.append("\n  ],\n")
        sb.append("  \"result\": ${itemStack(d.result, d.count, mc)}\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun cooking(d: RecipeDraft, mc: String): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"type\": ${q(d.kind.type)},\n")
        sb.append("  \"ingredient\": ${ingredient(d.cells[0], mc)},\n")
        sb.append("  \"result\": ${cookingResult(d.result, mc)},\n")
        sb.append("  \"experience\": ${d.experience},\n")
        sb.append("  \"cookingtime\": ${d.cookingTime}\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun smithing(d: RecipeDraft, mc: String): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"type\": ${q(d.kind.type)},\n")
        sb.append("  \"template\": ${ingredient(d.cells[0], mc)},\n")
        sb.append("  \"base\": ${ingredient(d.cells[1], mc)},\n")
        sb.append("  \"addition\": ${ingredient(d.cells[2], mc)},\n")
        sb.append("  \"result\": ${itemStack(d.result, d.count, mc)}\n")
        sb.append("}\n")
        return sb.toString()
    }

    private fun stonecutting(d: RecipeDraft, mc: String): String {
        val sb = StringBuilder()
        sb.append("{\n")
        sb.append("  \"type\": ${q(d.kind.type)},\n")
        sb.append("  \"ingredient\": ${ingredient(d.cells[0], mc)},\n")
        if (Mc.compare(mc, "1.20.5") >= 0) {
            sb.append("  \"result\": ${itemStack(d.result, d.count, mc)}\n")
        } else {
            sb.append("  \"result\": ${q(normalize(d.result))},\n")
            sb.append("  \"count\": ${d.count}\n")
        }
        sb.append("}\n")
        return sb.toString()
    }
}
