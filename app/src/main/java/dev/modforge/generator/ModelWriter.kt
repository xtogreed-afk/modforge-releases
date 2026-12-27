package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class ModelKind(val label: String, val isBlock: Boolean) {
    BLOCK_ALL(tr("Блок: одна текстура", "Block: single texture"), true),
    BLOCK_COLUMN(tr("Блок: торец и бок", "Block: end and side"), true),
    BLOCK_BOTTOM_TOP(tr("Блок: верх, низ, бок", "Block: top, bottom, side"), true),
    ITEM(tr("Предмет", "Item"), false),
    TOOL(tr("Инструмент или оружие", "Tool or weapon"), false),
}

data class GeneratedFile(val path: String, val content: String)

object ModelWriter {
    private val NAME = Regex("^[a-z0-9_]{1,64}$")

    fun checkName(name: String): String? =
        if (NAME.matches(name)) null else tr("Имя: a-z, 0-9, _ (до 64 символов)", "Name: a-z, 0-9, _ (up to 64 characters)")

    fun usesItemsDir(mc: String) = Mc.compare(mc, "1.21.4") >= 0

    private fun base(modId: String) = "src/main/resources/assets/$modId"

    fun textures(modId: String, name: String, kind: ModelKind): List<String> = when (kind) {
        ModelKind.BLOCK_ALL -> listOf("block/$name")
        ModelKind.BLOCK_COLUMN -> listOf("block/$name", "block/${name}_top")
        ModelKind.BLOCK_BOTTOM_TOP -> listOf("block/$name", "block/${name}_top", "block/${name}_bottom")
        ModelKind.ITEM, ModelKind.TOOL -> listOf("item/$name")
    }.map { "${base(modId)}/textures/$it.png" }

    fun paths(modId: String, name: String, kind: ModelKind, mc: String): List<String> =
        build(modId, name, kind, mc).map { it.path }

    private fun file(modId: String, path: String, v: Any?) = GeneratedFile("${base(modId)}/$path", Json.pretty(v) + "\n")

    fun blockWrapper(modId: String, name: String, mc: String): List<GeneratedFile> {
        val out = ArrayList<GeneratedFile>()
        out.add(file(modId, "blockstates/$name.json", mapOf("variants" to mapOf("" to mapOf("model" to "$modId:block/$name")))))
        if (usesItemsDir(mc)) {
            out.add(file(modId, "items/$name.json", mapOf("model" to mapOf("type" to "minecraft:model", "model" to "$modId:block/$name"))))
        } else {
            out.add(file(modId, "models/item/$name.json", mapOf("parent" to "$modId:block/$name")))
        }
        return out
    }

    fun itemDefinition(modId: String, name: String, mc: String): List<GeneratedFile> =
        if (usesItemsDir(mc)) {
            listOf(file(modId, "items/$name.json", mapOf("model" to mapOf("type" to "minecraft:model", "model" to "$modId:item/$name"))))
        } else emptyList()

    fun build(modId: String, name: String, kind: ModelKind, mc: String): List<GeneratedFile> {
        require(checkName(name) == null) { checkName(name) ?: "" }
        val root = base(modId)
        val out = ArrayList<GeneratedFile>()
        fun add(path: String, v: Any?) = out.add(GeneratedFile("$root/$path", Json.pretty(v) + "\n"))
        val tex = { suffix: String -> "$modId:block/$name$suffix" }

        if (kind.isBlock) {
            when (kind) {
                ModelKind.BLOCK_ALL -> add(
                    "models/block/$name.json",
                    mapOf("parent" to "minecraft:block/cube_all", "textures" to mapOf("all" to tex(""))),
                )
                ModelKind.BLOCK_COLUMN -> add(
                    "models/block/$name.json",
                    mapOf("parent" to "minecraft:block/cube_column", "textures" to mapOf("end" to tex("_top"), "side" to tex(""))),
                )
                else -> add(
                    "models/block/$name.json",
                    mapOf(
                        "parent" to "minecraft:block/cube_bottom_top",
                        "textures" to mapOf("bottom" to tex("_bottom"), "side" to tex(""), "top" to tex("_top")),
                    ),
                )
            }
            out.addAll(blockWrapper(modId, name, mc).filter { !it.path.endsWith("blockstates/$name.json") })
            out.add(0, blockWrapper(modId, name, mc).first())
        } else {
            val parent = if (kind == ModelKind.TOOL) "minecraft:item/handheld" else "minecraft:item/generated"
            add("models/item/$name.json", mapOf("parent" to parent, "textures" to mapOf("layer0" to "$modId:item/$name")))
            out.addAll(itemDefinition(modId, name, mc))
        }
        return out
    }
}
