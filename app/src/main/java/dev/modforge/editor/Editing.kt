package dev.modforge.editor

data class Edit(val text: String, val cursor: Int)

object Editing {
    private const val INDENT = "    "

    fun autoIndent(oldText: String, oldCursor: Int, newText: String, newCursor: Int): Edit? {
        if (newText.length != oldText.length + 1 || newCursor != oldCursor + 1) return null
        if (oldCursor < 0 || oldCursor >= newText.length || newText[oldCursor] != '\n') return null
        if (newText.substring(0, oldCursor) != oldText.substring(0, oldCursor)) return null
        val lineStart = oldText.lastIndexOf('\n', oldCursor - 1) + 1
        val line = oldText.substring(lineStart, oldCursor)
        val base = line.takeWhile { it == ' ' || it == '\t' }
        val opens = line.trimEnd().endsWith("{")
        val nextChar = oldText.getOrNull(oldCursor)
        val extra = if (opens) INDENT else ""
        if (base.isEmpty() && extra.isEmpty()) return null
        val ins: String
        val cursor: Int
        if (opens && nextChar == '}') {
            ins = "\n" + base + extra + "\n" + base
            cursor = oldCursor + 1 + base.length + extra.length
        } else {
            ins = "\n" + base + extra
            cursor = oldCursor + ins.length
        }
        val text = oldText.substring(0, oldCursor) + ins + oldText.substring(oldCursor)
        return Edit(text, cursor)
    }

    fun insert(text: String, selStart: Int, selEnd: Int, s: String, cursorBack: Int = 0): Edit {
        val a = minOf(selStart, selEnd)
        val b = maxOf(selStart, selEnd)
        return Edit(text.substring(0, a) + s + text.substring(b), a + s.length - cursorBack)
    }
}
