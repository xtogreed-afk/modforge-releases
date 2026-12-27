package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc
import java.util.Locale

data class MobDraft(
    val name: String,
    val hostile: Boolean = true,
    val health: Float = 20f,
    val damage: Float = 3f,
    val speed: Float = 0.25f,
    val drop: String = "",
    val dropMin: Int = 0,
    val dropMax: Int = 2,
    val spawnWeight: Int = 20,
    val groupMin: Int = 1,
    val groupMax: Int = 3,
)

data class MobPlan(
    val files: List<GeneratedFile>,
    val updates: List<GeneratedFile>,
    val texturePath: String,
    val notes: List<String>,
)

object MobWriter {
    private val NAME = Regex("^[a-z][a-z0-9_]{0,40}$")
    private val PACKAGE = Regex("""(?m)^\s*package\s+([\w.]+)\s*;""")
    private val MARK = Regex("""(?m)^// mob:([a-z0-9_]+)\|(true|false)\|([\d.]+)\|([\d.]+)\|([\d.]+)\|([\d.]+)\|([\d.]+)\|(\d+)\|(\d+)\|(\d+)$""")

    private class Spec(val d: MobDraft, val width: Float, val height: Float) {
        val cls = d.name.split('_').joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
        val const = d.name.uppercase()
        fun mark() = "// mob:${d.name}|${d.hostile}|$width|$height|${d.health}|${d.damage}|${d.speed}|${d.spawnWeight}|${d.groupMin}|${d.groupMax}"
    }

    private class Env(val c: RegContext, val pkg: String) {
        val loader = c.loaderId
        val fabric = loader == "fabric" || loader == "quilt"
        val yarn = fabric && c.mappingId != "mojmap" && at("26.0").not()
        fun at(v: String) = Mc.compare(c.mcVersion, v) >= 0
        val states = at("1.21.2")
        val rl get() = if (yarn) "Identifier" else Mc.idClass(c.mcVersion)
        val rlImport get() = if (yarn) "net.minecraft.util.Identifier" else "net.minecraft.resources.$rl"
        fun id(path: String) = when {
            !at("1.21") -> "new $rl(\"${c.modId}\", \"$path\")"
            yarn -> "Identifier.of(\"${c.modId}\", \"$path\")"
            else -> "$rl.fromNamespaceAndPath(\"${c.modId}\", \"$path\")"
        }
    }

    fun validate(d: MobDraft): String? {
        if (!NAME.matches(d.name)) return tr("Имя: a-z, 0-9, _; начинается с буквы (до 41 символа)", "Name: a-z, 0-9, _; starts with a letter (up to 41 characters)")
        if (d.health !in 1f..1024f) return tr("Здоровье от 1 до 1024", "Health must be 1 to 1024")
        if (d.damage !in 0f..2048f) return tr("Урон от 0 до 2048", "Damage must be 0 to 2048")
        if (d.speed !in 0f..2f) return tr("Скорость от 0 до 2", "Speed must be 0 to 2")
        if (d.drop.isNotBlank()) {
            RecipeWriter.checkId(d.drop, allowTag = false)?.let { return tr("Дроп: $it", "Drop: $it") }
            if (d.dropMin !in 0..64 || d.dropMax !in 1..64 || d.dropMax < d.dropMin) return tr("Количество дропа: 0–64, максимум не меньше минимума", "Drop amount: 0–64, max not less than min")
        }
        if (d.spawnWeight !in 0..1000) return tr("Частота спавна от 0 до 1000", "Spawn weight must be 0 to 1000")
        if (d.groupMin !in 1..16 || d.groupMax !in 1..16 || d.groupMax < d.groupMin) return tr("Размер стаи: 1–16, максимум не меньше минимума", "Group size: 1–16, max not less than min")
        return null
    }

    fun unsupported(c: RegContext): String? {
        if (!RegistryWriter.supports(c.loaderId)) return tr("Загрузчик ${c.loaderId} не поддержан", "Loader ${c.loaderId} is not supported")
        if (Mc.compare(c.mcVersion, "1.20.1") < 0) return tr("Мобы поддерживаются с 1.20.1", "Mobs are supported from 1.20.1")
        val e = Env(c, "x")
        if (e.yarn && e.states) return tr("Для мобов на Fabric ${c.mcVersion} создайте проект с маппингами Mojang: имена Yarn для этой версии не проверены", "For mobs on Fabric ${c.mcVersion}, create a project with Mojang mappings: Yarn names are unverified for this version")
        return null
    }

    private fun dir(mainRel: String) = mainRel.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

    fun centralPath(mainRel: String) = dir(mainRel) + "ModMobs.java"
    fun clientPath(mainRel: String) = dir(mainRel) + "client/ModMobsClient.java"

    fun registered(central: String?): List<String> = central?.let { s -> MARK.findAll(s.replace("\r\n", "\n")).map { it.groupValues[1] }.toList() }.orEmpty()

