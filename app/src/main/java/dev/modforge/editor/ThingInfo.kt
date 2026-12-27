package dev.modforge.editor

import dev.modforge.tr
import java.io.File

data class ThingInfo(
    val id: String,
    val isBlock: Boolean,
    val nameRu: String,
    val nameEn: String,
    val codeFile: String?,
    val codeLine: Int,
    val texturePath: String,
    val hasTexture: Boolean,
    val models: List<String>,
    val makes: List<String>,
    val usedIn: List<String>,
    val loot: String?,
    val tags: List<String>,
    val advancements: List<String>,
) {
    val missing: List<String>
        get() = buildList {
            if (nameRu.isBlank() && nameEn.isBlank()) add(tr("названия", "name"))
            if (models.isEmpty()) add(tr("модели", "model"))
            if (!hasTexture) add(tr("текстуры", "texture"))
            if (isBlock && loot == null) add(tr("лута", "loot"))
        }

    companion object {
        private val PAIR = Regex(""""((?:[^"\\]|\\.)*)"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        private val RESULT = Regex(""""(?:result|output)"\s*:\s*(\{[^{}]*(?:\{[^{}]*\}[^{}]*)*\}|"[^"]*")""")

        fun scan(root: File, modId: String, id: String, isBlock: Boolean): ThingInfo {
            val assets = "src/main/resources/assets/$modId"
            val data = "src/main/resources/data/$modId"
            val ref = "\"$modId:$id\""
            fun read(f: File) = if (f.isFile && f.length() < 1_000_000) f.readText(Charsets.UTF_8) else ""
            fun rel(f: File) = f.relativeTo(root).invariantSeparatorsPath
            fun jsons(vararg dirs: String) = dirs.flatMap { d ->
                File(root, d).walkTopDown().filter { it.isFile && it.extension == "json" }.toList()
            }.sortedBy { it.path }

            val type = if (isBlock) "block" else "item"
            fun name(locale: String): String {
                val key = "$type.$modId.$id"
                return PAIR.findAll(read(File(root, "$assets/lang/$locale.json")))
                    .firstOrNull { it.groupValues[1] == key }?.groupValues?.get(2)
                    ?.replace("\\\"", "\"")?.replace("\\\\", "\\").orEmpty()
            }

            val mark = Regex("""// modforge:${Regex.escape(id)}\s*$""")
            var codeFile: String? = null
            var codeLine = 1
            for (f in File(root, "src/main/java").walkTopDown()) {
                if (!f.isFile || f.name != (if (isBlock) "ModBlocks.java" else "ModItems.java")) continue
                val i = read(f).lines().indexOfFirst { mark.containsMatchIn(it) }
                if (i >= 0) { codeFile = rel(f); codeLine = i + 1; break }
            }

            val makes = ArrayList<String>()
            val used = ArrayList<String>()
            for (f in jsons("$data/recipe", "$data/recipes")) {
                val text = read(f)
                if (ref !in text) continue
                if (RESULT.findAll(text).any { ref in it.value }) makes += rel(f) else used += rel(f)
            }

            val texture = "$assets/textures/$type/$id.png"
            val models = listOf("$assets/models/$type/$id.json", "$assets/blockstates/$id.json", "$assets/items/$id.json")
                .filter { (isBlock || "/blockstates/" !in it) && File(root, it).isFile }
            return ThingInfo(
                id = id,
                isBlock = isBlock,
                nameRu = name("ru_ru"),
                nameEn = name("en_us"),
                codeFile = codeFile,
                codeLine = codeLine,
                texturePath = texture,
                hasTexture = File(root, texture).isFile,
                models = models,
                makes = makes,
                usedIn = used,
                loot = listOf("$data/loot_table/blocks/$id.json", "$data/loot_tables/blocks/$id.json")
                    .firstOrNull { isBlock && File(root, it).isFile },
                tags = jsons("src/main/resources/data").filter { "/tags/" in rel(it) && ref in read(it) }.map(::rel),
                advancements = jsons("$data/advancement", "$data/advancements")
                    .filter { "/recipes/" !in rel(it) && ref in read(it) }.map(::rel),
            )
        }
    }
}
