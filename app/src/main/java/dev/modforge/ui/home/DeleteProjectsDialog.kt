package dev.modforge.ui.home

import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.modforge.data.Repository
import dev.modforge.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DeleteProjectsDialog(repo: Repository, ids: List<String>, names: List<String>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    if (busy) {
        AlertDialog(onDismissRequest = {}, title = { Text(tr("Удаляю…", "Deleting…")) }, text = { LinearProgressIndicator() }, confirmButton = {})
        return
    }
    val copy = if (android.os.Build.VERSION.SDK_INT >= 29) {
        tr("Перед этим копия всех проектов сохранится в «Загрузки/ModForge».", "A copy of all projects is saved to Downloads/ModForge first.")
    } else {
        tr("Отменить это будет нельзя.", "This can't be undone.")
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Удалить проекты: ${ids.size}?", "Delete projects: ${ids.size}?")) },
        text = { Text(names.joinToString() + "\n\n" + copy) },
        confirmButton = {
            TextButton(onClick = {
                busy = true
                scope.launch {
                    val error = withContext(Dispatchers.IO) { runCatching { repo.deleteProjects(ids) }.exceptionOrNull() }
                    if (error != null) {
                        val why = error.message ?: error.javaClass.simpleName
                        Toast.makeText(context, tr("Не получилось: $why", "Something went wrong: $why"), Toast.LENGTH_LONG).show()
                    }
                    onDone()
                }
            }) { Text(tr("Удалить", "Delete"), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Отмена", "Cancel")) } },
    )
}
