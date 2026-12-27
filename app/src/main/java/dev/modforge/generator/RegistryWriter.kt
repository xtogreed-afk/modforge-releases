package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class RegKind(val label: String, val className: String) {
    BLOCK(tr("Блок", "Block"), "ModBlocks"),
    ITEM(tr("Предмет", "Item"), "ModItems"),
}

enum class BlockClass { PLAIN, SLAB, STAIRS }

data class FoodSpec(val nutrition: Int = 4, val saturation: Float = 0.3f, val alwaysEdible: Boolean = false)

data class RegDraft(
    val kind: RegKind,
    val name: String,
    val hardness: Float = 1.5f,
    val resistance: Float = 6.0f,
    val requiresTool: Boolean = false,
    val light: Int = 0,
    val blockItem: Boolean = true,
    val maxStack: Int = 64,
    val blockClass: BlockClass = BlockClass.PLAIN,
    val baseBlock: String = "",
    val food: FoodSpec? = null,
)

data class RegContext(val loaderId: String, val mcVersion: String, val mappingId: String?, val modId: String)

data class RegResult(
    val registryClass: String,
    val registrySrc: String,
    val mainSrc: String?,
    val notes: List<String>,
)

object RegistryWriter {
    private val NAME = Regex("^[a-z][a-z0-9_]{0,63}$")
    private val PACKAGE = Regex("""(?m)^\s*package\s+([\w.]+)\s*;""")
    private const val BEGIN = "// modforge:begin"
    private const val END = "// modforge:end"

    private enum class Style { YARN, MOJANG, FORGE, NEOFORGE }

    fun supports(loaderId: String) = loaderId in setOf("fabric", "quilt", "forge", "neoforge")

    private fun style(c: RegContext): Style = when (c.loaderId) {
        "forge" -> Style.FORGE
        "neoforge" -> Style.NEOFORGE
        else -> if (c.mappingId == "mojmap") Style.MOJANG else Style.YARN
    }

    fun checkName(name: String): String? =
        if (NAME.matches(name)) null else tr("Имя: a-z, 0-9, _; начинается с буквы (до 64 символов)", "Name: a-z, 0-9, _; starts with a letter (up to 64 characters)")

    fun validate(d: RegDraft): String? {
        checkName(d.name)?.let { return it }
        if (d.kind == RegKind.BLOCK) {
            if (d.hardness !in 0f..1000f) return tr("Прочность от 0 до 1000", "Hardness must be 0 to 1000")
            if (d.resistance !in 0f..3600000f) return tr("Взрывоустойчивость от 0 до 3600000", "Blast resistance must be 0 to 3600000")
            if (d.light !in 0..15) return tr("Свет от 0 до 15", "Light must be 0 to 15")
            if (d.blockClass == BlockClass.STAIRS) {
                RecipeWriter.checkId(d.baseBlock, allowTag = false)?.let { return tr("Основа лестницы: $it", "Stairs base: $it") }
                val path = RecipeWriter.normalize(d.baseBlock).substringAfter(':')
                if (!Regex("^[a-z0-9_]+$").matches(path)) return tr("Основа лестницы: имя блока без «/» и точек", "Stairs base: block name without “/” or dots")
            }
        } else {
            if (d.maxStack !in 1..64) return tr("Размер стопки от 1 до 64", "Stack size must be 1 to 64")
            d.food?.let {
                if (it.nutrition !in 0..20) return tr("Сытность от 0 до 20", "Nutrition must be 0 to 20")
                if (!(it.saturation in 0f..10f)) return tr("Насыщение от 0 до 10", "Saturation must be 0 to 10")
            }
        }
        return null
    }

    private val MARK = Regex("""(?m)^\s*// modforge:([a-z][a-z0-9_]*)\s*$""")

    fun registered(src: String?): List<String> =
        if (src == null) emptyList()
        else MARK.findAll(src).map { it.groupValues[1] }.filter { it != "begin" && it != "end" }.toList()

    fun path(mainRel: String, kind: RegKind): String {
        val dir = mainRel.substringBeforeLast('/', "")
        return if (dir.isEmpty()) "${kind.className}.java" else "$dir/${kind.className}.java"
    }

