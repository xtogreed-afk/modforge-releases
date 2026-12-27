package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class MixinKind(val label: String, val hint: String, val needsMethod: Boolean, val isInterface: Boolean = false) {
    INJECT_HEAD(tr("Начало метода", "Method start"), tr("Ваш код выполнится в самом начале выбранного метода (@Inject, HEAD)", "Your code runs at the very start of the chosen method (@Inject, HEAD)"), true),
    INJECT_RETURN(tr("Конец метода", "Method end"), tr("Ваш код выполнится перед каждым выходом из метода (@Inject, RETURN)", "Your code runs before every return from the method (@Inject, RETURN)"), true),
    CANCEL(tr("Отмена метода", "Cancel method"), tr("Метод можно прервать: для void вызывается ci.cancel(), иначе cir.setReturnValue(...)", "The method can be interrupted: ci.cancel() for void, otherwise cir.setReturnValue(...)"), true),
    MODIFY_RESULT(tr("Подмена результата", "Replace result"), tr("Меняет значение, которое метод возвращает (метод не должен быть void)", "Changes the value the method returns (the method must not be void)"), true),
    MODIFY_ARG(tr("Подмена аргумента", "Replace argument"), tr("Меняет один из аргументов метода до того, как он начнёт работу (@ModifyVariable)", "Changes one of the method's arguments before it starts (@ModifyVariable)"), true),
    ACCESSOR(tr("Доступ к полю", "Field access"), tr("Интерфейс с @Accessor: читать и записывать приватное поле класса", "@Accessor interface: read and write a private class field"), false, true),
    INVOKER(tr("Вызов метода", "Method call"), tr("Интерфейс с @Invoker: вызывать приватный метод класса", "@Invoker interface: call a private class method"), true, true),
}

data class MixinParam(val type: String, val name: String)

data class MixinDraft(
    val kind: MixinKind,
    val target: String,
    val className: String,
    val client: Boolean = false,
    val method: String = "",
    val params: List<MixinParam> = emptyList(),
    val returns: String = "void",
    val isStatic: Boolean = false,
    val argIndex: Int = 0,
    val descriptor: String? = null,
    val field: String = "",
    val fieldType: String = "int",
    val fieldFinal: Boolean = false,
    val withSetter: Boolean = true,
)

data class MixinPlan(
    val javaPath: String,
    val javaSource: String,
    val configPath: String,
    val configText: String,
    val configExisted: Boolean,
    val configEntry: String,
    val metaPath: String?,
    val metaText: String?,
    val notes: List<String>,
)

object MixinWriter {
    private val CLASS_NAME = Regex("^[A-Z][A-Za-z0-9_]{0,63}$")
    private val FQN = Regex("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+$")
    private val IDENT = Regex("^[A-Za-z_][A-Za-z0-9_]*$")
    private val METHOD = Regex("^(<init>|<clinit>|[A-Za-z_$][A-Za-z0-9_$]*)$")
    private val TYPE = Regex("^[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*(\\[\\])*$")
    private val DESCRIPTOR = Regex("^\\([^()\\s]*\\)\\S+$")

