package dev.modforge.generator

object CommonItems {
    val vanilla: List<String> = listOf(
        "stick", "diamond", "emerald", "iron_ingot", "gold_ingot", "copper_ingot", "netherite_ingot",
        "coal", "charcoal", "redstone", "lapis_lazuli", "quartz", "amethyst_shard", "string", "leather",
        "paper", "book", "feather", "flint", "bone", "gunpowder", "slime_ball", "ender_pearl", "blaze_rod",
        "glass", "glass_pane", "stone", "cobblestone", "deepslate", "dirt", "sand", "gravel", "obsidian",
        "oak_log", "oak_planks", "iron_block", "gold_block", "diamond_block", "emerald_block", "redstone_block",
        "raw_iron", "raw_gold", "raw_copper", "iron_ore", "gold_ore", "copper_ore", "wheat", "bread",
        "apple", "golden_apple", "carrot", "potato", "beef", "porkchop", "chicken", "cod", "salmon",
        "water_bucket", "bucket", "torch", "chest", "crafting_table", "furnace", "diamond_sword", "diamond_pickaxe",
        "#minecraft:planks", "#minecraft:logs", "#minecraft:stone_crafting_materials", "#minecraft:coals",
    ).map { if (it.startsWith("#")) "#minecraft:${it.removePrefix("#minecraft:")}" else "minecraft:$it" }

    private val LANG_KEY = Regex(""""(?:item|block)\.([a-z0-9_]+)\.([a-z0-9_]+)"\s*:""")

    fun fromLang(langJson: String, modId: String): List<String> =
        LANG_KEY.findAll(langJson)
            .filter { it.groupValues[1] == modId }
            .map { "$modId:${it.groupValues[2]}" }
            .distinct()
            .toList()

    private val BLOCK_KEY = Regex(""""block\.([a-z0-9_]+)\.([a-z0-9_]+)"\s*:""")

    fun blocksFromLang(langJson: String, modId: String): List<String> =
        BLOCK_KEY.findAll(langJson)
            .filter { it.groupValues[1] == modId }
            .map { it.groupValues[2] }
            .distinct()
            .toList()

    private val ITEM_KEY = Regex(""""item\.([a-z0-9_]+)\.([a-z0-9_]+)"\s*:""")

    fun itemsFromLang(langJson: String, modId: String): List<String> =
        ITEM_KEY.findAll(langJson)
            .filter { it.groupValues[1] == modId }
            .map { it.groupValues[2] }
            .distinct()
            .toList()
}
