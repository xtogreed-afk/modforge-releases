package dev.modforge.generator

import dev.modforge.tr

enum class DepKind(val label: String) {
    REQUIRED(tr("Обязательная", "Required")),
    RECOMMENDED(tr("Рекомендуемая", "Recommended")),
    OPTIONAL(tr("Необязательная", "Optional")),
    CONFLICTS(tr("Несовместима", "Incompatible")),
}

data class MetaDep(
    val id: String,
    val versions: String,
    val kind: DepKind = DepKind.REQUIRED,
    val side: String = "BOTH",
    val ordering: String = "NONE",
)

data class ModMeta(
    val name: String = "",
    val description: String = "",
    val authors: List<String> = emptyList(),
    val license: String = "",
    val homepage: String = "",
    val sources: String = "",
    val issues: String = "",
    val environment: String = "*",
    val icon: String = "",
    val deps: List<MetaDep> = emptyList(),
)

object MetaWriter {
    fun supports(loaderId: String) = loaderId in setOf("fabric", "quilt", "forge", "neoforge")

    fun path(loaderId: String): String = when (loaderId) {
        "fabric" -> "src/main/resources/fabric.mod.json"
        "quilt" -> "src/main/resources/quilt.mod.json"
        "forge" -> "src/main/resources/META-INF/mods.toml"
        "neoforge" -> "src/main/resources/META-INF/neoforge.mods.toml"
        else -> throw IllegalArgumentException(tr("Загрузчик $loaderId не поддержан", "Loader $loaderId is not supported"))
    }

    fun locate(loaderId: String, exists: (String) -> Boolean): String {
        if (loaderId != "neoforge") return path(loaderId)
        val other = listOf(
            "src/main/templates/META-INF/neoforge.mods.toml",
            "src/main/resources/META-INF/mods.toml",
            "src/main/templates/META-INF/mods.toml",
        )
        return (listOf(path(loaderId)) + other).firstOrNull(exists) ?: path(loaderId)
    }

    private fun isToml(loaderId: String) = loaderId == "forge" || loaderId == "neoforge"

    fun hasEnvironment(loaderId: String) = loaderId == "fabric" || loaderId == "quilt"
    fun hasSources(loaderId: String) = loaderId == "fabric" || loaderId == "quilt"

    fun kindsFor(loaderId: String): List<DepKind> = when (loaderId) {
        "fabric" -> listOf(DepKind.REQUIRED, DepKind.RECOMMENDED, DepKind.OPTIONAL, DepKind.CONFLICTS)
        "quilt", "neoforge" -> listOf(DepKind.REQUIRED, DepKind.OPTIONAL, DepKind.CONFLICTS)
        else -> listOf(DepKind.REQUIRED, DepKind.OPTIONAL)
    }

    fun coreIds(loaderId: String): List<String> = when (loaderId) {
        "fabric" -> listOf("fabricloader", "minecraft", "java")
        "quilt" -> listOf("quilt_loader", "minecraft")
        "forge" -> listOf("forge", "minecraft")
        else -> listOf("neoforge", "minecraft")
    }

    fun commonDeps(loaderId: String): List<Pair<String, String>> = when (loaderId) {
        "fabric" -> listOf("fabric-api" to "*", "modmenu" to "*", "cloth-config" to "*")
        "quilt" -> listOf("quilted_fabric_api" to "*", "modmenu" to "*")
        "forge" -> listOf("jei" to "[1,)", "curios" to "[1,)", "geckolib" to "[1,)")
        else -> listOf("jei" to "[1,)", "curios" to "[1,)", "geckolib" to "[1,)")
    }

    fun iconRef(loaderId: String, modId: String) = if (isToml(loaderId)) "icon.png" else "assets/$modId/icon.png"

    fun iconFile(loaderId: String, modId: String) = "src/main/resources/" + iconRef(loaderId, modId)