    private val PRIMITIVES = setOf("int", "boolean", "byte", "short", "long", "float", "double", "char")
    private val BOX = mapOf(
        "int" to "Integer", "boolean" to "Boolean", "byte" to "Byte", "short" to "Short",
        "long" to "Long", "float" to "Float", "double" to "Double", "char" to "Character",
    )
    private val JAVA_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const", "continue",
        "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
        "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private",
        "protected", "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this",
        "throw", "throws", "transient", "try", "void", "volatile", "while", "true", "false", "null",
    )

    fun supports(loaderId: String) = loaderId in setOf("fabric", "quilt", "neoforge")

    fun unsupportedReason(loaderId: String): String? = when (loaderId) {
        "forge" -> tr("Для Forge Mixin требует плагин MixinGradle в build.gradle — пока не поддержано", "Forge Mixin needs the MixinGradle plugin in build.gradle — not supported yet")
        else -> if (supports(loaderId)) null else tr("Этот загрузчик пока не поддержан", "This loader is not supported yet")
    }

    fun configPath(modId: String) = "src/main/resources/$modId.mixins.json"

    fun javaPath(basePackage: String, client: Boolean, className: String): String =
        "src/main/java/${packageOf(basePackage, client).replace('.', '/')}/$className.java"

    fun packageOf(basePackage: String, client: Boolean) = if (client) "$basePackage.mixin.client" else "$basePackage.mixin"

    fun defaultClassName(kind: MixinKind, target: String): String {
        val simple = target.substringAfterLast('.').replace(Regex("[^A-Za-z0-9_]"), "")
        val base = if (simple.isEmpty()) "Target" else simple.replaceFirstChar { it.uppercase() }
        return base + when (kind) {
            MixinKind.ACCESSOR -> "Accessor"
            MixinKind.INVOKER -> "Invoker"
            else -> "Mixin"
        }
    }

    fun cleanType(raw: String): String {
        val sb = StringBuilder()
        var depth = 0
        for (c in raw) {
            when {
                c == '<' -> depth++
                c == '>' -> if (depth > 0) depth--
                depth == 0 -> sb.append(c)
            }
        }
        return sb.toString().replace("...", "[]").replace(Regex("\\s+"), " ").trim().removePrefix("final ").trim()
    }

    fun parseParams(text: String): List<MixinParam> {
        if (text.isBlank()) return emptyList()
        val parts = ArrayList<String>()
        var depth = 0
        val cur = StringBuilder()
        for (c in text) {
            when {
                c == '<' -> { depth++; cur.append(c) }
                c == '>' -> { if (depth > 0) depth--; cur.append(c) }
                c == ',' && depth == 0 -> { parts += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
        }
        parts += cur.toString()
        return parts.mapIndexed { i, p -> parseParam(p, i) }
    }

    fun parseParam(raw: String, index: Int): MixinParam {
        val t = cleanType(raw)
        val cut = t.lastIndexOf(' ')
        if (cut < 0) return MixinParam(t, "arg$index")
        return MixinParam(t.substring(0, cut).trim(), t.substring(cut + 1).trim())
    }

    fun typeToText(p: MixinParam) = "${p.type} ${p.name}"

    fun descriptor(params: List<MixinParam>, returns: String, binary: (String) -> String = { it.replace('.', '/') }): String {
        fun one(raw: String): String {
            var t = cleanType(raw)
            var dims = 0
            while (t.endsWith("[]")) { dims++; t = t.removeSuffix("[]").trim() }
            val base = when (t) {
                "int" -> "I"; "boolean" -> "Z"; "byte" -> "B"; "short" -> "S"; "long" -> "J"
                "float" -> "F"; "double" -> "D"; "char" -> "C"; "void" -> "V"
                else -> "L${binary(t)};"
            }
            return "[".repeat(dims) + base
        }
        return params.joinToString("", "(", ")") { one(it.type) } + one(returns)
    }

    fun checkClassName(n: String): String? =
        if (CLASS_NAME.matches(n)) null else tr("Имя класса: латиница и цифры, с заглавной буквы", "Class name: Latin letters and digits, starting with a capital")

    fun checkTarget(t: String): String? =
        if (FQN.matches(t)) null else tr("Целевой класс — полное имя, например net.minecraft.entity.player.PlayerEntity", "Target class is a full name, e.g. net.minecraft.entity.player.PlayerEntity")

    fun validate(d: MixinDraft): String? {
        checkTarget(d.target)?.let { return it }
        checkClassName(d.className)?.let { return it }
        if (d.className == d.target.substringAfterLast('.')) return tr("Имя класса не может совпадать с именем целевого класса", "Class name can't match the target class name")
        if (d.kind == MixinKind.ACCESSOR) {
            if (!IDENT.matches(d.field) || d.field in JAVA_KEYWORDS) return tr("Поле: имя из латиницы, цифр и _", "Field: name of Latin letters, digits and _")
            if (!TYPE.matches(cleanType(d.fieldType))) return tr("Тип поля: например int или net.minecraft.util.math.BlockPos", "Field type: e.g. int or net.minecraft.util.math.BlockPos")
            return null
        }
        if (!METHOD.matches(d.method)) return tr("Метод: имя без пробелов (для конструктора <init>)", "Method: name without spaces (<init> for a constructor)")
        if (d.kind == MixinKind.INVOKER && d.method.startsWith("<")) return tr("Вызов конструктора и <clinit> через @Invoker здесь не поддержан", "Calling a constructor or <clinit> via @Invoker is not supported here")
        if (d.descriptor != null && !DESCRIPTOR.matches(d.descriptor)) return tr("Дескриптор должен выглядеть как (I)V", "Descriptor must look like (I)V")
        val seen = HashSet<String>()
        for (p in d.params) {
            if (!TYPE.matches(cleanType(p.type))) return tr("Тип параметра «${p.type}» не разобрать", "Can't parse parameter type “${p.type}”")
            if (!IDENT.matches(p.name) || p.name in JAVA_KEYWORDS) return tr("Имя параметра «${p.name}» не подходит", "Invalid parameter name “${p.name}”")
            if (p.name == "ci" || p.name == "cir") return tr("Имя параметра «${p.name}» занято под CallbackInfo", "Parameter name “${p.name}” is reserved for CallbackInfo")
            if (!seen.add(p.name)) return tr("Параметр «${p.name}» повторяется", "Parameter “${p.name}” is duplicated")
        }
        val ret = cleanType(d.returns)
        if (!TYPE.matches(ret) && ret != "void") return tr("Тип результата «${d.returns}» не разобрать", "Can't parse return type “${d.returns}”")
        if (d.kind == MixinKind.MODIFY_RESULT && ret == "void") return tr("У метода void нет результата — выберите «Конец метода» или «Отмена»", "A void method has no result — choose “Method end” or “Cancel”")
        if (d.kind == MixinKind.MODIFY_ARG && d.argIndex !in d.params.indices) return tr("Выберите аргумент: у метода их ${d.params.size}", "Choose an argument: the method has ${d.params.size}")
        return null
    }

    private class Imports(reserved: String) {
        private val map = LinkedHashMap<String, String>()
        private val taken = HashSet<String>().also { it += reserved }

        fun ref(raw: String): String {
            var t = cleanType(raw)
            var dims = ""
            while (t.endsWith("[]")) { dims += "[]"; t = t.removeSuffix("[]").trim() }
            if (!t.contains('.')) return t + dims
            val simple = t.substringAfterLast('.')
            if (t.startsWith("java.lang.") && t.count { it == '.' } == 2) return simple + dims
            val have = map[simple]
            return when {
                have == t -> simple + dims
                have == null && simple !in taken -> { map[simple] = t; simple + dims }
                else -> t + dims
            }
        }

        fun lines(): List<String> = map.values.sorted().map { "import $it;" }
    }

    private fun cap(s: String) = if (s.isEmpty()) s else s[0].uppercase() + s.substring(1)

    private fun lowerFirst(s: String) = if (s.isEmpty()) s else s[0].lowercase() + s.substring(1)

    private fun methodWord(method: String) = when (method) {
        "<init>" -> "Init"
        "<clinit>" -> "ClassInit"
        else -> cap(method.replace(Regex("[^A-Za-z0-9_]"), ""))
    }

    private fun boxed(t: String): String = BOX[cleanType(t)] ?: cleanType(t)

    private fun defaultValue(t: String): String = when (cleanType(t)) {
        "boolean" -> "false"
        "int" -> "0"
        "short", "byte" -> "(${cleanType(t)}) 0"
        "long" -> "0L"
        "float" -> "0.0F"
        "double" -> "0.0D"
        "char" -> "'\\0'"
        else -> "null"
    }

    fun buildJava(modId: String, basePackage: String, d: MixinDraft): String {
        val err = validate(d)
        require(err == null) { err ?: "" }
        val imp = Imports(d.className)
        val target = imp.ref(d.target)
        val pkg = packageOf(basePackage, d.client)
        val p = "$modId$"
        val body = StringBuilder()

        fun params(extra: String? = null): String {
            val list = d.params.map { "${imp.ref(it.type)} ${it.name}" } + listOfNotNull(extra)
            return list.joinToString(", ")
        }

        val ret = cleanType(d.returns)
        val returnsValue = ret != "void"
        val stat = if (d.isStatic) "static " else ""
        val methodRef = d.method + (d.descriptor ?: "")
        val word = methodWord(d.method)

        fun callback(): String {
            return if (returnsValue) {
                "${imp.ref("org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable")}<${imp.ref(boxed(ret))}> cir"
            } else {
                "${imp.ref("org.spongepowered.asm.mixin.injection.callback.CallbackInfo")} ci"
            }
        }

        val header: String
        when (d.kind) {
            MixinKind.INJECT_HEAD, MixinKind.INJECT_RETURN, MixinKind.CANCEL, MixinKind.MODIFY_RESULT -> {
                val inject = imp.ref("org.spongepowered.asm.mixin.injection.Inject")
                val at = imp.ref("org.spongepowered.asm.mixin.injection.At")
                val point = if (d.kind == MixinKind.INJECT_HEAD || d.kind == MixinKind.CANCEL) "HEAD" else "RETURN"
                val cancellable = d.kind == MixinKind.CANCEL || d.kind == MixinKind.MODIFY_RESULT
                val suffix = when (d.kind) {
                    MixinKind.INJECT_HEAD -> "Head"
                    MixinKind.INJECT_RETURN -> "Return"
                    MixinKind.CANCEL -> "Cancel"
                    else -> "Result"
                }
                body.append("    @$inject(method = \"$methodRef\", at = @$at(\"$point\")")
                if (cancellable) body.append(", cancellable = true")
                body.append(")\n")
                body.append("    private ${stat}void $p${lowerFirst(word)}$suffix(${params(callback())}) {\n")
                when (d.kind) {
                    MixinKind.CANCEL -> body.append(
                        if (returnsValue) "        cir.setReturnValue(${defaultValue(ret)});\n" else "        ci.cancel();\n",
                    )
                    MixinKind.MODIFY_RESULT -> body.append("        cir.setReturnValue(cir.getReturnValue());\n")
                    else -> {}
                }
                body.append("    }\n")
                header = "public abstract class ${d.className}"
            }
            MixinKind.MODIFY_ARG -> {
                val mv = imp.ref("org.spongepowered.asm.mixin.injection.ModifyVariable")
                val at = imp.ref("org.spongepowered.asm.mixin.injection.At")
                val arg = d.params[d.argIndex]
                val argType = cleanType(arg.type)
                val ordinal = d.params.take(d.argIndex).count { cleanType(it.type) == argType }
                body.append("    @$mv(method = \"$methodRef\", at = @$at(\"HEAD\"), argsOnly = true, ordinal = $ordinal)\n")
                body.append("    private ${stat}${imp.ref(argType)} $p${lowerFirst(word)}${cap(arg.name)}Arg(${imp.ref(argType)} ${arg.name}) {\n")
                body.append("        return ${arg.name};\n")
                body.append("    }\n")
                header = "public abstract class ${d.className}"
            }
            MixinKind.ACCESSOR -> {
                val acc = imp.ref("org.spongepowered.asm.mixin.gen.Accessor")
                val type = imp.ref(d.fieldType)
                val f = cap(d.field)
                fun getter() {
                    body.append("    @$acc(\"${d.field}\")\n")
                    if (d.isStatic) body.append("    static $type $p" + "get$f() {\n        throw new AssertionError();\n    }\n")
                    else body.append("    $type $p" + "get$f();\n")
                }
                fun setter() {
                    body.append("    @$acc(\"${d.field}\")\n")
                    if (d.fieldFinal) body.append("    @${imp.ref("org.spongepowered.asm.mixin.Mutable")}\n")
                    if (d.isStatic) body.append("    static void $p" + "set$f($type value) {\n        throw new AssertionError();\n    }\n")
                    else body.append("    void $p" + "set$f($type value);\n")
                }
                getter()
                if (d.withSetter) { body.append('\n'); setter() }
                header = "public interface ${d.className}"
            }
            MixinKind.INVOKER -> {
                val inv = imp.ref("org.spongepowered.asm.mixin.gen.Invoker")
                val rt = if (returnsValue) imp.ref(ret) else "void"
                body.append("    @$inv(\"$methodRef\")\n")
                if (d.isStatic) {
                    body.append("    static $rt $p" + "call$word(${params()}) {\n        throw new AssertionError();\n    }\n")
                } else {
                    body.append("    $rt $p" + "call$word(${params()});\n")
                }
                header = "public interface ${d.className}"
            }
        }

        val mixin = imp.ref("org.spongepowered.asm.mixin.Mixin")
        val out = StringBuilder()
        out.append("package $pkg;\n\n")
        imp.lines().forEach { out.append(it).append('\n') }
        out.append("\n@$mixin($target.class)\n$header {\n")
        out.append(body)
        out.append("}\n")
        return out.toString()
    }

    fun entryName(basePackage: String, client: Boolean, className: String, configPackage: String): String {
        val full = packageOf(basePackage, client)
        return when {
            full == configPackage -> className
            full.startsWith("$configPackage.") -> full.removePrefix("$configPackage.") + "." + className
            else -> throw IllegalArgumentException(
                tr("В конфиге package «$configPackage», а класс создаётся в «$full». Поправьте package в конфиге или создайте миксин вручную", "The config's package is “$configPackage”, but the class is created in “$full”. Fix package in the config or create the mixin manually"),
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseObject(text: String, what: String): LinkedHashMap<String, Any?> {
        val parsed = try {
            JsonParse.parse(text.removePrefix("\uFEFF"))
        } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException(tr("$what не разобрать: ${e.message}", "Can't parse $what: ${e.message}"))
        }
        val m = parsed as? Map<String, Any?> ?: throw IllegalArgumentException(tr("$what: ожидался JSON-объект", "$what: expected a JSON object"))
        return LinkedHashMap(m)
    }

    private fun freshConfig(basePackage: String, javaVersion: Int): LinkedHashMap<String, Any?> = linkedMapOf(
        "required" to true,
        "minVersion" to "0.8",
        "package" to "$basePackage.mixin",
        "compatibilityLevel" to "JAVA_$javaVersion",
        "mixins" to emptyList<Any?>(),
        "client" to emptyList<Any?>(),
        "injectors" to linkedMapOf("defaultRequire" to 1),
    )

    fun addToConfig(existing: String?, basePackage: String, javaVersion: Int, d: MixinDraft): Pair<String, String> {
        val obj = if (existing == null || existing.isBlank()) freshConfig(basePackage, javaVersion)
        else parseObject(existing, tr("Конфиг миксинов", "Mixin config"))
        val configPackage = obj["package"] as? String ?: throw IllegalArgumentException(tr("В конфиге миксинов нет поля package", "The mixin config has no package field"))
        val entry = entryName(basePackage, d.client, d.className, configPackage)
        val key = if (d.client) "client" else "mixins"
        val old = when (val v = obj[key]) {
            null -> emptyList<Any?>()
            is List<*> -> v
            else -> throw IllegalArgumentException(tr("В конфиге миксинов «$key» — не список", "“$key” in the mixin config is not a list"))
        }
        if (entry !in old.filterIsInstance<String>()) obj[key] = old + entry
        if ("mixins" !in obj) obj["mixins"] = emptyList<Any?>()
        return Json.pretty(TagWriter.normalizeNumbers(obj)) + "\n" to entry
    }

    private fun fabricMeta(modId: String, existing: String): String? {
        val file = "$modId.mixins.json"
        val obj = parseObject(existing, "fabric.mod.json")
        val list = when (val v = obj["mixins"]) {
            null -> emptyList<Any?>()
            is List<*> -> v
            is String -> listOf(v)
            else -> return null
        }
        val has = list.any { it == file || (it is Map<*, *> && it["config"] == file) }
        if (has) return null
        obj["mixins"] = list + file
        return Json.pretty(TagWriter.normalizeNumbers(obj)) + "\n"
    }

    private fun quiltMeta(modId: String, existing: String): String? {
        val file = "$modId.mixins.json"
        val obj = parseObject(existing, "quilt.mod.json")
        when (val v = obj["mixin"]) {
            null -> obj["mixin"] = file
            is String -> { if (v == file) return null; obj["mixin"] = listOf(v, file) }
            is List<*> -> { if (file in v) return null; obj["mixin"] = v + file }
            else -> throw IllegalArgumentException(tr("В quilt.mod.json поле mixin должно быть строкой или списком", "The mixin field in quilt.mod.json must be a string or a list"))
        }
        return Json.pretty(TagWriter.normalizeNumbers(obj)) + "\n"
    }

    private fun neoForgeMeta(modId: String, existing: String): String? {
        val file = "$modId.mixins.json"
        val has = Regex("""(?m)^\s*\[\[mixins\]\]\s*(?:#.*)?\r?\n(?:[^\[]*?\r?\n)*?\s*config\s*=\s*["']${Regex.escape(file)}["']""").containsMatchIn(existing)
        if (has) return null
        val sep = if (existing.endsWith("\n")) "\n" else "\n\n"
        return existing + sep + "[[mixins]]\nconfig=\"$file\"\n"
    }

    fun build(
        modId: String,
        basePackage: String,
        loaderId: String,
        mcVersion: String,
        mappingId: String?,
        d: MixinDraft,
        existingConfig: String?,
        existingMeta: String?,
    ): MixinPlan {
        unsupportedReason(loaderId)?.let { throw IllegalArgumentException(it) }
        validate(d)?.let { throw IllegalArgumentException(it) }
        val java = buildJava(modId, basePackage, d)
        val (config, entry) = addToConfig(existingConfig, basePackage, Mc.java(mcVersion), d)

        val metaPath = MetaWriter.path(loaderId)
        val metaText: String? = when (loaderId) {
            "fabric" -> existingMeta?.let { fabricMeta(modId, it) }
            "quilt" -> quiltMeta(modId, existingMeta ?: throw IllegalArgumentException(tr("Не найден quilt.mod.json", "quilt.mod.json not found")))
            "neoforge" -> neoForgeMeta(modId, existingMeta ?: throw IllegalArgumentException(tr("Не найден neoforge.mods.toml", "neoforge.mods.toml not found")))
            else -> null
        }

        val notes = ArrayList<String>()
        if (loaderId == "fabric" || loaderId == "quilt") {
            val names = if (mappingId == "mojmap") "Mojang" else "Yarn"
            notes += tr("Имена в аннотациях — $names, как в вашем проекте; refmap Loom создаст при сборке сам.", "Annotation names are $names, as in your project; Loom generates the refmap during the build.")
        }
        if (loaderId == "neoforge") {
            notes += tr("NeoForge: подключение через [[mixins]] в neoforge.mods.toml. Сборка с миксинами для NeoForge этим приложением не проверялась.", "NeoForge: connected via [[mixins]] in neoforge.mods.toml. This app hasn't tested NeoForge builds with mixins.")
        }
        if (d.client) notes += tr("Клиентский миксин грузится только на клиенте: не ссылайтесь на него из общего кода.", "A client mixin loads only on the client: don't reference it from common code.")
        if (d.descriptor != null) notes += tr("У метода есть перегрузки, поэтому в method добавлен дескриптор ${d.descriptor}.", "The method is overloaded, so descriptor ${d.descriptor} was added to method.")
        if (d.kind == MixinKind.ACCESSOR || d.kind == MixinKind.INVOKER) {
            notes += tr("Использование: ((${d.className}) (Object) объект).${modId}\$${if (d.kind == MixinKind.INVOKER) "call" else "get"}…(); приведение через Object обязательно.", "Usage: ((${d.className}) (Object) object).${modId}\$${if (d.kind == MixinKind.INVOKER) "call" else "get"}…(); the Object cast is required.")
        }
        if (d.kind == MixinKind.INJECT_HEAD || d.kind == MixinKind.INJECT_RETURN || d.kind == MixinKind.CANCEL || d.kind == MixinKind.MODIFY_RESULT) {
            if (d.params.isEmpty() && !d.isStatic && d.descriptor == null) {
                notes += tr("Если у метода есть параметры, впишите их — обработчик должен повторять их по порядку перед CallbackInfo.", "If the method has parameters, add them — the handler must repeat them in order before CallbackInfo.")
            }
        }

        return MixinPlan(
            javaPath = javaPath(basePackage, d.client, d.className),
            javaSource = java,
            configPath = configPath(modId),
            configText = config,
            configExisted = existingConfig != null,
            configEntry = entry,
            metaPath = if (metaText != null) metaPath else null,
            metaText = metaText,
            notes = notes,
        )
    }
}
