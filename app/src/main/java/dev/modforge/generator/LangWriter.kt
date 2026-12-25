package dev.modforge.generator

enum class LangKind(val label: String, val prefix: String) {
    BLOCK("Блок", "block"),
    ITEM("Предмет", "item"),
}

data class LangRequest(val kind: LangKind, val name: String, val en: String, val ru: String)

object LangWriter {
    fun path(modId: String, locale: String) = "src/main/resources/assets/$modId/lang/$locale.json"

    fun key(kind: LangKind, modId: String, name: String) = "${kind.prefix}.$modId.$name"

    fun checkText(s: String): String? = when {
        s.length > 100 -> "Не длиннее 100 символов"
        s.any { it < ' ' } -> "Без переносов строк и управляющих символов"
        else -> null
    }

    fun checkRequest(r: LangRequest): String? {
        checkText(r.en)?.let { return "Название (en): $it" }
        checkText(r.ru)?.let { return "Название (ru): $it" }
        return null
    }

    fun merge(existing: String?, entries: Map<String, String>): String {
        val text = existing?.removePrefix("\uFEFF").orEmpty()
        val base: Map<String, Any?> = if (text.isBlank()) emptyMap() else {
            val parsed = try {
                JsonParse.parse(text)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Файл lang не разобрать: ${e.message}")
            }
            @Suppress("UNCHECKED_CAST")
            (parsed as? Map<String, Any?>) ?: throw IllegalArgumentException("Файл lang должен быть JSON-объектом")
        }
        if (base.values.any { it !is String }) throw IllegalArgumentException("В lang есть значения не-строки, файл не трогаю")
        val out = LinkedHashMap<String, Any?>(base)
        out.putAll(entries)
        return Json.pretty(out) + "\n"
    }

    fun entriesFor(modId: String, r: LangRequest): Map<String, Map<String, String>> {
        val k = key(r.kind, modId, r.name)
        val out = LinkedHashMap<String, Map<String, String>>()
        if (r.en.isNotBlank()) out["en_us"] = mapOf(k to r.en.trim())
        if (r.ru.isNotBlank()) out["ru_ru"] = mapOf(k to r.ru.trim())
        return out
    }
}
