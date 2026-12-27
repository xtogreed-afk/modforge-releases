package dev.modforge.editor

import dev.modforge.tr
import java.io.File

sealed class Fix(val label: String) {
    class AddImport(val rel: String, val fqn: String) : Fix(tr("Добавить import ${fqn.substringAfterLast('.')}", "Add import ${fqn.substringAfterLast('.')}"))
    class ReplaceImport(val rel: String, val old: String, val new: String) : Fix(tr("Импортировать $new", "Import $new"))
    class Semicolon(val rel: String, val line: Int, val column: Int, val source: String) : Fix(tr("Поставить «;»", "Insert \";\""))
    class Property(val key: String, val value: String) : Fix(tr("Записать $key=$value", "Set $key=$value"))
    class CiJava(val version: Int) : Fix(tr("Собирать на Java $version", "Build with Java $version"))
    class RenameFile(val rel: String, val to: String) : Fix(tr("Переименовать в ${to.substringAfterLast('/')}", "Rename to ${to.substringAfterLast('/')}"))
}

class Diagnosis(
    val title: String,
    val text: String,
    val rel: String? = null,
    val line: Int? = null,
    val fixes: List<Fix> = emptyList(),
    val retry: Boolean = false,
) {
    val key get() = "$title|$rel|$line|$text"
}

class FixResult(val message: String, val before: Map<String, String> = emptyMap(), val renamed: Pair<String, String>? = null) {
    val applied get() = before.isNotEmpty() || renamed != null
    val touched get() = before.keys + listOfNotNull(renamed?.first, renamed?.second)
}

object BuildDoctor {
    private const val PROPS = "gradle.properties"
    private const val WORKFLOW = ".github/workflows/build.yml"
    private const val LIMIT = 8

    private val ANSI = Regex("\u001B\\[[0-9;]*[A-Za-z]")
    private val JAVAC = Regex("""^\s*(\S+\.java):(\d+): error: (.+)$""")
    private val SYMBOL = Regex("""^\s*symbol:\s+(class|variable|method)\s+(\w+)""")
    private val NO_PACKAGE = Regex("""package ([\w.]+) does not exist""")
    private val WRONG_FILE = Regex("""(?:class|interface|enum|record) (\w+) is public, should be declared in a file named""")
    private val DEPENDENCY = Regex("""Could not (?:find|resolve) ([\w.\-]+):([\w.\-]+):([\w.+\-]+?)\.?(?=\s|$)""")
    private val JAVA_NEEDED = listOf(
        Regex("""(?:invalid source release|release version):? (\d+)(?: not supported)?"""),
        Regex("""requires at least JVM runtime version (\d+)"""),
        Regex("""requires Java (\d+)"""),
    )
    private val MEMORY = listOf("OutOfMemoryError", "Java heap space", "GC overhead limit")
    private val NETWORK = listOf(
        "Read timed out", "Connect timed out", "Connection reset", "status code 502", "status code 503",
        "status code 504", "Could not GET", "UnknownHostException", "Remote host terminated",
    )

    fun diagnose(log: List<String>, root: File, completer: Completer?, expected: Map<String, String> = emptyMap()): List<Diagnosis> {
        val lines = log.map { it.replace(ANSI, "") }
        val out = LinkedHashMap<String, Diagnosis>()
        fun add(d: Diagnosis) { if (out.size < LIMIT && d.key !in out) out[d.key] = d }

        for ((i, l) in lines.withIndex()) {
            val m = JAVAC.find(l) ?: continue
            val (path, num, message) = m.destructured
            val n = num.toIntOrNull() ?: continue
            val tail = lines.subList(i + 1, minOf(lines.size, i + 7)).takeWhile { !JAVAC.containsMatchIn(it) }
            add(javac(root, BuildErrorLinks.resolve(root, path), n, message.trim(), tail, completer))
        }

        val all = lines.joinToString("\n")
        if (MEMORY.any { it in all }) add(memory(root))
        JAVA_NEEDED.firstNotNullOfOrNull { it.find(all) }?.groupValues?.get(1)?.toIntOrNull()?.let { add(javaVersion(root, it)) }
        for (m in DEPENDENCY.findAll(all)) add(dependency(root, m.groupValues[1], m.groupValues[2], m.groupValues[3], expected))
        if (out.isEmpty() && NETWORK.any { it in all }) add(
            Diagnosis(tr("Не скачались файлы", "Files failed to download"), tr("Сервер с библиотеками не ответил. Обычно помогает повторная сборка через несколько минут.", "The library server didn't respond. Rebuilding in a few minutes usually helps."), retry = true),
        )
        if (out.isEmpty() && "Could not compile build file" in all) add(
            Diagnosis(tr("Ошибка в build.gradle", "Error in build.gradle"), tr("Gradle не смог прочитать настройки сборки. Проверьте последние правки в build.gradle и settings.gradle.", "Gradle couldn't read the build settings. Check your recent changes to build.gradle and settings.gradle.")),
        )
        if (out.isEmpty() && "No files were found with the provided path" in all) add(
            Diagnosis(tr("Сборка не создала jar", "The build produced no jar"), tr("В build/libs ничего не появилось. Проверьте, что build.gradle не менял имя или папку результата.", "Nothing appeared in build/libs. Check that build.gradle didn't change the output name or folder.")),
        )
        return out.values.toList()
    }

