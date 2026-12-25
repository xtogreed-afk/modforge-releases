package dev.modforge.editor

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream

@Serializable
data class IndexFile(
    val schema: Int = 1,
    val mc: String,
    val loader: String,
    val mapping: String = "default",

    val sample: Boolean = false,
    val classes: List<ClassInfo>,
)

@Serializable
data class ClassInfo(

    @SerialName("n") val name: String,

    @SerialName("k") val kind: String = "c",

    @SerialName("sup") val supers: List<String> = emptyList(),
    @SerialName("f") val fields: List<FieldInfo> = emptyList(),
    @SerialName("m") val methods: List<MethodInfo> = emptyList(),

    @SerialName("d") val doc: String = "",
) {
    val simple: String get() = name.substringAfterLast('.')
    val pkg: String get() = name.substringBeforeLast('.', "")
}

@Serializable
data class FieldInfo(
    @SerialName("n") val name: String,

    @SerialName("t") val type: String,
    @SerialName("s") val static: Boolean = false,
)

@Serializable
data class MethodInfo(
    @SerialName("n") val name: String,

    @SerialName("p") val params: List<String> = emptyList(),
    @SerialName("r") val returns: String = "void",
    @SerialName("s") val static: Boolean = false,
)

class ClassIndex(val meta: IndexFile) {
    private val byName: Map<String, ClassInfo> = meta.classes.associateBy { it.name }
    private val bySimple: Map<String, List<ClassInfo>> = meta.classes.groupBy { it.simple }
    private val sortedBySimple: List<ClassInfo> = meta.classes.sortedBy { it.simple.lowercase() }

    val size get() = meta.classes.size
    val isSample get() = meta.sample

    fun get(fqn: String): ClassInfo? = byName[fqn]
    fun bySimpleName(simple: String): List<ClassInfo> = bySimple[simple].orEmpty()

    fun searchSimple(prefix: String, limit: Int): List<ClassInfo> {
        if (prefix.isEmpty()) return emptyList()
        val p = prefix.lowercase()
        val out = ArrayList<ClassInfo>()
        for (c in sortedBySimple) {
            if (c.simple.lowercase().startsWith(p)) {
                out += c
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun searchFqn(prefix: String, limit: Int): List<ClassInfo> {
        val p = prefix.lowercase()
        val out = ArrayList<ClassInfo>()
        for (c in sortedBySimple) {
            if (c.name.lowercase().startsWith(p)) {
                out += c
                if (out.size >= limit) break
            }
        }
        return out
    }

    fun subPackages(pkgPrefix: String, limit: Int): List<String> {
        val seen = LinkedHashSet<String>()
        for (c in meta.classes) {
            if (c.pkg.startsWith(pkgPrefix) && c.pkg.length > pkgPrefix.length) {
                val rest = c.pkg.removePrefix(pkgPrefix)
                seen += rest.substringBefore('.')
            }
        }
        return seen.sorted().take(limit)
    }

    fun allFields(c: ClassInfo): List<FieldInfo> = walk(c).flatMap { it.fields }.distinctBy { it.name }
    fun allMethods(c: ClassInfo): List<MethodInfo> =
        walk(c).flatMap { it.methods }.distinctBy { it.name + it.params.joinToString(",") }

    private fun walk(c: ClassInfo): List<ClassInfo> {
        val out = ArrayList<ClassInfo>()
        val seen = HashSet<String>()
        fun go(x: ClassInfo) {
            if (!seen.add(x.name)) return
            out += x
            for (s in x.supers) byName[s]?.let(::go)
        }
        go(c)
        return out
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun key(loader: String, mc: String, mapping: String?) = "$loader-$mc-${mapping ?: "default"}-v2"

        fun parse(stream: InputStream): ClassIndex =
            ClassIndex(json.decodeFromString(IndexFile.serializer(), stream.readBytes().toString(Charsets.UTF_8)))

        fun load(filesDir: File, assets: android.content.res.AssetManager, key: String): ClassIndex? {
            val downloaded = File(File(filesDir, "index"), "$key.json")
            if (downloaded.isFile) {
                runCatching { return downloaded.inputStream().use(::parse) }
            }
            return runCatching { assets.open("index/$key.json").use(::parse) }.getOrNull()
        }
    }
}