    private fun specs(central: String?): List<Spec> = MARK.findAll(central.orEmpty().replace("\r\n", "\n")).map { m ->
        val g = m.groupValues
        Spec(
            MobDraft(g[1], g[2].toBoolean(), g[5].toFloat(), g[6].toFloat(), g[7].toFloat(),
                spawnWeight = g[8].toInt(), groupMin = g[9].toInt(), groupMax = g[10].toInt()),
            g[3].toFloat(), g[4].toFloat(),
        )
    }.toList()

    fun build(c: RegContext, d: MobDraft, model: BbModel, mainRel: String, mainSrc: String, central: String?, metadata: String?): MobPlan {
        validate(d)?.let { throw IllegalArgumentException(it) }
        unsupported(c)?.let { throw IllegalArgumentException(it) }
        val pkg = PACKAGE.find(mainSrc)?.groupValues?.get(1) ?: throw IllegalArgumentException(tr("В главном классе нет строки package", "The main class has no package line"))
        val e = Env(c, pkg)
        val old = specs(central)
        require(old.none { it.d.name == d.name }) { tr("Моб «${d.name}» уже есть", "Mob “${d.name}” already exists") }
        require(central == null || old.isNotEmpty()) { tr("ModMobs.java уже есть, но создан не конструктором — переименуйте его", "ModMobs.java exists but wasn't created by the builder — rename it") }
        val (w, h) = model.size()
        val spec = Spec(d, w, h)
        val all = old + spec
        val base = dir(mainRel)
        val files = ArrayList<GeneratedFile>()
        files += GeneratedFile("${base}entity/${spec.cls}Entity.java", entity(e, spec))
        files += GeneratedFile("${base}client/${spec.cls}Model.java", modelClass(e, spec, model))
        files += GeneratedFile("${base}client/${spec.cls}Renderer.java", renderer(e, spec))
        val data = "src/main/resources/data/${c.modId}"
        files += GeneratedFile("$data/${Mc.lootDir(c.mcVersion)}/entities/${d.name}.json", loot(d))
        if (!e.fabric && d.spawnWeight > 0) {
            val ns = c.loaderId
            val count = if (ns == "neoforge" && e.at("26.3")) {
                """"count": { "type": "minecraft:uniform", "min_inclusive": ${d.groupMin}, "max_inclusive": ${d.groupMax} }"""
            } else """"minCount": ${d.groupMin}, "maxCount": ${d.groupMax}"""
            files += GeneratedFile(
                "$data/$ns/biome_modifier/${d.name}_spawn.json",
                "{\n  \"type\": \"$ns:add_spawns\",\n  \"biomes\": \"#minecraft:is_overworld\",\n" +
                    "  \"spawners\": { \"type\": \"${c.modId}:${d.name}\", \"weight\": ${d.spawnWeight}, $count }\n}\n",
            )
        }

        val updates = ArrayList<GeneratedFile>()
        updates += GeneratedFile(centralPath(mainRel), if (e.fabric) centralFabric(e, all) else centralForge(e, all))
        updates += GeneratedFile(clientPath(mainRel), if (e.fabric) clientFabric(e, all) else clientForge(e, all))
        val notes = ArrayList<String>()
        val mainClass = mainRel.substringAfterLast('/').removeSuffix(".java")
        val (patched, note) = RegistryWriter.patchMain(mainSrc, c, mainClass, "ModMobs")
        patched?.let { updates += GeneratedFile(mainRel, it) }
        note?.let { notes += it }
        if (e.fabric) {
            val path = "src/main/resources/${c.loaderId}.mod.json"
            val entry = "$pkg.client.ModMobsClient"
            if (metadata == null) notes += tr("Не найден $path: добавьте $entry в клиентские точки входа", "$path not found: add $entry to the client entrypoints")
            else if (entry !in metadata) {
                val out = addClientEntry(metadata, c.loaderId == "quilt", entry)
                if (out == null) notes += tr("Добавьте $entry в клиентские точки входа $path", "Add $entry to the client entrypoints in $path") else updates += GeneratedFile(path, out)
            }
            if (c.loaderId == "quilt") notes += tr("Quilt: нужен Quilted Fabric API (он уже есть в шаблоне проекта)", "Quilt: Quilted Fabric API is required (already in the project template)")
        }
        if (model.texture == null) notes += tr("В модели нет вшитой текстуры: положите PNG в textures/entity/${d.name}.png", "The model has no embedded texture: put a PNG at textures/entity/${d.name}.png")
        return MobPlan(files, updates, "src/main/resources/assets/${c.modId}/textures/entity/${d.name}.png", notes)
    }

    internal fun addClientEntry(json: String, quilt: Boolean, entry: String): String? {
        val key = if (quilt) "client_init" else "client"
        Regex("\"$key\"\\s*:\\s*\\[").find(json)?.let {
            val rest = json.substring(it.range.last + 1)
            val comma = if (rest.trimStart().startsWith("]")) "" else ", "
            return json.substring(0, it.range.last + 1) + "\"$entry\"$comma" + rest
        }
        Regex("\"$key\"\\s*:\\s*\"([^\"]+)\"").find(json)?.let {
            return json.replaceRange(it.range, "\"$key\": [\"${it.groupValues[1]}\", \"$entry\"]")
        }
        val block = Regex("\"entrypoints\"\\s*:\\s*\\{").find(json) ?: return null
        return json.substring(0, block.range.last + 1) + "\n    \"$key\": [\"$entry\"]," + json.substring(block.range.last + 1)
    }

