package dev.modforge.build

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Handler
import android.widget.Toast
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

object ReleasePublisher {
    private const val OWNER = "xtogreed-afk"
    private const val REPO = "$OWNER/modforge-releases"

    private fun prefs(context: Context) = context.getSharedPreferences("release_publisher", Context.MODE_PRIVATE)

    private fun pending(context: Context): String? {
        val settings = BuildSettings(context)
        if (!settings.signedIn || !settings.login.equals(OWNER, ignoreCase = true)) return null
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: return null
        return version.takeIf { prefs(context).getString("done", null) != it }
    }

    fun start(context: Context) {
        if (pending(context) != null) context.startForegroundService(Intent(context, PublishService::class.java))
    }

    @Synchronized
    fun run(context: Context): Boolean {
        val version = pending(context) ?: return true
        val settings = BuildSettings(context)
        val prefs = prefs(context)
        fun say(text: String) = Handler(context.mainLooper).post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        try {
            val api = GitHubApi(settings.token)
            fun check(r: GitHubApi.Response) = r.also { if (!it.ok) throw BuildException("GitHub ответил ${it.code}") }
            val repo = api.request("GET", "/repos/$REPO")
            if (repo.code == 404) {
                check(api.request("POST", "/user/repos", buildJsonObject {
                    put("name", "modforge-releases"); put("private", false); put("auto_init", true)
                }))
            } else check(repo)
            SourcePublisher.run(context, api, REPO, version)
            val existing = api.request("GET", "/repos/$REPO/releases/tags/v$version")
            if (existing.code == 404) {
                val draft = check(api.request("POST", "/repos/$REPO/releases", buildJsonObject {
                    put("tag_name", "v$version"); put("name", "ModForge $version")
                    put("body", "Обновление ModForge $version"); put("draft", true)
                })).json()
                val id = draft.getValue("id").jsonPrimitive.content
                try {
                    upload(settings.token, id, "ModForge-$version.apk", File(context.applicationInfo.sourceDir))
                } catch (e: Exception) {
                    runCatching { api.request("DELETE", "/repos/$REPO/releases/$id") }
                    throw e
                }
                check(api.request("PATCH", "/repos/$REPO/releases/$id", buildJsonObject { put("draft", false) }))
                say("Релиз $version выложен на GitHub")
            } else check(existing)
            prefs.edit().putString("done", version).apply()
            return true
        } catch (e: Exception) {
            say("Релиз не выложен: ${e.message}")
            return false
        }
    }

    private fun upload(token: String, id: String, name: String, apk: File) {
        val c = URL("https://uploads.github.com/repos/$REPO/releases/$id/assets?name=$name").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.doOutput = true
            c.connectTimeout = 30_000
            c.readTimeout = 120_000
            c.setRequestProperty("Authorization", "Bearer $token")
            c.setRequestProperty("Content-Type", "application/vnd.android.package-archive")
            c.setFixedLengthStreamingMode(apk.length())
            c.outputStream.use { out -> apk.inputStream().use { it.copyTo(out) } }
            if (c.responseCode !in 200..299) throw BuildException("GitHub ответил ${c.responseCode}")
        } finally {
            c.disconnect()
        }
    }
}

class PublishService : Service() {
    private var working = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("publish", "Публикация релиза", NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, "publish")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("Выкладываю релиз на GitHub")
            .setProgress(0, 0, true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(4504, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(4504, notification)
        if (!working) {
            working = true
            kotlin.concurrent.thread {
                for (attempt in 1..3) {
                    if (runCatching { ReleasePublisher.run(applicationContext) }.getOrDefault(false)) break
                    Thread.sleep(15_000)
                }
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
}
