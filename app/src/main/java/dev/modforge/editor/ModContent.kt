package dev.modforge.editor

import java.io.File

data class ContentEntry(val id: String, val title: String, val file: String? = null, val texture: String? = null)

data class ModContent(
    val items: List<ContentEntry>,
    val blocks: List<ContentEntry>,
    val mobs: List<ContentEntry>,
    val recipes: List<ContentEntry>,
    val textures: List<ContentEntry>,
    val advancements: List<ContentEntry>,
) {
    companion object {
        private val PAIR = Regex(""""((?:[^"\\]|\\.)*)"\s*:\s*"((?:[^"\\]|\\.)*)"""")

        fun scan(
            root: File,
            modId: String,
            registeredItems: List<String> = emptyList(),
            registeredBlocks: List<String> = emptyList(),
        ): ModContent {
            val assets = "src/main/resources/assets/$modId"
            val data = "src/main/resources/data/$modId"

            val names = HashMap<String, String>()
            for (locale in listOf("en_us", "ru_ru")) {
                val f = File(root, "$assets/lang/$locale.json")
                if (!f.isFile) continue
                for (m in PAIR.findAll(f.readText(Charsets.UTF_8))) {
                    names[m.groupValues[1]] = m.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
                }
            }

            fun named(type: String): List<String> {
                val prefix = "$type.$modId."

                return names.keys.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.filter { '.' !in it }
            }

            fun files(dir: String, ext: String): List<String> =
                File(root, dir).listFiles().orEmpty()
                    .filter { it.isFile && it.extension == ext }
                    .map { it.nameWithoutExtension }

            fun existing(vararg paths: String): String? = paths.firstOrNull { File(root, it).isFile }

            fun entry(type: String, id: String, file: String?, texture: String?) =
                ContentEntry(id, names["$type.$modId.$id"]?.takeIf { it.isNotBlank() } ?: id, file, texture)

            val blockIds = (named("block") + registeredBlocks + files("$assets/blockstates", "json")).distinct().sorted()
            val blockSet = blockIds.toSet()

            val itemIds = (named("item") + registeredItems + files("$assets/models/item", "json").filter { it !in blockSet })
                .distinct().sorted()

            fun jsons(vararg dirs: String, skip: String? = null): List<ContentEntry> =
                dirs.flatMap { dir ->
                    val base = File(root, "$data/$dir")
                    base.walkTopDown()
                        .onEnter { it == base || it.name != skip }
                        .filter { it.isFile && it.extension == "json" }
                        .map { f ->
                            val rel = f.relativeTo(base).invariantSeparatorsPath
                            ContentEntry(rel.removeSuffix(".json"), rel.removeSuffix(".json"), "$data/$dir/$rel")
                        }
                        .toList()
                }.sortedBy { it.id }

            val textures = listOf("block", "item").flatMap { kind ->
                files("$assets/textures/$kind", "png").sorted().map {
                    val path = "$assets/textures/$kind/$it.png"
                    ContentEntry("$kind/$it", it, path, path)
                }
            }

            return ModContent(
                items = itemIds.map {
                    val texture = existing("$assets/textures/item/$it.png")
                    entry("item", it, existing("$assets/models/item/$it.json") ?: texture, texture)
                },
                blocks = blockIds.map {
                    val texture = existing("$assets/textures/block/$it.png")
                    entry("block", it, existing("$assets/blockstates/$it.json", "$assets/models/block/$it.json") ?: texture, texture)
                },
                mobs = named("entity").sorted().map {
                    entry("entity", it, null, existing("$assets/textures/entity/$it.png"))
                },
                recipes = jsons("recipe", "recipes"),
                textures = textures,
                advancements = jsons("advancement", "advancements", skip = "recipes"),
            )
        }
    }
}