    private fun java(pkg: String, imports: List<String>, body: String) =
        "package $pkg;\n\n" + imports.distinct().sorted().joinToString("") { "import $it;\n" } + "\n" + body.trimEnd() + "\n"

    private fun f(v: Float): String = (if (v == v.toLong().toFloat()) "${v.toLong()}.0" else String.format(Locale.ROOT, "%.5f", v).trimEnd('0').let { if (it.endsWith(".")) it + "0" else it }) + "F"

    private fun loot(d: MobDraft): String {
        if (d.drop.isBlank()) return "{\n  \"type\": \"minecraft:entity\",\n  \"pools\": []\n}\n"
        return Json.pretty(
            mapOf(
                "type" to "minecraft:entity",
                "pools" to listOf(
                    mapOf(
                        "rolls" to 1,
                        "entries" to listOf(
                            mapOf(
                                "type" to "minecraft:item", "name" to RecipeWriter.normalize(d.drop),
                                "functions" to listOf(mapOf("function" to "minecraft:set_count", "count" to mapOf("type" to "minecraft:uniform", "min" to d.dropMin, "max" to d.dropMax))),
                            ),
                        ),
                    ),
                ),
            ),
        ) + "\n"
    }

    private fun entity(e: Env, s: Spec): String {
        val d = s.d
        val name = "${s.cls}Entity"
        if (e.yarn) {
            val parent = if (d.hostile) "HostileEntity" else "PathAwareEntity"
            val attr = "EntityAttributes"
            val prefix = "GENERIC_"
            val imports = mutableListOf(
                "net.minecraft.entity.EntityType", "net.minecraft.entity.ai.goal.SwimGoal",
                "net.minecraft.entity.ai.goal.LookAroundGoal", "net.minecraft.entity.ai.goal.LookAtEntityGoal",
                "net.minecraft.entity.ai.goal.WanderAroundFarGoal", "net.minecraft.entity.attribute.DefaultAttributeContainer",
                "net.minecraft.entity.attribute.EntityAttributes", "net.minecraft.entity.player.PlayerEntity", "net.minecraft.world.World",
                if (d.hostile) "net.minecraft.entity.mob.HostileEntity" else "net.minecraft.entity.mob.PathAwareEntity",
            )
            if (d.hostile) imports += listOf("net.minecraft.entity.ai.goal.MeleeAttackGoal", "net.minecraft.entity.ai.goal.ActiveTargetGoal", "net.minecraft.entity.ai.goal.RevengeGoal")
            val fight = if (d.hostile) "        goalSelector.add(2, new MeleeAttackGoal(this, 1.0D, false));\n" else ""
            val target = if (d.hostile) "        targetSelector.add(1, new RevengeGoal(this));\n        targetSelector.add(2, new ActiveTargetGoal<>(this, PlayerEntity.class, true));\n" else ""
            val create = if (d.hostile) "HostileEntity.createHostileAttributes()" else "PathAwareEntity.createMobAttributes()"
            return java("${e.pkg}.entity", imports, """
public class $name extends $parent {
    public $name(EntityType<? extends $name> type, World world) {
        super(type, world);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
$fight        goalSelector.add(5, new WanderAroundFarGoal(this, 1.0D));
        goalSelector.add(6, new LookAtEntityGoal(this, PlayerEntity.class, 8.0F));
        goalSelector.add(7, new LookAroundGoal(this));
$target    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return $create
                .add($attr.${prefix}MAX_HEALTH, ${d.health}D)
                .add($attr.${prefix}MOVEMENT_SPEED, ${d.speed}D)${if (d.hostile) "\n                .add($attr.${prefix}ATTACK_DAMAGE, ${d.damage}D)" else ""};
    }
}
""")
        }
        val parent = if (d.hostile) "Monster" else "PathfinderMob"
        val imports = mutableListOf(
            "net.minecraft.world.entity.EntityType", "net.minecraft.world.entity.ai.goal.FloatGoal",
            "net.minecraft.world.entity.ai.goal.RandomLookAroundGoal", "net.minecraft.world.entity.ai.goal.LookAtPlayerGoal",
            "net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal", "net.minecraft.world.entity.ai.attributes.AttributeSupplier",
            "net.minecraft.world.entity.ai.attributes.Attributes", "net.minecraft.world.entity.player.Player", "net.minecraft.world.level.Level",
            if (d.hostile) "net.minecraft.world.entity.monster.Monster" else "net.minecraft.world.entity.PathfinderMob",
        )
        if (d.hostile) imports += listOf("net.minecraft.world.entity.ai.goal.MeleeAttackGoal", "net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal", "net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal")
        val fight = if (d.hostile) "        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0D, false));\n" else ""
        val target = if (d.hostile) "        targetSelector.addGoal(1, new HurtByTargetGoal(this));\n        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));\n" else ""
        val create = if (d.hostile) "Monster.createMonsterAttributes()" else "PathfinderMob.createMobAttributes()"
        return java("${e.pkg}.entity", imports, """
public class $name extends $parent {
    public $name(EntityType<? extends $name> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
$fight        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 1.0D));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
$target    }

    public static AttributeSupplier.Builder createAttributes() {
        return $create
                .add(Attributes.MAX_HEALTH, ${d.health}D)
                .add(Attributes.MOVEMENT_SPEED, ${d.speed}D)${if (d.hostile) "\n                .add(Attributes.ATTACK_DAMAGE, ${d.damage}D)" else ""};
    }
}
""")
    }

