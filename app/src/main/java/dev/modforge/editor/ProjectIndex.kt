package dev.modforge.editor

import java.io.File

class BuiltIndex(
    val index: ClassIndex,

    val hasLoaderIndex: Boolean,
    val projectClasses: Int,
)

object ProjectIndex {

    fun build(
        filesDir: File,
        assets: android.content.res.AssetManager,
        key: String,
        root: File,
        onProgress: (Float) -> Unit = {},
    ): BuiltIndex {
        onProgress(0.05f)
        val base = runCatching { assets.open("index/java-base.json").use(ClassIndex::parse) }.getOrNull()
        onProgress(0.2f)
        val loader = cachedLoader(filesDir, assets, key)
        onProgress(0.4f)

        val own = scanProject(root) { onProgress(0.4f + 0.55f * it) }

        val byName = LinkedHashMap<String, ClassInfo>()
        base?.meta?.classes?.forEach { byName[it.name] = it }
        loader?.meta?.classes?.forEach { byName[it.name] = it }
        own.forEach { byName[it.name] = it }

        val m = loader?.meta ?: base?.meta
        val file = IndexFile(
            mc = m?.mc ?: "any", loader = m?.loader ?: "java", mapping = m?.mapping ?: "default",
            sample = loader == null || loader.isSample,
            classes = byName.values.toList(),
        )
        onProgress(1f)
        return BuiltIndex(ClassIndex(file), loader != null, own.size)
    }

    private var cacheKey: String? = null
    private var cacheStamp = -1L
    private var cacheValue: ClassIndex? = null

    @Synchronized
    private fun cachedLoader(filesDir: File, assets: android.content.res.AssetManager, key: String): ClassIndex? {
        val stamp = IndexBuilder.target(filesDir, key).let { if (it.isFile) it.lastModified() else 0L }
        if (cacheKey == key && cacheStamp == stamp) return cacheValue
        val v = ClassIndex.load(filesDir, assets, key)
        cacheKey = key; cacheStamp = stamp; cacheValue = v
        return v
    }

    private val PACKAGE = Regex("""(?m)^\s*package\s+([\w.]+)\s*;""")
    private val IMPORT = Regex("""(?m)^\s*import\s+(?!static)([\w.]+)\s*;""")
    private val TYPE_DECL = Regex(
        """^(?:(?:public|protected|private|abstract|final|static|sealed|non-sealed|strictfp)\s+)*""" +
            """(class|interface|enum|record|@interface)\s+(\w+)(?:\s*<[^{]*?>)?([^{]*)$""",
    )
    private val MODS = Regex("""\b(?:public|protected|private|static|final|abstract|synchronized|native|default|transient|volatile)\b""")
    private val METHOD = Regex("""^(?:<[^>]+>\s*)?([\w.<>\[\],?\s]+?)\s+(\w+)\s*\(([^)]*)\)\s*(?:throws\s+[\w.,\s]+)?$""")
    private val FIELD = Regex("""^([\w.<>\[\],?\s]+?)\s+(\w+)\s*(?:=.*)?$""", RegexOption.DOT_MATCHES_ALL)

    private class Frame(val name: String, val kind: String, val supers: List<String>) {
        val fields = ArrayList<FieldInfo>()
        val methods = ArrayList<MethodInfo>()
    }

    private fun scanProject(root: File, onProgress: (Float) -> Unit): List<ClassInfo> {
        val src = File(root, "src")
        if (!src.isDirectory) return emptyList()
        val files = src.walkTopDown()
            .onEnter { it.name != "build" }
            .filter { it.isFile && it.extension == "java" && it.length() < 400_000 }
            .toList()
        val out = ArrayList<ClassInfo>()
        files.forEachIndexed { i, f ->
            runCatching { out += parseJava(f.readText(Charsets.UTF_8)) }
            onProgress((i + 1f) / files.size)
        }
        return out
    }

    private fun blank(t: String): String {
        val sb = StringBuilder(t.length)
        var i = 0
        while (i < t.length) {
            val c = t[i]
            when {
                c == '/' && t.startsWith("//", i) -> {
                    while (i < t.length && t[i] != '\n') { sb.append(' '); i++ }
                }
                c == '/' && t.startsWith("/*", i) -> {
                    val end = t.indexOf("*/", i + 2).let { if (it < 0) t.length else it + 2 }
                    while (i < end) { sb.append(if (t[i] == '\n') '\n' else ' '); i++ }
                }
                c == '"' || c == '\'' -> {
                    sb.append(' '); i++
                    while (i < t.length && t[i] != c && t[i] != '\n') {
                        if (t[i] == '\\' && i + 1 < t.length) { sb.append(' '); i++ }
                        sb.append(' '); i++
                    }
                    if (i < t.length && t[i] == c) { sb.append(' '); i++ }
                }
                else -> { sb.append(c); i++ }
            }
        }
        return sb.toString()
    }

