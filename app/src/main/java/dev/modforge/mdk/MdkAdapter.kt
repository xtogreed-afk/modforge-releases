package dev.modforge.mdk

import dev.modforge.tr
import dev.modforge.generator.TemplateEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class MdkException(message: String) : Exception(message)

class AdaptResult(
    val files: Map<String, ByteArray>,
    val warnings: List<String>,
)

class MdkAdapter(
    private val rules: LoaderRules,
    private val json: Json,
) {
    private class Compiled(val regex: Regex, val rules: List<SubRule>)

    private val pretty = Json { prettyPrint = true }

    private fun compile(list: List<SubRule>): Compiled? {
        if (list.isEmpty()) return null
        val src = list.joinToString("|") { "(" + (if (it.regex) it.find else Regex.escape(it.find)) + ")" }
        return Compiled(Regex(src), list)
    }

    private fun applyRules(c: Compiled?, text: String, vars: Map<String, String>): String {
        if (c == null) return text
        return c.regex.replace(text) { m ->
            var idx = -1
            for (i in 1..c.rules.size) {
                if (m.groups[i] != null) {
                    idx = i - 1
                    break
                }
            }
            if (idx < 0) m.value else TemplateEngine.render(c.rules[idx].replace, vars)
        }
    }

    fun adapt(src: Map<String, ByteArray>, vars: Map<String, String>): AdaptResult {
        for (req in rules.required) {
            if (req.split('|').none { it in src }) throw MdkException(tr("В MDK нет обязательного файла: $req", "The MDK lacks a required file: $req"))
        }
        val pathC = compile(rules.pathRules)
        val textC = compile(rules.textRules)
        val out = LinkedHashMap<String, ByteArray>()

        for ((path, data) in src) {
            if (path in rules.drop) continue
            val newPath = applyRules(pathC, path, vars)
            if (isText(path)) {
                var text = String(data, Charsets.UTF_8)
                text = applyRules(textC, text, vars)
                for (e in rules.regexEdits) {
                    if (path.endsWith(e.file)) {
                        text = Regex(e.find).replace(text) { TemplateEngine.render(e.replace, vars) }
                    }
                }
                out[newPath] = text.toByteArray(Charsets.UTF_8)
            } else {
                out[newPath] = data
            }
        }

        applyProps(out, vars)
        applyJson(out, pathC, vars)

        return AdaptResult(out, leftoverWarnings(out, vars))
    }

    private fun applyProps(out: MutableMap<String, ByteArray>, vars: Map<String, String>) {
        val file = "gradle.properties"
        val bytes = out[file] ?: return
        if (rules.props.isEmpty()) return
        var text = String(bytes, Charsets.UTF_8)
        for ((key, tpl) in rules.props) {
            val value = propEscape(TemplateEngine.render(tpl, vars))
            val rx = Regex("(?m)^(\\s*" + Regex.escape(key) + "\\s*=\\s*)(.*)$")
            text = rx.replace(text) { m -> m.groupValues[1] + value }
        }
        out[file] = text.toByteArray(Charsets.UTF_8)
    }

    private fun propEscape(s: String): String = buildString {
        for (ch in s) {
            if (ch.code in 32..126) append(ch) else append("\\u").append(ch.code.toString(16).padStart(4, '0'))
        }
    }

    private fun applyJson(out: MutableMap<String, ByteArray>, pathC: Compiled?, vars: Map<String, String>) {
        for (edit in rules.json) {
            val file = applyRules(pathC, edit.file, vars)
            val bytes = out[file] ?: throw MdkException(tr("Нет файла метаданных: $file", "Metadata file missing: $file"))
            val parsed = try {
                json.parseToJsonElement(String(bytes, Charsets.UTF_8))
            } catch (e: Exception) {
                throw MdkException(tr("$file: не удалось разобрать JSON (${e.message})", "$file: couldn't parse JSON (${e.message})"))
            }
            var root = parsed as? JsonObject ?: throw MdkException(tr("$file: ожидался JSON-объект", "$file: expected a JSON object"))
            for ((dotted, value) in edit.set) {
                root = setPath(root, dotted.split('.'), renderJson(value, vars))
            }
            for (dotted in edit.remove) root = removePath(root, dotted.split('.'))
            out[file] = (pretty.encodeToString(JsonElement.serializer(), root) + "\n").toByteArray(Charsets.UTF_8)
        }
    }

    private fun setPath(obj: JsonObject, keys: List<String>, value: JsonElement): JsonObject {
        val m = LinkedHashMap<String, JsonElement>(obj)
        if (keys.size == 1) {
            m[keys[0]] = value
        } else {
            val child = m[keys[0]] as? JsonObject ?: JsonObject(emptyMap())
            m[keys[0]] = setPath(child, keys.drop(1), value)
        }
        return JsonObject(m)
    }

    private fun removePath(obj: JsonObject, keys: List<String>): JsonObject {
        val m = LinkedHashMap<String, JsonElement>(obj)
        if (keys.size == 1) {
            m.remove(keys[0])
        } else {
            val child = m[keys[0]] as? JsonObject
            if (child != null) m[keys[0]] = removePath(child, keys.drop(1))
        }
        return JsonObject(m)
    }

    private fun renderJson(e: JsonElement, vars: Map<String, String>): JsonElement = when (e) {
        is JsonPrimitive -> if (e.isString) JsonPrimitive(TemplateEngine.render(e.content, vars)) else e
        is JsonArray -> JsonArray(e.map { renderJson(it, vars) })
        is JsonObject -> JsonObject(e.entries.associate { (k, v) -> TemplateEngine.render(k, vars) to renderJson(v, vars) })
    }

    private fun leftoverWarnings(files: Map<String, ByteArray>, vars: Map<String, String>): List<String> {
        if (rules.leftover.isEmpty()) return emptyList()
        val own = vars.values.joinToString(" ")
        val tokens = rules.leftover.filter { !own.contains(it) }
        val warnings = ArrayList<String>()
        for ((path, data) in files) {
            if (!isText(path)) continue
            val text = String(data, Charsets.UTF_8)
            for (t in tokens) if (text.contains(t)) warnings += tr("$path: осталось «$t»", "$path: “$t” left over")
        }
        return warnings
    }

    companion object {
        private val TEXT_EXT = setOf(
            "java", "json", "toml", "properties", "gradle", "md", "mcmeta", "yml", "yaml",
            "txt", "xml", "kts", "cfg", "gitignore", "gitattributes", "editorconfig",
        )

        fun isText(path: String): Boolean {
            val name = path.substringAfterLast('/')
            return name.substringAfterLast('.', "").lowercase() in TEXT_EXT
        }
    }
}