    private fun f(v: Float): String {
        val s = if (v == v.toLong().toFloat()) "${v.toLong()}.0" else v.toString()
        return s + "F"
    }

    private fun imports(list: List<String>) = list.distinct().sorted().joinToString("\n") { "import $it;" }

    private fun strength(d: RegDraft) =
        if (d.hardness == d.resistance) ".strength(${f(d.hardness)})" else ".strength(${f(d.hardness)}, ${f(d.resistance)})"

    private fun blockProps(st: Style, d: RegDraft): String {
        val b = StringBuilder(if (st == Style.YARN) "AbstractBlock.Settings.create()" else "BlockBehaviour.Properties.of()")
        b.append(strength(d))
        if (d.requiresTool) b.append(if (st == Style.YARN) ".requiresTool()" else ".requiresCorrectToolForDrops()")
        if (d.light > 0) b.append(if (st == Style.YARN) ".luminance(state -> ${d.light})" else ".lightLevel(state -> ${d.light})")
        return b.toString()
    }

    private fun itemProps(c: RegContext, st: Style, d: RegDraft): String {
        val b = StringBuilder(if (st == Style.YARN) "new Item.Settings()" else "new Item.Properties()")
        if (d.maxStack != 64) b.append(if (st == Style.YARN) ".maxCount(${d.maxStack})" else ".stacksTo(${d.maxStack})")
        d.food?.let { b.append(foodCall(c, st, it)) }
        return b.toString()
    }

    private fun foodCall(c: RegContext, st: Style, f: FoodSpec): String {
        val old = Mc.compare(c.mcVersion, "1.20.5") < 0
        val sat = f.saturation.let { v -> if (v == v.toLong().toFloat()) "${v.toLong()}.0" else v.toString() } + "f"
        val b = StringBuilder()
        if (st == Style.YARN) {
            b.append("new net.minecraft.item.FoodComponent.Builder()")
            b.append(if (old) ".hunger(${f.nutrition})" else ".nutrition(${f.nutrition})")
            b.append(".saturationModifier($sat)")
            if (f.alwaysEdible) b.append(".alwaysEdible()")
        } else {
            b.append("new net.minecraft.world.food.FoodProperties.Builder()")
            b.append(".nutrition(${f.nutrition})")
            b.append(if (old) ".saturationMod($sat)" else ".saturationModifier($sat)")
            if (f.alwaysEdible) b.append(if (old) ".alwaysEat()" else ".alwaysEdible()")
        }
        return ".food($b.build())"
    }

    private fun ver(c: RegContext): Pair<Boolean, Boolean> =
        Pair(Mc.compare(c.mcVersion, "1.21") >= 0, Mc.compare(c.mcVersion, "1.21.2") >= 0)

    private fun busGroups(c: RegContext) = Mc.compare(c.mcVersion, "1.21.6") >= 0

