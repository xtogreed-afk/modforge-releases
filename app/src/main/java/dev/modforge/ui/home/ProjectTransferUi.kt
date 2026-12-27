package dev.modforge.ui.home

import dev.modforge.tr
import android.content.ActivityNotFoundException
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.modforge.data.Repository
import dev.modforge.editor.ProjectTransfer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

class TransferActions(val import: () -> Unit, val export: (List<String>) -> Unit)

@Composable
fun rememberProjectTransfer(repo: Repository, onImported: () -> Unit): TransferActions {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var exportIds by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun launchWork(title: String, onError: () -> Unit, work: () -> String, after: () -> Unit) {
        busy = title
        scope.launch {
            try {
                say(withContext(Dispatchers.IO) { work() })
                after()
            } catch (e: Exception) {
                onError()
                say(tr("Не получилось: ${e.message ?: e.javaClass.simpleName}", "Something went wrong: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                busy = null
            }
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) launchWork(tr("Импортирую…", "Importing…"), {}, {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("не удалось открыть файл", "couldn't open the file"))
            val result = input.use { ProjectTransfer.import(it, repo.projectsRoot, context.cacheDir.parentFile!!) }
            val done = if (result.added.isEmpty()) emptyList() else listOf(tr("Добавлено: ", "Added: ") + result.added.joinToString())
            (done + result.skipped).joinToString("\n")
        }, onImported)
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val ids = exportIds
        exportIds = null
        if (uri != null && ids != null) launchWork(tr("Экспортирую…", "Exporting…"), {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }, {
            val out = context.contentResolver.openOutputStream(uri) ?: throw IOException(tr("не удалось открыть файл", "couldn't open the file"))
            tr("Сохранено файлов: ", "Files saved: ") + out.use { ProjectTransfer.export(ids.map(repo::projectDir), it) }
        }, {})
    }

    busy?.let {
        AlertDialog(onDismissRequest = {}, title = { Text(it) }, text = { LinearProgressIndicator() }, confirmButton = {})
    }

    fun pick(open: () -> Unit) {
        try {
            open()
        } catch (e: ActivityNotFoundException) {
            say(tr("В системе нет окна выбора файлов", "No file picker available on this system"))
        }
    }
    return TransferActions(
        import = { pick { opener.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) } },
        export = { ids ->
            exportIds = ArrayList(ids)
            pick { saver.launch(if (ids.size == 1) "${ids[0]}.zip" else "modforge-projects.zip") }
        },
    )
}
