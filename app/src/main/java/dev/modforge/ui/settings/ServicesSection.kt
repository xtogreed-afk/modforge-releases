package dev.modforge.ui.settings

import dev.modforge.tr
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.modforge.ModForgeApp
import dev.modforge.build.BuildController
import dev.modforge.build.BuildSettings
import dev.modforge.build.RemoteConfig
import dev.modforge.support.SupportStore
import dev.modforge.build.GitHubConfig
import dev.modforge.ui.login.GitHubLoginPanel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class IndexControls(
    val download: () -> Unit,
    val status: String?,
    val changed: () -> Unit,
)

@Composable
internal fun Service(title: String, status: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"))
        }
        if (open) Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { content() }
    }
}

@Composable
fun GitHubService(modId: String?) {
    val context = LocalContext.current
    val settings = remember { BuildSettings(context) }
    var login by remember { mutableStateOf(settings.login) }
    var branch by remember { mutableStateOf(settings.branch) }
    val building = BuildController.running
    var mods by remember { mutableStateOf(listOfNotNull(modId)) }
    LaunchedEffect(modId) {
        if (modId == null) mods = (context.applicationContext as ModForgeApp).repo.listProjects().map { it.config.modId }
    }

    Service("GitHub", if (login.isBlank()) tr("Вход не выполнен", "Not signed in") else tr("Вошли как $login · ветка ${settings.branch}", "Signed in as $login · branch ${settings.branch}")) {
        if (login.isBlank()) {
            GitHubLoginPanel(settings) { login = settings.login }
        } else {
            if (GitHubConfig.useApp) {
                TextButton(onClick = {
                    context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(GitHubConfig.installUrl)))
                }) { Text(tr("Доступ к репозиториям", "Repository access")) }
            }
            TextButton(onClick = { settings.signOut(); login = "" }, enabled = !building) { Text(tr("Выйти из GitHub", "Sign out of GitHub")) }
        }
        OutlinedTextField(
            value = branch,
            onValueChange = { branch = it; if (it.isNotBlank()) settings.branch = it },
            enabled = !building, singleLine = true, label = { Text(tr("Ветка", "Branch")) },
            modifier = Modifier.fillMaxWidth(),
        )
        mods.forEach { id ->
            var repo by remember(id, login) {
                mutableStateOf(settings.repoFor(id).ifBlank { if (login.isNotBlank()) "$login/modforge-$id" else "" })
            }
            val bad = repo.isNotBlank() && RemoteConfig.parseRepo(repo) == null
            OutlinedTextField(
                value = repo,
                onValueChange = {
                    repo = it
                    if (it.isBlank() || RemoteConfig.parseRepo(it) != null) settings.setRepoFor(id, it)
                },
                enabled = !(building && BuildController.modId == id), singleLine = true, isError = bad,
                label = { Text(tr("Репозиторий для $id", "Repository for $id")) },
                supportingText = { if (bad) Text(tr("Нужно «владелец/имя» или ссылка на репозиторий", "Enter “owner/name” or a repository link")) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (building) Text(tr("Пока идёт сборка, настройки закрыты", "Settings are locked while a build is running"), style = MaterialTheme.typography.bodySmall)
    }
}

private class Downloaded(val file: File, val title: String, val size: Long)

private fun indexTitle(key: String): String {
    val p = key.split('-', limit = 3)
    if (p.size < 3) return key
    return p[0].replaceFirstChar { it.uppercase() } + " " + p[1] + if (p[2] == "default") "" else " · ${p[2]}"
}

private fun downloaded(filesDir: File): List<Downloaded> =
    File(filesDir, "index").listFiles().orEmpty()
        .filter { it.isFile && it.extension == "json" }
        .sortedBy { it.name }
        .map { Downloaded(it, indexTitle(it.nameWithoutExtension), it.length()) }

@Composable
fun IndexService(controls: IndexControls?) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val list = remember(version, controls?.status == null) { downloaded(context.filesDir) }
    var ask by remember { mutableStateOf<Downloaded?>(null) }
    val total = list.sumOf { it.size } / 1048576.0

    Service(
        tr("Индекс Minecraft", "Minecraft index"),
        controls?.status ?: if (list.isEmpty()) tr("Не скачан", "Not downloaded") else tr("Скачано: ${list.size} · %.1f МБ", "Downloaded: ${list.size} · %.1f MB").format(total),
    ) {
        list.forEach { item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("${item.title} · %.1f МБ", "${item.title} · %.1f MB").format(item.size / 1048576.0), Modifier.weight(1f))
                IconButton(onClick = { ask = item }, enabled = controls?.status == null) {
                    Icon(Icons.Rounded.Delete, tr("Удалить индекс ${item.title}", "Delete index ${item.title}"))
                }
            }
        }
        if (controls != null) TextButton(onClick = controls.download) {
            Text(tr("Скачать или обновить для этого проекта", "Download or update for this project"))
        } else Text(
            tr("Скачать или обновить можно из проекта: там известна версия игры.", "Download or update from a project, where the game version is known."),
            style = MaterialTheme.typography.bodySmall,
        )
    }

    ask?.let { item ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(tr("Удалить индекс?", "Delete index?")) },
            text = { Text(tr("${item.title}. Подсказки по классам игры пропадут, пока не скачаете снова.", "${item.title}. Game class suggestions will be gone until you download it again.")) },
            confirmButton = {
                TextButton(onClick = { item.file.delete(); ask = null; version++; controls?.changed?.invoke() }) { Text(tr("Удалить", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
fun SupportService(onOpen: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SupportStore(context) }
    var until by remember { mutableStateOf(store.activeUntilSec()) }
    LifecycleResumeEffect(Unit) {
        until = store.activeUntilSec()
        onPauseOrDispose { }
    }
    val status = until?.let { tr("Подписка до ", "Subscribed until ") + SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(it * 1000)) }
        ?: tr("Подписка не активна", "No active subscription")

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(tr("Поддержать проект", "Support the project"))
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