    private fun skeleton(c: RegContext, kind: RegKind, pkg: String): String {
        val st = style(c)
        val (v121, v1212) = ver(c)
        val cls = kind.className
        val head = "package $pkg;\n\n"
        val cdecl = "public final class $cls {\n    private static final String NS = \"${c.modId}\";\n\n"
        val marks = "    $BEGIN\n    $END\n\n"
        val tail = "}\n"
        val isBlock = kind == RegKind.BLOCK

        return when (st) {
            Style.YARN -> {
                val imp = mutableListOf(
                    "net.minecraft.item.Item", "net.minecraft.registry.Registries", "net.minecraft.registry.Registry",
                    "net.minecraft.util.Identifier",
                )
                if (isBlock) imp += listOf("net.minecraft.block.AbstractBlock", "net.minecraft.block.Block", "net.minecraft.item.BlockItem")
                if (v1212) imp += listOf("net.minecraft.registry.RegistryKey", "net.minecraft.registry.RegistryKeys")
                val id = if (v121) "Identifier.of(NS, name)" else "new Identifier(NS, name)"
                val body = if (isBlock) """
    private static Block register(String name, AbstractBlock.Settings settings, boolean withItem) {
        Identifier id = $id;
${if (v1212) "        settings = settings.registryKey(RegistryKey.of(RegistryKeys.BLOCK, id));\n" else ""}        Block block = Registry.register(Registries.BLOCK, id, new Block(settings));
        if (withItem) {
            Item.Settings itemSettings = new Item.Settings();
${if (v1212) "            itemSettings = itemSettings.registryKey(RegistryKey.of(RegistryKeys.ITEM, id)).useBlockPrefixedTranslationKey();\n" else ""}            Registry.register(Registries.ITEM, id, new BlockItem(block, itemSettings));
        }
        return block;
    }
""" else """
    private static Item register(String name, Item.Settings settings) {
        Identifier id = $id;
${if (v1212) "        settings = settings.registryKey(RegistryKey.of(RegistryKeys.ITEM, id));\n" else ""}        return Registry.register(Registries.ITEM, id, new Item(settings));
    }
"""
                head + imports(imp) + "\n\n" + cdecl + "    private $cls() {\n    }\n\n" + marks.trimEnd('\n') + "\n" +
                    body + tr("\n    /** Вызывается из главного класса: загружает этот класс и выполняет регистрации. */\n", "\n    /** Called from the main class: loads this class and performs registrations. */\n") +
                    "    public static void init() {\n    }\n" + tail
            }

            Style.MOJANG -> {
                val rl = Mc.idClass(c.mcVersion)
                val imp = mutableListOf(
                    "net.minecraft.core.Registry", "net.minecraft.core.registries.BuiltInRegistries",
                    "net.minecraft.resources.$rl", "net.minecraft.world.item.Item",
                )
                if (isBlock) imp += listOf("net.minecraft.world.item.BlockItem", "net.minecraft.world.level.block.Block", "net.minecraft.world.level.block.state.BlockBehaviour")
                if (v1212) imp += listOf("net.minecraft.core.registries.Registries", "net.minecraft.resources.ResourceKey")
                val id = if (v121) "$rl.fromNamespaceAndPath(NS, name)" else "new ResourceLocation(NS, name)"
                val body = if (isBlock) """
    private static Block register(String name, BlockBehaviour.Properties props, boolean withItem) {
        $rl id = $id;
${if (v1212) "        props = props.setId(ResourceKey.create(Registries.BLOCK, id));\n" else ""}        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new Block(props));
        if (withItem) {
            Item.Properties itemProps = new Item.Properties();
${if (v1212) "            itemProps = itemProps.setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix();\n" else ""}            Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, itemProps));
        }
        return block;
    }
""" else """
    private static Item register(String name, Item.Properties props) {
        $rl id = $id;
${if (v1212) "        props = props.setId(ResourceKey.create(Registries.ITEM, id));\n" else ""}        return Registry.register(BuiltInRegistries.ITEM, id, new Item(props));
    }
"""
                head + imports(imp) + "\n\n" + cdecl + "    private $cls() {\n    }\n\n" + marks.trimEnd('\n') + "\n" +
                    body + tr("\n    /** Вызывается из главного класса: загружает этот класс и выполняет регистрации. */\n", "\n    /** Called from the main class: loads this class and performs registrations. */\n") +
                    "    public static void init() {\n    }\n" + tail
            }

            Style.FORGE -> {
                val rl = Mc.idClass(c.mcVersion)
                val bg = busGroups(c)
                val busType = if (bg) "BusGroup" else "IEventBus"
                val imp = mutableListOf(
                    "net.minecraft.world.item.Item",
                    if (bg) "net.minecraftforge.eventbus.api.bus.BusGroup" else "net.minecraftforge.eventbus.api.IEventBus",
                    "net.minecraftforge.registries.DeferredRegister", "net.minecraftforge.registries.ForgeRegistries",
                    "net.minecraftforge.registries.RegistryObject",
                )
                if (isBlock) imp += listOf("net.minecraft.world.item.BlockItem", "net.minecraft.world.level.block.Block", "net.minecraft.world.level.block.state.BlockBehaviour")
                if (v1212) imp += listOf("net.minecraft.core.registries.Registries", "net.minecraft.resources.ResourceKey", "net.minecraft.resources.$rl")
                val regs = if (isBlock) {
                    "    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(ForgeRegistries.BLOCKS, NS);\n" +
                        "    public static final DeferredRegister<Item> BLOCK_ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NS);\n\n"
                } else {
                    "    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, NS);\n\n"
                }
                val idHelper = if (v1212) "    private static $rl id(String name) {\n        return $rl.fromNamespaceAndPath(NS, name);\n    }\n\n" else ""
                val reg = if (isBlock) "        BLOCKS.register(bus);\n        BLOCK_ITEMS.register(bus);\n" else "        ITEMS.register(bus);\n"
                head + imports(imp) + "\n\n" + cdecl + regs + "    private $cls() {\n    }\n\n" + marks + idHelper +
                    tr("    /** Вызывается из главного класса: подключает регистры к шине мода. */\n", "    /** Called from the main class: attaches the registers to the mod bus. */\n") +
                    "    public static void register($busType bus) {\n$reg    }\n" + tail
            }

            Style.NEOFORGE -> {
                val imp = mutableListOf(
                    "net.minecraft.world.item.Item", "net.neoforged.bus.api.IEventBus",
                    "net.neoforged.neoforge.registries.DeferredRegister",
                )
                if (isBlock) imp += listOf(
                    "net.minecraft.world.item.BlockItem", "net.minecraft.world.level.block.Block",
                    "net.minecraft.world.level.block.state.BlockBehaviour",
                    "net.neoforged.neoforge.registries.DeferredBlock", "net.neoforged.neoforge.registries.DeferredItem",
                ) else imp += "net.neoforged.neoforge.registries.DeferredItem"
                if (v1212) imp += listOf("net.minecraft.core.registries.Registries", "net.minecraft.resources.ResourceKey")
                val regs = if (isBlock) {
                    "    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(NS);\n" +
                        "    public static final DeferredRegister.Items BLOCK_ITEMS = DeferredRegister.createItems(NS);\n\n"
                } else {
                    "    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(NS);\n\n"
                }
                val reg = if (isBlock) "        BLOCKS.register(bus);\n        BLOCK_ITEMS.register(bus);\n" else "        ITEMS.register(bus);\n"
                head + imports(imp) + "\n\n" + cdecl + regs + "    private $cls() {\n    }\n\n" + marks +
                    tr("    /** Вызывается из главного класса: подключает регистры к шине мода. */\n", "    /** Called from the main class: attaches the registers to the mod bus. */\n") +
                    "    public static void register(IEventBus bus) {\n$reg    }\n" + tail
            }
        }
    }

