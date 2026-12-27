package dev.modforge.notify

import dev.modforge.tr
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import dev.modforge.MainActivity
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.modforge.R
import dev.modforge.build.BuildNotifier
import dev.modforge.data.VersionMatrix
import dev.modforge.data.VersionWatch

class NotifyPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("notify", Context.MODE_PRIVATE)

    var mdk: Boolean
        get() = prefs.getBoolean("mdk", true)
        set(v) = prefs.edit().putBoolean("mdk", v).apply()

    var testPush: Boolean
        get() = prefs.getBoolean("test_push", false)
        set(v) = prefs.edit().putBoolean("test_push", v).apply()

    var asked: Boolean
        get() = prefs.getBoolean("asked", false)
        set(v) = prefs.edit().putBoolean("asked", v).apply()

    fun watches(loaderId: String) = prefs.getBoolean("watch_$loaderId", true)

    fun setWatch(loaderId: String, v: Boolean) = prefs.edit().putBoolean("watch_$loaderId", v).apply()

    fun seen(ids: List<String>): Map<String, Set<String>> =
        ids.mapNotNull { id -> prefs.getStringSet("seen_$id", null)?.let { id to it.toSet() } }.toMap()

    fun saveSeen(seen: Map<String, Set<String>>) {
        val e = prefs.edit()
        seen.forEach { (id, set) -> e.putStringSet("seen_$id", set) }
        e.apply()
    }
}

object Notifications {
    private const val CH_VERSIONS = "new_versions"
    private const val CH_MDK = "mdk_progress"
    private const val CH_MDK_DONE = "mdk_done_v2"
    private const val ID_MDK = 4201
    private const val ID_VERSIONS = 4300
    private val NAMES = linkedMapOf("fabric" to "Fabric", "forge" to "Forge", "neoforge" to "NeoForge")

