package dev.modforge.editor

import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Backup {

    internal val SKIP = setOf(".gradle", "build", ".idea", "run", ".kotlin", ".git")

    fun zip(projectsRoot: File, out: OutputStream, check: () -> Unit = {}): Int {
        var count = 0
        ZipOutputStream(out).use { zip ->
            projectsRoot.listFiles().orEmpty().filter { it.isDirectory }.sortedBy { it.name }.forEach { project ->
                project.walkTopDown()
                    .onEnter { it == project || (!Files.isSymbolicLink(it.toPath()) && !(it.parentFile == project && it.name in SKIP)) }
                    .filter { it.isFile && !Files.isSymbolicLink(it.toPath()) }
                    .forEach { f ->
                        check()
                        zip.putNextEntry(ZipEntry(f.relativeTo(projectsRoot).invariantSeparatorsPath))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        count++
                    }
            }
        }
        return count
    }
}