    private fun baseState(c: RegContext, st: Style, base: String): String {
        val n = RecipeWriter.normalize(base)
        val ns = n.substringBefore(':')
        val k = n.substringAfter(':').uppercase()
        return if (ns == "minecraft") {
            if (st == Style.YARN) "net.minecraft.block.Blocks.$k.getDefaultState()"
            else "net.minecraft.world.level.block.Blocks.$k.defaultBlockState()"
        } else when (st) {
            Style.YARN -> "$k.getDefaultState()"
            Style.MOJANG -> "$k.defaultBlockState()"
            else -> "$k.get().defaultBlockState()"
        }
    }

    private fun newBlock(c: RegContext, st: Style, d: RegDraft, props: String): String {
        val yarn = st == Style.YARN
        return when (d.blockClass) {
            BlockClass.PLAIN -> "new Block($props)"
            BlockClass.SLAB -> if (yarn) "new net.minecraft.block.SlabBlock($props)" else "new net.minecraft.world.level.block.SlabBlock($props)"
            BlockClass.STAIRS ->
                if (yarn) "new net.minecraft.block.StairsBlock(${baseState(c, st, d.baseBlock)}, $props)"
                else "new net.minecraft.world.level.block.StairBlock(${baseState(c, st, d.baseBlock)}, $props)"
        }
    }

