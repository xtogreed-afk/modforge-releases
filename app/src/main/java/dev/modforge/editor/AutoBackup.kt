package dev.modforge.editor

import dev.modforge.tr
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AutoBackup {
    private const val DAILY = "modforge-auto-"
    private const val SAFETY = "modforge-before-overwrite-"

    @Synchronized
    fun daily(context: Context) {
        val root = File(context.filesDir, "projects")
        val files = root.walkTopDown().onEnter { it.name != "build" && it.name != ".gradle" }.filter { it.isFile }.toList()
        if (files.isEmpty()) return
        val stamp = "${files.size}:${files.sumOf { it.length() }}:${files.maxOf { it.lastModified() }}"
        val prefs = prefs(context)
        if (prefs.getString("stamp", null) == stamp) return
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        if (save(context, "$DAILY$day.zip", DAILY, 7)) prefs.edit().putString("stamp", stamp).apply()
    }

    @Synchronized
    fun beforeOverwrite(context: Context) {
        val time = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
        if (!save(context, "$SAFETY$time.zip", SAFETY, 5)) throw IOException(tr("не удалось сохранить копию, проект не тронут", "couldn't save a backup, the project wasn't touched"))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE)

    private fun save(context: Context, name: String, group: String, keep: Int): Boolean {
        val root = File(context.filesDir, "projects")
        val temp = File(context.cacheDir, "auto-backup.zip")
        return try {
            temp.outputStream().use { Backup.zip(root, it) }
            if (Build.VERSION.SDK_INT >= 29) publish(context, temp, name, group, keep)
            else temp.copyTo(File(File(context.filesDir, "backups").apply { mkdirs() }, name), overwrite = true)
            true
        } catch (e: Exception) {
            false
        } finally {
            temp.delete()
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun publish(context: Context, source: File, name: String, group: String, keep: Int) {
        val resolver = context.contentResolver
        val prefs = prefs(context)
        fun write(uri: Uri) {
            val out = resolver.openOutputStream(uri, "wt") ?: throw IOException(tr("нет доступа", "no access"))
            out.use { o -> source.inputStream().use { it.copyTo(o) } }
        }
        val old = prefs.getString("uri_$name", null)?.let(Uri::parse)
        if (old != null && runCatching { write(old) }.isSuccess) return
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/ModForge")
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException(tr("нет доступа", "no access"))
        write(uri)
        val edit = prefs.edit().putString("uri_$name", uri.toString())
        prefs.all.keys.filter { it.startsWith("uri_$group") && it != "uri_$name" }.sortedDescending().drop(keep - 1).forEach { key ->
            prefs.getString(key, null)?.let { runCatching { resolver.delete(Uri.parse(it), null, null) } }
            edit.remove(key)
        }
        edit.apply()
    }
}