    fun pngSize(b: ByteArray): Pair<Int, Int>? {
        if (b.size < 24) return null
        val sig = intArrayOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (i in sig.indices) if ((b[i].toInt() and 0xFF) != sig[i]) return null
        fun u32(o: Int) = ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)
        return u32(16) to u32(20)
    }

    fun checkIcon(b: ByteArray): String? {
        if (b.size > 1_000_000) return tr("Файл больше 1 МБ", "File is larger than 1 MB")
        val (w, h) = pngSize(b) ?: return tr("Это не PNG", "Not a PNG")
        if (w != h) return tr("Значок должен быть квадратным (сейчас ${w}×$h)", "Icon must be square (currently ${w}×$h)")
        if (w < 16 || w > 1024) return tr("Размер от 16×16 до 1024×1024 (рекомендуется 128×128)", "Size from 16×16 to 1024×1024 (128×128 recommended)")
        return null
    }

    private val URL = Regex("^https?://[^\\s\"\\\\$]{1,200}$")
    private val DEP_ID = Regex("^[a-z][a-z0-9_-]{0,63}$")
    private val FORBIDDEN = Regex("""["\\$\u0000-\u001F]""")

    fun validate(loaderId: String, m: ModMeta, before: ModMeta? = null): String? {
        if (before == null || m.name != before.name) Validators.modName(m.name)?.let { return tr("Название: $it", "Name: $it") }
        if (before == null || m.description != before.description) Validators.description(m.description)?.let { return tr("Описание: $it", "Description: $it") }
        if (m.authors.isEmpty()) return tr("Укажите хотя бы одного автора", "Add at least one author")
        if (m.authors.size > 20) return tr("Авторов не больше 20", "No more than 20 authors")
        if (before == null || m.authors != before.authors) m.authors.forEach { a -> Validators.author(a)?.let { return tr("Автор «$a»: $it", "Author “$a”: $it") } }
        if (before == null || m.license != before.license) Validators.license(m.license)?.let { return tr("Лицензия: $it", "License: $it") }
        for ((label, v, was) in listOf(
            Triple(tr("Сайт", "Website"), m.homepage, before?.homepage), Triple(tr("Исходники", "Sources"), m.sources, before?.sources), Triple(tr("Баг-трекер", "Issue tracker"), m.issues, before?.issues),
        )) {
            if (v != was && v.isNotBlank() && !URL.matches(v.trim())) return tr("$label: адрес вида https://… без пробелов, кавычек и \$", "$label: use a URL like https://… without spaces, quotes or \$")
        }
        if (hasEnvironment(loaderId) && m.environment !in setOf("*", "client", "server")) return tr("Окружение: *, client или server", "Environment: *, client or server")
        if (m.icon != before?.icon && m.icon.isNotBlank() && FORBIDDEN.containsMatchIn(m.icon)) return tr("Значок: недопустимые символы в пути", "Icon: invalid characters in path")
        val kinds = kindsFor(loaderId)
        val seen = HashSet<String>()
        for (d in m.deps) {
            if (!seen.add(d.id)) return tr("Зависимость «${d.id}» указана дважды", "Dependency “${d.id}” is listed twice")
            if (before != null && d in before.deps) continue
            if (!DEP_ID.matches(d.id)) return tr("Зависимость «${d.id}»: id из a-z, 0-9, _ - (начинается с буквы)", "Dependency “${d.id}”: id uses a-z, 0-9, _ - (starts with a letter)")
            if (d.kind !in kinds) return tr("«${d.id}»: тип «${d.kind.label}» не поддерживается этим загрузчиком", "“${d.id}”: type “${d.kind.label}” is not supported by this loader")
            if (d.versions.isBlank()) return tr("«${d.id}»: укажите версию (например *)", "“${d.id}”: enter a version (e.g. *)")
            if (d.versions.length > 100 || FORBIDDEN.containsMatchIn(d.versions)) return tr("«${d.id}»: версия до 100 символов без \" \\ \$", "“${d.id}”: version up to 100 characters, no \" \\ \$")
        }
        for (core in coreIds(loaderId)) {
            val c = m.deps.firstOrNull { it.id == core }
            if (c == null || c.kind != DepKind.REQUIRED) return tr("«$core» должна остаться обязательной зависимостью", "“$core” must remain a required dependency")
        }
        return null
    }

    private fun joinVersions(v: Any?): String = when (v) {
        is String -> v
        is List<*> -> v.filterIsInstance<String>().joinToString(" || ")
        else -> "*"
    }

    private fun splitVersions(s: String): Any = if (" || " in s) s.split(" || ").map { it.trim() } else s

    @Suppress("UNCHECKED_CAST")
    private fun parseObject(text: String, what: String): LinkedHashMap<String, Any?> {
        val parsed = try {
            JsonParse.parse(text.removePrefix("\uFEFF"))
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException(tr("$what не разобрать: ${e.message}", "Can't parse $what: ${e.message}"))
        }
        val m = TagWriter.normalizeNumbers(parsed) as? Map<String, Any?> ?: throw IllegalArgumentException(tr("$what: ожидался JSON-объект", "$what: expected a JSON object"))
        return LinkedHashMap(m)
    }

    @Suppress("UNCHECKED_CAST")
    private fun obj(v: Any?): LinkedHashMap<String, Any?>? = (v as? Map<String, Any?>)?.let { LinkedHashMap(it) }

    fun read(loaderId: String, text: String): ModMeta = when (loaderId) {
        "fabric" -> readFabric(text)
        "quilt" -> readQuilt(text)
        "forge", "neoforge" -> readToml(loaderId, text)
        else -> throw IllegalArgumentException(tr("Загрузчик $loaderId не поддержан", "Loader $loaderId is not supported"))
    }

    fun apply(loaderId: String, modId: String, text: String, m: ModMeta): String {
        val before = read(loaderId, text)
        validate(loaderId, m, before)?.let { throw IllegalArgumentException(it) }
        return when (loaderId) {
            "fabric" -> applyFabric(text, before, m)
            "quilt" -> applyQuilt(text, before, m)
            else -> applyToml(loaderId, modId, text, before, m)
        }
    }

    private val FABRIC_GROUPS = listOf(
        "depends" to DepKind.REQUIRED, "recommends" to DepKind.RECOMMENDED,
        "suggests" to DepKind.OPTIONAL, "conflicts" to DepKind.CONFLICTS,
    )

    private fun readFabric(text: String): ModMeta {
        val o = parseObject(text, "fabric.mod.json")
        val contact = obj(o["contact"]) ?: LinkedHashMap()
        val authors = (o["authors"] as? List<*>).orEmpty().mapNotNull {
            when (it) { is String -> it; is Map<*, *> -> it["name"] as? String; else -> null }
        }
        val license = when (val l = o["license"]) { is String -> l; is List<*> -> l.filterIsInstance<String>().joinToString(", "); else -> "" }
        val icon = when (val i = o["icon"]) {
            is String -> i
            is Map<*, *> -> i.entries.filter { it.value is String }.maxByOrNull { it.key.toString().toIntOrNull() ?: 0 }?.value as? String ?: ""
            else -> ""
        }
        val deps = ArrayList<MetaDep>()
        for ((key, kind) in FABRIC_GROUPS) {
            obj(o[key])?.forEach { (id, v) -> deps += MetaDep(id, joinVersions(v), kind) }
        }
        return ModMeta(
            name = o["name"] as? String ?: "",
            description = o["description"] as? String ?: "",
            authors = authors,
            license = license,
            homepage = contact["homepage"] as? String ?: "",
            sources = contact["sources"] as? String ?: "",
            issues = contact["issues"] as? String ?: "",
            environment = o["environment"] as? String ?: "*",
            icon = icon,
            deps = deps,
        )
    }

    private fun applyFabric(text: String, b: ModMeta, m: ModMeta): String {
        val o = parseObject(text, "fabric.mod.json")
        if (m.name != b.name) o["name"] = m.name
        if (m.description != b.description) o["description"] = m.description
        if (m.authors != b.authors) {
            val old = (o["authors"] as? List<*>).orEmpty()
            o["authors"] = m.authors.map { a -> old.firstOrNull { it is Map<*, *> && it["name"] == a } ?: a }
        }
        val lic = o["license"]
        if (m.license != b.license && (lic == null || lic is String)) o["license"] = m.license
        if (m.homepage != b.homepage || m.sources != b.sources || m.issues != b.issues) {
            val c = obj(o["contact"]) ?: LinkedHashMap()
            for ((k, v) in listOf("homepage" to m.homepage, "sources" to m.sources, "issues" to m.issues)) {
                if (v.isBlank()) c.remove(k) else c[k] = v.trim()
            }
            o["contact"] = c
        }
        if (m.environment != b.environment) o["environment"] = m.environment
        if (m.icon != b.icon) { if (m.icon.isBlank()) o.remove("icon") else o["icon"] = m.icon }
        for ((key, kind) in FABRIC_GROUPS) {
            val was = b.deps.filter { it.kind == kind }.associate { it.id to it.versions }
            val now = m.deps.filter { it.kind == kind }
            if (was == now.associate { it.id to it.versions }) continue
            val old = obj(o[key]) ?: LinkedHashMap()
            val out = LinkedHashMap<String, Any?>()
            for (d in now) out[d.id] = if (was[d.id] == d.versions && d.id in old) old[d.id] else splitVersions(d.versions)
            if (out.isEmpty()) o.remove(key) else o[key] = out
        }
        return Json.pretty(o) + "\n"
    }

    private fun readQuilt(text: String): ModMeta {
        val o = parseObject(text, "quilt.mod.json")
        val loader = obj(o["quilt_loader"]) ?: throw IllegalArgumentException(tr("quilt.mod.json: нет quilt_loader", "quilt.mod.json: quilt_loader is missing"))
        val meta = obj(loader["metadata"]) ?: LinkedHashMap()
        val contact = obj(meta["contact"]) ?: LinkedHashMap()
        val env = when (obj(loader["minecraft"])?.get("environment")) { "client" -> "client"; "dedicated_server" -> "server"; else -> "*" }
        val license = when (val l = meta["license"]) {
            is String -> l
            is Map<*, *> -> l["id"] as? String ?: l["name"] as? String ?: ""
            is List<*> -> l.mapNotNull { (it as? Map<*, *>)?.let { x -> x["id"] as? String ?: x["name"] as? String } ?: it as? String }.joinToString(", ")
            else -> ""
        }
        val deps = ArrayList<MetaDep>()
        for ((key, base) in listOf("depends" to DepKind.REQUIRED, "breaks" to DepKind.CONFLICTS)) {
            for (e in (loader[key] as? List<*>).orEmpty()) {
                when (e) {
                    is String -> deps += MetaDep(e, "*", base)
                    is Map<*, *> -> {
                        val id = e["id"] as? String ?: continue
                        val kind = if (base == DepKind.REQUIRED && e["optional"] == true) DepKind.OPTIONAL else base
                        deps += MetaDep(id, joinVersions(e["versions"]), kind)
                    }
                }
            }
        }
        return ModMeta(
            name = meta["name"] as? String ?: "",
            description = meta["description"] as? String ?: "",
            authors = obj(meta["contributors"])?.keys?.toList().orEmpty(),
            license = license,
            homepage = contact["homepage"] as? String ?: "",
            sources = contact["sources"] as? String ?: "",
            issues = contact["issues"] as? String ?: "",
            environment = env,
            icon = meta["icon"] as? String ?: "",
            deps = deps,
        )
    }

    private fun applyQuilt(text: String, b: ModMeta, m: ModMeta): String {
        val o = parseObject(text, "quilt.mod.json")
        val loader = obj(o["quilt_loader"]) ?: throw IllegalArgumentException(tr("quilt.mod.json: нет quilt_loader", "quilt.mod.json: quilt_loader is missing"))
        val meta = obj(loader["metadata"]) ?: LinkedHashMap()
        if (m.name != b.name) meta["name"] = m.name
        if (m.description != b.description) meta["description"] = m.description
        if (m.authors != b.authors) {
            val old = obj(meta["contributors"]) ?: LinkedHashMap()
            val out = LinkedHashMap<String, Any?>()
            for (a in m.authors) out[a] = old[a] ?: "Author"
            meta["contributors"] = out
        }
        val lic = meta["license"]
        if (m.license != b.license && (lic == null || lic is String)) meta["license"] = m.license
        if (m.homepage != b.homepage || m.sources != b.sources || m.issues != b.issues) {
            val c = obj(meta["contact"]) ?: LinkedHashMap()
            for ((k, v) in listOf("homepage" to m.homepage, "sources" to m.sources, "issues" to m.issues)) {
                if (v.isBlank()) c.remove(k) else c[k] = v.trim()
            }
            if (c.isEmpty()) meta.remove("contact") else meta["contact"] = c
        }
        if (m.icon != b.icon) { if (m.icon.isBlank()) meta.remove("icon") else meta["icon"] = m.icon }
        loader["metadata"] = meta
        if (m.environment != b.environment) {
            val mc = obj(loader["minecraft"]) ?: LinkedHashMap()
            if (m.environment == "*") mc.remove("environment") else mc["environment"] = if (m.environment == "server") "dedicated_server" else "client"
            if (mc.isEmpty()) loader.remove("minecraft") else loader["minecraft"] = mc
        }
        for ((key, kinds) in listOf("depends" to setOf(DepKind.REQUIRED, DepKind.OPTIONAL), "breaks" to setOf(DepKind.CONFLICTS))) {
            fun sig(d: MetaDep) = Triple(d.id, d.versions, d.kind)
            if (b.deps.filter { it.kind in kinds }.map(::sig) == m.deps.filter { it.kind in kinds }.map(::sig)) continue
            val old = (loader[key] as? List<*>).orEmpty()
            val was = b.deps.filter { it.kind in kinds }.associateBy { it.id }
            val out = ArrayList<Any?>()
            for (d in m.deps.filter { it.kind in kinds }) {
                val prev = was[d.id]
                val reuse = if (prev != null && prev.versions == d.versions && prev.kind == d.kind) {
                    old.firstOrNull { it == d.id || (it is Map<*, *> && it["id"] == d.id) }
                } else null
                out += reuse ?: LinkedHashMap<String, Any?>().also {
                    it["id"] = d.id
                    it["versions"] = splitVersions(d.versions)
                    if (d.kind == DepKind.OPTIONAL) it["optional"] = true
                }
            }
            if (out.isEmpty()) loader.remove(key) else loader[key] = out
        }
        o["quilt_loader"] = loader
        return Json.pretty(o) + "\n"
    }

    private class Block(var header: String?, val lines: MutableList<String>)

    private fun count(s: String, sub: String): Int {
        var n = 0
        var i = s.indexOf(sub)
        while (i >= 0) { n++; i = s.indexOf(sub, i + sub.length) }
        return n
    }

    private fun mlState(line: String, ml: String?): String? {
        if (ml != null) return if (line.contains(ml)) null else ml
        for (d in listOf("\"\"\"", "'''")) if (count(line, d) % 2 == 1) return d
        return null
    }

    private val HEADER = Regex("""^\s*\[\[?\s*[^\[\]]+?\s*\]\]?\s*(#.*)?$""")

    private fun split(text: String): MutableList<Block> {
        val blocks = mutableListOf(Block(null, mutableListOf()))
        var ml: String? = null
        for (line in text.split("\n").map { it.removeSuffix("\r") }) {
            if (ml == null && HEADER.matches(line)) {
                blocks += Block(line, mutableListOf())
                continue
            }
            blocks.last().lines += line
            ml = mlState(line, ml)
        }
        return blocks
    }

    private fun headerName(b: Block): String? =
        b.header?.trim()?.substringBefore('#')?.trim()?.removePrefix("[[")?.removePrefix("[")?.removeSuffix("]]")?.removeSuffix("]")?.trim()

    private class Found(val start: Int, val end: Int, val value: String, val indent: String)

    private val KEY_LINE = Regex("""^(\s*)([A-Za-z0-9_.\-]+|"[^"]+"|'[^']+')\s*=\s*(.*)$""")

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (val n = s[i + 1]) {
                    'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                    '"' -> sb.append('"'); '\\' -> sb.append('\\')
                    else -> sb.append(c).append(n)
                }
                i += 2
            } else { sb.append(c); i++ }
        }
        return sb.toString()
    }

    private fun find(b: Block, key: String): Found? {
        var ml: String? = null
        var i = 0
        while (i < b.lines.size) {
            val line = b.lines[i]
            if (ml != null) { ml = mlState(line, ml); i++; continue }
            val m = KEY_LINE.matchEntire(line)
            if (m != null && m.groupValues[2].trim('"', '\'') == key) {
                val indent = m.groupValues[1]
                val rest = m.groupValues[3].trim()
                for (d in listOf("\"\"\"", "'''")) {
                    if (rest.startsWith(d)) {
                        val after = rest.removePrefix(d)
                        if (after.contains(d)) return Found(i, i, finishMl(after.substringBefore(d), d), indent)
                        val body = StringBuilder(after)
                        var j = i + 1
                        while (j < b.lines.size) {
                            val l = b.lines[j]
                            if (l.contains(d)) { body.append('\n').append(l.substringBefore(d)); break }
                            body.append('\n').append(l)
                            j++
                        }
                        return Found(i, minOf(j, b.lines.size - 1), finishMl(body.toString(), d), indent)
                    }
                }
                val v = when {
                    rest.startsWith("\"") -> {
                        var j = 1
                        val sb = StringBuilder()
                        while (j < rest.length && rest[j] != '"') {
                            if (rest[j] == '\\' && j + 1 < rest.length) { sb.append(rest[j]).append(rest[j + 1]); j += 2 } else { sb.append(rest[j]); j++ }
                        }
                        unescape(sb.toString())
                    }
                    rest.startsWith("'") -> rest.removePrefix("'").substringBefore("'")
                    else -> rest.substringBefore('#').trim()
                }
                return Found(i, i, v, indent)
            }
            ml = mlState(line, ml)
            i++
        }
        return null
    }

    private fun finishMl(s: String, d: String): String {
        val t = if (s.startsWith("\n")) s.substring(1) else s
        return if (d == "\"\"\"") unescape(t) else t
    }

    private fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "") + "\""

    private fun get(b: Block, key: String) = find(b, key)?.value

    private fun set(b: Block, key: String, value: String) {
        val f = find(b, key)
        if (f != null && f.value == value) return
        if (value.isBlank()) {
            if (f != null) repeat(f.end - f.start + 1) { b.lines.removeAt(f.start) }
            return
        }
        val line = "${f?.indent ?: ""}$key=${q(value)}"
        if (f != null) {
            repeat(f.end - f.start + 1) { b.lines.removeAt(f.start) }
            b.lines.add(f.start, line)
        } else {
            var at = b.lines.size
            while (at > 0 && b.lines[at - 1].isBlank()) at--
            b.lines.add(at, line)
        }
    }

    private val DEP_HEADER = Regex("""^dependencies\.(?:"([^"]+)"|([^\s"]+))$""")

    private fun depOwner(b: Block): String? = headerName(b)?.takeIf { b.header?.trim()?.startsWith("[[") == true }
        ?.let { DEP_HEADER.matchEntire(it) }?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }

    private fun modsBlock(blocks: List<Block>, modId: String?): Block {
        val mods = blocks.filter { headerName(it) == "mods" && it.header?.trim()?.startsWith("[[") == true }
        if (mods.isEmpty()) throw IllegalArgumentException(tr("В файле нет секции [[mods]]", "The file has no [[mods]] section"))
        return mods.firstOrNull { get(it, "modId") == modId } ?: mods.first()
    }

    private fun readDeps(loaderId: String, blocks: List<Block>, modId: String): List<MetaDep> =
        blocks.filter { depOwner(it) == modId }.mapNotNull { b ->
            val id = get(b, "modId") ?: return@mapNotNull null
            val type = get(b, "type")
            val kind = when {
                type != null -> when (type) { "optional" -> DepKind.OPTIONAL; "incompatible", "discouraged" -> DepKind.CONFLICTS; else -> DepKind.REQUIRED }
                get(b, "mandatory") == "false" -> DepKind.OPTIONAL
                else -> DepKind.REQUIRED
            }
            MetaDep(id, get(b, "versionRange") ?: "*", kind, get(b, "side") ?: "BOTH", get(b, "ordering") ?: "NONE")
        }

    private fun ownId(blocks: List<Block>): String? = get(modsBlock(blocks, null), "modId")

    private fun readToml(loaderId: String, text: String): ModMeta {
        val blocks = split(text)
        val mods = modsBlock(blocks, null)
        val modId = get(mods, "modId") ?: throw IllegalArgumentException(tr("В [[mods]] нет modId", "[[mods]] has no modId"))
        val pre = blocks.first()
        return ModMeta(
            name = get(mods, "displayName") ?: "",
            description = get(mods, "description") ?: "",
            authors = (get(mods, "authors") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() },
            license = get(pre, "license") ?: "",
            homepage = get(mods, "displayURL") ?: "",
            issues = get(pre, "issueTrackerURL") ?: "",
            icon = get(mods, "logoFile") ?: "",
            deps = readDeps(loaderId, blocks, modId),
        )
    }

    private fun depBlock(loaderId: String, modId: String, d: MetaDep): Block {
        val lines = mutableListOf("    modId=${q(d.id)}")
        if (loaderId == "neoforge") {
            val type = when (d.kind) { DepKind.OPTIONAL -> "optional"; DepKind.CONFLICTS -> "incompatible"; else -> "required" }
            lines += "    type=${q(type)}"
        } else {
            lines += "    mandatory=${d.kind != DepKind.OPTIONAL}"
        }
        lines += "    versionRange=${q(d.versions)}"
        lines += "    ordering=${q(d.ordering)}"
        lines += "    side=${q(d.side)}"
        lines += ""
        return Block("[[dependencies.$modId]]", lines)
    }

    private fun applyToml(loaderId: String, modId: String, text: String, b: ModMeta, m: ModMeta): String {
        val blocks = split(text)
        val mods = modsBlock(blocks, modId)
        val own = get(mods, "modId") ?: modId
        val pre = blocks.first()
        if (m.name != b.name) set(mods, "displayName", m.name)
        if (m.description != b.description) set(mods, "description", m.description)
        if (m.authors != b.authors) set(mods, "authors", m.authors.joinToString(", "))
        if (m.homepage != b.homepage) set(mods, "displayURL", m.homepage.trim())
        if (m.icon != b.icon) set(mods, "logoFile", m.icon)
        if (m.license != b.license) set(pre, "license", m.license)
        if (m.issues != b.issues) set(pre, "issueTrackerURL", m.issues.trim())
        if (m.deps != b.deps) {
            val first = blocks.indexOfFirst { depOwner(it) == own }
            val fresh = m.deps.map { depBlock(loaderId, own, it) }
            if (first >= 0) {
                blocks.removeAll { depOwner(it) == own }
                blocks.addAll(first, fresh)
            } else {
                val last = blocks.last()
                if (last.lines.isNotEmpty() && last.lines.last().isNotBlank()) last.lines += ""
                blocks.addAll(fresh)
            }
        }
        val crlf = "\r\n" in text
        val out = ArrayList<String>()
        for (blk in blocks) {
            blk.header?.let { out += it }
            out += blk.lines
        }
        while (out.isNotEmpty() && out.last().isBlank()) out.removeAt(out.size - 1)
        val sep = if (crlf) "\r\n" else "\n"
        return out.joinToString(sep) + sep
    }
}
