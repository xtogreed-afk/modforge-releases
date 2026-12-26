package dev.modforge.ui.home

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

class TransferActions(val import: () -> Unit, val export: (String) -> Unit)

@Composable
fun rememberProjectTransfer(repo: Repository, onImported: () -> Unit): TransferActions {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun launchWork(title: String, onError: () -> Unit, work: () -> String, after: () -> Unit) {
        busy = title
        scope.launch {
            try {
                say(withContext(Dispatchers.IO) { work() })
                after()
            } catch (e: Exception) {
                onError()
                say("Не получилось: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = null
            }
        }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) launchWork("Импортирую…", {}, {
            val input = context.contentResolver.openInputStream(uri) ?: throw IOException("не удалось открыть файл")
            val result = input.use { ProjectTransfer.import(it, repo.projectsRoot, context.cacheDir.parentFile!!) }
            val done = if (result.added.isEmpty()) emptyList() else listOf("Добавлено: " + result.added.joinToString())
            (done + result.skipped).joinToString("\n")
        }, onImported)
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        val id = exportId
        exportId = null
        if (uri != null && id != null) launchWork("Экспортирую…", {

            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }, {
            val out = context.contentResolver.openOutputStream(uri) ?: throw IOException("не удалось открыть файл")
            "Сохранено файлов: " + out.use { ProjectTransfer.export(repo.projectDir(id), it) }
        }, {})
    }

    busy?.let {
        AlertDialog(onDismissRequest = {}, title = { Text(it) }, text = { LinearProgressIndicator() }, confirmButton = {})
    }

    fun pick(open: () -> Unit) {
        try {
            open()
        } catch (e: ActivityNotFoundException) {
            say("В системе нет окна выбора файлов")
        }
    }
    return TransferActions(
        import = { pick { opener.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) } },
        export = { id -> exportId = id; pick { saver.launch("$id.zip") } },
    )
}
