package dev.modforge.notify

import dev.modforge.tr
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.provider.Settings
import android.widget.Toast
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object ApkInstaller {
    fun start(context: Context, url: String) {
        val app = context.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(app, tr("Разрешите установку из ModForge и нажмите «Обновить» ещё раз", "Allow installs from ModForge, then tap Update again"), Toast.LENGTH_LONG).show()
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
            return
        }
        if (AppUpdate.progress != null) return
        AppUpdate.progress = 0f
        thread {
            val installer = app.packageManager.packageInstaller
            var id = -1
            try {
                val connection = URL(url).openConnection() as HttpURLConnection
                connection.connectTimeout = 30_000
                connection.readTimeout = 60_000
                if (connection.responseCode != 200) error(tr("сервер ответил ${connection.responseCode}", "server responded ${connection.responseCode}"))
                val total = connection.contentLengthLong
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                params.setAppPackageName(app.packageName)
                id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("update.apk", 0, total).use { out ->
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var done = 0L
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                done += n
                                if (total > 0) AppUpdate.progress = done.toFloat() / total
                            }
                            if (total > 0 && done != total) error(tr("файл скачался не полностью", "file didn't download completely"))
                        }
                        session.fsync(out)
                    }
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                        if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                    val status = PendingIntent.getBroadcast(app, id, Intent(app, InstallReceiver::class.java), flags)
                    session.commit(status.intentSender)
                }
                Handler(app.mainLooper).post { AppUpdate.pending = null }
            } catch (e: Exception) {
                if (id >= 0) runCatching { installer.abandonSession(id) }
                Handler(app.mainLooper).post {
                    Toast.makeText(app, tr("Не удалось обновить: ${e.message.orEmpty()}", "Update failed: ${e.message.orEmpty()}"), Toast.LENGTH_LONG).show()
                }
            } finally {
                AppUpdate.progress = null
            }
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> Toast.makeText(
                context, tr("Не установилось: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}", "Installation failed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()}"), Toast.LENGTH_LONG,
            ).show()
        }
    }
}
