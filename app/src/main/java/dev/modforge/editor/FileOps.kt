package dev.modforge.editor

import dev.modforge.tr
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files

class FileOpException(message: String) : Exception(message)

enum class Conflict {
    FAIL,

    KEEP_BOTH,
}

class Moved(val from: String, val to: String) {
    fun remap(path: String): String? = when {
        path == from -> to
        path.startsWith("$from/") -> to + path.substring(from.length)
        else -> null
    }
}

object FileOps {
    private val PROTECTED = setOf(".git", ".gradle", "build", ".idea", ".modforge.json")
    private val BAD_CHARS = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private const val MAX_NAME = 120

    fun checkName(name: String): String? = when {
        name.isBlank() -> tr("Введите имя", "Enter a name")
        name != name.trim() -> tr("Имя не должно начинаться или заканчиваться пробелом", "Name can't start or end with a space")
        name == "." || name == ".." -> tr("Недопустимое имя", "Invalid name")
        name.length > MAX_NAME -> tr("Не длиннее $MAX_NAME символов", "No more than $MAX_NAME characters")
        BAD_CHARS.containsMatchIn(name) -> tr("В имени нельзя \\ / : * ? \" < > |", "Name can't contain \\ / : * ? \" < > |")
        name in PROTECTED -> tr("Это имя занято служебным файлом", "This name is reserved for a system file")
        else -> null
    }

    fun isService(rel: String): Boolean = rel.split('/').any { it in PROTECTED }

    fun parentOf(rel: String): String = rel.trim('/').substringBeforeLast('/', "")

    private fun clean(rel: String): String {
        val r = rel.trim().trim('/')
        if (r.isEmpty()) throw FileOpException(tr("Пустой путь", "Empty path"))
        val bad = r.split('/').any {
            it.isEmpty() || it == "." || it == ".." || it in PROTECTED || it.contains('\\') || it.contains('\u0000')
        }
        if (bad) throw FileOpException(tr("Недопустимый путь: $rel", "Invalid path: $rel"))
        return r
    }

    private fun file(root: File, rel: String): File {
        val f = File(root, clean(rel))
        if (!f.canonicalPath.startsWith(root.canonicalPath + File.separator)) throw FileOpException(tr("Путь вне проекта", "Path is outside the project"))
        return f
    }

    private fun dir(root: File, rel: String): File {
        val r = rel.trim().trim('/')
        if (r.isEmpty()) return root
        val f = file(root, r)
        if (!f.isDirectory) throw FileOpException(tr("«$r» — не папка", "\"$r\" is not a folder"))
        return f
    }

    private fun relOf(root: File, f: File) = f.relativeTo(root).invariantSeparatorsPath

    private fun topLevel(rels: List<String>): List<String> {
        val all = rels.distinct()
        return all.filter { p -> all.none { q -> q != p && p.startsWith("$q/") } }
    }

    private inline fun <T> io(block: () -> T): T = try {
        block()
    } catch (e: IOException) {
        throw FileOpException(tr("Ошибка записи: ${e.message ?: e.javaClass.simpleName}", "Write error: ${e.message ?: e.javaClass.simpleName}"))
    }

    private fun isLink(f: File) = Files.isSymbolicLink(f.toPath())

    fun create(root: File, rel: String, isDir: Boolean): String {
        val r = clean(rel)
        r.split('/').forEach { part -> checkName(part)?.let { throw FileOpException("«$part»: $it") } }
        val f = file(root, r)
        if (f.exists()) throw FileOpException(tr("«${f.name}» уже есть", "\"${f.name}\" already exists"))
        var cur = root
        for (part in r.split('/').dropLast(1)) {
            cur = File(cur, part)
            if (cur.isFile) throw FileOpException(tr("«$part» — файл, а не папка", "\"$part\" is a file, not a folder"))
        }
        io<Unit> {
            if (isDir) {
                if (!f.mkdirs()) throw FileOpException(tr("Не удалось создать папку", "Couldn't create folder"))
            } else {
                f.parentFile?.mkdirs()
                if (!f.createNewFile()) throw FileOpException(tr("Не удалось создать файл", "Couldn't create file"))
            }
        }
        return r
    }

