package dev.modforge.editor

import dev.modforge.tr
import java.io.File

enum class Severity { ERROR, WARNING }

class Diagnostic(val start: Int, val end: Int, val message: String, val severity: Severity = Severity.ERROR)

object Linter {
    private val CONTINUE_WORDS = setOf("instanceof", "throws", "extends", "implements", "permits")
    private val STATEMENT_HEADS = setOf("if", "for", "while", "switch", "catch", "synchronized", "else")
    private val VALUE_WORDS = setOf("this", "super", "null", "true", "false")
    private val JUMP_WORDS = setOf("return", "throw", "break", "continue")

    fun check(text: String, fileName: String): List<Diagnostic> {
        val name = fileName.substringAfterLast('/')
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "java" -> code(text, java = true)
            "kt", "kts", "gradle" -> code(text, java = false)
            "json", "mcmeta" -> json(text)
            "toml" -> toml(text)
            else -> emptyList()
        }
    }

    private fun closerOf(c: Char) = when (c) { '(' -> ')'; '[' -> ']'; else -> '}' }

    private class Open(val ch: Char, val pos: Int, var kind: Char)

    private class Tk(val start: Int, val end: Int, val type: Char, val text: String, val line: Int)

    private fun code(text: String, java: Boolean): List<Diagnostic> {
        val out = ArrayList<Diagnostic>()
        val stack = ArrayList<Open>()
        val toks = ArrayList<Tk>()
        var pendingEnum = false
        var line = 0
        var i = 0
        val n = text.length

        fun closeBracket(c: Char, pos: Int) {
            if (stack.isEmpty()) {
                out += Diagnostic(pos, pos + 1, tr("Лишняя «$c»: нет открывающей скобки", "Extra \"$c\": no opening bracket"))
                return
            }
            val top = stack.last()
            if (closerOf(top.ch) == c) {
                stack.removeAt(stack.lastIndex)
                return
            }
            var k = stack.lastIndex
            while (k >= 0 && closerOf(stack[k].ch) != c) k--
            if (k < 0) {
                out += Diagnostic(pos, pos + 1, tr("Лишняя «$c»: нет открывающей скобки", "Extra \"$c\": no opening bracket"))
            } else {
                for (j in stack.lastIndex downTo k + 1) {
                    val o = stack[j]
                    out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»: ожидалась «${closerOf(o.ch)}» до «$c» в строке ${line + 1}", "Unclosed \"${o.ch}\": expected \"${closerOf(o.ch)}\" before \"$c\" on line ${line + 1}"))
                }
                while (stack.size > k) stack.removeAt(stack.lastIndex)
            }
        }

        while (i < n) {
            val c = text[i]
            when {
                c == '\n' -> { line++; i++ }
                c == ' ' || c == '\t' || c == '\r' -> i++
                c == '/' && i + 1 < n && text[i + 1] == '/' -> {
                    while (i < n && text[i] != '\n') i++
                }
                c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    val s = i
                    val e = text.indexOf("*/", i + 2)
                    if (e < 0) {
                        out += Diagnostic(s, s + 2, tr("Не закрыт комментарий «/*»", "Unclosed \"/*\" comment"))
                        i = n
                    } else {
                        for (k in s until e) if (text[k] == '\n') line++
                        i = e + 2
                    }
                }
                c == '"' -> {
                    val s = i
                    val startLine = line
                    if (text.startsWith("\"\"\"", i)) {
                        var k = i + 3
                        var closed = false
                        while (k < n) {
                            if (text[k] == '\\' && java) { if (k + 1 < n && text[k + 1] == '\n') line++; k += 2; continue }
                            if (text.startsWith("\"\"\"", k)) { closed = true; k += 3; break }
                            if (text[k] == '\n') line++
                            k++
                        }
                        if (!closed) {
                            out += Diagnostic(s, s + 3, tr("Не закрыт текстовый блок «\"\"\"»", "Unclosed text block \"\"\"\"\""))
                            i = n
                        } else {
                            i = k
                            toks += Tk(s, i, 's', "\"\"\"", startLine)
                        }
                    } else {
                        var k = i + 1
                        var closed = false
                        while (k < n) {
                            val ch = text[k]
                            if (ch == '\n') break
                            if (ch == '\\') { k += if (k + 1 < n && text[k + 1] == '\n') 1 else 2; continue }
                            if (!java && ch == '$' && k + 1 < n && text[k + 1] == '{') { k = skipTemplate(text, k + 2); continue }
                            if (ch == '"') { closed = true; k++; break }
                            k++
                        }
                        val e = minOf(k, n)
                        if (!closed) out += Diagnostic(s, maxOf(e, s + 1), tr("Не закрыта строка: нет закрывающей «\"»", "Unclosed string: missing closing \"\"\""))
                        i = e
                        toks += Tk(s, i, if (closed) 's' else 'x', "\"", startLine)
                    }
                }
                c == '\'' -> {
                    val s = i
                    var k = i + 1
                    var closed = false
                    while (k < n) {
                        val ch = text[k]
                        if (ch == '\n') break
                        if (ch == '\\') { k += if (k + 1 < n && text[k + 1] == '\n') 1 else 2; continue }
                        if (ch == '\'') { closed = true; k++; break }
                        k++
                    }
                    val e = minOf(k, n)
                    if (!closed) out += Diagnostic(s, maxOf(e, s + 1), tr("Не закрыта кавычка «'»", "Unclosed quote \"'\""))
                    i = e
                    toks += Tk(s, i, if (closed) 's' else 'x', "'", line)
                }
                c == '(' || c == '[' || c == '{' -> {
                    var kind = 'b'
                    if (c == '{') {
                        val prev = toks.lastOrNull()
                        kind = when {
                            pendingEnum -> { pendingEnum = false; 'e' }
                            prev != null && prev.type == 'o' && (prev.text == "=" || prev.text == "]" || prev.text == ",") -> 'a'
                            prev != null && prev.type == 'o' && prev.text == "{" && stack.lastOrNull()?.kind == 'a' -> 'a'
                            stack.lastOrNull()?.kind == 'a' -> 'a'
                            else -> 'b'
                        }
                    }
                    stack += Open(c, i, kind)
                    toks += Tk(i, i + 1, 'o', c.toString(), line)
                    i++
                }
                c == ')' || c == ']' || c == '}' -> {
                    closeBracket(c, i)
                    toks += Tk(i, i + 1, 'o', c.toString(), line)
                    i++
                }
                c == ';' -> {
                    val top = stack.lastOrNull()
                    if (top != null && top.ch == '{' && top.kind == 'e') top.kind = 'b'
                    toks += Tk(i, i + 1, 'o', ";", line)
                    i++
                }
                c.isLetter() || c == '_' || c == '$' -> {
                    val s = i
                    while (i < n && (text[i].isLetterOrDigit() || text[i] == '_' || text[i] == '$')) i++
                    val w = text.substring(s, i)
                    if (w == "enum") pendingEnum = true
                    toks += Tk(s, i, 'i', w, line)
                }
                c.isDigit() -> {
                    val s = i
                    while (i < n && (text[i].isLetterOrDigit() || text[i] == '.' || text[i] == '_')) i++
                    toks += Tk(s, i, 'n', text.substring(s, i), line)
                }
                else -> {
                    val two = if (i + 1 < n) text.substring(i, i + 2) else ""
                    if (two == "->" || two == "++" || two == "--" || two == "::" || two == "&&" || two == "||") {
                        toks += Tk(i, i + 2, 'o', two, line)
                        i += 2
                    } else {
                        toks += Tk(i, i + 1, 'o', c.toString(), line)
                        i++
                    }
                }
            }
        }
        for (o in stack) out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»", "Unclosed \"${o.ch}\""))
        if (java) missingSemicolons(text, toks, out)
        return out.sortedBy { it.start }
    }

    private fun skipTemplate(text: String, from: Int): Int {
        var depth = 1
        var k = from
        while (k < text.length && depth > 0) {
            when (text[k]) {
                '{' -> depth++
                '}' -> depth--
                '\n' -> return k
                '"' -> {
                    k++
                    while (k < text.length && text[k] != '"' && text[k] != '\n') { if (text[k] == '\\') k++; k++ }
                }
            }
            k++
        }
        return k
    }

    private fun missingSemicolons(text: String, toks: List<Tk>, out: MutableList<Diagnostic>) {
        val stack = ArrayList<Open>()
        var pendingEnum = false
        var idx = 0
        while (idx < toks.size) {
            val ln = toks[idx].line
            var end = idx
            while (end < toks.size && toks[end].line == ln) end++
            val lineToks = toks.subList(idx, end)
            for ((j, t) in lineToks.withIndex()) {
                if (t.type != 'o') { if (t.type == 'i' && t.text == "enum") pendingEnum = true; continue }
                when (t.text) {
                    "(", "[" -> stack += Open(t.text[0], t.start, 'b')
                    "{" -> {
                        val prev = if (j > 0) lineToks[j - 1] else toks.getOrNull(idx - 1)
                        val kind = when {
                            pendingEnum -> { pendingEnum = false; 'e' }
                            stack.lastOrNull()?.kind == 'a' -> 'a'
                            prev != null && prev.type == 'o' && (prev.text == "=" || prev.text == "]" || prev.text == ",") -> 'a'
                            else -> 'b'
                        }
                        stack += Open('{', t.start, kind)
                    }
                    ")", "]", "}" -> {
                        val want = when (t.text) { ")" -> '('; "]" -> '['; else -> '{' }
                        val k = stack.indexOfLast { it.ch == want }
                        if (k >= 0) while (stack.size > k) stack.removeAt(stack.lastIndex)
                    }
                    ";" -> {
                        val top = stack.lastOrNull()
                        if (top != null && top.ch == '{' && top.kind == 'e') top.kind = 'b'
                    }
                }
            }
            val last = lineToks.last()
            val next = toks.getOrNull(end)
            idx = end
            if (next == null) continue
            val top = stack.lastOrNull()
            val atStatementLevel = top == null || (top.ch == '{' && top.kind == 'b')
            if (!atStatementLevel) continue
            if (!endsLikeValue(last)) continue
            val first = lineToks.firstOrNull { !(it.type == 'o' && it.text == "}") } ?: continue
            if (first.type == 'o' && first.text == "@") continue
            if (first.type == 'i' && first.text in STATEMENT_HEADS && last.text == ")") continue
            if (first.type == 'i' && (first.text == "else" || first.text == "do") ) continue
            val flagged = when {
                next.type == 'i' -> next.text !in CONTINUE_WORDS
                next.type == 'n' || next.type == 's' -> true
                next.type == 'o' && next.text == "@" -> true
                next.type == 'o' && next.text == "}" -> first.type == 'i' && first.text in JUMP_WORDS
                else -> false
            }
            if (!flagged) continue
            out += Diagnostic(last.start, last.end, tr("Возможно, пропущена «;» в конце строки", "Possibly missing \";\" at end of line"), Severity.WARNING)
        }
    }

    private fun endsLikeValue(t: Tk): Boolean = when (t.type) {
        'n', 's' -> true
        'i' -> t.text in VALUE_WORDS || (t.text !in KEYWORDS_NOT_VALUES)
        'o' -> t.text == ")" || t.text == "]" || t.text == "++" || t.text == "--"
        else -> false
    }

    private val KEYWORDS_NOT_VALUES = setOf(
        "abstract", "assert", "case", "class", "const", "default", "do", "else", "enum", "extends", "final", "finally",
        "for", "goto", "if", "implements", "import", "instanceof", "interface", "native", "new", "package", "private",
        "protected", "public", "return", "static", "strictfp", "switch", "synchronized", "throw", "throws", "transient",
        "try", "volatile", "while", "var", "record", "sealed", "non", "permits", "void",
        "int", "long", "short", "byte", "char", "float", "double", "boolean",
    )

    private fun json(text: String): List<Diagnostic> {
        val out = ArrayList<Diagnostic>()
        val stack = ArrayList<Open>()
        var i = 0
        val n = text.length
        var prev = '0'
        var prevEnd = 0
        var lastCommaPos = -1

        fun startValue(pos: Int) {
            if (stack.isNotEmpty() && prev == 'v') {
                out += Diagnostic(prevEnd - 1, prevEnd, tr("Пропущена запятая между значениями", "Missing comma between values"))
            }
            prev = 'x'
        }

        while (i < n) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c == '"' -> {
                    val s = i
                    var k = i + 1
                    var closed = false
                    while (k < n) {
                        val ch = text[k]
                        if (ch == '\n') break
                        if (ch == '\\') { k += if (k + 1 < n && text[k + 1] == '\n') 1 else 2; continue }
                        if (ch == '"') { closed = true; k++; break }
                        k++
                    }
                    val e = minOf(k, n)
                    if (!closed) out += Diagnostic(s, maxOf(e, s + 1), tr("Не закрыта строка: нет закрывающей «\"»", "Unclosed string: missing closing \"\"\""))
                    startValue(s)
                    prev = 'v'
                    prevEnd = e
                    i = e
                }
                c == '{' || c == '[' -> {
                    startValue(i)
                    stack += Open(c, i, 'b')
                    prev = '{'
                    i++
                }
                c == '}' || c == ']' -> {
                    if (prev == ',' && lastCommaPos >= 0) {
                        out += Diagnostic(lastCommaPos, lastCommaPos + 1, tr("Лишняя запятая перед «$c»", "Extra comma before \"$c\""))
                    }
                    if (stack.isEmpty()) {
                        out += Diagnostic(i, i + 1, tr("Лишняя «$c»: нет открывающей скобки", "Extra \"$c\": no opening bracket"))
                    } else {
                        val top = stack.last()
                        if (closerOf(top.ch) == c) stack.removeAt(stack.lastIndex)
                        else {
                            var k = stack.lastIndex
                            while (k >= 0 && closerOf(stack[k].ch) != c) k--
                            if (k < 0) out += Diagnostic(i, i + 1, tr("Лишняя «$c»: нет открывающей скобки", "Extra \"$c\": no opening bracket"))
                            else {
                                for (j in stack.lastIndex downTo k + 1) {
                                    val o = stack[j]
                                    out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»: ожидалась «${closerOf(o.ch)}»", "Unclosed \"${o.ch}\": expected \"${closerOf(o.ch)}\""))
                                }
                                while (stack.size > k) stack.removeAt(stack.lastIndex)
                            }
                        }
                    }
                    prev = 'v'
                    prevEnd = i + 1
                    i++
                }
                c == ',' -> {
                    if (prev == ',' || prev == '{' || prev == '0') {
                        out += Diagnostic(i, i + 1, tr("Лишняя запятая", "Extra comma"))
                    }
                    lastCommaPos = i
                    prev = ','
                    i++
                }
                c == ':' -> { prev = ':'; i++ }
                else -> {
                    val s = i
                    while (i < n && !text[i].isWhitespace() && text[i] !in ",:{}[]\"") i++
                    if (i == s) { i++; continue }
                    startValue(s)
                    prev = 'v'
                    prevEnd = i
                }
            }
        }
        for (o in stack) out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»", "Unclosed \"${o.ch}\""))
        return out.sortedBy { it.start }
    }

    private fun toml(text: String): List<Diagnostic> {
        val out = ArrayList<Diagnostic>()
        val stack = ArrayList<Open>()
        var i = 0
        val n = text.length
        var atLineStart = true
        while (i < n) {
            val c = text[i]
            when {
                c == '\n' -> { atLineStart = true; i++ }
                c == ' ' || c == '\t' || c == '\r' -> i++
                c == '#' -> { while (i < n && text[i] != '\n') i++ }
                atLineStart && c == '[' && stack.isEmpty() -> {
                    val e = text.indexOf('\n', i).let { if (it < 0) n else it }
                    val head = text.substring(i, e).substringBefore('#').trimEnd()
                    val dbl = head.startsWith("[[")
                    val ok = if (dbl) head.endsWith("]]") else head.endsWith("]")
                    if (!ok) out += Diagnostic(i, maxOf(i + head.length, i + 1), tr("Не закрыт заголовок секции: ожидалась «${if (dbl) "]]" else "]"}»", "Unclosed section header: expected \"${if (dbl) "]]" else "]"}\""))
                    i = i + head.length
                    atLineStart = false
                }
                c == '"' || c == '\'' -> {
                    atLineStart = false
                    val s = i
                    val triple = text.startsWith("$c$c$c", i)
                    if (triple) {
                        val e = text.indexOf("$c$c$c", i + 3)
                        if (e < 0) { out += Diagnostic(s, s + 3, tr("Не закрыта многострочная строка", "Unclosed multiline string")); i = n }
                        else i = e + 3
                    } else {
                        var k = i + 1
                        var closed = false
                        while (k < n) {
                            val ch = text[k]
                            if (ch == '\n') break
                            if (ch == '\\' && c == '"') { k += if (k + 1 < n && text[k + 1] == '\n') 1 else 2; continue }
                            if (ch == c) { closed = true; k++; break }
                            k++
                        }
                        val e = minOf(k, n)
                        if (!closed) out += Diagnostic(s, maxOf(e, s + 1), tr("Не закрыта строка: нет закрывающей «$c»", "Unclosed string: missing closing \"$c\""))
                        i = e
                    }
                }
                c == '[' || c == '{' -> { atLineStart = false; stack += Open(c, i, 'b'); i++ }
                c == ']' || c == '}' -> {
                    atLineStart = false
                    val k = stack.indexOfLast { closerOf(it.ch) == c }
                    if (k < 0) out += Diagnostic(i, i + 1, tr("Лишняя «$c»: нет открывающей скобки", "Extra \"$c\": no opening bracket"))
                    else {
                        for (j in stack.lastIndex downTo k + 1) {
                            val o = stack[j]
                            out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»", "Unclosed \"${o.ch}\""))
                        }
                        while (stack.size > k) stack.removeAt(stack.lastIndex)
                    }
                    i++
                }
                else -> { atLineStart = false; i++ }
            }
        }
        for (o in stack) out += Diagnostic(o.pos, o.pos + 1, tr("Не закрыта «${o.ch}»", "Unclosed \"${o.ch}\""))
        return out.sortedBy { it.start }
    }
}

