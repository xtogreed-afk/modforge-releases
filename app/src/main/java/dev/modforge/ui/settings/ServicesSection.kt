package dev.modforge.ui.settings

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
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) "Свернуть" else "Развернуть")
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

    Service("GitHub", if (login.isBlank()) "Вход не выполнен" else "Вошли как $login · ветка ${settings.branch}") {
        if (login.isBlank()) {
            GitHubLoginPanel(settings) { login = settings.login }
        } else {
            TextButton(onClick = { settings.signOut(); login = "" }, enabled = !building) { Text("Выйти из GitHub") }
        }
        OutlinedTextField(
            value = branch,
            onValueChange = { branch = it; if (it.isNotBlank()) settings.branch = it },
            enabled = !building, singleLine = true, label = { Text("Ветка") },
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
                label = { Text("Репозиторий для $id") },
                supportingText = { if (bad) Text("Нужно «владелец/имя» или ссылка на репозиторий") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (building) Text("Пока идёт сборка, настройки закрыты", style = MaterialTheme.typography.bodySmall)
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
        "Индекс Minecraft",
        controls?.status ?: if (list.isEmpty()) "Не скачан" else "Скачано: ${list.size} · %.1f МБ".format(total),
    ) {
        list.forEach { item ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${item.title} · %.1f МБ".format(item.size / 1048576.0), Modifier.weight(1f))
                IconButton(onClick = { ask = item }, enabled = controls?.status == null) {
                    Icon(Icons.Rounded.Delete, "Удалить индекс ${item.title}")
                }
            }
        }
        if (controls != null) TextButton(onClick = controls.download) {
            Text("Скачать или обновить для этого проекта")
        } else Text(
            "Скачать или обновить можно из проекта: там известна версия игры.",
            style = MaterialTheme.typography.bodySmall,
        )
    }

    ask?.let { item ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Удалить индекс?") },
            text = { Text("${item.title}. Подсказки по классам игры пропадут, пока не скачаете снова.") },
            confirmButton = {
                TextButton(onClick = { item.file.delete(); ask = null; version++; controls?.changed?.invoke() }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Отмена") } },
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
    val status = until?.let { "Подписка до " + SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(it * 1000)) }
        ?: "Подписка не активна"

    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text("Поддержать проект")
            Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
