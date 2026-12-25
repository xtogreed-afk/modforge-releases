package dev.modforge.editor

interface NameMap {
    fun cls(internal: String): String
    fun field(owner: String, name: String, desc: String): String
    fun method(owner: String, name: String, desc: String): String
}

object IdentityMap : NameMap {
    override fun cls(internal: String) = internal
    override fun field(owner: String, name: String, desc: String) = name
    override fun method(owner: String, name: String, desc: String) = name
}

class ProguardMap private constructor(
    private val classes: Map<String, String>,
    private val fields: Map<String, String>,
    private val methods: Map<String, String>,
) : NameMap {

    override fun cls(internal: String) = classes[internal] ?: internal
    override fun field(owner: String, name: String, desc: String) = fields["$owner#$name"] ?: name

    override fun method(owner: String, name: String, desc: String): String {
        val p = Descriptors.parse(desc, ::cls)
        return methods["$owner#$name#${p.ret}|${p.params.joinToString(",")}"] ?: name
    }

    companion object {
        private val LINE_NUMS = Regex("""^(?:\d+:\d+:)+""")

        fun parse(text: String): ProguardMap {
            val classes = HashMap<String, String>()
            val fields = HashMap<String, String>()
            val methods = HashMap<String, String>()
            var owner: String? = null
            for (raw in text.lineSequence()) {
                if (raw.isEmpty() || raw[0] == '#') continue
                if (raw[0] != ' ') {

                    val arrow = raw.indexOf(" -> ")
                    if (arrow < 0 || !raw.endsWith(":")) { owner = null; continue }
                    val mapped = raw.substring(0, arrow).replace('.', '/')
                    val obf = raw.substring(arrow + 4, raw.length - 1).replace('.', '/')
                    classes[obf] = mapped
                    owner = obf
                    continue
                }
                val o = owner ?: continue
                val line = LINE_NUMS.replace(raw.trim(), "")
                val arrow = line.indexOf(" -> ")
                if (arrow < 0) continue
                val left = line.substring(0, arrow)
                val obfName = line.substring(arrow + 4).trim()
                val open = left.indexOf('(')
                if (open < 0) {
                    val sp = left.lastIndexOf(' ')
                    if (sp > 0) fields["$o#$obfName"] = left.substring(sp + 1)
                } else {
                    val head = left.substring(0, open)
                    val sp = head.lastIndexOf(' ')
                    if (sp <= 0) continue
                    val ret = head.substring(0, sp)
                    val name = head.substring(sp + 1)
                    val params = left.substring(open + 1, left.lastIndexOf(')'))
                    methods["$o#$obfName#$ret|$params"] = name
                }
            }
            return ProguardMap(classes, fields, methods)
        }
    }
}

class TinyMap private constructor(
    private val classes: Map<String, String>,
    private val fields: Map<String, String>,
    private val methods: Map<String, String>,
) : NameMap {

    override fun cls(internal: String) = classes[internal] ?: internal
    override fun field(owner: String, name: String, desc: String) = fields["$owner#$name#$desc"] ?: name
    override fun method(owner: String, name: String, desc: String) = methods["$owner#$name#$desc"] ?: name

    companion object {
        fun parse(text: String): TinyMap {
            val classes = HashMap<String, String>()
            val fields = HashMap<String, String>()
            val methods = HashMap<String, String>()
            var owner: String? = null
            var first = true
            for (line in text.lineSequence()) {
                if (first) { first = false; continue }
                if (line.isEmpty()) continue
                val t = line.split('\t')
                if (line[0] == 'c') {

                    val named = t.getOrNull(3)?.ifEmpty { null } ?: t.getOrNull(2)?.ifEmpty { null } ?: t[1]
                    classes[t[1]] = named
                    owner = t[1]
                } else if (line[0] == '\t' && t.size >= 5 && t[1].isNotEmpty() && t[1][0] != '\t') {
                    val o = owner ?: continue

                    val kind = t[1]
                    val desc = t[2]
                    val obf = t[3]
                    val named = t.getOrNull(5)?.ifEmpty { null } ?: t.getOrNull(4)?.ifEmpty { null } ?: obf
                    if (kind == "m") methods["$o#$obf#$desc"] = named
                    else if (kind == "f") fields["$o#$obf#$desc"] = named
                }
            }
            return TinyMap(classes, fields, methods)
        }
    }
}
