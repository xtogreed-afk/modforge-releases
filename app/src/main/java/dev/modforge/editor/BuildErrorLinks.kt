package dev.modforge.editor

import java.io.File

data class SourceRef(val path: String, val line: Int, val column: Int?, val start: Int, val end: Int)

object BuildErrorLinks {
    private const val EXT = "java|kt|kts|json|toml|xml|gradle|mcmeta|properties|accesswidener"

    private val PATH = Regex("""(?:file://)?([^\s:'"()<>=,]+\.(?:$EXT)):(\d+)(?::(\d+))?""")

    private val ANN_FILE = Regex("""file=([^,\s]+)""")
    private val ANN_LINE = Regex("""line=(\d+)""")
    private val ANN_COL = Regex("""col=(\d+)""")

    private val SKIP_DIRS = setOf(".git", ".gradle", ".idea", "build", "run", "node_modules")
    private const val WALK_BUDGET = 5000
    private const val MAX_READ = 2L * 1024 * 1024

    private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")

    fun find(text: String): SourceRef? {
        if (!text.contains('\u001B')) return findPlain(text)
        val clean = StringBuilder(text.length)
        val map = ArrayList<Int>(text.length)
        var from = 0
        for (m in ANSI.findAll(text)) {
            for (k in from until m.range.first) { clean.append(text[k]); map.add(k) }
            from = m.range.last + 1
        }
        for (k in from until text.length) { clean.append(text[k]); map.add(k) }
        val r = findPlain(clean.toString()) ?: return null
        return r.copy(start = map[r.start], end = map[r.end - 1] + 1)
    }

    private fun findPlain(text: String): SourceRef? {
        if (text.contains("::error") || text.contains("::warning")) annotation(text)?.let { return it }
        val m = PATH.find(text) ?: return null
        val line = m.groupValues[2].toIntOrNull()?.takeIf { it >= 1 } ?: return null
        return SourceRef(m.groupValues[1], line, m.groupValues[3].toIntOrNull(), m.range.first, m.range.last + 1)
    }

    private fun annotation(text: String): SourceRef? {
        val f = ANN_FILE.find(text) ?: return null
        val l = ANN_LINE.find(text) ?: return null
        val line = l.groupValues[1].toIntOrNull()?.takeIf { it >= 1 } ?: return null
        val col = ANN_COL.find(text)?.groupValues?.get(1)?.toIntOrNull()
        val start = minOf(f.range.first, l.range.first)
        val end = maxOf(f.range.last, l.range.last) + 1
        return SourceRef(f.groupValues[1], line, col, start, end)
    }

    fun locate(root: File, ref: SourceRef): Pair<String, Int>? {
        val rel = resolve(root, ref.path) ?: return null
        val file = File(root, rel)
        val offset = runCatching {
            if (file.length() > MAX_READ) 0 else offsetOf(file.readText(Charsets.UTF_8), ref.line, ref.column)
        }.getOrDefault(0)
        return rel to offset
    }

    fun offsetOf(text: String, line: Int, column: Int?): Int {
        var pos = 0
        var n = 1
        while (n < line) {
            val nl = text.indexOf('\n', pos)
            if (nl < 0) break
            pos = nl + 1
            n++
        }
        val end = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        val col = (column ?: 1).coerceAtLeast(1) - 1
        return (pos + col).coerceAtMost(end).coerceAtMost((text.length - 1).coerceAtLeast(0))
    }

    fun resolve(root: File, raw: String): String? {
        val segs = raw.replace('\\', '/').removePrefix("file://").split('/').filter { it.isNotEmpty() && it != "." }
        if (segs.isEmpty() || ".." in segs) return null
        val base = runCatching { root.canonicalFile }.getOrNull() ?: return null

        for (i in segs.indices) {
            val tail = segs.subList(i, segs.size)
            if (tail.size < 2) break
            val rel = tail.joinToString("/")
            val f = File(base, rel)
            if (f.isFile && isInside(base, f)) return rel
        }

        val found = ArrayList<String>(2)
        walk(base, "", segs.last(), found, intArrayOf(WALK_BUDGET))
        return found.singleOrNull()
    }

    private fun isInside(base: File, f: File): Boolean {
        val c = runCatching { f.canonicalFile }.getOrNull() ?: return false
        return c.path.startsWith(base.path + File.separator)
    }

    private fun walk(dir: File, rel: String, name: String, out: MutableList<String>, budget: IntArray) {
        val children = dir.listFiles() ?: return
        for (f in children) {
            if (out.size > 1 || budget[0]-- <= 0) return
            val r = if (rel.isEmpty()) f.name else "$rel/${f.name}"
            if (f.isDirectory) {
                if (f.name !in SKIP_DIRS) walk(f, r, name, out, budget)
            } else if (f.name == name) {
                out.add(r)
            }
        }
    }
}
