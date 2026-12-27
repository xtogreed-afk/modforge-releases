package dev.modforge.editor

import dev.modforge.tr
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

const val SAFE_TMP = ".mf-tmp"

fun File.writeBytesSafe(bytes: ByteArray) {
    val tmp = File(absoluteFile.parentFile, ".$name$SAFE_TMP")
    try {
        FileOutputStream(tmp).use {
            it.write(bytes)
            it.fd.sync()
        }
        if (!tmp.renameTo(this)) throw IOException(tr("не удалось заменить файл $name", "couldn't replace file $name"))
    } finally {
        tmp.delete()
    }
}

fun File.writeTextSafe(text: String) = writeBytesSafe(text.toByteArray(Charsets.UTF_8))
