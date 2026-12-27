package dev.modforge.ui.project

import dev.modforge.tr
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException

object JarExport {
    private const val DIR = "ModForge"

    fun cleanName(jar: File): String = jar.name.replace(Regex("^[0-9a-f]{7}-"), "")

    fun toDownloads(ctx: Context, jar: File): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val name = cleanName(jar)
        val relative = "${Environment.DIRECTORY_DOWNLOADS}/$DIR/"
        val resolver = ctx.contentResolver
        val table = MediaStore.Downloads.EXTERNAL_CONTENT_URI

        runCatching {
            resolver.query(
                table, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                arrayOf(name, relative), null,
            )?.use { c ->
                while (c.moveToNext()) {
                    resolver.delete(android.content.ContentUris.withAppendedId(table, c.getLong(0)), null, null)
                }
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/java-archive")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(table, values) ?: throw IOException(tr("Не удалось создать файл в «Загрузках»", "Couldn't create a file in Downloads"))
        try {
            val out = resolver.openOutputStream(uri) ?: throw IOException(tr("Не удалось открыть файл для записи", "Couldn't open the file for writing"))
            out.use { o -> jar.inputStream().use { it.copyTo(o) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        return tr("Загрузки/$DIR/$name", "Downloads/$DIR/$name")
    }
}