    private class Part(val name: String, val pivot: List<Float>, val rot: List<Float>, val cubes: List<String>, val children: List<Part>)

    private fun modelClass(e: Env, s: Spec, m: BbModel): String {
        val used = HashMap<String, Int>()
        fun unique(raw: String): String {
            val clean = raw.lowercase().replace(Regex("[^a-z0-9_]"), "_").ifEmpty { "bone" }
            val n = used.merge(clean, 1, Int::plus)!!
            return if (n == 1) clean else unique("${clean}_$n")
        }
        fun rad(deg: List<Float>) = listOf(-deg[0], -deg[1], deg[2]).map { (it * Math.PI / 180).toFloat() }

        fun box(c: BbCube, pivot: List<Float>): String {
            val dx = c.to[0] - c.from[0]; val dy = c.to[1] - c.from[1]; val dz = c.to[2] - c.from[2]
            val x = pivot[0] - c.to[0]; val y = -c.from[1] - dy + pivot[1]; val z = c.from[2] - pivot[2]
            return if (e.yarn) {
                ".uv(${c.u}, ${c.v})${if (c.mirror) ".mirrored()" else ""}.cuboid(${f(x)}, ${f(y)}, ${f(z)}, ${f(dx)}, ${f(dy)}, ${f(dz)}, new Dilation(${f(c.inflate)}))${if (c.mirror) ".mirrored(false)" else ""}"
            } else {
                ".texOffs(${c.u}, ${c.v})${if (c.mirror) ".mirror()" else ""}.addBox(${f(x)}, ${f(y)}, ${f(z)}, ${f(dx)}, ${f(dy)}, ${f(dz)}, new CubeDeformation(${f(c.inflate)}))${if (c.mirror) ".mirror(false)" else ""}"
            }
        }

        fun part(b: BbBone, parent: List<Float>?): Part {
            val pivot = if (parent == null) listOf(-b.origin[0], 24 - b.origin[1], b.origin[2])
            else listOf(-(b.origin[0] - parent[0]), -(b.origin[1] - parent[1]), b.origin[2] - parent[2])
            val name = unique(b.name)
            val (turned, flat) = b.cubes.partition { c -> c.rotation.any { it != 0f } }
            val extra = turned.map { c ->
                val p = listOf(-(c.origin[0] - b.origin[0]), -(c.origin[1] - b.origin[1]), c.origin[2] - b.origin[2])
                Part(unique("${name}_cube"), p, rad(c.rotation), listOf(box(c, c.origin)), emptyList())
            }
            return Part(name, pivot, rad(b.rotation), flat.map { box(it, b.origin) }, extra + b.children.map { part(it, b.origin) })
        }

        val parts = m.bones.map { part(it, null) }
        var counter = 0
        val body = StringBuilder()
        val anim = ArrayList<Triple<String, String, List<String>>>()
        fun emit(p: Part, parentVar: String, path: List<String>) {
            val v = "p${counter++}"
            val here = path + p.name
            val builder = (if (e.yarn) "ModelPartBuilder.create()" else "CubeListBuilder.create()") +
                p.cubes.joinToString("") { "\n                $it" }
            val zero = p.rot.all { it == 0f }
            val pos = "${f(p.pivot[0])}, ${f(p.pivot[1])}, ${f(p.pivot[2])}"
            val rot = "${f(p.rot[0])}, ${f(p.rot[1])}, ${f(p.rot[2])}"
            val pose = if (e.yarn) {
                if (zero) "ModelTransform.pivot($pos)" else "ModelTransform.of($pos, $rot)"
            } else {
                if (zero) "PartPose.offset($pos)" else "PartPose.offsetAndRotation($pos, $rot)"
            }
            val type = if (e.yarn) "ModelPartData" else "PartDefinition"
            val call = if (e.yarn) "addChild" else "addOrReplaceChild"
            body.append("        $type $v = $parentVar.$call(\"${p.name}\", $builder,\n                $pose);\n")
            val kind = when {
                p.name == "head" -> "head"
                "leg" in p.name && !p.name.endsWith("legs") && "_cube" !in p.name -> "leg"
                "arm" in p.name && !p.name.endsWith("arms") && "_cube" !in p.name && "armor" !in p.name -> "arm"
                else -> null
            }
            if (kind != null && anim.none { it.third == here.dropLast(1) }) anim += Triple("part${anim.size}", kind, here)
            p.children.forEach { emit(it, v, here) }
        }
        parts.forEach { emit(it, "root", emptyList()) }

        val child = "getChild"
        val fields = anim.joinToString("") { "    private final ModelPart ${it.first};\n" }
        val init = anim.joinToString("") { (field, _, path) -> "        $field = root" + path.joinToString("") { ".$child(\"$it\")" } + ";\n" }
        val headYaw = if (e.states) "state.yRot" else "headYaw"
        val headPitch = if (e.states) "state.xRot" else "headPitch"
        val swing = if (e.states) "state.walkAnimationPos" else "limbSwing"
        val amount = if (e.states) "state.walkAnimationSpeed" else "limbSwingAmount"
        val yawField = if (e.yarn) "yaw" else "yRot"
        val pitchField = if (e.yarn) "pitch" else "xRot"
        val cos = if (e.yarn) "MathHelper.cos" else "Mth.cos"
        var legs = 0
        var arms = 0
        val moves = anim.joinToString("") { (field, kind, path) ->
            when (kind) {
                "head" -> "        $field.$yawField = $headYaw * 0.017453292F;\n        $field.$pitchField = $headPitch * 0.017453292F;\n"
                else -> {
                    val index = if (kind == "leg") legs++ else arms++
                    val leaf = path.last()
                    val left = "left" in leaf
                    val right = "right" in leaf
                    var phase = if (left) 1 else if (right) 0 else index % 2
                    if (kind == "arm") phase = 1 - phase
                    val power = if (kind == "leg") "1.4F" else "1.0F"
                    "        $field.$pitchField = $cos($swing * 0.6662F${if (phase == 1) " + 3.1415927F" else ""}) * $power * $amount;\n"
                }
            }
        }
        val name = "${s.cls}Model"
        val entity = "${s.cls}Entity"
        val imports = mutableListOf<String>()
        val layer: String
        val tail: String
        if (e.yarn) {
            imports += listOf(
                "net.minecraft.client.model.Dilation", "net.minecraft.client.model.ModelData", "net.minecraft.client.model.ModelPart",
                "net.minecraft.client.model.ModelPartBuilder", "net.minecraft.client.model.ModelPartData", "net.minecraft.client.model.ModelTransform",
                "net.minecraft.client.model.TexturedModelData", "net.minecraft.util.math.MathHelper",
                "net.minecraft.client.render.entity.model.SinglePartEntityModel", "net.minecraft.client.render.entity.model.EntityModelLayer",
                "net.minecraft.util.Identifier", "${e.pkg}.entity.$entity",
            )
            layer = "EntityModelLayer"
            tail = """
    @Override
    public ModelPart getPart() {
        return root;
    }

    @Override
    public void setAngles($entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
$moves    }
"""
        } else {
            imports += listOf(
                "net.minecraft.client.model.geom.ModelPart", "net.minecraft.client.model.geom.ModelLayerLocation",
                "net.minecraft.client.model.geom.PartPose", "net.minecraft.client.model.geom.builders.CubeDeformation",
                "net.minecraft.client.model.geom.builders.CubeListBuilder", "net.minecraft.client.model.geom.builders.LayerDefinition",
                "net.minecraft.client.model.geom.builders.MeshDefinition", "net.minecraft.client.model.geom.builders.PartDefinition",
                "net.minecraft.util.Mth", e.rlImport,
            )
            layer = "ModelLayerLocation"
            tail = if (e.states) {
                imports += listOf("net.minecraft.client.model.EntityModel", "net.minecraft.client.renderer.entity.state.LivingEntityRenderState")
                """
    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
$moves    }
"""
            } else {
                imports += listOf("net.minecraft.client.model.HierarchicalModel", "${e.pkg}.entity.$entity")
                """
    @Override
    public ModelPart root() {
        return root;
    }

    @Override
    public void setupAnim($entity entity, float limbSwing, float limbSwingAmount, float age, float headYaw, float headPitch) {
$moves    }
"""
            }
        }
        val parent = if (e.yarn) "SinglePartEntityModel<$entity>" else if (e.states) "EntityModel<LivingEntityRenderState>" else "HierarchicalModel<$entity>"
        val keepRoot = if (e.states) "        super(root);\n" else "        this.root = root;\n"
        val rootField = if (e.states) "" else "    private final ModelPart root;\n"
        val data = if (e.yarn) "TexturedModelData" else "LayerDefinition"
        val mesh = if (e.yarn) "        ModelData mesh = new ModelData();\n        ModelPartData root = mesh.getRoot();\n"
        else "        MeshDefinition mesh = new MeshDefinition();\n        PartDefinition root = mesh.getRoot();\n"
        val done = if (e.yarn) "TexturedModelData.of(mesh, ${m.texWidth}, ${m.texHeight})" else "LayerDefinition.create(mesh, ${m.texWidth}, ${m.texHeight})"
        val make = if (e.yarn) "getTexturedModelData" else "createBodyLayer"
        return java("${e.pkg}.client", imports, """
public class $name extends $parent {
    public static final $layer LAYER = new $layer(${e.id(s.d.name)}, "main");

$rootField$fields
    public $name(ModelPart root) {
$keepRoot$init    }

    public static $data $make() {
$mesh$body        return $done;
    }
$tail}
""")
    }

