package dev.modforge.generator

import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipExporter {
    const val META_FILE = ".modforge.json"

    fun zip(dir: File, out: OutputStream): Int {
        var count = 0
        ZipOutputStream(out.buffered()).use { zos ->
            dir.walkTopDown()
                .filter { it.isFile && it.name != META_FILE }
                .sortedBy { it.path }
                .forEach { f ->
                    zos.putNextEntry(ZipEntry("${dir.name}/${f.relativeTo(dir).invariantSeparatorsPath}"))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                    count++
                }
        }
        return count
    }
}