    private fun javac(root: File, rel: String?, line: Int, message: String, tail: List<String>, completer: Completer?): Diagnosis {
        fun d(title: String, text: String, fixes: List<Fix> = emptyList()) =
            Diagnosis(title, text, rel, line, if (rel == null) emptyList() else fixes)

        if (message == "cannot find symbol") {
            val s = tail.firstNotNullOfOrNull { SYMBOL.find(it) }
            val kind = s?.groupValues?.get(1)
            val name = s?.groupValues?.get(2) ?: return d(tr("Неизвестное имя", "Unknown name"), tr("Java не знает одно из имён в этой строке. Проверьте, нет ли опечатки.", "Java doesn't recognize one of the names on this line. Check for typos."))
            val source = rel?.let { read(root, it) }
            val looksLikeClass = kind == "class" || (kind == "variable" && name.first().isUpperCase() && name.any { it.isLowerCase() })
            val missing = if (looksLikeClass && source != null) completer?.missingImports(source) else null
            val found = missing?.let { m -> m.unique.filter { it.simple == name } + m.ambiguous[name].orEmpty() }.orEmpty()
            if (found.isNotEmpty()) return d(
                tr("Не подключён класс $name", "Class $name is not imported"),
                if (found.size == 1) tr("Класс существует, но в файле нет строки import для него.", "The class exists, but the file has no import line for it.")
                else tr("В файле нет import, а классов с таким именем несколько. Выберите нужный.", "The file has no import, and several classes have this name. Choose the right one."),
                found.take(3).map { Fix.AddImport(rel!!, it.name) },
            )
            val what = when (kind) { "class" -> tr("класс", "class"); "method" -> tr("метод", "method"); else -> tr("переменную", "variable") }
            return d(tr("Не найдено: $name", "Not found: $name"), tr("Java не нашла $what «$name». Возможна опечатка, или в этой версии игры имя другое.", "Java couldn't find $what \"$name\". It may be a typo, or the name is different in this game version."))
        }
        NO_PACKAGE.find(message)?.let { p ->
            val pkg = p.groupValues[1]
            val old = tail.firstOrNull()?.let { Regex("""^\s*import\s+(?!static)([\w.]+)\s*;""").find(it) }?.groupValues?.get(1)
            val source = rel?.let { read(root, it) }
            var fixes = emptyList<Fix>()
            if (rel != null && old != null && source != null && completer != null) {
                val simple = old.substringAfterLast('.')
                val without = source.replace(Regex("""(?m)^\s*import\s+${Regex.escape(old)}\s*;[ \t]*\r?\n"""), "")
                val m = completer.missingImports(without)
                fixes = (m.unique.filter { it.simple == simple } + m.ambiguous[simple].orEmpty())
                    .filter { it.name != old }.take(3).map { Fix.ReplaceImport(rel, old, it.name) }
            }
            return d(tr("Нет пакета $pkg", "No package $pkg"), tr("Такого пакета нет в этой версии игры или не подключена библиотека.", "This game version has no such package, or a library isn't connected."), fixes)
        }
        if (message == "';' expected") {
            val source = tail.getOrNull(0)
            val caret = tail.getOrNull(1)?.takeIf { it.trim() == "^" }?.indexOf('^')
            val fixes = if (rel != null && source != null && caret != null) listOf(Fix.Semicolon(rel, line, caret, source)) else emptyList()
            return d(tr("Пропущена «;»", "Missing \";\""), tr("В конце команды в Java ставится точка с запятой.", "In Java, a statement ends with a semicolon."), fixes)
        }
        WRONG_FILE.find(message)?.let { w ->
            val name = w.groupValues[1]
            val fixes = if (rel == null) emptyList() else listOf(Fix.RenameFile(rel, rel.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" } + "$name.java"))
            return d(tr("Имя файла не совпадает с классом", "File name doesn't match the class"), tr("Публичный класс $name должен лежать в файле $name.java.", "Public class $name must be in a file named $name.java."), fixes)
        }
        return when {
            message.startsWith("incompatible types") -> d(tr("Не тот тип значения", "Wrong value type"), tr("Значение одного типа кладётся туда, где нужен другой. Подробности: $message", "A value of one type is used where another is required. Details: $message"))
            "cannot be applied" in message || message.startsWith("no suitable") -> d(tr("Не те аргументы", "Wrong arguments"), tr("Метод или конструктор вызван с неверным числом или типом аргументов.", "A method or constructor is called with the wrong number or types of arguments."))
            "does not override or implement" in message -> d(tr("Метод ничего не переопределяет", "Method doesn't override anything"), tr("Над методом стоит @Override, но в родительском классе такого метода нет: проверьте имя и параметры. Если убрать только @Override, игра этот метод не вызовет.", "The method has @Override, but the parent class has no such method: check the name and parameters. If you just remove @Override, the game won't call this method."))
            "is already defined" in message -> d(tr("Имя занято", "Name already taken"), tr("Здесь дважды объявлено одно и то же имя. Переименуйте или удалите повтор.", "The same name is declared twice here. Rename or remove the duplicate."))
            message.startsWith("missing return") -> d(tr("Нет return", "Missing return"), tr("Метод должен вернуть значение при любом исходе.", "The method must return a value in every case."))
            "reached end of file" in message -> d(tr("Не хватает «}»", "Missing \"}\""), tr("Файл закончился раньше, чем закрылись все блоки.", "The file ended before all blocks were closed."))
            "unclosed string" in message -> d(tr("Не закрыта строка", "Unclosed string"), tr("Где-то открыли кавычку и не закрыли.", "A quote was opened somewhere and never closed."))
            "might not have been initialized" in message -> d(tr("Переменная без значения", "Variable has no value"), tr("Переменную читают до того, как ей что-то присвоили.", "A variable is read before anything is assigned to it."))
            "non-static" in message -> d(tr("Нужен объект", "Object required"), tr("Обычный метод или поле вызывается через имя класса. Нужен конкретный объект.", "An instance method or field is accessed through the class name. A specific object is needed."))
            "is abstract" in message -> d(tr("Не все методы написаны", "Not all methods implemented"), tr("Класс должен реализовать все обязательные методы родителя. Подробности: $message", "The class must implement all required methods of its parent. Details: $message"))
            else -> d(tr("Ошибка Java", "Java error"), message)
        }
    }

    private fun memory(root: File): Diagnosis {
        val now = property(read(root, PROPS), "org.gradle.jvmargs")
        val x = now?.let { Regex("""-Xmx(\d+)[gG]""").find(it) }
        val gb = x?.groupValues?.get(1)?.toIntOrNull()
        val next = when { gb == null -> 3; gb < 3 -> 3; gb < 4 -> 4; else -> null }
        val value = next?.let { if (x != null) now!!.replace(x.value, "-Xmx${it}G") else listOfNotNull(now, "-Xmx${it}G").joinToString(" ") }
        return Diagnosis(
            tr("Сборке не хватило памяти", "The build ran out of memory"), tr("Gradle упёрся в свой лимит памяти.", "Gradle hit its memory limit."), PROPS,
            fixes = listOfNotNull(value?.let { Fix.Property("org.gradle.jvmargs", it) }),
        )
    }

    private fun javaVersion(root: File, version: Int): Diagnosis {
        val has = read(root, WORKFLOW)?.let { JAVA_LINE.find(it) }?.groupValues?.get(2)?.toIntOrNull()
        val fixes = if (has != null && has < version) listOf(Fix.CiJava(version)) else emptyList()
        return Diagnosis(tr("Нужна Java $version", "Java $version required"), tr("Проекту или одной из библиотек нужна Java $version.", "The project or one of its libraries requires Java $version."), WORKFLOW, fixes = fixes)
    }

    private fun dependency(root: File, group: String, artifact: String, version: String, expected: Map<String, String>): Diagnosis {
        val key = when {
            group.startsWith("net.fabricmc.fabric-api") -> "fabric_version"
            artifact == "fabric-loader" -> "loader_version"
            artifact == "yarn" -> "yarn_mappings"
            else -> null
        }
        val good = key?.let { expected[it] }?.takeIf { it.isNotBlank() }
        val fix = if (key != null && good != null && good != version && property(read(root, PROPS), key) == version) Fix.Property(key, good) else null
        return Diagnosis(
            tr("Не нашлась библиотека $artifact", "Library $artifact not found"),
            tr("Версии $version нет на серверах, или они не ответили.", "Version $version isn't on the servers, or they didn't respond.") + if (fix != null) tr(" Для вашей версии игры известна $good.", " $good is known to work with your game version.") else "",
            fixes = listOfNotNull(fix), retry = fix == null,
        )
    }

    private val JAVA_LINE = Regex("""(java-version:\s*["']?)(\d+)""")

    private fun read(root: File, rel: String): String? =
        File(root, rel).takeIf { it.isFile && it.length() <= 1_500_000 }?.let { runCatching { it.readText(Charsets.UTF_8) }.getOrNull() }

    private fun propertyLine(key: String) = Regex("""(?m)^([ \t]*${Regex.escape(key)}[ \t]*=[ \t]*)([^\r\n]*)""")

    private fun property(text: String?, key: String): String? =
        text?.let { propertyLine(key).find(it) }?.groupValues?.get(2)?.trim()

    fun apply(root: File, fix: Fix, completer: Completer?): FixResult = try {
        when (fix) {
            is Fix.AddImport -> edit(root, fix.rel) { t -> completer?.addImports(t, listOf(fix.fqn)) }
            is Fix.ReplaceImport -> edit(root, fix.rel) { t ->
                val line = Regex("""(?m)^([ \t]*import\s+)${Regex.escape(fix.old)}(\s*;)""")
                if (line.containsMatchIn(t)) line.replace(t) { it.groupValues[1] + fix.new + it.groupValues[2] } else null
            }
            is Fix.Semicolon -> edit(root, fix.rel) { t ->
                val rows = t.split("\n").toMutableList()
                val i = fix.line - 1
                val row = rows.getOrNull(i)
                if (row == null || row.trimEnd() != fix.source.trimEnd() || fix.column !in 0..row.length ||
                    row.getOrNull(fix.column - 1) == ';'
                ) null
                else { rows[i] = row.substring(0, fix.column) + ";" + row.substring(fix.column); rows.joinToString("\n") }
            }
            is Fix.Property -> edit(root, PROPS) { t ->
                val line = propertyLine(fix.key)
                if (line.containsMatchIn(t)) line.replace(t) { it.groupValues[1] + fix.value }
                else t.trimEnd('\n') + "\n${fix.key}=${fix.value}\n"
            }
            is Fix.CiJava -> edit(root, WORKFLOW) { t -> JAVA_LINE.replace(t) { it.groupValues[1] + fix.version } }
            is Fix.RenameFile -> {
                val from = File(root, fix.rel)
                val to = File(root, fix.to)
                if (!from.isFile || to.exists() || !from.renameTo(to)) FixResult(tr("Переименовать не удалось: проверьте, нет ли уже такого файла", "Couldn't rename: check whether such a file already exists"))
                else FixResult(tr("Файл переименован", "File renamed"), renamed = fix.rel to fix.to)
            }
        }
    } catch (e: Exception) {
        FixResult(tr("Не удалось исправить: ${e.message ?: e.javaClass.simpleName}", "Couldn't fix: ${e.message ?: e.javaClass.simpleName}"))
    }

    private fun edit(root: File, rel: String, change: (String) -> String?): FixResult {
        val raw = read(root, rel) ?: return FixResult(tr("Файл $rel не найден", "File $rel not found"))
        val crlf = "\r\n" in raw
        val text = raw.replace("\r\n", "\n")
        val new = change(text)
        if (new == null || new == text) return FixResult(tr("Файл уже изменён, правка не нужна или не подходит", "The file has already changed; the fix isn't needed or doesn't apply"))
        File(root, rel).writeTextSafe(if (crlf) new.replace("\n", "\r\n") else new)
        return FixResult(tr("Исправлено в ${rel.substringAfterLast('/')}", "Fixed in ${rel.substringAfterLast('/')}"), before = mapOf(rel to raw))
    }

    fun undo(root: File, done: FixResult): Boolean = runCatching {
        done.before.forEach { (rel, text) -> File(root, rel).writeTextSafe(text) }
        done.renamed?.let { (from, to) -> check(!File(root, from).exists() && File(root, to).renameTo(File(root, from))) }
    }.isSuccess
}
