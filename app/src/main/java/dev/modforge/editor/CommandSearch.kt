package dev.modforge.editor

object CommandSearch {
    private const val SEPARATORS = "/ ._-"

    fun score(query: String, text: String): Int? {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val t = text.lowercase()

        fun wordStart(i: Int) = i == 0 || t[i - 1] in SEPARATORS || (i < text.length && text[i].isUpperCase())

        val exact = t.indexOf(q)
        if (exact >= 0) return 1000 + (if (wordStart(exact)) 200 else 0) - exact.coerceAtMost(100) - t.length.coerceAtMost(99)

        var score = 0
        var last = -2
        var from = 0
        for (c in q) {
            if (c == ' ') continue
            val i = t.indexOf(c, from)
            if (i < 0) return null
            if (i == last + 1) score += 5
            if (wordStart(i)) score += 10
            last = i
            from = i + 1
        }

        return (score * 4 - t.length.coerceAtMost(99)).coerceAtMost(700)
    }

    fun <T> rank(query: String, items: List<T>, main: (T) -> String, extra: (T) -> String, limit: Int = 50): List<T> {
        if (query.isBlank()) return items.take(limit)
        return items.mapNotNull { item ->
            val a = score(query, main(item))?.plus(500)
            val b = score(query, extra(item))
            val best = if (a == null) b else if (b == null) a else maxOf(a, b)
            best?.let { item to it }
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}
