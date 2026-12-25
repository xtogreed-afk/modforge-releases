package dev.modforge.editor

object SymbolBar {
    const val DEFAULT = "⇥ {} () [] \"\" ; . <> = ! && || + - / * _"
    const val MAX_KEYS = 60
    const val MAX_LENGTH = 20

    private val PAIRS = setOf("{}", "()", "[]", "<>", "\"\"", "''", "``")

    class Key(val label: String, val insert: String, val cursorBack: Int)

    fun parse(text: String): List<Key> = text.split(Regex("\\s+"))
        .filter { it.isNotEmpty() && it.length <= MAX_LENGTH }
        .map { if (it.equals("tab", ignoreCase = true)) "⇥" else it }
        .distinct()
        .take(MAX_KEYS)
        .map {
            when {
                it == "⇥" -> Key(it, "    ", 0)
                it in PAIRS -> Key(it, it, 1)
                else -> Key(it, it, 0)
            }
        }
}
