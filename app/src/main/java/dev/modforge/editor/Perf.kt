package dev.modforge.editor

object HighlightWindow {
    const val LIMIT = 20_000

    const val PAD = 8_000

    const val MAX = 60_000

    val START = 0 until LIMIT

    fun around(from: Int, to: Int): IntRange {
        val a = maxOf(0, from - PAD)
        return a until minOf(to + PAD, a + MAX)
    }

    fun covers(window: IntRange, from: Int, to: Int, length: Int): Boolean =
        window.first <= maxOf(0, from - PAD / 2) && window.last + 1 >= minOf(length, to + PAD / 2)

    fun slice(tokens: List<Token>, window: IntRange): List<Token> {
        fun firstIndex(test: (Token) -> Boolean): Int {
            var lo = 0
            var hi = tokens.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (test(tokens[mid])) hi = mid else lo = mid + 1
            }
            return lo
        }
        val a = firstIndex { it.end > window.first }
        val b = firstIndex { it.start > window.last }
        return tokens.subList(a, maxOf(a, b))
    }
}

object UndoBudget {
    const val MAX_STEPS = 200
    const val MIN_STEPS = 20
    const val MAX_CHARS = 8_000_000L

    fun <T> trim(stack: MutableList<T>, length: (T) -> Int) {
        var total = stack.sumOf { length(it).toLong() }
        while (stack.size > MAX_STEPS || (total > MAX_CHARS && stack.size > MIN_STEPS)) {
            total -= length(stack.removeAt(0))
        }
    }
}