    fun rename(root: File, rel: String, newName: String): Moved {
        checkRename(root, rel, newName)?.let { throw FileOpException(it) }
        val r = clean(rel)
        val src = file(root, r)
        val dst = File(src.parentFile, newName)
        if (!src.renameTo(dst)) throw FileOpException(tr("Не удалось переименовать", "Couldn't rename"))
        return Moved(r, relOf(root, dst))
    }

    fun checkRename(root: File, rel: String, newName: String): String? = try {
        val src = file(root, rel)
        when {
            !src.exists() -> tr("«${src.name}» не найден", "\"${src.name}\" not found")
            checkName(newName) != null -> checkName(newName)
            newName == src.name -> tr("Имя не изменилось", "Name hasn't changed")
            taken(src, newName) -> tr("«$newName» уже есть в этой папке", "\"$newName\" already exists in this folder")
            else -> null
        }
    } catch (e: FileOpException) {
        e.message
    }

    private fun taken(src: File, newName: String): Boolean {
        val dir = src.parentFile ?: return false
        if (!File(dir, newName).exists()) return false
        return !newName.equals(src.name, ignoreCase = true) || dir.list()?.contains(newName) == true
    }

    fun delete(root: File, rels: List<String>, remove: (File, String) -> Unit = { f, _ -> deleteTree(f) }): List<String> {
        val top = topLevel(rels.map { clean(it) })
        val files = top.map { it to file(root, it) }
        val done = ArrayList<String>()
        io {
            for ((r, f) in files) {
                if (!f.exists() && !isLink(f)) continue
                remove(f, r)
                done += r
            }
        }
        return done
    }

    private fun deleteTree(f: File) {
        if (!isLink(f) && f.isDirectory) f.listFiles()?.forEach { deleteTree(it) }
        if (!f.delete() && f.exists()) throw FileOpException(tr("Не удалось удалить «${f.name}»", "Couldn't delete \"${f.name}\""))
    }

    fun restore(root: File, rel: String, src: File): String {
        val target = file(root, rel)
        val parent = target.parentFile ?: root
        return io {
            if (!parent.isDirectory && !parent.mkdirs()) throw FileOpException(tr("Не удалось создать папку для «${target.name}»", "Couldn't create a folder for \"${target.name}\""))
            val dst = File(parent, uniqueIn(parent, target.name))
            if (!src.renameTo(dst)) throw FileOpException(tr("Не удалось восстановить «${target.name}»", "Couldn't restore \"${target.name}\""))
            relOf(root, dst)
        }
    }

    fun importName(raw: String): String {
        var n = raw.substringAfterLast('/').replace(BAD_CHARS, "_").trim()
        if (n.length > MAX_NAME) {
            val ext = n.substringAfterLast('.', "").let { if (it.isEmpty() || it.length > 16) "" else ".$it" }
            n = n.take(MAX_NAME - ext.length).trimEnd() + ext
        }
        return when {
            n.isEmpty() || n == "." || n == ".." -> "file"
            n in PROTECTED -> "_$n"
            else -> n
        }
    }

    fun importFile(root: File, destDir: String, rawName: String, input: InputStream, check: () -> Unit = {}): String {
        val dir = dir(root, destDir)
        return io {
            val tmp = File.createTempFile(".import", ".tmp", dir)
            try {
                tmp.outputStream().use { copyChecked(input, it, check) }
                val dst = File(dir, uniqueIn(dir, importName(rawName)))
                if (!tmp.renameTo(dst)) throw FileOpException(tr("Не удалось сохранить «${dst.name}»", "Couldn't save \"${dst.name}\""))
                relOf(root, dst)
            } finally {
                tmp.delete()
            }
        }
    }

    fun copyChecked(input: InputStream, out: OutputStream, check: () -> Unit) {
        val chunk = ByteArray(64 * 1024)
        while (true) {
            check()
            val n = input.read(chunk)
            if (n < 0) return
            out.write(chunk, 0, n)
        }
    }

    class Export(val path: String, val file: File)

