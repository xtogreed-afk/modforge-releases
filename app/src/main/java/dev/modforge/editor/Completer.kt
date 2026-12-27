package dev.modforge.editor

import dev.modforge.tr

enum class SuggestKind { CLASS, PACKAGE, FIELD, METHOD, EVENT, KEYWORD }

data class Suggestion(
    val label: String,
    val detail: String,
    val kind: SuggestKind,
    val insert: String,
    val cursorBack: Int = 0,
    val addImport: String? = null,
)

data class Completion(val from: Int, val to: Int, val items: List<Suggestion>)

data class Applied(val text: String, val cursor: Int)

class Completer(private val index: ClassIndex?) {

    fun complete(text: String, cursor: Int): Completion? {
        val idx = index ?: return null
        if (cursor < 0 || cursor > text.length) return null
        val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
        val linePrefix = text.substring(lineStart, cursor)

        IMPORT_LINE.matchEntire(linePrefix)?.let { m ->
            if (m.groupValues[1].isNotEmpty()) return null
            val typed = m.groupValues[2]
            return Completion(cursor - typed.length, cursor, importItems(idx, typed))
        }
        if (inStringOrComment(linePrefix) || linePrefix.trimStart().startsWith("package ")) return null
        if (isInBlockComment(text, cursor)) return null

        var wordStart = cursor
        while (wordStart > 0 && text[wordStart - 1].isJavaIdentifierPart()) wordStart--
        val word = text.substring(wordStart, cursor)

        if (wordStart > 0 && text[wordStart - 1] == '.') {
            val items = memberItems(idx, text, wordStart - 1, cursor, word)
            return if (items.isEmpty()) null else Completion(wordStart, cursor, items)
        }
        if (word.length < 2) return null
        val items = wordItems(idx, text, word)
        return if (items.isEmpty()) null else Completion(wordStart, cursor, items)
    }