    private fun parseJava(raw: String): List<ClassInfo> {
        val text = blank(raw)
        val pkg = PACKAGE.find(text)?.groupValues?.get(1).orEmpty()
        val imports = IMPORT.findAll(text).associate { it.groupValues[1].substringAfterLast('.') to it.groupValues[1] }

        fun fqn(type: String): String {
            val t = type.trim().replace(Regex("""<.*>"""), "").replace("...", "[]")
            val arr = if (t.endsWith("[]")) "[]" else ""
            val n = t.removeSuffix("[]").trim()
            if (n.isEmpty() || '.' in n) return t
            val r = imports[n] ?: n
            return r + arr
        }

        val result = ArrayList<ClassInfo>()
        val stack = ArrayList<Frame?>()
        val head = StringBuilder()
        var i = 0

        fun finishType(f: Frame, outerNames: List<String>) {
            val full = (if (pkg.isEmpty()) "" else "$pkg.") + (outerNames + f.name).joinToString(".")
            val k = when (f.kind) { "interface" -> "i"; "enum" -> "e"; "@interface" -> "a"; else -> "c" }
            result += ClassInfo(full, k, f.supers.map { s -> imports[s] ?: if (pkg.isEmpty()) s else "$pkg.$s" }, f.fields, f.methods)
        }

        val names = ArrayList<String>()
        while (i < text.length) {
            val c = text[i]
            when (c) {
                '{' -> {
                    val h = head.toString().trim().replace(Regex("""@\w+(?:\([^)]*\))?\s*"""), "").replace(Regex("\\s+"), " ")
                    head.setLength(0)
                    val top = stack.lastOrNull()
                    val td = TYPE_DECL.find(h)
                    if (td != null && (stack.isEmpty() || top != null)) {
                        val kind = td.groupValues[1]
                        val name = td.groupValues[2]
                        val tail = td.groupValues[3]
                        val supers = Regex("""(?:extends|implements)\s+([\w.\s,<>?]+?)(?=\s+(?:implements|permits)\b|$)""")
                            .findAll(tail).flatMap { it.groupValues[1].replace(Regex("""<[^>]*>"""), "").split(',') }
                            .map { it.trim() }.filter { it.isNotEmpty() }.toList()
                        stack += Frame(name, kind, supers); names += name
                    } else if (top != null) {
                        val m = METHOD.matchEntire(h)
                        if (m != null && m.groupValues[2] !in setOf("if", "for", "while", "switch", "catch", "synchronized")) {
                            addMethod(top, m, ::fqn)
                        }
                        stack += null
                    } else stack += null
                }
                '}' -> {
                    head.setLength(0)
                    val f = stack.removeLastOrNull()
                    if (f != null) {
                        names.removeLastOrNull()
                        finishType(f, names.toList())
                    }
                }
                ';' -> {
                    val top = stack.lastOrNull()
                    if (top != null) {
                        val h = head.toString().trim().replace(Regex("""@\w+(?:\([^)]*\))?\s*"""), "").replace(Regex("\\s+"), " ")
                        val m = METHOD.matchEntire(h)
                        if (m != null) addMethod(top, m, ::fqn)
                        else {
                            val fm = FIELD.matchEntire(h.substringBefore('=').trim())
                            if (fm != null && !h.startsWith("return") && !h.startsWith("import") && !h.startsWith("package")) {
                                val type = fm.groupValues[1].replace(MODS, "").trim()
                                val name = fm.groupValues[2]
                                if (type.isNotEmpty() && type != "new" && ' ' !in type && ',' !in type) {
                                    top.fields += FieldInfo(name, fqn(type), Regex("""\bstatic\b""").containsMatchIn(h))
                                }
                            }
                        }
                    }
                    head.setLength(0)
                }
                else -> if (stack.isEmpty() || stack.last() != null) head.append(c) else Unit
            }
            i++
        }
        return result
    }

    private fun addMethod(top: Frame, m: MatchResult, fqn: (String) -> String) {
        val head = m.groupValues[1]
        val ret = head.replace(MODS, "").replace(Regex("""\s+"""), " ").trim()

        if (ret.isEmpty() || ret.endsWith(",") ) return
        val params = m.groupValues[3].split(',').map { it.trim().replace(Regex("""\s+"""), " ") }.filter { it.isNotEmpty() }
        top.methods += MethodInfo(
            name = m.groupValues[2], params = params, returns = fqn(ret),
            static = Regex("""\bstatic\b""").containsMatchIn(head),
        )
    }
}