    private fun renderer(e: Env, s: Spec): String {
        val name = "${s.cls}Renderer"
        val model = "${s.cls}Model"
        val entity = "${s.cls}Entity"
        val tex = e.id("textures/entity/${s.d.name}.png")
        val shadow = f((Math.round(s.width * 50) / 100f).coerceAtMost(2f))
        if (e.yarn) {
            return java(
                "${e.pkg}.client",
                listOf("net.minecraft.client.render.entity.EntityRendererFactory", "net.minecraft.client.render.entity.MobEntityRenderer", "net.minecraft.util.Identifier", "${e.pkg}.entity.$entity"),
                """
public class $name extends MobEntityRenderer<$entity, $model> {
    private static final Identifier TEXTURE = $tex;

    public $name(EntityRendererFactory.Context context) {
        super(context, new $model(context.getPart($model.LAYER)), $shadow);
    }

    @Override
    public Identifier getTexture($entity entity) {
        return TEXTURE;
    }
}
""",
            )
        }
        val imports = mutableListOf("net.minecraft.client.renderer.entity.EntityRendererProvider", "net.minecraft.client.renderer.entity.MobRenderer", e.rlImport, "${e.pkg}.entity.$entity")
        val generics: String
        val methods: String
        if (e.states) {
            imports += "net.minecraft.client.renderer.entity.state.LivingEntityRenderState"
            generics = "$entity, LivingEntityRenderState, $model"
            methods = """
    @Override
    public LivingEntityRenderState createRenderState() {
        return new LivingEntityRenderState();
    }

    @Override
    public ${e.rl} getTextureLocation(LivingEntityRenderState state) {
        return TEXTURE;
    }
"""
        } else {
            generics = "$entity, $model"
            methods = """
    @Override
    public ${e.rl} getTextureLocation($entity entity) {
        return TEXTURE;
    }
"""
        }
        return java("${e.pkg}.client", imports, """
public class $name extends MobRenderer<$generics> {
    private static final ${e.rl} TEXTURE = $tex;

    public $name(EntityRendererProvider.Context context) {
        super(context, new $model(context.bakeLayer($model.LAYER)), $shadow);
    }
$methods}
""")
    }

