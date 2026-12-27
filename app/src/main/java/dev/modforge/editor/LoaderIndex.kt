package dev.modforge.editor

import dev.modforge.tr
import dev.modforge.net.Http
import kotlinx.serialization.json.*
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

internal object LoaderIndex {
    private const val NEO = "https://maven.neoforged.net/releases/net/neoforged"
    private const val FORGE = "https://maven.minecraftforge.net/net/minecraftforge"
    private const val FABRIC = "https://maven.fabricmc.net/net/fabricmc"

    fun read(loader: String, mc: String, work: File): List<RawClass> {
        val out = ArrayList<RawClass>()
        urls(loader, mc).forEach { scan(fetch(it, work).readBytes(), out) }
        return out
    }

    fun intermediary(mc: String, work: File, game: NameMap): NameMap {
        val jar = fetch("$FABRIC/intermediary/$mc/intermediary-$mc-v2.jar", work)
        val text = ZipFile(jar).use { z ->
            z.getInputStream(z.getEntry("mappings/mappings.tiny")).bufferedReader().readText()
        }
        val classes = HashMap<String, String>()
        val members = HashMap<String, String>()
        var owner = ""
        for (line in text.lineSequence()) {
            val p = line.split('\t')
            if (p[0] == "c" && p.size >= 3) {
                owner = p[1]
                classes[p[2]] = game.cls(p[1])
            } else if (p.size >= 5 && p[1] == "m") {
                members[p[4]] = game.method(owner, p[3], p[2])
            } else if (p.size >= 5 && p[1] == "f") {
                members[p[4]] = game.field(owner, p[3], p[2])
            }
        }
        return object : NameMap {
            override fun cls(internal: String) = classes[internal] ?: internal
            override fun field(owner: String, name: String, desc: String) = members[name] ?: name
            override fun method(owner: String, name: String, desc: String) = members[name] ?: name
        }
    }

    private fun fetch(url: String, work: File): File {
        val f = File(work, url.substringAfterLast('/'))
        if (!f.isFile || f.length() == 0L) {
            val tmp = File(work, f.name + ".tmp")
            Http.download(url, tmp) { _, _ -> }
            if (!tmp.renameTo(f)) tmp.copyTo(f, overwrite = true)
        }
        return f
    }

    private fun scan(jar: ByteArray, out: MutableList<RawClass>) {
        ZipInputStream(jar.inputStream()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name
                if (n.startsWith("META-INF/") && n.endsWith(".jar")) scan(z.readBytes(), out)
                if (!n.endsWith(".class") || "/impl/" in n || "/mixin/" in n) continue
                if (listOf("net/fabricmc/", "net/minecraftforge/", "net/neoforged/").none { n.startsWith(it) }) continue
                if (Regex("""\$\d|-info""").containsMatchIn(n)) continue
                ClassFileReader.read(z.readBytes())?.let { if (it.access and 0x1000 == 0) out += it }
            }
        }
    }

    private fun versions(base: String) = Regex("<version>(.+?)</version>")
        .findAll(Http.get("$base/maven-metadata.xml")).map { it.groupValues[1] }.toList()

    private fun newest(list: List<String>): String = list.maxWithOrNull { a, b ->
        val x = Regex("\\d+").findAll(a).map { it.value.toLong() }.toList()
        val y = Regex("\\d+").findAll(b).map { it.value.toLong() }.toList()
        (0 until minOf(x.size, y.size)).firstOrNull { x[it] != y[it] }
            ?.let { x[it].compareTo(y[it]) } ?: x.size.compareTo(y.size)
    } ?: throw IndexBuilder.Unsupported(tr("Нет API загрузчика для этой версии", "No loader API for this version"))

    private fun jar(base: String, name: String, v: String, suffix: String = "") =
        "$base/$v/$name-$v$suffix.jar"

    private fun urls(loader: String, mc: String): List<String> = when (loader) {
        "fabric", "quilt" -> {
            val api = Json.parseToJsonElement(Http.get(
                "https://api.modrinth.com/v2/project/fabric-api/version?game_versions=%5B%22$mc%22%5D"
            )).jsonArray.firstOrNull() ?: throw IndexBuilder.Unsupported(tr("Нет Fabric API для $mc", "No Fabric API for $mc"))
            val l = Json.parseToJsonElement(Http.get("https://meta.fabricmc.net/v2/versions/loader"))
                .jsonArray[0].jsonObject["version"]!!.jsonPrimitive.content
            listOf(
                api.jsonObject["files"]!!.jsonArray[0].jsonObject["url"]!!.jsonPrimitive.content,
                jar("$FABRIC/fabric-loader", "fabric-loader", l),
            )
        }
        "neoforge" -> {
            val p = mc.removePrefix("1.").split('.')
            val size = if (mc.startsWith("1.")) 2 else 3
            val prefix = (p + listOf("0", "0")).take(size).joinToString(".") + "."
            val v = newest(versions("$NEO/neoforge").filter { it.startsWith(prefix) })
            val bus = newest(versions("$NEO/bus").filter { '-' !in it })
            val fml = newest(versions("$NEO/fancymodloader/loader").filter { '-' !in it })
            listOf(
                jar("$NEO/neoforge", "neoforge", v, "-universal"),
                jar("$NEO/bus", "bus", bus),
                jar("$NEO/fancymodloader/loader", "loader", fml),
            )
        }
        "forge" -> {
            val v = newest(versions("$FORGE/forge").filter { it.startsWith("$mc-") })
            val bus = if (mc.startsWith("1.")) "6.0.5"
                else newest(versions("$FORGE/eventbus").filter { '-' !in it })
            listOf(
                jar("$FORGE/forge", "forge", v, "-universal"),
                jar("$FORGE/javafmllanguage", "javafmllanguage", v),
                jar("$FORGE/fmlcore", "fmlcore", v),
                jar("$FORGE/eventbus", "eventbus", bus),
            )
        }
        else -> emptyList()
    }
}
