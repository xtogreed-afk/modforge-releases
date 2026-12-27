package dev.modforge.editor

import dev.modforge.tr
import java.io.File
import java.util.regex.PatternSyntaxException

data class SearchOptions(
    val caseSensitive: Boolean = false,
    val wholeWord: Boolean = false,
    val regex: Boolean = false,
)

class Compiled(val regex: Regex?, val error: String?)

class Found(val ranges: List<IntRange>, val truncated: Boolean, val error: String?) {
    companion object {
        val EMPTY = Found(emptyList(), false, null)
    }
}

class Replaced(val text: String, val count: Int, val error: String?)

class SearchTimeout : RuntimeException("search timeout")

private class Deadline(private val s: CharSequence, private val until: Long) : CharSequence {
    private var n = 0
    override val length: Int get() = s.length
    override fun get(index: Int): Char {
        if ((++n and 0xFFFF) == 0 && System.nanoTime() > until) throw SearchTimeout()
        return s[index]
    }
    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
        Deadline(s.subSequence(startIndex, endIndex), until)
    override fun toString(): String = s.toString()
}

object Searcher {
    const val MAX_MATCHES = 5000
    private val TIMEOUT_MSG = tr("Слишком сложное выражение — поиск прерван", "Expression too complex, search stopped")

    private fun limited(text: String, budgetMs: Long): CharSequence =
        Deadline(text, System.nanoTime() + budgetMs * 1_000_000L)

    fun compile(query: String, o: SearchOptions): Compiled {
        if (query.isEmpty()) return Compiled(null, null)
        var p = if (o.regex) query else Regex.escape(query)
        if (o.wholeWord) p = "(?<![\\p{L}\\p{N}_])(?:$p)(?![\\p{L}\\p{N}_])"
        val opts = HashSet<RegexOption>()
        opts += RegexOption.MULTILINE
        if (!o.caseSensitive) opts += RegexOption.IGNORE_CASE
        return try {
            Compiled(Regex(p, opts), null)
        } catch (e: PatternSyntaxException) {
            Compiled(null, e.description ?: tr("Некорректное выражение", "Invalid expression"))
        } catch (e: IllegalArgumentException) {
            Compiled(null, tr("Некорректное выражение", "Invalid expression"))
        }
    }

    fun findAll(text: String, re: Regex, budgetMs: Long = 400): Found {
        val out = ArrayList<IntRange>()
        try {
            for (m in re.findAll(limited(text, budgetMs))) {
                val r = m.range
                if (r.isEmpty()) continue
                if (out.size >= MAX_MATCHES) return Found(out, true, null)
                out += r
            }
        } catch (e: SearchTimeout) {
            return Found(emptyList(), false, TIMEOUT_MSG)
        }
        return Found(out, false, null)
    }

