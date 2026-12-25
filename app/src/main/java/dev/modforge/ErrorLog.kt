package dev.modforge

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ErrorLog {
    const val LIMIT = 40_000

    fun file(filesDir: File) = File(filesDir, "errors.log")

    fun append(file: File, header: String, error: Throwable) {
        val time = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.US).format(Date())

        val text = "$time · $header\n${error.stackTraceToString().take(LIMIT / 2)}\n" + read(file)
        file.writeText(text.take(LIMIT), Charsets.UTF_8)
    }

    fun read(file: File): String = if (file.isFile) file.readText(Charsets.UTF_8) else ""

    fun install(filesDir: File, header: String) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { append(file(filesDir), "$header · ${thread.name}", error) }
            previous?.uncaughtException(thread, error)
        }
    }
}
