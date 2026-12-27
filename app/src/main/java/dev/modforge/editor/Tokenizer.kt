package dev.modforge.editor

enum class Lang { JAVA, JSON, CONF, PLAIN;
    companion object {
        fun of(fileName: String): Lang {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "java", "kt", "gradle", "kts" -> JAVA
                "json", "mcmeta" -> JSON
                "toml", "properties", "yml", "yaml", "cfg", "pro" -> CONF
                else -> if (fileName == ".gitignore") CONF else PLAIN
            }
        }
    }
}

enum class Tok { COMMENT, STRING, KEY, NUMBER, KEYWORD, TYPE, ANNOTATION, SECTION }

class Token(val start: Int, val end: Int, val kind: Tok)

object Tokenizer {
    private val JAVA_RX = Regex(
        """(/\*[\s\S]*?(?:\*/|$))|(//[^\n]*)|("(?:[^"\\\n]++|\\.)*+"?)|('(?:[^'\\\n]++|\\.)*+'?)|(@[A-Za-z_]\w*)|(\b\d[\w.]*)|(\b[A-Za-z_]\w*\b)"""
    )
    private val JSON_RX = Regex(""""(?:[^"\\\n]++|\\.)*+"?|\b-?\d[\w.+-]*|\b(?:true|false|null)\b""")
    private val CONF_RX = Regex(
        """(#[^\n]*)|("(?:[^"\\\n]++|\\.)*+"?)|('[^'\n]*'?)|((?m)^[ \t]*\[+[^\]\n]*\]*)|((?m)^[ \t]*[\w.\-]+(?=[ \t]*[=:]))|(\b\d[\w.]*)|\b(true|false)\b"""
    )

    private val KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
        "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
        "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
        "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null", "var", "record",
        "fun", "val", "object", "when", "is", "in", "as", "override", "plugins", "dependencies", "repositories",
    )

    fun tokenize(text: String, lang: Lang): List<Token> = when (lang) {
        Lang.JAVA -> java(text)
        Lang.JSON -> json(text)
        Lang.CONF -> conf(text)
        Lang.PLAIN -> emptyList()
    }

    private fun java(text: String): List<Token> {
        val out = ArrayList<Token>()
        for (m in JAVA_RX.findAll(text)) {
            val kind = when {
                m.groups[1] != null || m.groups[2] != null -> Tok.COMMENT
                m.groups[3] != null || m.groups[4] != null -> Tok.STRING
                m.groups[5] != null -> Tok.ANNOTATION
                m.groups[6] != null -> Tok.NUMBER
                else -> {
                    val w = m.value
                    when {
                        w in KEYWORDS -> Tok.KEYWORD
                        w[0].isUpperCase() && w.any { it.isLowerCase() } -> Tok.TYPE
                        else -> null
                    }
                }
            } ?: continue
            out += Token(m.range.first, m.range.last + 1, kind)
        }
        return out
    }

    private fun json(text: String): List<Token> {
        val out = ArrayList<Token>()
        for (m in JSON_RX.findAll(text)) {
            val v = m.value
            val kind = when {
                v[0] == '"' -> {
                    var j = m.range.last + 1
                    while (j < text.length && (text[j] == ' ' || text[j] == '\t')) j++
                    if (j < text.length && text[j] == ':') Tok.KEY else Tok.STRING
                }
                v == "true" || v == "false" || v == "null" -> Tok.KEYWORD
                else -> Tok.NUMBER
            }
            out += Token(m.range.first, m.range.last + 1, kind)
        }
        return out
    }

    private fun conf(text: String): List<Token> {
        val out = ArrayList<Token>()
        for (m in CONF_RX.findAll(text)) {
            val kind = when {
                m.groups[1] != null -> Tok.COMMENT
                m.groups[2] != null || m.groups[3] != null -> Tok.STRING
                m.groups[4] != null -> Tok.SECTION
                m.groups[5] != null -> Tok.KEY
                m.groups[6] != null -> Tok.NUMBER
                else -> Tok.KEYWORD
            }
            out += Token(m.range.first, m.range.last + 1, kind)
        }
        return out
    }
}