    private fun header(all: List<Spec>) = tr("// Файл пересоздаётся конструктором мобов. Строки // mob: — его память, не удаляйте их.\n", "// This file is regenerated by the mob builder. The // mob: lines are its memory, don't delete them.\n") +
        all.joinToString("\n") { it.mark() } + "\n"

    private fun centralFabric(e: Env, all: List<Spec>): String {
        val imports = mutableListOf(
            "net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry",
            "net.fabricmc.fabric.api.biome.v1.BiomeModifications", "net.fabricmc.fabric.api.biome.v1.BiomeSelectors",
            e.rlImport,
        )
        all.forEach { imports += "${e.pkg}.entity.${it.cls}Entity" }
        imports += if (e.yarn) listOf("net.minecraft.entity.EntityType", "net.minecraft.entity.SpawnGroup", "net.minecraft.registry.Registries", "net.minecraft.registry.Registry", "net.minecraft.entity.SpawnRestriction", "net.minecraft.world.Heightmap")
        else listOf("net.minecraft.world.entity.EntityType", "net.minecraft.world.entity.MobCategory", "net.minecraft.core.registries.BuiltInRegistries", "net.minecraft.core.Registry", "net.minecraft.world.entity.SpawnPlacements", "net.minecraft.world.level.levelgen.Heightmap")
        if (all.any { it.d.hostile }) imports += if (e.yarn) "net.minecraft.entity.mob.HostileEntity" else "net.minecraft.world.entity.monster.Monster"
        if (all.any { !it.d.hostile }) imports += if (e.yarn) "net.minecraft.entity.mob.MobEntity" else "net.minecraft.world.entity.Mob"
        if (e.states) imports += listOf("net.minecraft.resources.ResourceKey", "net.minecraft.core.registries.Registries")
        if (e.at("1.20.5")) imports += if (e.yarn) "net.minecraft.entity.SpawnLocationTypes" else "net.minecraft.world.entity.SpawnPlacementTypes"

        val fields = all.joinToString("\n") { s ->
            val cls = "${s.cls}Entity"
            val group = if (e.yarn) "SpawnGroup" else "MobCategory"
            val kind = "$group.${if (s.d.hostile) "MONSTER" else "CREATURE"}"
            val builder = if (e.yarn) "EntityType.Builder.<$cls>create($cls::new, $kind).setDimensions(${f(s.width)}, ${f(s.height)})"
            else "EntityType.Builder.<$cls>of($cls::new, $kind).sized(${f(s.width)}, ${f(s.height)})"
            val built = if (e.states) "$builder\n                    .build(ResourceKey.create(Registries.ENTITY_TYPE, ${e.id(s.d.name)}))" else "$builder\n                    .build(\"${s.d.name}\")"
            val reg = if (e.yarn) "Registries.ENTITY_TYPE" else "BuiltInRegistries.ENTITY_TYPE"
            "    public static final EntityType<$cls> ${s.const} = Registry.register($reg,\n            ${e.id(s.d.name)},\n            $built);"
        }
        val init = all.joinToString("") { s ->
            val cls = "${s.cls}Entity"
            val rule = if (e.yarn) { if (s.d.hostile) "HostileEntity::canSpawnInDark" else "MobEntity::canMobSpawn" }
            else { if (s.d.hostile) "Monster::checkMonsterSpawnRules" else "Mob::checkMobSpawnRules" }
            val where = when {
                e.yarn -> if (e.at("1.20.5")) "SpawnLocationTypes.ON_GROUND" else "SpawnRestriction.Location.ON_GROUND"
                else -> if (e.at("1.20.5")) "SpawnPlacementTypes.ON_GROUND" else "SpawnPlacements.Type.ON_GROUND"
            }
            val spawns = if (e.yarn) "SpawnRestriction" else "SpawnPlacements"
            val group = (if (e.yarn) "SpawnGroup." else "MobCategory.") + (if (s.d.hostile) "MONSTER" else "CREATURE")
            "        FabricDefaultAttributeRegistry.register(${s.const}, $cls.createAttributes());\n" +
                if (s.d.spawnWeight == 0) "" else
                    "        $spawns.register(${s.const}, $where,\n                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, $rule);\n".replace("Heightmap.Types", if (e.yarn) "Heightmap.Type" else "Heightmap.Types") +
                        "        BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), $group,\n                ${s.const}, ${s.d.spawnWeight}, ${s.d.groupMin}, ${s.d.groupMax});\n"
        }
        return java(e.pkg, imports, header(all) + "public final class ModMobs {\n$fields\n\n    private ModMobs() {\n    }\n\n    public static void init() {\n$init    }\n}\n")
    }