    private fun importItems(idx: ClassIndex, typed: String): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        if (!typed.contains('.')) {
            if (typed.isEmpty()) {
                idx.subPackages("", 12).forEach { out += pkgItem("", it) }
                return out
            }
            idx.searchSimple(typed, 30).forEach { out += importClassItem(it) }
            idx.subPackages("", 50).filter { it.startsWith(typed, true) }.forEach { out += pkgItem("", it) }
            return out.take(40)
        }
        val pkgPart = typed.substringBeforeLast('.')
        val last = typed.substringAfterLast('.')
        idx.subPackages("$pkgPart.", 80).filter { it.startsWith(last, true) }.forEach { out += pkgItem("$pkgPart.", it) }
        idx.meta.classes.asSequence()
            .filter { it.pkg == pkgPart && it.simple.startsWith(last, true) }
            .sortedBy { it.simple.lowercase() }
            .take(40)
            .forEach { out += importClassItem(it) }
        return out.take(60)
    }

    private fun pkgItem(base: String, seg: String) = Suggestion(seg, tr("пакет", "package"), SuggestKind.PACKAGE, "$base$seg.")

    private fun importClassItem(c: ClassInfo) =
        Suggestion(c.simple, c.pkg, SuggestKind.CLASS, c.name + ";")

    private fun classItem(c: ClassInfo, withImport: Boolean) = Suggestion(
        label = c.simple,
        detail = c.pkg,
        kind = SuggestKind.CLASS,
        insert = c.simple,
        addImport = if (withImport) c.name else null,
    )

    private fun wordItems(idx: ClassIndex, text: String, word: String): List<Suggestion> {
        val out = ArrayList<Suggestion>()
        if (word[0].isUpperCase()) {
            val imports = parseImports(text)
            for (c in idx.searchSimple(word, 25)) {
                val already = imports.explicit[c.simple] == c.name || isImplicit(c, imports)
                out += classItem(c, withImport = !already)
            }
        } else {
            for (k in KEYWORDS) if (k.startsWith(word) && k != word) {
                out += Suggestion(k, tr("ключевое слово", "keyword"), SuggestKind.KEYWORD, k)
            }
        }
        return out
    }

    private fun isImplicit(c: ClassInfo, imports: Imports): Boolean =
        c.pkg == "java.lang" || c.pkg in imports.wildcards

    private fun memberItems(idx: ClassIndex, text: String, dotPos: Int, cursor: Int, prefix: String): List<Suggestion> {
        val expr = receiverBefore(text, dotPos) ?: return emptyList()
        val (cls, isStatic) = resolveChain(idx, text, expr, cursor) ?: return emptyList()
        val out = ArrayList<Suggestion>()
        for (f in idx.allFields(cls)) {
            if (f.static != isStatic || !f.name.startsWith(prefix, true)) continue
            val isEvent = f.static && f.type.substringBefore('<').endsWith(".Event")
            out += Suggestion(
                f.name, shortType(f.type), if (isEvent) SuggestKind.EVENT else SuggestKind.FIELD, f.name,
            )
        }
        for (m in idx.allMethods(cls)) {
            if (m.static != isStatic || !m.name.startsWith(prefix, true)) continue
            val sig = "(" + m.params.joinToString(", ") + ") → " + shortType(m.returns)
            val insert = m.name + "()"
            out += Suggestion(m.name + sig.substringBefore(" →"), "→ " + shortType(m.returns), SuggestKind.METHOD,
                insert, cursorBack = if (m.params.isEmpty()) 0 else 1)
        }
        return out.sortedWith(compareBy({ it.kind.ordinal }, { it.label.lowercase() })).take(60)
    }

    private fun receiverBefore(text: String, dotPos: Int): String? {
        var i = dotPos - 1
        val limit = maxOf(0, dotPos - 300)
        while (i >= limit) {
            val c = text[i]
            if (c == ')') {
                var depth = 0
                var j = i
                while (j >= limit) {
                    if (text[j] == ')') depth++
                    if (text[j] == '(') { depth--; if (depth == 0) break }
                    j--
                }
                if (j < limit || depth != 0) return null
                i = j - 1
                continue
            }
            if (c.isJavaIdentifierPart() || c == '.') { i--; continue }
            break
        }
        var expr = text.substring(i + 1, dotPos).trim()
        if (expr.isEmpty()) return null
        val before = text.substring(0, i + 1).trimEnd()
        if (before.endsWith("new") && (before.length == 3 || !before[before.length - 4].isJavaIdentifierPart())) {
            expr = "new $expr"
        }
        return expr
    }

    private class Seg(val name: String, val call: Boolean)

    private fun splitChain(expr: String): List<Seg> {
        val segs = ArrayList<Seg>()
        var depth = 0
        val cur = StringBuilder()
        var hasCall = false
        fun flush() {
            val n = cur.toString().trim()
            if (n.isNotEmpty()) segs += Seg(n, hasCall)
            cur.clear(); hasCall = false
        }
        for (ch in expr) {
            when {
                ch == '(' -> { if (depth == 0) hasCall = true; depth++ }
                ch == ')' -> depth--
                ch == '.' && depth == 0 -> flush()
                depth == 0 -> cur.append(ch)
            }
        }
        flush()
        return segs
    }

    private fun resolveChain(idx: ClassIndex, text: String, expr: String, cursor: Int): Pair<ClassInfo, Boolean>? {
        val imports = parseImports(text)
        if (expr.startsWith("new ")) {
            val segs = splitChain(expr.removePrefix("new "))
            if (segs.isEmpty() || !segs[0].call) return null
            var cur = resolveClass(idx, imports, segs[0].name) ?: return null
            for (s in segs.drop(1)) cur = step(idx, imports, cur, s) ?: return null
            return cur to false
        }
        val segs = splitChain(expr)
        if (segs.isEmpty()) return null
        val first = segs[0]
        var cur: ClassInfo
        var isStatic: Boolean
        if (first.call) return null
        val declared = declaredType(text, first.name, cursor)
        if (declared != null) {
            cur = resolveClass(idx, imports, declared) ?: return null
            isStatic = false
        } else {
            cur = resolveClass(idx, imports, first.name) ?: return null
            isStatic = true
        }
        for (s in segs.drop(1)) {
            cur = step(idx, imports, cur, s) ?: return null
            isStatic = false
        }
        return cur to isStatic
    }

    private fun step(idx: ClassIndex, imports: Imports, from: ClassInfo, s: Seg): ClassInfo? {
        val type = if (s.call) idx.allMethods(from).firstOrNull { it.name == s.name }?.returns
        else idx.allFields(from).firstOrNull { it.name == s.name }?.type
        type ?: return null
        return resolveClass(idx, imports, type)
    }

    private fun resolveClass(idx: ClassIndex, imports: Imports, rawName: String): ClassInfo? {
        val name = rawName.substringBefore('<').removeSuffix("[]").trim()
        if (name.isEmpty() || name in PRIMITIVES) return null
        idx.get(name)?.let { return it }
        if (name.contains('.')) return idx.get(name)
        imports.explicit[name]?.let { idx.get(it)?.let { c -> return c } }
        for (w in imports.wildcards) idx.get("$w.$name")?.let { return it }
        idx.get("java.lang.$name")?.let { return it }
        val cands = idx.bySimpleName(name)
        return if (cands.size == 1) cands[0] else null
    }

    private fun declaredType(text: String, name: String, cursor: Int): String? {
        val esc = Regex.escape(name)
        val decl = Regex("""\b([A-Za-z_][\w.]*)\s*(?:<[^;(){}=]*>)?\s*(?:\[\s*\]\s*)*\s+$esc\s*(?==|;|,|\)|:)""")
        val all = decl.findAll(text).filter { it.groupValues[1] !in NOT_TYPES }.toList()
        val pick = all.lastOrNull { it.range.first < cursor } ?: all.firstOrNull() ?: return null
        val type = pick.groupValues[1]
        if (type != "var") return type
        val v = Regex("""\bvar\s+$esc\s*=\s*new\s+([\w.]+)""").find(text) ?: return null
        return v.groupValues[1]
    }

    class Imports(val explicit: Map<String, String>, val wildcards: Set<String>)

    private fun parseImports(text: String): Imports {
        val explicit = HashMap<String, String>()
        val wild = HashSet<String>()
        for (m in IMPORT_DECL.findAll(text)) {
            val q = m.groupValues[1]
            if (q.endsWith(".*")) wild += q.removeSuffix(".*") else explicit[q.substringAfterLast('.')] = q
        }
        return Imports(explicit, wild)
    }

    fun apply(text: String, completion: Completion, s: Suggestion): Applied {
        val sb = StringBuilder(text)
        sb.replace(completion.from, completion.to, s.insert)
        var cursor = completion.from + s.insert.length - s.cursorBack
        val fqn = s.addImport
        if (fqn != null) {
            val edit = importEdit(sb.toString(), fqn)
            if (edit != null) {
                sb.insert(edit.first, edit.second)
                if (edit.first <= completion.from) cursor += edit.second.length
            }
        }
        return Applied(sb.toString(), cursor)
    }

    fun importEdit(text: String, fqn: String): Pair<Int, String>? {
        val imports = parseImports(text)
        val simple = fqn.substringAfterLast('.')
        val pkg = fqn.substringBeforeLast('.', "")
        if (imports.explicit[simple] == fqn || pkg in imports.wildcards || pkg == "java.lang") return null
        val line = "import $fqn;\n"
        val last = IMPORT_DECL.findAll(text).lastOrNull()
        if (last != null) {
            val eol = text.indexOf('\n', last.range.last).let { if (it < 0) text.length else it + 1 }
            return if (eol == text.length && !text.endsWith("\n")) eol to "\n$line" else eol to line
        }
        val pk = Regex("""(?m)^\s*package\s+[\w.]+\s*;[ \t]*\n?""").find(text)
        if (pk != null) {
            val end = pk.range.last + 1
            return end to "\n$line"
        }
        return 0 to "$line\n"
    }

    class Missing(val unique: List<ClassInfo>, val ambiguous: Map<String, List<ClassInfo>>)

    fun missingImports(text: String): Missing {
        val idx = index ?: return Missing(emptyList(), emptyMap())
        val imports = parseImports(text)
        val declared = DECLARED.findAll(text).map { it.groupValues[1] }.toSet()
        val names = LinkedHashSet<String>()
        for (t in Tokenizer.tokenize(text, Lang.JAVA)) {
            if (t.kind != Tok.TYPE) continue
            if (t.start > 0 && text[t.start - 1] == '.') continue
            val ls = text.lastIndexOf('\n', t.start - 1) + 1
            val head = text.substring(ls, t.start).trimStart()
            if (head.startsWith("import ") || head.startsWith("package ")) continue
            names += text.substring(t.start, t.end)
        }
        val unique = ArrayList<ClassInfo>()
        val ambiguous = LinkedHashMap<String, List<ClassInfo>>()
        for (n in names) {
            if (n in declared || n in imports.explicit) continue
            val cands = idx.bySimpleName(n).filter { it.pkg != "java.lang" && it.pkg !in imports.wildcards }
            if (idx.bySimpleName(n).any { it.pkg == "java.lang" || it.pkg in imports.wildcards }) continue
            when (cands.size) {
                0 -> {}
                1 -> unique += cands[0]
                else -> ambiguous[n] = cands
            }
        }
        return Missing(unique, ambiguous)
    }

    fun addImports(text: String, fqns: Collection<String>): String {
        var t = text
        for (f in fqns.sorted()) {
            val e = importEdit(t, f) ?: continue
            t = t.substring(0, e.first) + e.second + t.substring(e.first)
        }
        return t
    }

    private fun shortType(t: String): String =
        t.replace(Regex("""[\w.]+\.(\w+)"""), "$1")

    private fun inStringOrComment(linePrefix: String): Boolean {
        var inStr = false
        var i = 0
        while (i < linePrefix.length) {
            val c = linePrefix[i]
            if (inStr) {
                if (c == '\\') i++ else if (c == '"') inStr = false
            } else {
                if (c == '"') inStr = true
                else if (c == '/' && i + 1 < linePrefix.length && linePrefix[i + 1] == '/') return true
            }
            i++
        }
        return inStr
    }

    private fun isInBlockComment(text: String, cursor: Int): Boolean {
        val open = text.lastIndexOf("/*", cursor - 1)
        if (open < 0) return false
        val close = text.indexOf("*/", open + 2)
        return close < 0 || close + 2 > cursor
    }

    companion object {
        private val IMPORT_LINE = Regex("""^\s*import\s+(static\s+)?([\w.]*)$""")
        private val IMPORT_DECL = Regex("""(?m)^\s*import\s+([\w.]+(?:\.\*)?)\s*;""")
        private val DECLARED = Regex("""\b(?:class|interface|enum|record)\s+([A-Za-z_]\w*)""")
        private val PRIMITIVES = setOf("int", "long", "short", "byte", "char", "float", "double", "boolean", "void")
        private val NOT_TYPES = setOf(
            "return", "new", "else", "throw", "case", "in", "instanceof", "import", "package", "assert", "yield",
        )
        private val KEYWORDS = listOf(
            "abstract", "boolean", "break", "case", "catch", "class", "continue", "default", "else", "enum",
            "extends", "final", "finally", "for", "if", "implements", "import", "instanceof", "interface",
            "new", "null", "package", "private", "protected", "public", "return", "static", "super", "switch",
            "this", "throw", "throws", "try", "void", "while",
        )
    }
}