    fun exportPlan(root: File, rels: List<String>): List<Export> {
        val tops = if (rels.isEmpty()) root.list().orEmpty().filter { it !in PROTECTED }.sorted()
        else topLevel(rels.map { clean(it) })
        val out = ArrayList<Export>()
        val used = HashSet<String>()
        fun walk(f: File, path: String) {
            if (isLink(f)) return
            out += Export(path, f)
            if (f.isDirectory) f.listFiles().orEmpty()
                .filter { it.name !in PROTECTED }
                .sortedBy { it.name }
                .forEach { walk(it, "$path/${it.name}") }
        }
        for (rel in tops) {
            val f = file(root, rel)
            if (!f.exists()) continue
            var name = f.name
            var i = 2
            while (!used.add(name)) name = "${i++}_${f.name}"
            walk(f, name)
        }
        return out
    }

    fun copy(root: File, rels: List<String>, destDir: String, conflict: Conflict = Conflict.KEEP_BOTH): List<Moved> =
        transfer(root, rels, destDir, move = false, conflict = conflict)

    fun move(root: File, rels: List<String>, destDir: String, conflict: Conflict = Conflict.FAIL): List<Moved> =
        transfer(root, rels, destDir, move = true, conflict = conflict)

    fun duplicate(root: File, rel: String): Moved =
        copy(root, listOf(rel), parentOf(rel), Conflict.KEEP_BOTH).first()

    private fun uniqueIn(dir: File, name: String): String {
        if (!File(dir, name).exists()) return name
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (true) {
            val cand = if (i == 1) "${stem}_copy$ext" else "${stem}_copy$i$ext"
            if (!File(dir, cand).exists()) return cand
            i++
        }
    }

    fun checkTarget(root: File, rels: List<String>, destDir: String, move: Boolean): String? = try {
        val (_, work) = plan(root, rels, destDir, move, if (move) Conflict.FAIL else Conflict.KEEP_BOTH)
        if (work.isEmpty()) tr("Уже в этой папке", "Already in this folder") else null
    } catch (e: FileOpException) {
        e.message
    }

    private fun plan(
        root: File, rels: List<String>, destRel: String, move: Boolean, conflict: Conflict,
    ): Pair<File, List<Pair<String, File>>> {
        val destDir = dir(root, destRel)
        val destCanon = destDir.canonicalPath
        val plan = topLevel(rels.map { clean(it) }).map { r ->
            val src = file(root, r)
            if (!src.exists()) throw FileOpException(tr("«${src.name}» не найден", "\"${src.name}\" not found"))
            if (src.isDirectory && (destCanon + File.separator).startsWith(src.canonicalPath + File.separator)) {
                throw FileOpException(tr("Нельзя поместить папку «${src.name}» внутрь неё самой", "Can't move folder \"${src.name}\" into itself"))
            }
            r to src
        }
        val work = plan.filter { (_, src) -> !(move && src.parentFile?.canonicalPath == destCanon) }
        if (conflict == Conflict.FAIL) {
            val names = work.map { it.second.name }
            if (names.size != names.distinct().size) throw FileOpException(tr("Среди выбранных есть файлы с одинаковым именем", "Some selected files have the same name"))
            names.firstOrNull { File(destDir, it).exists() }?.let { throw FileOpException(tr("«$it» уже есть в папке назначения", "\"$it\" already exists in the destination folder")) }
        }
        return destDir to work
    }

    private fun transfer(root: File, rels: List<String>, destRel: String, move: Boolean, conflict: Conflict): List<Moved> {
        val (destDir, work) = plan(root, rels, destRel, move, conflict)
        val out = ArrayList<Moved>()
        io {
            for ((r, src) in work) {
                val dst = File(destDir, uniqueIn(destDir, src.name))
                if (move) moveOne(src, dst) else copyTree(src, dst)
                out += Moved(r, relOf(root, dst))
            }
        }
        return out
    }

    private fun moveOne(src: File, dst: File) {
        if (src.renameTo(dst)) return
        copyTree(src, dst)
        deleteTree(src)
    }

    private fun copyTree(src: File, dst: File) {
        if (src.isDirectory) {
            if (!dst.mkdirs() && !dst.isDirectory) throw FileOpException(tr("Не удалось создать папку «${dst.name}»", "Couldn't create folder \"${dst.name}\""))
            src.listFiles()
                ?.filter { it.name !in PROTECTED && !isLink(it) }
                ?.forEach { copyTree(it, File(dst, it.name)) }
        } else {
            dst.parentFile?.mkdirs()
            src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
        }
    }
}
