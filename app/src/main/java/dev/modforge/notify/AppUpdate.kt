package dev.modforge.notify

import dev.modforge.tr
import android.content.Context
import android.os.Handler
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.modforge.net.Http
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.concurrent.thread

object AppUpdate {
    const val EXTRA = "show_update"
    private const val REPO = "xtogreed-afk/modforge-releases"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"
    private const val LATEST_PAGE = "https://github.com/$REPO/releases/latest"

    class Info(val version: String, val notes: String, val url: String)

    var pending by mutableStateOf<Info?>(null)

    var progress by mutableStateOf<Float?>(null)

    private fun latest(app: Context): Info? = runCatching { fromApi(app) }
        .getOrElse { error -> runCatching { fromPage(app) }.getOrElse { throw error } }

    private fun fromPage(app: Context): Info? {
        val c = URL(LATEST_PAGE).openConnection() as HttpURLConnection
        val location = try {
            c.connectTimeout = 20_000
            c.readTimeout = 20_000
            c.instanceFollowRedirects = false
            c.getHeaderField("Location").orEmpty()
        } finally {
            c.disconnect()
        }
        require("/releases/tag/v" in location) { "no release" }
        val version = location.substringAfterLast("/releases/tag/v")
        val current = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        if (!isNewer(version, current)) return null
        return Info(version, "", "https://github.com/$REPO/releases/download/v$version/ModForge-$version.apk")
    }

    private fun fromApi(app: Context): Info? {
        val current = app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()
        val release = Json.parseToJsonElement(Http.get(LATEST)).jsonObject
        val version = release.getValue("tag_name").jsonPrimitive.content.removePrefix("v")
        if (!isNewer(version, current)) return null
        val url = release.getValue("assets").jsonArray
            .map { it.jsonObject.getValue("browser_download_url").jsonPrimitive.content }
            .first { it.endsWith(".apk") }
        return Info(version, release["body"]?.jsonPrimitive?.contentOrNull.orEmpty(), url)
    }

    fun check(context: Context, report: Boolean = false) {
        val app = context.applicationContext
        fun say(text: String) {
            if (report) Handler(app.mainLooper).post { Toast.makeText(app, text, Toast.LENGTH_SHORT).show() }
        }
        thread {
            runCatching { latest(app) }
                .onSuccess { if (it != null) pending = it else say(tr("Установлена последняя версия", "You have the latest version")) }
                .onFailure { say(tr("Не удалось проверить обновления", "Could not check for updates")) }
        }
    }

    fun checkInBackground(context: Context) {
        runCatching { latest(context)?.let { Notifications.appUpdate(context, it.version) } }
    }

    fun isNewer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }
}

@Composable
fun UpdateDialog() {
    val info = AppUpdate.pending ?: return
    val context = LocalContext.current
    val progress = AppUpdate.progress
    AlertDialog(
        onDismissRequest = { if (AppUpdate.progress == null) AppUpdate.pending = null },
        title = { Text(tr("Доступна версия ${info.version}", "Version ${info.version} is available")) },
        text = {
            Column {
                Text(info.notes, Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()))
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                    Text(tr("Скачиваю: ${(progress * 100).toInt()}%", "Downloading: ${(progress * 100).toInt()}%"), Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { ApkInstaller.start(context, info.url) }, enabled = progress == null) { Text(tr("Обновить", "Update")) }
        },
        dismissButton = {
            TextButton(onClick = { AppUpdate.pending = null }, enabled = progress == null) { Text(tr("Позже", "Later")) }
        },
    )
}
