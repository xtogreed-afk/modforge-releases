package dev.modforge.ui.settings

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.modforge.ErrorLog
import dev.modforge.editor.Backup
import dev.modforge.editor.Trash
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun megabytes(bytes: Long) = "%.1f МБ".format(bytes / 1048576.0)

private fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

private class Trashed(val modId: String, val entry: Trash.Entry)

@Composable
fun TrashService(modId: String?, restored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf<Trashed?>(null) }
    val list by produceState(emptyList<Trashed>(), modId, version) {
        value = withContext(Dispatchers.IO) {
            (modId?.let { listOf(it) } ?: Trash.mods(context.filesDir))
                .flatMap { id -> Trash.of(context.filesDir, id).list().map { Trashed(id, it) } }
                .sortedByDescending { it.entry.deletedAt }
        }
    }
    val total = list.sumOf { it.entry.size }
    val date = remember { SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()) }

    fun run(message: String?, op: () -> Unit, done: () -> Unit = {}) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { op() }
                done()
                message?.let { toast(context, it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast(context, e.message ?: "Не получилось")
            }
            version++
        }
    }

    Service("Корзина", if (list.isEmpty()) "Пусто" else "Элементов: ${list.size} · ${megabytes(total)}") {
        list.take(100).forEach { item ->
            val e = item.entry
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(e.rel.substringAfterLast('/') + if (e.isDir) "/" else "")
                    Text(
                        "${item.modId}/${e.rel.substringBeforeLast('/', "")} · ${date.format(Date(e.deletedAt))}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = {
                    val root = File(File(context.filesDir, "projects"), item.modId)
                    run("Восстановлено", {
                        if (!root.isDirectory) throw IOException("Проекта ${item.modId} больше нет")
                        Trash.of(context.filesDir, item.modId).restore(e.id, root)
                    }, restored)
                }) { Icon(Icons.Rounded.Restore, "Восстановить ${e.rel}") }
                IconButton(onClick = { confirmRemove = item }) { Icon(Icons.Rounded.Delete, "Удалить навсегда ${e.rel}") }
            }
        }
        if (list.size > 100) Text("Показаны первые 100", style = MaterialTheme.typography.bodySmall)
        if (list.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text("Очистить корзину") }
    }

    confirmRemove?.let { item ->
        Confirm("Удалить навсегда?", item.entry.rel, onDismiss = { confirmRemove = null }) {
            confirmRemove = null
            run(null, { Trash.of(context.filesDir, item.modId).remove(item.entry.id) })
        }
    }
    if (confirmClear) Confirm(
        "Очистить корзину?", "Элементов: ${list.size}. Вернуть их будет нельзя.", onDismiss = { confirmClear = false },
    ) {
        confirmClear = false
        val mods = list.map { it.modId }.distinct()
        run(null, { mods.forEach { Trash.of(context.filesDir, it).clear() } })
    }
}

@Composable
private fun Confirm(title: String, text: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onOk) { Text("Удалить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun CacheService(busy: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    val size by produceState<Long?>(null, version, busy) {
        value = withContext(Dispatchers.IO) { context.cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }
    }

    Service("Кэш", size?.let { megabytes(it) } ?: "Считаю…") {
        Text("Временные файлы. Проекты, индекс и офлайн-MDK сюда не входят.", style = MaterialTheme.typography.bodySmall)
        TextButton(
            enabled = !busy && (size ?: 0L) > 0L,
            onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
                    version++
                }
            },
        ) { Text(if (busy) "Идёт загрузка индекса" else "Очистить") }
    }
}

@Composable
fun BackupService() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun write(uri: Uri) {
        busy = true
        job = scope.launch {
            try {
                val n = withContext(Dispatchers.IO) {
                    val out = context.contentResolver.openOutputStream(uri) ?: throw IOException("Не удалось открыть файл")
                    out.use { Backup.zip(File(context.filesDir, "projects"), it) { ensureActive() } }
                }
                toast(context, "Сохранено файлов: $n")
            } catch (e: Exception) {

                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                if (e is CancellationException) throw e
                toast(context, "Не удалось сделать копию: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) write(uri)
    }

    Service("Резервная копия", "Все проекты в один zip") {
        Text(
            "Копии сами сохраняются в «Загрузки/ModForge» при выходе из приложения (Android 10+). Без build и кэшей. Восстанавливать — распаковать архив вручную: " +
                "импорта проекта в приложении пока нет.",
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            try {
                picker.launch("modforge-backup-$day.zip")
            } catch (e: android.content.ActivityNotFoundException) {
                toast(context, "В системе нет окна выбора файлов")
            }
        }) { Text("Сохранить копию…") }
    }

    if (busy) AlertDialog(
        onDismissRequest = {},
        title = { Text("Копирую проекты…") },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { job?.cancel() }) { Text("Отмена") } },
    )
}

private fun version(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull() ?: "?"

@Composable
fun AboutService() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var reload by remember { mutableIntStateOf(0) }
    var show by remember { mutableStateOf(false) }
    val log = remember(reload) { ErrorLog.read(ErrorLog.file(context.filesDir)) }

    Service("О приложении", "ModForge ${version(context)}") {
        Column(Modifier.padding(bottom = 8.dp)) {
            Text("Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { show = true }, enabled = log.isNotEmpty()) {
                Text(if (log.isEmpty()) "Падений не записано" else "Журнал ошибок")
            }
        }
    }

    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text("Журнал ошибок") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(log, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(log)); toast(context, "Скопировано") }) { Text("Копировать") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { ErrorLog.file(context.filesDir).delete(); reload++; show = false }) { Text("Очистить") }
                TextButton(onClick = { show = false }) { Text("Закрыть") }
            }
        },
    )
}