    private fun clientFabric(e: Env, all: List<Spec>): String {
        val imports = mutableListOf("net.fabricmc.api.ClientModInitializer", "${e.pkg}.ModMobs")
        val layers: String
        val renderers: String
        if (e.at("26.0")) {
            imports += listOf("net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry", "net.minecraft.client.renderer.entity.EntityRenderers")
            layers = "ModelLayerRegistry"
            renderers = "EntityRenderers"
            if (e.at("26.4")) imports += "net.minecraft.client.core.registries.BuiltInClientRegistries"
        } else {
            imports += listOf("net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry", "net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry")
            layers = "EntityModelLayerRegistry"
            renderers = "EntityRendererRegistry"
        }
        val make = if (e.yarn) "getTexturedModelData" else "createBodyLayer"
        val body = all.joinToString("") {
            "        $layers.registerModelLayer(${it.cls}Model.LAYER, ${it.cls}Model::$make);\n" +
                "        $renderers.register(${if (e.at("26.4")) "BuiltInClientRegistries.ENTITY_RENDERER, " else ""}ModMobs.${it.const}, ${it.cls}Renderer::new);\n"
        }
        return java("${e.pkg}.client", imports, "public class ModMobsClient implements ClientModInitializer {\n    @Override\n    public void onInitializeClient() {\n$body    }\n}\n")
    }

    private fun subscriber(e: Env, client: Boolean): Pair<String, List<String>> {
        val imports = ArrayList<String>()
        val args = mutableListOf("modid = \"${e.c.modId}\"")
        if (client) {
            args += "value = Dist.CLIENT"
            imports += if (e.loader == "forge") "net.minecraftforge.api.distmarker.Dist" else "net.neoforged.api.distmarker.Dist"
        }
        val name: String
        if (e.loader == "forge") {
            imports += "net.minecraftforge.fml.common.Mod"
            imports += if (e.at("1.21.6")) "net.minecraftforge.eventbus.api.listener.SubscribeEvent" else "net.minecraftforge.eventbus.api.SubscribeEvent"
            name = "Mod.EventBusSubscriber"
            args += "bus = Mod.EventBusSubscriber.Bus.MOD"
        } else {
            imports += "net.neoforged.bus.api.SubscribeEvent"
            if (e.at("1.20.5")) {
                imports += "net.neoforged.fml.common.EventBusSubscriber"
                name = "EventBusSubscriber"
            } else {
                imports += "net.neoforged.fml.common.Mod"
                name = "Mod.EventBusSubscriber"
            }
            if (!e.at("1.21.9")) args += "bus = $name.Bus.MOD"
        }
        return "@$name(${args.joinToString(", ")})" to imports
    }

