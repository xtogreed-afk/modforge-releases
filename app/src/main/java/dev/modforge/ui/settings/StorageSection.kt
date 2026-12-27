package dev.modforge.ui.settings

import dev.modforge.tr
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
import dev.modforge.Stats
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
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

private fun megabytes(bytes: Long) = tr("%.1f МБ", "%.1f MB").format(bytes / 1048576.0)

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
                toast(context, e.message ?: tr("Не получилось", "Something went wrong"))
            }
            version++
        }
    }

    Service(tr("Корзина", "Trash"), if (list.isEmpty()) tr("Пусто", "Empty") else tr("Элементов: ${list.size} · ${megabytes(total)}", "Items: ${list.size} · ${megabytes(total)}")) {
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
                    run(tr("Восстановлено", "Restored"), {
                        if (!root.isDirectory) throw IOException(tr("Проекта ${item.modId} больше нет", "Project ${item.modId} no longer exists"))
                        Trash.of(context.filesDir, item.modId).restore(e.id, root)
                    }, restored)
                }) { Icon(Icons.Rounded.Restore, tr("Восстановить ${e.rel}", "Restore ${e.rel}")) }
                IconButton(onClick = { confirmRemove = item }) { Icon(Icons.Rounded.Delete, tr("Удалить навсегда ${e.rel}", "Delete ${e.rel} permanently")) }
            }
        }
        if (list.size > 100) Text(tr("Показаны первые 100", "Showing the first 100"), style = MaterialTheme.typography.bodySmall)
        if (list.isNotEmpty()) TextButton(onClick = { confirmClear = true }) { Text(tr("Очистить корзину", "Empty Trash")) }
    }

    confirmRemove?.let { item ->
        Confirm(tr("Удалить навсегда?", "Delete permanently?"), item.entry.rel, onDismiss = { confirmRemove = null }) {
            confirmRemove = null
            run(null, { Trash.of(context.filesDir, item.modId).remove(item.entry.id) })
        }
    }
    if (confirmClear) Confirm(
        tr("Очистить корзину?", "Empty Trash?"), tr("Элементов: ${list.size}. Вернуть их будет нельзя.", "Items: ${list.size}. They can't be restored."), onDismiss = { confirmClear = false },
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
        confirmButton = { TextButton(onClick = onOk) { Text(tr("Удалить", "Delete")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } },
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

    Service(tr("Кэш", "Cache"), size?.let { megabytes(it) } ?: tr("Считаю…", "Calculating…")) {
        Text(tr("Временные файлы. Проекты, индекс и офлайн-MDK сюда не входят.", "Temporary files. Projects, the index and offline MDKs aren't included."), style = MaterialTheme.typography.bodySmall)
        TextButton(
            enabled = !busy && (size ?: 0L) > 0L,
            onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
                    version++
                }
            },
        ) { Text(if (busy) tr("Идёт загрузка индекса", "Index download in progress") else tr("Очистить", "Clear")) }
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
                    val out = context.contentResolver.openOutputStream(uri) ?: throw IOException(tr("Не удалось открыть файл", "Couldn't open the file"))
                    out.use { Backup.zip(File(context.filesDir, "projects"), it) { ensureActive() } }
                }
                toast(context, tr("Сохранено файлов: $n", "Files saved: $n"))
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                if (e is CancellationException) throw e
                toast(context, tr("Не удалось сделать копию: ${e.message ?: e.javaClass.simpleName}", "Couldn't make a backup: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) write(uri)
    }

    Service(tr("Резервная копия", "Backup"), tr("Все проекты в один zip", "All projects in one zip")) {
        Text(
            tr("Копии сами сохраняются в «Загрузки/ModForge» при выходе из приложения (Android 10+). Без build и кэшей. Восстановить можно через «Импорт проекта (.zip)» ", "Copies are saved to “Download/ModForge” automatically when you leave the app (Android 10+). Build folders and caches are excluded. Restore with “Import project (.zip)” ") +
                tr("в меню главного экрана.", "in the home screen menu."),
            style = MaterialTheme.typography.bodySmall,
        )
        TextButton(onClick = {
            val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            try {
                picker.launch("modforge-backup-$day.zip")
            } catch (e: android.content.ActivityNotFoundException) {
                toast(context, tr("В системе нет окна выбора файлов", "No file picker available on this system"))
            }
        }) { Text(tr("Сохранить копию…", "Save a copy…")) }
    }

    if (busy) AlertDialog(
        onDismissRequest = {},
        title = { Text(tr("Копирую проекты…", "Copying projects…")) },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { job?.cancel() }) { Text(tr("Отмена", "Cancel")) } },
    )
}

private fun version(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName
}.getOrNull() ?: "?"

private fun phoneInfo(context: Context): List<Pair<String, String>> {
    fun size(bytes: Long) = android.text.format.Formatter.formatShortFileSize(context, bytes)
    val memory = android.app.ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(memory)
    return listOf(
        tr("Модель", "Model") to "${Build.MANUFACTURER} ${Build.MODEL}",
        "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        tr("Процессор", "CPU") to Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        tr("Память", "RAM") to size(memory.totalMem),
        tr("Свободно на диске", "Free storage") to size(context.filesDir.usableSpace),
    )
}

@Composable
fun AboutService() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var reload by remember { mutableIntStateOf(0) }
    var show by remember { mutableStateOf(false) }
    val log = remember(reload) { ErrorLog.read(ErrorLog.file(context.filesDir)) }

    Service(tr("О приложении", "About"), "ModForge ${version(context)}") {
        Column(Modifier.padding(bottom = 8.dp)) {
            val phone = remember { phoneInfo(context) }
            Text(tr("О телефоне", "This phone"), style = MaterialTheme.typography.titleSmall)
            phone.forEach { (label, value) -> Text("$label: $value", style = MaterialTheme.typography.bodySmall) }

            var stats by remember { mutableStateOf(Stats.enabled(context)) }
            Row(
                Modifier.fillMaxWidth()
                    .toggleable(stats, role = Role.Switch) { stats = it; Stats.setEnabled(context.applicationContext, it) }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("Анонимная статистика", "Anonymous statistics"), Modifier.weight(1f))
                Switch(stats, onCheckedChange = null)
            }

            Text(tr("Что нового", "What's new"), style = MaterialTheme.typography.titleSmall)
            listOf(
                tr("Долгое нажатие на проект: выбор, экспорт и удаление.", "Long-press a project to select, export or delete."),
                tr("Обучение от создания проекта до сборки.", "A tutorial from creating a project to building it."),
                tr("Выбор языка и вход через GitHub при первом запуске.", "Language choice and GitHub sign-in on first launch."),
                tr("Анонимная статистика, её можно выключить.", "Anonymous statistics, which you can turn off."),
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { show = true }, enabled = log.isNotEmpty()) {
                Text(if (log.isEmpty()) tr("Падений не записано", "No crashes recorded") else tr("Журнал ошибок", "Error log"))
            }
        }
    }

    if (show) AlertDialog(
        onDismissRequest = { show = false },
        title = { Text(tr("Журнал ошибок", "Error log")) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text(log, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { clipboard.setText(AnnotatedString(log)); toast(context, tr("Скопировано", "Copied")) }) { Text(tr("Копировать", "Copy")) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { ErrorLog.file(context.filesDir).delete(); reload++; show = false }) { Text(tr("Очистить", "Clear")) }
                TextButton(onClick = { show = false }) { Text(tr("Закрыть", "Close")) }
            }
        },
    )
}
