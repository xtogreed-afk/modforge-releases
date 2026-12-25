package dev.modforge.generator

enum class ImportKind(val label: String, val ext: String, val dir: String) {
    BLOCK_MODEL("Модель блока (.json)", "json", "models/block"),
    ITEM_MODEL("Модель предмета (.json)", "json", "models/item"),
    BLOCK_TEXTURE("Текстура блока (.png)", "png", "textures/block"),
    ITEM_TEXTURE("Текстура предмета (.png)", "png", "textures/item"),
}

class ProjectFile(val path: String, val bytes: ByteArray)

object ModelImport {
    const val MAX_BYTES = 8 * 1024 * 1024

    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun sanitizeName(fileName: String): String {
        val base = fileName.substringBeforeLast('.', fileName)
        return base.lowercase().replace(Regex("[^a-z0-9_]"), "_").trim('_').take(64)
    }

    fun targetPath(modId: String, kind: ImportKind, name: String) =
        "src/main/resources/assets/$modId/${kind.dir}/$name.${kind.ext}"

    fun check(kind: ImportKind, bytes: ByteArray): String? {
        if (bytes.isEmpty()) return "Файл пустой"
        if (bytes.size > MAX_BYTES) return "Файл больше 8 МБ"
        if (kind.ext == "png") {
            if (bytes.size < 8 || !bytes.copyOfRange(0, 8).contentEquals(PNG)) return "Это не PNG"
            return null
        }
        val root = try {
            JsonParse.parse(bytes.toString(Charsets.UTF_8))
        } catch (e: IllegalArgumentException) {
            return "Некорректный JSON: ${e.message}"
        }
        if (root !is Map<*, *>) return "В модели должен быть JSON-объект"
        if (!root.containsKey("elements") && !root.containsKey("parent")) return "Не похоже на модель: нет elements и parent"
        return null
    }

    fun textureRefs(modelJson: String, modId: String): List<String> {
        val root = try { JsonParse.parse(modelJson) } catch (e: IllegalArgumentException) { return emptyList() }
        val textures = (root as? Map<*, *>)?.get("textures") as? Map<*, *> ?: return emptyList()
        return textures.values.filterIsInstance<String>()
            .filter { !it.startsWith("#") && it.startsWith("$modId:") }
            .map { "src/main/resources/assets/$modId/textures/${it.substringAfter(':')}.png" }
            .distinct()
    }
}

object JsonParse {
    fun parse(text: String): Any? {
        val p = Parser(text)
        p.skip()
        val v = p.value(0)
        p.skip()
        if (p.i != text.length) p.fail("лишний текст после значения")
        return v
    }

    private class Parser(val s: String) {
        var i = 0

        fun fail(msg: String): Nothing = throw IllegalArgumentException("$msg (позиция $i)")

        fun skip() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        fun value(depth: Int): Any? {
            if (depth > 64) fail("слишком глубокая вложенность")
            skip()
            if (i >= s.length) fail("неожиданный конец")
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else fail("неожиданный символ «$c»")
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("ожидалось $word")
            i += word.length
            return v
        }

        fun num(): Double {
            val st = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            return s.substring(st, i).toDoubleOrNull() ?: fail("неверное число")
        }

        fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("строка не закрыта")
                val c = s[i++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (i >= s.length) fail("строка не закрыта")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("неверный \\u")
                                sb.append((s.substring(i, i + 4).toIntOrNull(16) ?: fail("неверный \\u")).toChar())
                                i += 4
                            }
                            else -> fail("неверная escape-последовательность")
                        }
                    }
                    c < ' ' -> fail("управляющий символ в строке")
                    else -> sb.append(c)
                }
            }
        }

        fun arr(depth: Int): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            skip()
            if (i < s.length && s[i] == ']') { i++; return out }
            while (true) {
                out.add(value(depth + 1))
                skip()
                if (i >= s.length) fail("массив не закрыт")
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> fail("ожидалось , или ]")
                }
            }
        }

        fun obj(depth: Int): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            skip()
            if (i < s.length && s[i] == '}') { i++; return out }
            while (true) {
                skip()
                if (i >= s.length || s[i] != '"') fail("ожидался ключ")
                val k = str()
                skip()
                if (i >= s.length || s[i] != ':') fail("ожидалось :")
                i++
                out[k] = value(depth + 1)
                skip()
                if (i >= s.length) fail("объект не закрыт")
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> fail("ожидалось , или }")
                }
            }
        }
    }
}