    private fun factory(c: RegContext, st: Style, d: RegDraft): String =
        "s -> " + newBlock(c, st, d, "s")

    private val FACTORY_ANCHORS = listOf("    /** Вызывается из главного класса", "    /** Called from the main class: attaches the registers to the mod bus. */\n")

    private fun withFactoryHelper(src: String, c: RegContext): String? {
        if ("java.util.function.Function<" in src) return src
        val at = FACTORY_ANCHORS.map { src.indexOf(it) }.firstOrNull { it >= 0 } ?: -1
        if (at < 0) return null
        val st = style(c)
        val (v121, v1212) = ver(c)
        val text = if (st == Style.YARN) {
            val id = if (v121) "Identifier.of(NS, name)" else "new Identifier(NS, name)"
            "    private static Block register(String name, AbstractBlock.Settings settings,\n" +
                "            java.util.function.Function<AbstractBlock.Settings, Block> factory, boolean withItem) {\n" +
                "        Identifier id = $id;\n" +
                (if (v1212) "        settings = settings.registryKey(RegistryKey.of(RegistryKeys.BLOCK, id));\n" else "") +
                "        Block block = Registry.register(Registries.BLOCK, id, factory.apply(settings));\n" +
                "        if (withItem) {\n" +
                "            Item.Settings itemSettings = new Item.Settings();\n" +
                (if (v1212) "            itemSettings = itemSettings.registryKey(RegistryKey.of(RegistryKeys.ITEM, id)).useBlockPrefixedTranslationKey();\n" else "") +
                "            Registry.register(Registries.ITEM, id, new BlockItem(block, itemSettings));\n" +
                "        }\n        return block;\n    }\n\n"
        } else {
            val rl = Mc.idClass(c.mcVersion)
            val id = if (v121) "$rl.fromNamespaceAndPath(NS, name)" else "new ResourceLocation(NS, name)"
            "    private static Block register(String name, BlockBehaviour.Properties props,\n" +
                "            java.util.function.Function<BlockBehaviour.Properties, Block> factory, boolean withItem) {\n" +
                "        $rl id = $id;\n" +
                (if (v1212) "        props = props.setId(ResourceKey.create(Registries.BLOCK, id));\n" else "") +
                "        Block block = Registry.register(BuiltInRegistries.BLOCK, id, factory.apply(props));\n" +
                "        if (withItem) {\n" +
                "            Item.Properties itemProps = new Item.Properties();\n" +
                (if (v1212) "            itemProps = itemProps.setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix();\n" else "") +
                "            Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, itemProps));\n" +
                "        }\n        return block;\n    }\n\n"
        }
        return src.substring(0, at) + text + src.substring(at)
    }

