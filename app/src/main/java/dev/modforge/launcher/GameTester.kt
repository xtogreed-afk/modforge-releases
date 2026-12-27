package dev.modforge.launcher

import dev.modforge.tr
import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class Help { OpenShizuku, GetShizuku }

sealed interface Located {
    data class Found(val pkg: String, val matches: List<ZalithVersion>) : Located

    data class Problem(val text: String, val help: Help? = null) : Located
}

object GameTester {

    fun loaderTitle(id: String) = when (id) {
        "neoforge" -> "NeoForge"
        else -> id.replaceFirstChar { it.uppercase() }
    }

    suspend fun locate(ctx: Context, loaderId: String, mc: String): Located {
        when (ShizukuBridge.state(ctx)) {
            ShizukuState.NotInstalled ->
                return Located.Problem(tr("Чтобы класть моды в папку Zalith, нужен Shizuku: установите его и запустите.", "Shizuku is required to put mods into the Zalith folder: install and start it."), Help.GetShizuku)
            ShizukuState.NotRunning ->
                return Located.Problem(
                    tr("Shizuku не запущен. Откройте его и запустите (Беспроводная отладка). После перезагрузки телефона это нужно повторять.", "Shizuku isn't running. Open it and start it (Wireless debugging). Repeat this after every phone reboot."),
                    Help.OpenShizuku,
                )
            ShizukuState.NoPermission ->
                if (!ShizukuBridge.requestPermission()) {
                    return Located.Problem(
                        tr("ModForge не получил разрешение Shizuku. Выдайте его: Shizuku → Авторизованные приложения → ModForge.", "ModForge doesn't have Shizuku permission. Grant it: Shizuku → Authorized apps → ModForge."),
                        Help.OpenShizuku,
                    )
                }
            ShizukuState.Ready -> Unit
        }

        val files = ShizukuBridge.files()
        return withContext(Dispatchers.IO) {
            val root = files.list(ZalithLayout.DATA_ROOT).toSet()
            val present = ZalithLayout.PACKAGES.filter { "$it/" in root }
            if (present.isEmpty()) {
                return@withContext Located.Problem(tr("Zalith Launcher 2 не найден (нет папки com.movtery.zalithlauncher.v2). Установите его и запустите один раз.", "Zalith Launcher 2 not found (no com.movtery.zalithlauncher.v2 folder). Install it and launch it once."))
            }
            val withGames = present.map { pkg ->
                pkg to files.list(ZalithLayout.versionsDir(pkg)).filter { it.endsWith("/") }.map { it.removeSuffix("/") }
            }.firstOrNull { it.second.isNotEmpty() }
                ?: return@withContext Located.Problem(tr("В Zalith нет установленных версий игры. Установите нужную версию в лаунчере.", "Zalith has no installed game versions. Install the one you need in the launcher."))

            val (pkg, dirs) = withGames
            val versions = dirs.map { name ->
                val byName = ZalithLayout.parseName(name)
                if (byName.loaderId != null) byName else {
                    val json = files.readText("${ZalithLayout.versionDir(pkg, name)}/$name.json", 1 shl 20)
                    if (json == null) byName else ZalithLayout.parseJson(name, json)
                }
            }
            val matches = versions.filter { ZalithLayout.matches(it, loaderId, mc) }
            if (matches.isEmpty()) {
                Located.Problem(
                    tr("В Zalith нет версии ${loaderTitle(loaderId)} $mc. Установите её в лаунчере и повторите. ", "Zalith has no ${loaderTitle(loaderId)} $mc version. Install it in the launcher and try again. ") +
                        tr("Сейчас там: ${versions.joinToString { it.dirName }}.", "Currently installed: ${versions.joinToString { it.dirName }}."),
                )
            } else Located.Found(pkg, matches)
        }
    }

    suspend fun install(ctx: Context, pkg: String, version: ZalithVersion, jar: File, modId: String): String {
        val files = ShizukuBridge.files()
        return withContext(Dispatchers.IO) {
            val mods = ZalithLayout.modsDir(pkg, version.dirName)
            files.mkdirs(mods)
            val name = ZalithLayout.installName(jar)
            files.list(mods)
                .filter { !it.endsWith("/") && it != name && ZalithLayout.isOldBuildOf(modId, it) }
                .forEach { files.delete("$mods/$it") }
            files.write(jar, "$mods/$name")
            "${version.dirName}/mods/$name"
        }
    }

    fun openLauncher(ctx: Context, pkg: String): Boolean {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
        return true
    }

    fun openHelp(ctx: Context, help: Help) {
        val intent = when (help) {
            Help.OpenShizuku -> ctx.packageManager.getLaunchIntentForPackage(ShizukuBridge.SHIZUKU_PACKAGE)
            Help.GetShizuku -> Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
        } ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }
}
