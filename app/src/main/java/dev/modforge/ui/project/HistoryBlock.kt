package dev.modforge.ui.project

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
internal fun HistoryBlock(st: BarState, enabled: Boolean, onRestored: () -> Unit) {

    val ctx = LocalContext.current
    val subscribed = remember { SupportStore.isActive(ctx) }
    if (!subscribed) {
        SheetRow(
            Icons.Rounded.Lock, "История сборок и резервные копии",
            "Открываются по подписке: «Поддержать проект» на главном экране",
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
            cfg == null -> Load.Error("Нужен вход в GitHub и репозиторий")
            else -> {
                value = Load.Loading
                try {
                    Load.Ready(if (mode == HistMode.Runs) GitHistory.runs(cfg) else GitHistory.backups(cfg))
                } catch (e: AuthExpiredException) {
                    st.settings.signOut()
                    Load.Error("Сессия GitHub истекла, войди заново")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BuildException) {
                    Load.Error(e.message ?: "Не вышло загрузить")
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
                "Сессия GitHub истекла, войди заново"
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                e.message ?: "Не получилось"
            }
            busy = false
        }
    }

    fun backupNow() = launchAction {
        val cfg = st.remoteConfig() ?: throw BuildException("Нужен вход в GitHub и репозиторий")
        val listener = object : BuildListener {
            override fun log(line: LogLine) { message = line.text }
            override fun logAll(lines: List<LogLine>) {}
            override fun steps(steps: List<StepState>) {}
        }
        val p = GitHistory.backup(st.projectDir, st.modId, cfg, listener)
        tick++
        if (p.committed) "Копия сохранена: коммит ${p.sha.take(7)} в ветке ${GitHistory.BACKUP_BRANCH}"
        else "Копия уже актуальна: проект совпадает с последней"
    }

    fun doRestore(item: HistoryItem) = launchAction {
        val cfg = st.remoteConfig() ?: throw BuildException("Нужен вход в GitHub и репозиторий")
        val rep = GitHistory.restore(cfg, item.sha, st.projectDir, st.modId, st.safetyDir)
        lastSafety = rep.safetyZip
        onRestored()
        "Проект возвращён к ${item.sha.take(7)}: записано файлов ${rep.written}, удалено ${rep.removed}"
    }

    fun doUndo() {
        val zip = lastSafety ?: return
        launchAction {
            val rep = GitHistory.undo(st.projectDir, zip, st.safetyDir)
            lastSafety = null
            onRestored()
            "Возврат отменён: записано файлов ${rep.written}, удалено ${rep.removed}"
        }
    }

    SheetRow(
        Icons.Rounded.History, "История сборок",
        if (mode == HistMode.Runs) "Нажми на запись, чтобы вернуть проект к её состоянию" else "Последние запуски и возврат к любому",
        enabled = enabled && !busy,
        onClick = { mode = if (mode == HistMode.Runs) HistMode.None else HistMode.Runs },
    )
    SheetRow(
        Icons.Rounded.Backup, "Резервные копии",
        if (mode == HistMode.Backups) "Ветка ${GitHistory.BACKUP_BRANCH}: нажми на запись, чтобы вернуть проект" else "Отдельная ветка ${GitHistory.BACKUP_BRANCH}, сборка не запускается",
        enabled = enabled && !busy,
        onClick = { mode = if (mode == HistMode.Backups) HistMode.None else HistMode.Backups },
    )
    if (mode == HistMode.Backups) {
        SheetRow(Icons.Rounded.Save, "Сохранить копию сейчас", enabled = enabled && !busy, onClick = ::backupNow)
    }
    if (mode != HistMode.None) {
        when (val l = list) {
            Load.Idle, Load.Loading -> Text("Загружаю…", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            is Load.Error -> Text(l.text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            is Load.Ready ->
                if (l.items.isEmpty()) {
                    Text("Записей пока нет", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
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
        TextButton(onClick = ::doUndo, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Отменить возврат") }
    }

    pick?.let { item ->
        AlertDialog(
            onDismissRequest = { pick = null },
            title = { Text("Вернуть проект к ${item.sha.take(7)}?") },
            text = {
                Text(
                    "«${item.title}»\n\nФайлы проекта заменятся состоянием этого коммита, лишние файлы удалятся. " +
                        "Перед этим текущий проект сохранится в копию на телефоне, и возврат можно будет отменить.",
                )
            },
            confirmButton = { TextButton(onClick = { pick = null; doRestore(item) }) { Text("Вернуть") } },
            dismissButton = { TextButton(onClick = { pick = null }) { Text("Отмена") } },
        )
    }
}