    private fun entry(c: RegContext, d: RegDraft): String {
        val st = style(c)
        val (_, v1212) = ver(c)
        val n = d.name
        val k = n.uppercase()
        val tag = "    // modforge:$n\n"
        if (d.kind == RegKind.BLOCK) {
            val props = blockProps(st, d)
            val cls = d.blockClass
            return when (st) {
                Style.YARN, Style.MOJANG ->
                    if (cls == BlockClass.PLAIN) tag + "    public static final Block $k = register(\"$n\",\n            $props, ${d.blockItem});\n"
                    else tag + "    public static final Block $k = register(\"$n\",\n            $props,\n            ${factory(c, st, d)}, ${d.blockItem});\n"
                Style.FORGE -> {
                    val p = if (v1212) "$props.setId(ResourceKey.create(Registries.BLOCK, id(\"$n\")))" else props
                    val ip = if (v1212) "new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id(\"$n\"))).useBlockDescriptionPrefix()" else "new Item.Properties()"
                    tag + "    public static final RegistryObject<Block> $k = BLOCKS.register(\"$n\",\n            () -> ${newBlock(c, st, d, p)});\n" +
                        if (d.blockItem) "    public static final RegistryObject<Item> ${k}_ITEM = BLOCK_ITEMS.register(\"$n\",\n            () -> new BlockItem($k.get(), $ip));\n" else ""
                }
                Style.NEOFORGE -> if (v1212) {
                    val p = "$props.setId(ResourceKey.create(Registries.BLOCK, id))"
                    tag + "    public static final DeferredBlock<Block> $k = BLOCKS.register(\"$n\",\n            id -> ${newBlock(c, st, d, p)});\n" +
                        if (d.blockItem) "    public static final DeferredItem<BlockItem> ${k}_ITEM = BLOCK_ITEMS.register(\"$n\",\n            id -> new BlockItem($k.get(), new Item.Properties().setId(ResourceKey.create(Registries.ITEM, id)).useBlockDescriptionPrefix()));\n" else ""
                } else
                    (if (cls == BlockClass.PLAIN) tag + "    public static final DeferredBlock<Block> $k = BLOCKS.registerSimpleBlock(\"$n\",\n            $props);\n"
                    else tag + "    public static final DeferredBlock<Block> $k = BLOCKS.registerBlock(\"$n\",\n            p -> ${newBlock(c, st, d, "p")},\n            $props);\n") +
                        if (d.blockItem) "    public static final DeferredItem<BlockItem> ${k}_ITEM = BLOCK_ITEMS.registerSimpleBlockItem(\"$n\", $k);\n" else ""
            }
        }
        val props = itemProps(c, st, d)
        return when (st) {
            Style.YARN, Style.MOJANG -> tag + "    public static final Item $k = register(\"$n\", $props);\n"
            Style.FORGE -> {
                val p = if (v1212) "$props.setId(ResourceKey.create(Registries.ITEM, id(\"$n\")))" else props
                tag + "    public static final RegistryObject<Item> $k = ITEMS.register(\"$n\",\n            () -> new Item($p));\n"
            }
            Style.NEOFORGE ->
                if (v1212) tag + "    public static final DeferredItem<Item> $k = ITEMS.register(\"$n\",\n            id -> new Item($props.setId(ResourceKey.create(Registries.ITEM, id))));\n"
                else tag + "    public static final DeferredItem<Item> $k = ITEMS.registerSimpleItem(\"$n\", $props);\n"
        }
    }

    private fun insertEntry(src: String, entry: String): String? {
        val i = src.indexOf(END)
        if (i < 0) return null
        val lineStart = src.lastIndexOf('\n', i) + 1
        return src.substring(0, lineStart) + "\n" + entry + src.substring(lineStart)
    }

    private fun insertAfter(src: String, idx: Int, stmt: String) = src.substring(0, idx) + "\n        $stmt" + src.substring(idx)

    private fun withImport(src: String, fq: String): String {
        if ("import $fq;" in src) return src
        val firstImport = Regex("(?m)^import ").find(src)
        if (firstImport != null) return src.substring(0, firstImport.range.first) + "import $fq;\n" + src.substring(firstImport.range.first)
        val pkg = PACKAGE.find(src) ?: return src
        return src.substring(0, pkg.range.last + 1) + "\n\nimport $fq;" + src.substring(pkg.range.last + 1)
    }

    internal fun patchMain(src: String, c: RegContext, mainClass: String, regClass: String): Pair<String?, String?> {
        val st = style(c)
        val needle = if (st == Style.YARN || st == Style.MOJANG) "$regClass.init(" else "$regClass.register("
        if (needle in src) return null to null
        fun manual(line: String) = null to tr("Не нашёл, куда вставить вызов. Добавьте в $mainClass вручную: $line", "Couldn't find where to insert the call. Add it to $mainClass manually: $line")
        val cls = Regex.escape(mainClass)
        return when (st) {
            Style.YARN, Style.MOJANG -> {
                val m = Regex("""void\s+onInitialize\s*\([^)]*\)\s*\{""").find(src) ?: return manual("$regClass.init();")
                insertAfter(src, m.range.last + 1, "$regClass.init();") to null
            }
            Style.FORGE -> {
                val bus = if (busGroups(c)) "getModBusGroup()" else "getModEventBus()"
                val m = Regex("""public\s+$cls\s*\(\s*(?:(?:final\s+)?FMLJavaModLoadingContext\s+(\w+))?\s*\)\s*\{""").find(src)
                val name = m?.groupValues?.get(1).orEmpty()
                val call = "$regClass.register(${name.ifEmpty { "FMLJavaModLoadingContext.get()" }}.$bus);"
                if (m == null) return manual(call)
                val out = insertAfter(src, m.range.last + 1, call)
                (if (name.isEmpty()) withImport(out, "net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext") else out) to null
            }
            Style.NEOFORGE -> {
                val m = Regex("""public\s+$cls\s*\(([^)]*)\)\s*\{""").find(src)
                val bus = m?.let { Regex("""IEventBus\s+(\w+)""").find(it.groupValues[1])?.groupValues?.get(1) }
                if (m == null || bus == null) return manual("$regClass.register(modEventBus);")
                insertAfter(src, m.range.last + 1, "$regClass.register($bus);") to null
            }
        }
    }

