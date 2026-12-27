package dev.modforge

import android.app.Application
import dev.modforge.build.GitHubBackup
import dev.modforge.data.Repository
import dev.modforge.notify.Push
import dev.modforge.notify.SubscriptionReminder
import dev.modforge.notify.VersionCheckJob
import dev.modforge.ui.settings.AppSettings

class ModForgeApp : Application() {
    val repo: Repository by lazy { Repository(this) }
    val settings: AppSettings by lazy { AppSettings(this) }

    override fun onCreate() {
        super.onCreate()
        L10n.en = L10n.resolve(
            getSharedPreferences("app_settings", MODE_PRIVATE).getString("language", null),
            android.content.res.Resources.getSystem().configuration.locales[0].language,
        )
        val version = runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
        ErrorLog.install(filesDir, "ModForge $version · Android ${android.os.Build.VERSION.RELEASE}")
        Stats.start(this)
        val loaders = listOf("fabric", "forge", "neoforge")
        runCatching { VersionCheckJob.sync(this, loaders) }
        Push.sync(this, loaders)
        runCatching { SubscriptionReminder.schedule(this) }
        runCatching { GitHubBackup.start(this) }
    }
}
