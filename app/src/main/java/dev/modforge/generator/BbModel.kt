package dev.modforge.generator

import dev.modforge.tr
import kotlinx.serialization.json.*
import java.util.Base64

data class BbCube(
    val from: List<Float>, val to: List<Float>, val origin: List<Float>, val rotation: List<Float>,
    val u: Int, val v: Int, val inflate: Float, val mirror: Boolean,
)

data class BbBone(val name: String, val origin: List<Float>, val rotation: List<Float>, val cubes: List<BbCube>, val children: List<BbBone>)

class BbModel(val texWidth: Int, val texHeight: Int, val bones: List<BbBone>, val texture: ByteArray?) {
    fun size(): Pair<Float, Float> {
        val cubes = ArrayList<BbCube>()
        fun walk(b: BbBone) { cubes += b.cubes; b.children.forEach(::walk) }
        bones.forEach(::walk)
        val wide = cubes.maxOfOrNull { maxOf(-it.from[0], it.to[0], -it.from[2], it.to[2]) } ?: 8f
        val high = cubes.maxOfOrNull { it.to[1] } ?: 16f
        fun clamp(v: Float) = (Math.round(v / 16f * 100) / 100f).coerceIn(0.25f, 8f)
        return clamp(wide * 2) to clamp(high)
    }

    companion object {
        private const val MAX_CUBES = 500
        private const val MAX_DEPTH = 32

        fun parse(text: String): BbModel {
            val root = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text).jsonObject }.getOrNull()
                ?: fail(tr("Это не файл .bbmodel", "This is not a .bbmodel file"))
            val res = root["resolution"] as? JsonObject
            val w = (res?.get("width") as? JsonPrimitive)?.intOrNull ?: 64
            val h = (res?.get("height") as? JsonPrimitive)?.intOrNull ?: 64
            require(w in 1..4096 && h in 1..4096) { tr("Странный размер текстуры ${w}x$h", "Unusual texture size ${w}x$h") }
            val meta = root["meta"] as? JsonObject
            val boxProject = (meta?.get("box_uv") as? JsonPrimitive)?.booleanOrNull ?: false

            val cubes = HashMap<String, BbCube>()
            for (e in root.array("elements")) {
                val o = e as? JsonObject ?: continue
                if ((o.str("type") ?: "cube") != "cube") fail(tr("Поддерживаются только кубы (в модели есть ${o.str("type")})", "Only cubes are supported (the model has ${o.str("type")})"))
                if ((o["export"] as? JsonPrimitive)?.booleanOrNull == false) continue
                val box = (o["box_uv"] as? JsonPrimitive)?.booleanOrNull ?: boxProject
                if (!box) fail(tr("Нужна развёртка Box UV. В Blockbench: File → Convert Project → Modded Entity", "Box UV layout required. In Blockbench: File → Convert Project → Modded Entity"))
                val uv = (o["uv_offset"] as? JsonArray)?.map { it.jsonPrimitive.float } ?: listOf(0f, 0f)
                val id = o.str("uuid") ?: continue
                cubes[id] = BbCube(
                    o.vec("from"), o.vec("to"), o.vec("origin"), o.vec("rotation"),
                    uv[0].toInt(), uv[1].toInt(), (o["inflate"] as? JsonPrimitive)?.floatOrNull ?: 0f,
                    (o["mirror_uv"] as? JsonPrimitive)?.booleanOrNull ?: false,
                )
            }
            if (cubes.isEmpty()) fail(tr("В модели нет кубов", "The model has no cubes"))
            if (cubes.size > MAX_CUBES) fail(tr("Слишком много кубов (${cubes.size}), предел $MAX_CUBES", "Too many cubes (${cubes.size}), limit is $MAX_CUBES"))

            val groups = root.array("groups").mapNotNull { it as? JsonObject }.associateBy { it.str("uuid") }
            val used = HashSet<String>()

            fun bone(node: JsonObject, depth: Int): BbBone {
                if (depth > MAX_DEPTH) fail(tr("Слишком глубокая вложенность групп", "Too deeply nested groups"))
                val info = groups[node.str("uuid")]?.let { JsonObject(it + node) } ?: node
                val own = ArrayList<BbCube>()
                val kids = ArrayList<BbBone>()
                for (c in info.array("children")) {
                    if (c is JsonPrimitive) cubes[c.content]?.let { if (used.add(c.content)) own += it }
                    else if (c is JsonObject) kids += bone(c, depth + 1)
                }
                return BbBone(info.str("name") ?: "bone", info.vec("origin"), info.vec("rotation"), own, kids)
            }

            val bones = ArrayList<BbBone>()
            val loose = ArrayList<BbCube>()
            for (n in root.array("outliner")) {
                if (n is JsonObject) bones += bone(n, 0)
                else if (n is JsonPrimitive) cubes[n.content]?.let { loose += it }
            }
            val zero = listOf(0f, 0f, 0f)
            if (loose.isNotEmpty()) bones += BbBone("root_cubes", listOf(0f, 0f, 0f), zero, loose, emptyList())
            if (bones.isEmpty()) bones += BbBone("body", zero, zero, cubes.values.toList(), emptyList())

            val png = root.array("textures").firstOrNull()?.let { it as? JsonObject }?.str("source")
                ?.substringAfter("base64,", "")?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            return BbModel(w, h, bones, png)
        }

        private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
        private fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.array(k: String): JsonArray = this[k] as? JsonArray ?: JsonArray(emptyList())
        private fun JsonObject.vec(k: String): List<Float> {
            val a = this[k] as? JsonArray ?: return listOf(0f, 0f, 0f)
            return List(3) { i -> (a.getOrNull(i) as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() } ?: 0f }
        }
    }
}
