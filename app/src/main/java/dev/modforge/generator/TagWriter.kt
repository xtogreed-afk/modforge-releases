package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class TagRegistry(val label: String, private val oldDir: String, private val newDir: String) {
    ITEM(tr("Предметы", "Items"), "items", "item"),
    BLOCK(tr("Блоки", "Blocks"), "blocks", "block"),
    ENTITY(tr("Существа", "Entities"), "entity_types", "entity_type"),
    FLUID(tr("Жидкости", "Fluids"), "fluids", "fluid"),
    ;

    fun dir(mc: String) = if (Mc.compare(mc, "1.21") >= 0) newDir else oldDir
}

data class TagDraft(
    val registry: TagRegistry,
    val namespace: String,
    val name: String,
    val values: List<String>,
    val replace: Boolean = false,
)

data class TagResult(val path: String, val content: String, val added: Int, val merged: Boolean)

object TagWriter {
    private val NS = Regex("^[a-z0-9_.-]+$")
    private val NAME = Regex("^[a-z0-9_.-]+(/[a-z0-9_.-]+)*$")

    fun checkNamespace(ns: String): String? =
        if (NS.matches(ns)) null else tr("Namespace: a-z, 0-9, _ . - (например $ns или minecraft, c)", "Namespace: a-z, 0-9, _ . - (e.g. $ns or minecraft, c)")

    fun checkName(name: String): String? =
        if (name.length <= 128 && NAME.matches(name)) null else tr("Имя тега: a-z, 0-9, _ . -, подпапки через / (до 128 символов)", "Tag name: a-z, 0-9, _ . -, subfolders with / (up to 128 characters)")

    internal fun parseEntry(raw: String): Pair<String, Boolean> {
        var t = raw.trim()
        val optional = t.endsWith("?")
        if (optional) t = t.removeSuffix("?").trim()
        return RecipeWriter.normalize(t) to !optional
    }

    fun validate(d: TagDraft): String? {
        checkNamespace(d.namespace)?.let { return it }
        checkName(d.name)?.let { return it }
        if (d.values.isEmpty()) return tr("Добавьте хотя бы одну запись", "Add at least one entry")
        if (d.values.size > 500) return tr("Слишком много записей (максимум 500 за раз)", "Too many entries (500 max at once)")
        val seen = HashSet<String>()
        for (v in d.values) {
            val (id, _) = parseEntry(v)
            RecipeWriter.checkId(id, allowTag = true)?.let { return "«${v.trim()}»: $it" }
            if (!seen.add(id)) return tr("Запись «$id» повторяется", "Entry “$id” is duplicated")
        }
        return null
    }

    fun relativePath(mc: String, registry: TagRegistry, namespace: String, name: String) =
        "src/main/resources/data/$namespace/tags/${registry.dir(mc)}/$name.json"

    private fun entryId(e: Any?): String? = when (e) {
        is String -> e
        is Map<*, *> -> e["id"] as? String
        else -> null
    }

    fun build(d: TagDraft, mc: String, existing: String? = null): TagResult {
        validate(d)?.let { throw IllegalArgumentException(it) }
        val path = relativePath(mc, d.registry, d.namespace, d.name)
        val fresh = d.values.map { parseEntry(it) }

        fun entryJson(id: String, required: Boolean): Any = if (required) id else linkedMapOf("id" to id, "required" to false)

        if (existing == null || existing.isBlank()) {
            val root = linkedMapOf<String, Any?>(
                "replace" to d.replace,
                "values" to fresh.map { (id, req) -> entryJson(id, req) },
            )
            return TagResult(path, Json.pretty(root) + "\n", fresh.size, false)
        }

        val parsed = try {
            JsonParse.parse(existing.removePrefix("\uFEFF"))
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException(tr("Тег уже есть, но его не разобрать: ${e.message}", "The tag exists but can't be parsed: ${e.message}"))
        }
        @Suppress("UNCHECKED_CAST")
        val obj = parsed as? Map<String, Any?> ?: throw IllegalArgumentException(tr("Тег уже есть, но это не JSON-объект", "The tag exists but is not a JSON object"))
        val oldValues = when (val v = obj["values"]) {
            null -> emptyList<Any?>()
            is List<*> -> v
            else -> throw IllegalArgumentException(tr("В существующем теге «values» не список", "“values” in the existing tag is not a list"))
        }
        val have = oldValues.mapNotNull { entryId(it) }.toSet()
        val add = fresh.filter { it.first !in have }
        val out = LinkedHashMap<String, Any?>(obj)
        if (d.replace && obj["replace"] != true) out["replace"] = true
        if ("replace" !in out) out["replace"] = false
        out["values"] = oldValues + add.map { (id, req) -> entryJson(id, req) }
        return TagResult(path, Json.pretty(normalizeNumbers(out)) + "\n", add.size, true)
    }

    internal fun normalizeNumbers(v: Any?): Any? = when (v) {
        is Double -> if (v == Math.rint(v) && Math.abs(v) < 1e15) v.toLong() else v
        is Map<*, *> -> LinkedHashMap<String, Any?>().also { m -> v.forEach { (k, x) -> m[k.toString()] = normalizeNumbers(x) } }
        is List<*> -> v.map { normalizeNumbers(it) }
        else -> v
    }

    val COMMON: Map<TagRegistry, List<Pair<String, String>>> = mapOf(
        TagRegistry.BLOCK to listOf(
            "minecraft" to "mineable/pickaxe", "minecraft" to "mineable/axe", "minecraft" to "mineable/shovel",
            "minecraft" to "mineable/hoe", "minecraft" to "needs_stone_tool", "minecraft" to "needs_iron_tool",
            "minecraft" to "needs_diamond_tool", "minecraft" to "beacon_base_blocks",
        ),
        TagRegistry.ITEM to listOf(
            "minecraft" to "swords", "minecraft" to "pickaxes", "minecraft" to "axes", "minecraft" to "shovels",
            "minecraft" to "hoes", "minecraft" to "trimmable_armor", "c" to "ingots", "c" to "gems",
        ),
        TagRegistry.ENTITY to listOf("minecraft" to "skeletons", "minecraft" to "arrows"),
        TagRegistry.FLUID to listOf("minecraft" to "water"),
    )
}