    fun expand(m: MatchResult, repl: String, regexMode: Boolean): String {
        if (!regexMode || (repl.indexOf('$') < 0 && repl.indexOf('\\') < 0)) return repl
        val sb = StringBuilder()
        var i = 0
        while (i < repl.length) {
            val c = repl[i]
            if (c == '\\' && i + 1 < repl.length) {
                when (val n = repl[i + 1]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    '\\' -> sb.append('\\')
                    '$' -> sb.append('$')
                    else -> sb.append('\\').append(n)
                }
                i += 2
            } else if (c == '$' && i + 1 < repl.length && repl[i + 1] in '0'..'9') {
                val g = repl[i + 1] - '0'
                if (g >= m.groupValues.size) throw IllegalArgumentException(tr("В выражении нет группы \$$g", "The expression has no group \$$g"))
                sb.append(m.groupValues[g])
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    fun checkReplacement(re: Regex, repl: String, regexMode: Boolean): String? {
        if (!regexMode) return null
        val groups = re.toPattern().matcher("").groupCount()
        var i = 0
        while (i < repl.length - 1) {
            val c = repl[i]
            if (c == '\\') { i += 2; continue }
            if (c == '$' && repl[i + 1] in '0'..'9') {
                val g = repl[i + 1] - '0'
                if (g > groups) return tr("В выражении нет группы \$$g", "The expression has no group \$$g")
                i += 2
                continue
            }
            i++
        }
        return null
    }

    fun replaceAll(text: String, re: Regex, repl: String, regexMode: Boolean, budgetMs: Long = 2000): Replaced {
        checkReplacement(re, repl, regexMode)?.let { return Replaced(text, 0, it) }
        try {
            val sb = StringBuilder()
            var last = 0
            var n = 0
            for (m in re.findAll(limited(text, budgetMs))) {
                if (m.range.isEmpty()) continue
                sb.append(text, last, m.range.first)
                sb.append(expand(m, repl, regexMode))
                last = m.range.last + 1
                n++
            }
            if (n == 0) return Replaced(text, 0, null)
            sb.append(text, last, text.length)
            return Replaced(sb.toString(), n, null)
        } catch (e: SearchTimeout) {
            return Replaced(text, 0, TIMEOUT_MSG)
        } catch (e: IllegalArgumentException) {
            return Replaced(text, 0, e.message ?: tr("Не удалось выполнить замену", "Replace failed"))
        }
    }

    fun replaceOne(text: String, at: Int, re: Regex, repl: String, regexMode: Boolean): Edit? {
        if (at < 0 || at > text.length) return null
        val m = try { re.find(limited(text, 400), at) } catch (e: SearchTimeout) { throw IllegalArgumentException(TIMEOUT_MSG) }
            ?: return null
        if (m.range.isEmpty() || m.range.first != at) return null
        val rep = expand(m, repl, regexMode)
        return Edit(text.substring(0, at) + rep + text.substring(m.range.last + 1), at + rep.length)
    }
}

class SearchFile(val rel: String, val file: File)

class Hit(
    val rel: String,
    val line: Int,
    val start: Int,
    val end: Int,
    val preview: String,
    val previewStart: Int,
    val previewEnd: Int,
)

class FileHits(val rel: String, val count: Int, val hits: List<Hit>, val capped: Boolean)

class ProjectResult(
    val files: List<FileHits>,
    val total: Int,
    val shown: Int,
    val skipped: Int,
    val error: String?,
)

class ReplaceReport(
    val originals: Map<String, String>,
    val written: Map<String, String>,
    val count: Int,
    val failed: List<String>,
)

object ProjectSearch {
    const val MAX_SHOWN = 1000
    private const val PREVIEW_MAX = 160

    private fun readNormalized(f: File): String? = try {
        val t = f.readText(Charsets.UTF_8)
        if (t.indexOf('\u0000') >= 0) null else t.replace("\r\n", "\n")
    } catch (e: Exception) {
        null
    }

    fun mask(spec: String): (String) -> Boolean {
        val parts = spec.split(',', ';', ' ', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return { true }
        fun glob(g: String): Regex {
            val sb = StringBuilder()
            for (ch in g) when (ch) {
                '*' -> sb.append("[^/]*")
                '?' -> sb.append("[^/]")
                else -> sb.append(Regex.escape(ch.toString()))
            }
            return Regex(sb.toString(), RegexOption.IGNORE_CASE)
        }
        class Rule(val re: Regex, val byPath: Boolean)
        val inc = parts.filter { !it.startsWith("!") }.map { Rule(glob(it), '/' in it) }
        val exc = parts.filter { it.startsWith("!") && it.length > 1 }.map { it.substring(1).let { g -> Rule(glob(g), '/' in g) } }
        fun ok(r: Rule, rel: String) = r.re.matches(if (r.byPath) rel else rel.substringAfterLast('/'))
        return { rel -> (inc.isEmpty() || inc.any { ok(it, rel) }) && exc.none { ok(it, rel) } }
    }

    fun search(
        files: List<SearchFile>,
        re: Regex,
        maxShown: Int = MAX_SHOWN,
        cancelled: () -> Boolean = { false },
    ): ProjectResult {
        val out = ArrayList<FileHits>()
        var total = 0
        var shown = 0
        var skipped = 0
        for (sf in files) {
            if (cancelled()) break
            val text = readNormalized(sf.file)
            if (text == null) { skipped++; continue }
            val found = Searcher.findAll(text, re, budgetMs = 1000)
            if (found.error != null) return ProjectResult(out, total, shown, skipped, found.error)
            if (found.ranges.isEmpty()) continue
            val hits = ArrayList<Hit>()
            var line = 1
            var lineStart = 0
            for (r in found.ranges) {
                if (shown + hits.size >= maxShown) break
                while (true) {
                    val nl = text.indexOf('\n', lineStart)
                    if (nl == -1 || nl >= r.first) break
                    line++
                    lineStart = nl + 1
                }
                hits += makeHit(sf.rel, text, line, lineStart, r)
            }
            out += FileHits(sf.rel, found.ranges.size, hits, found.truncated)
            total += found.ranges.size
            shown += hits.size
        }
        return ProjectResult(out, total, shown, skipped, null)
    }

    private fun makeHit(rel: String, text: String, line: Int, lineStart: Int, r: IntRange): Hit {
        val nl = text.indexOf('\n', r.first)
        val lineEnd = if (nl < 0) text.length else nl
        val raw = text.substring(lineStart, lineEnd)
        val lead = minOf(raw.length - raw.trimStart().length, r.first - lineStart)
        var p = raw.substring(lead)
        var ps = r.first - lineStart - lead
        var pe = minOf(r.last + 1, lineEnd) - lineStart - lead
        if (p.length > PREVIEW_MAX) {
            val from = maxOf(0, ps - 40)
            val to = minOf(p.length, from + PREVIEW_MAX)
            val cut = p.substring(from, to)
            val pre = if (from > 0) "…" else ""
            val post = if (to < p.length) "…" else ""
            p = pre + cut + post
            ps = ps - from + pre.length
            pe = minOf(pe - from + pre.length, p.length)
        }
        return Hit(rel, line, r.first, r.last + 1, p, ps.coerceIn(0, p.length), pe.coerceIn(0, p.length))
    }

    fun replaceInFiles(files: List<SearchFile>, re: Regex, repl: String, regexMode: Boolean): ReplaceReport {
        Searcher.checkReplacement(re, repl, regexMode)?.let { return ReplaceReport(emptyMap(), emptyMap(), 0, listOf(it)) }
        val originals = LinkedHashMap<String, String>()
        val written = LinkedHashMap<String, String>()
        val failed = ArrayList<String>()
        var count = 0
        for (sf in files) {
            try {
                val raw = sf.file.readText(Charsets.UTF_8)
                if (raw.indexOf('\u0000') >= 0) continue
                val crlf = raw.contains("\r\n")
                val text = if (crlf) raw.replace("\r\n", "\n") else raw
                val r = Searcher.replaceAll(text, re, repl, regexMode, budgetMs = 4000)
                if (r.error != null) { failed += "${sf.rel}: ${r.error}"; continue }
                if (r.count == 0) continue
                val out = if (crlf) r.text.replace("\n", "\r\n") else r.text
                sf.file.writeTextSafe(out)
                originals[sf.rel] = raw
                written[sf.rel] = out
                count += r.count
            } catch (e: Exception) {
                failed += "${sf.rel}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        return ReplaceReport(originals, written, count, failed)
    }

    fun restore(root: File, report: ReplaceReport): Pair<List<String>, List<String>> {
        val done = ArrayList<String>()
        val skipped = ArrayList<String>()
        for ((rel, original) in report.originals) {
            val f = File(root, rel)
            try {
                if (f.readText(Charsets.UTF_8) != report.written[rel]) {
                    skipped += rel
                    continue
                }
                f.writeTextSafe(original)
                done += rel
            } catch (e: Exception) {
                skipped += rel
            }
        }
        return done to skipped
    }
}