    private fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_VERSIONS, tr("Новые версии игры", "New game versions"), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_MDK, tr("Ход загрузки MDK", "MDK download progress"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_MDK_DONE, tr("MDK скачан", "MDK downloaded"), NotificationManager.IMPORTANCE_HIGH))
        nm.deleteNotificationChannel("mdk_done")
    }

    private fun show(ctx: Context, id: Int, b: NotificationCompat.Builder) {
        val m = NotificationManagerCompat.from(ctx)
        if (!m.areNotificationsEnabled()) return
        try {
            m.notify(id, b.setSmallIcon(R.drawable.ic_stat_build).setContentIntent(BuildNotifier.openApp(ctx)).build())
        } catch (_: SecurityException) {
        }
    }

    @Synchronized
    fun onMatrix(ctx: Context, matrix: VersionMatrix) {
        if (matrix.source != "live") return
        val prefs = NotifyPrefs(ctx)
        val found = VersionWatch.check(prefs.seen(matrix.loaders.map { it.id }), matrix)
        prefs.saveSeen(found.seen)
        matrix.loaders.forEach { loader ->
            val new = found.fresh[loader.id] ?: return@forEach
            if (prefs.watches(loader.id)) newVersion(ctx, loader.id, loader.name, new)
        }
    }

    @Synchronized
    fun onPush(ctx: Context, loaderId: String, versions: List<String>) {
        val prefs = NotifyPrefs(ctx)
        if (loaderId == Push.TEST) {
            if (prefs.testPush) newVersion(ctx, loaderId, tr("Проверка", "Test"), versions)
            return
        }
        val name = NAMES[loaderId] ?: return
        val result = VersionWatch.accept(prefs.seen(listOf(loaderId))[loaderId], versions)
        result.seen?.let { prefs.saveSeen(mapOf(loaderId to it)) }
        if (result.fresh.isNotEmpty() && prefs.watches(loaderId)) newVersion(ctx, loaderId, name, result.fresh)
    }

    private fun newVersion(ctx: Context, loaderId: String, name: String, versions: List<String>) {
        channels(ctx)
        val text = tr("Доступна Minecraft ", "Now available: Minecraft ") + versions.joinToString(", ")
        show(
            ctx, ID_VERSIONS + NAMES.keys.indexOf(loaderId) + 1,
            NotificationCompat.Builder(ctx, CH_VERSIONS)
                .setContentTitle(tr("$name: новая версия", "$name: new version"))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true),
        )
    }

    fun backupProgress(ctx: Context, done: Int, total: Int, label: String) {
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("backup", tr("Ход бэкапа", "Backup progress"), NotificationManager.IMPORTANCE_LOW))
        show(
            ctx, 4502,
            NotificationCompat.Builder(ctx, "backup")
                .setContentTitle(tr("Делаю бэкап", "Backing up"))
                .setContentText(label)
                .setProgress(total, done, false)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(10 * 60_000L),
        )
    }

    fun backupDone(ctx: Context, text: String) {
        NotificationManagerCompat.from(ctx).cancel(4502)
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("backup_done", tr("Бэкап готов", "Backup complete"), NotificationManager.IMPORTANCE_HIGH))
        show(ctx, 4503, NotificationCompat.Builder(ctx, "backup_done").setContentTitle(tr("Бэкап", "Backup")).setContentText(text).setAutoCancel(true))
    }

    fun note(ctx: Context, text: String) {
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("note", tr("Сообщения ModForge", "ModForge messages"), NotificationManager.IMPORTANCE_HIGH))
        show(ctx, 4505, NotificationCompat.Builder(ctx, "note").setContentTitle("ModForge").setContentText(text).setAutoCancel(true))
    }

    fun subscriptionEnding(ctx: Context): Boolean {
        if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return false
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("subscription", tr("Подписка", "Subscription"), NotificationManager.IMPORTANCE_DEFAULT))
        show(
            ctx, 4500,
            NotificationCompat.Builder(ctx, "subscription")
                .setContentTitle(tr("Подписка скоро закончится", "Subscription ending soon"))
                .setContentText(tr("Осталось не больше 3 дней", "3 days or less left"))
                .setAutoCancel(true),
        )
        return true
    }

    fun appUpdate(ctx: Context, version: String) {
        val m = NotificationManagerCompat.from(ctx)
        if (!m.areNotificationsEnabled()) return
        val prefs = ctx.getSharedPreferences("notify", Context.MODE_PRIVATE)
        if (prefs.getString("app_notified", null) == version) return
        ctx.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("app_update", tr("Обновления ModForge", "ModForge updates"), NotificationManager.IMPORTANCE_HIGH))
        val intent = Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(AppUpdate.EXTRA, true)
        val tap = PendingIntent.getActivity(ctx, 3, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            m.notify(
                4501,
                NotificationCompat.Builder(ctx, "app_update")
                    .setSmallIcon(R.drawable.ic_stat_build)
                    .setContentTitle(tr("Вышло обновление ModForge", "ModForge update available"))
                    .setContentText(tr("Версия $version", "Version $version"))
                    .setContentIntent(tap)
                    .setAutoCancel(true)
                    .build(),
            )
            prefs.edit().putString("app_notified", version).apply()
        } catch (_: SecurityException) {
        }
    }

    fun sample(ctx: Context) = newVersion(ctx, Push.TEST, tr("Проверка на телефоне", "Test on this phone"), listOf(tr("пробная", "test")))

    fun mdkProgress(ctx: Context, done: Int, total: Int, label: String) {
        if (!NotifyPrefs(ctx).mdk) return
        channels(ctx)
        show(
            ctx, ID_MDK,
            NotificationCompat.Builder(ctx, CH_MDK)
                .setContentTitle(tr("Скачиваю MDK", "Downloading MDK"))
                .setContentText(label)
                .setProgress(total, done, total == 0)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(10 * 60_000L),
        )
    }

    fun mdkCancel(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_MDK)

    fun mdkDone(ctx: Context, text: String) {
        NotificationManagerCompat.from(ctx).cancel(ID_MDK)
        if (!NotifyPrefs(ctx).mdk) return
        channels(ctx)
        show(
            ctx, ID_MDK + 1,
            NotificationCompat.Builder(ctx, CH_MDK_DONE).setContentTitle("MDK").setContentText(text).setAutoCancel(true),
        )
    }
}