    fun apply(
        c: RegContext,
        d: RegDraft,
        mainClass: String,
        mainSrc: String,
        regSrc: String?,
        otherSrc: String?,
    ): RegResult {
        require(supports(c.loaderId)) { tr("Загрузчик ${c.loaderId} не поддержан", "Loader ${c.loaderId} is not supported") }
        validate(d)?.let { throw IllegalArgumentException(it) }
        val pkg = PACKAGE.find(mainSrc)?.groupValues?.get(1)
            ?: throw IllegalArgumentException(tr("В главном классе нет строки package", "The main class has no package line"))

        val marker = "// modforge:${d.name}\n"
        for (s in listOfNotNull(regSrc, otherSrc)) {
            if (marker in s.replace("\r\n", "\n")) throw IllegalArgumentException(tr("«${d.name}» уже зарегистрирован", "“${d.name}” is already registered"))
        }
        val consts = mutableListOf(d.name.uppercase())
        if (d.kind == RegKind.BLOCK && d.blockItem) consts += d.name.uppercase() + "_ITEM"
        if (regSrc != null) {
            consts.firstOrNull { Regex("""\b$it\b""").containsMatchIn(regSrc) }
                ?.let { throw IllegalArgumentException(tr("Константа $it уже есть в ${d.kind.className}.java", "Constant $it already exists in ${d.kind.className}.java")) }
        }

        val cls = d.kind.className
        var base = regSrc ?: skeleton(c, d.kind, pkg)
        if (d.kind == RegKind.BLOCK && d.blockClass == BlockClass.STAIRS) {
            val bn = RecipeWriter.normalize(d.baseBlock)
            val ns = bn.substringBefore(':')
            val bp = bn.substringAfter(':')
            if (ns != "minecraft" && ns != c.modId) {
                throw IllegalArgumentException(tr("Основа лестницы: только блок игры (minecraft:...) или блок этого мода", "Stairs base: only a game block (minecraft:...) or a block from this mod"))
            }
            if (ns == c.modId && "// modforge:$bp\n" !in base.replace("\r\n", "\n")) {
                throw IllegalArgumentException(tr("Блок-основа «$bp» не зарегистрирован в $cls.java: сначала зарегистрируйте его", "Base block “$bp” is not registered in $cls.java: register it first"))
            }
        }
        if (d.kind == RegKind.BLOCK && d.blockClass != BlockClass.PLAIN && style(c).let { it == Style.YARN || it == Style.MOJANG }) {
            base = withFactoryHelper(base, c)
                ?: throw IllegalArgumentException(tr("В $cls.java не найдено место для вспомогательного метода register(...). Удалите файл, чтобы создать заново", "No place for the register(...) helper method in $cls.java. Delete the file to recreate it"))
        }
        val src = insertEntry(base, entry(c, d))
            ?: throw IllegalArgumentException(tr("В $cls.java нет строки $END. Верните её или удалите файл, чтобы создать заново", "$cls.java has no $END line. Restore it or delete the file to recreate it"))
        val (newMain, note) = patchMain(mainSrc, c, mainClass, cls)
        return RegResult(cls, src, newMain, listOfNotNull(note))
    }
}