class FileProblems(val rel: String, val items: List<Pair<Int, Diagnostic>>)

object ProjectLint {
    private val SKIP_DIRS = setOf("build", ".gradle", ".git", ".idea", "run", "out", "node_modules")
    private val EXTS = setOf("java", "kt", "json", "mcmeta", "toml")
    private const val MAX_BYTES = 1_500_000L

    fun scan(root: File, cancelled: () -> Boolean = { false }): List<FileProblems> {
        val out = ArrayList<FileProblems>()
        val base = root.canonicalFile
        base.walkTopDown()
            .onEnter { it == base || it.name !in SKIP_DIRS }
            .filter { it.isFile && it.extension.lowercase() in EXTS && it.length() <= MAX_BYTES }
            .forEach { f ->
                if (cancelled()) return@forEach
                val text = try {
                    f.readText(Charsets.UTF_8).replace("\r\n", "\n")
                } catch (e: Exception) { return@forEach }
                if (text.indexOf('\u0000') >= 0) return@forEach
                val list = Linter.check(text, f.name)
                if (list.isEmpty()) return@forEach
                val rel = f.relativeTo(base).path.replace(File.separatorChar, '/')
                var line = 1
                var pos = 0
                val items = ArrayList<Pair<Int, Diagnostic>>()
                for (d in list) {
                    while (true) {
                        val nl = text.indexOf('\n', pos)
                        if (nl == -1 || nl >= d.start) break
                        line++
                        pos = nl + 1
                    }
                    items += line to d
                }
                out += FileProblems(rel, items)
            }
        return out.sortedBy { it.rel }
    }
}