    private fun centralForge(e: Env, all: List<Spec>): String {
        val forge = e.loader == "forge"
        val (annotation, ann) = subscriber(e, client = false)
        val imports = ann.toMutableList()
        all.forEach { imports += "${e.pkg}.entity.${it.cls}Entity" }
        imports += listOf(
            "net.minecraft.world.entity.EntityType", "net.minecraft.world.entity.MobCategory",
            "net.minecraft.world.level.levelgen.Heightmap", "net.minecraft.world.entity.SpawnPlacements",
        )
        if (all.any { it.d.hostile }) imports += "net.minecraft.world.entity.monster.Monster"
        if (all.any { !it.d.hostile }) imports += "net.minecraft.world.entity.Mob"
        if (e.states) imports += listOf("net.minecraft.resources.ResourceKey", "net.minecraft.core.registries.Registries", e.rlImport)
        if (e.at("1.20.5")) imports += "net.minecraft.world.entity.SpawnPlacementTypes"

        val newNeoSpawn = !forge && e.at("1.21")
        val spawnEvent = if (newNeoSpawn) "RegisterSpawnPlacementsEvent" else "SpawnPlacementRegisterEvent"
        val root = if (forge) "net.minecraftforge" else "net.neoforged.neoforge"
        imports += "$root.event.entity.EntityAttributeCreationEvent"
        if (all.any { it.d.spawnWeight > 0 }) imports += "$root.event.entity.$spawnEvent"
        val register: String
        val bus: String
        if (forge) {
            bus = if (e.at("1.21.6")) "BusGroup" else "IEventBus"
            imports += listOf(
                if (e.at("1.21.6")) "net.minecraftforge.eventbus.api.bus.BusGroup" else "net.minecraftforge.eventbus.api.IEventBus",
                "net.minecraftforge.registries.DeferredRegister", "net.minecraftforge.registries.ForgeRegistries", "net.minecraftforge.registries.RegistryObject",
            )
            register = "DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, \"${e.c.modId}\")"
        } else {
            bus = "IEventBus"
            imports += listOf("net.neoforged.bus.api.IEventBus", "net.neoforged.neoforge.registries.DeferredRegister", "net.neoforged.neoforge.registries.DeferredHolder", "net.minecraft.core.registries.Registries")
            register = "DeferredRegister.create(Registries.ENTITY_TYPE, \"${e.c.modId}\")"
        }
        val fields = all.joinToString("\n") { s ->
            val cls = "${s.cls}Entity"
            val kind = "MobCategory.${if (s.d.hostile) "MONSTER" else "CREATURE"}"
            val key = if (e.states) "ResourceKey.create(Registries.ENTITY_TYPE, ${e.id(s.d.name)})" else "\"${s.d.name}\""
            val holder = if (forge) "RegistryObject<EntityType<$cls>>" else "DeferredHolder<EntityType<?>, EntityType<$cls>>"
            "    public static final $holder ${s.const} = ENTITIES.register(\"${s.d.name}\",\n" +
                "            () -> EntityType.Builder.<$cls>of($cls::new, $kind).sized(${f(s.width)}, ${f(s.height)})\n                    .build($key));"
        }
        val attributes = all.joinToString("") { "            event.put(ModMobs.${it.const}.get(), ${it.cls}Entity.createAttributes().build());\n" }
        val where = if (e.at("1.20.5")) "SpawnPlacementTypes.ON_GROUND" else "SpawnPlacements.Type.ON_GROUND"
        val spawns = all.filter { it.d.spawnWeight > 0 }.joinToString("") {
            val rule = if (it.d.hostile) "Monster::checkMonsterSpawnRules" else "Mob::checkMobSpawnRules"
            "            event.register(ModMobs.${it.const}.get(), $where,\n                    Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, $rule,\n                    $spawnEvent.Operation.REPLACE);\n"
        }
        val spawnMethod = if (spawns.isEmpty()) "" else "\n        @SubscribeEvent\n        public static void spawnRules($spawnEvent event) {\n$spawns        }\n"
        val body = header(all) + """public final class ModMobs {
    public static final DeferredRegister<EntityType<?>> ENTITIES = $register;

$fields

    private ModMobs() {
    }

    public static void register($bus bus) {
        ENTITIES.register(bus);
    }

    $annotation
    public static final class Events {
        @SubscribeEvent
        public static void attributes(EntityAttributeCreationEvent event) {
$attributes        }
$spawnMethod    }
}
"""
        return java(e.pkg, imports, body)
    }

    private fun clientForge(e: Env, all: List<Spec>): String {
        val (annotation, ann) = subscriber(e, client = true)
        val root = if (e.loader == "forge") "net.minecraftforge" else "net.neoforged.neoforge"
        val imports = ann + listOf("$root.client.event.EntityRenderersEvent", "${e.pkg}.ModMobs")
        val layers = all.joinToString("") { "        event.registerLayerDefinition(${it.cls}Model.LAYER, ${it.cls}Model::createBodyLayer);\n" }
        val renderers = all.joinToString("") { "        event.registerEntityRenderer(ModMobs.${it.const}.get(), ${it.cls}Renderer::new);\n" }
        return java("${e.pkg}.client", imports, """$annotation
public final class ModMobsClient {
    @SubscribeEvent
    public static void layers(EntityRenderersEvent.RegisterLayerDefinitions event) {
$layers    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
$renderers    }
}
""")
    }
}
