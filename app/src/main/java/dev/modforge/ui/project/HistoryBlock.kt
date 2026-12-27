package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.build.AuthExpiredException
import dev.modforge.build.BuildException
import dev.modforge.build.BuildListener
import dev.modforge.build.GitHistory
import dev.modforge.build.HistoryItem
import dev.modforge.build.LogLine
import dev.modforge.build.StepState
import dev.modforge.support.SupportStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class HistMode { None, Runs, Backups }

private sealed class Load {
    object Idle : Load()
    object Loading : Load()
    class Error(val text: String) : Load()
    class Ready(val items: List<HistoryItem>) : Load()
}

private fun ago(iso: String): String = runCatching {
    android.text.format.DateUtils.getRelativeTimeSpanString(
        java.time.Instant.parse(iso).toEpochMilli(), System.currentTimeMillis(),
        android.text.format.DateUtils.MINUTE_IN_MILLIS,
    ).toString()
}.getOrDefault(iso.take(10))

@Composable
private fun HistoryRow(item: HistoryItem, onClick: () -> Unit) {
    val (mark, color) = when (item.ok) {
        true -> "✓" to MaterialTheme.colorScheme.primary
        false -> "✗" to MaterialTheme.colorScheme.error
        null -> "…" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(mark, color = color, style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(28.dp))
        Column {
            Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${ago(item.time)} · ${item.sha.take(7)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun HistoryBlock(st: RepoState, enabled: Boolean, onRestored: () -> Unit) {
    val ctx = LocalContext.current
    val subscribed = remember { SupportStore.isActive(ctx) }
    if (!subscribed) {
        SheetRow(
            Icons.Rounded.Lock, tr("История сборок и резервные копии", "Build history and backups"),
            tr("Открываются по подписке: «Поддержать проект» на главном экране", "Unlocked with a subscription: “Support the project” on the home screen"),
            enabled = false,
        )
        return
    }
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(HistMode.None) }
    var tick by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pick by remember { mutableStateOf<HistoryItem?>(null) }
    var lastSafety by remember { mutableStateOf<File?>(null) }

    val list by produceState<Load>(Load.Idle, mode, tick) {
        val cfg = st.remoteConfig()
        value = when {
            mode == HistMode.None -> Load.Idle
            cfg == null -> Load.Error(tr("Нужен вход в GitHub и репозиторий", "GitHub sign-in and a repository are required"))
            else -> {
                value = Load.Loading
                try {
                    Load.Ready(if (mode == HistMode.Runs) GitHistory.runs(cfg) else GitHistory.backups(cfg))
                } catch (e: AuthExpiredException) {
                    st.settings.signOut()
                    Load.Error(tr("Сессия GitHub истекла, войдите заново", "GitHub session expired, sign in again"))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BuildException) {
                    Load.Error(e.message ?: tr("Не вышло загрузить", "Couldn't load"))
                }
            }
        }
    }

    fun launchAction(action: suspend () -> String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            message = try {
                action()
            } catch (e: AuthExpiredException) {
                st.settings.signOut()
                tr("Сессия GitHub истекла, войдите заново", "GitHub session expired, sign in again")
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                e.message ?: tr("Не получилось", "Something went wrong")
            }
            busy = false
        }
    }

    fun backupNow() = launchAction {
        val cfg = st.remoteConfig() ?: throw BuildException(tr("Нужен вход в GitHub и репозиторий", "GitHub sign-in and a repository are required"))
        val listener = object : BuildListener {
            override fun log(line: LogLine) { message = line.text }
            override fun logAll(lines: List<LogLine>) {}
            override fun steps(steps: List<StepState>) {}
        }
        val p = GitHistory.backup(st.projectDir, st.modId, cfg, listener)
        tick++
        if (p.committed) tr("Копия сохранена: коммит ${p.sha.take(7)} в ветке ${GitHistory.BACKUP_BRANCH}", "Backup saved: commit ${p.sha.take(7)} in branch ${GitHistory.BACKUP_BRANCH}")
        else tr("Копия уже актуальна: проект совпадает с последней", "Backup is up to date: the project matches the latest one")
    }

    fun doRestore(item: HistoryItem) = launchAction {
        val cfg = st.remoteConfig() ?: throw BuildException(tr("Нужен вход в GitHub и репозиторий", "GitHub sign-in and a repository are required"))
        val rep = GitHistory.restore(cfg, item.sha, st.projectDir, st.modId, st.safetyDir)
        lastSafety = rep.safetyZip
        onRestored()
        tr("Проект возвращён к ${item.sha.take(7)}: записано файлов ${rep.written}, удалено ${rep.removed}", "Project restored to ${item.sha.take(7)}: files written ${rep.written}, deleted ${rep.removed}")
    }

    fun doUndo() {
        val zip = lastSafety ?: return
        launchAction {
            val rep = GitHistory.undo(st.projectDir, zip, st.safetyDir)
            lastSafety = null
            onRestored()
            tr("Возврат отменён: записано файлов ${rep.written}, удалено ${rep.removed}", "Restore undone: files written ${rep.written}, deleted ${rep.removed}")
        }
    }

    SheetRow(
        Icons.Rounded.History, tr("История сборок", "Build history"),
        if (mode == HistMode.Runs) tr("Нажмите на запись, чтобы вернуть проект к её состоянию", "Tap an entry to restore the project to that state") else tr("Последние запуски и возврат к любому", "Recent runs, restore any of them"),
        enabled = enabled && !busy,
        onClick = { mode = if (mode == HistMode.Runs) HistMode.None else HistMode.Runs },
    )
    SheetRow(
        Icons.Rounded.Backup, tr("Резервные копии", "Backups"),
        if (mode == HistMode.Backups) tr("Ветка ${GitHistory.BACKUP_BRANCH}: нажмите на запись, чтобы вернуть проект", "Branch ${GitHistory.BACKUP_BRANCH}: tap an entry to restore the project") else tr("Отдельная ветка ${GitHistory.BACKUP_BRANCH}, сборка не запускается", "Separate ${GitHistory.BACKUP_BRANCH} branch, no build is started"),
        enabled = enabled && !busy,
        onClick = { mode = if (mode == HistMode.Backups) HistMode.None else HistMode.Backups },
    )
    if (mode == HistMode.Backups) {
        SheetRow(Icons.Rounded.Save, tr("Сохранить копию сейчас", "Back up now"), enabled = enabled && !busy, onClick = ::backupNow)
    }
    if (mode != HistMode.None) {
        when (val l = list) {
            Load.Idle, Load.Loading -> Text(tr("Загружаю…", "Loading…"), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            is Load.Error -> Text(l.text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            is Load.Ready ->
                if (l.items.isEmpty()) {
                    Text(tr("Записей пока нет", "No entries yet"), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
                } else {
                    l.items.forEach { item -> HistoryRow(item) { if (enabled && !busy) pick = item } }
                }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
    message?.let {
        Text(it, Modifier.padding(horizontal = 24.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (lastSafety != null && !busy) {
        TextButton(onClick = ::doUndo, modifier = Modifier.padding(horizontal = 16.dp)) { Text(tr("Отменить возврат", "Undo restore")) }
    }

    pick?.let { item ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text(tr("Вернуть проект к ${item.sha.take(7)}?", "Restore project to ${item.sha.take(7)}?")) },
            text = {
                Text(
                    tr("«${item.title}»\n\nФайлы проекта заменятся состоянием этого коммита, лишние файлы удалятся. ", "“${item.title}”\n\nProject files will be replaced with this commit's state, and extra files will be deleted. ") +
                        tr("Перед этим текущий проект сохранится в копию на телефоне, и возврат можно будет отменить.", "The current project is first backed up on the phone, so you can undo the restore."),
                )
            },
            confirmButton = { TextButton(onClick = { pick = null; doRestore(item) }) { Text(tr("Вернуть", "Restore")) } },
            dismissButton = { TextButton(onClick = { pick = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}
