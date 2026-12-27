package dev.modforge.ui.home

import dev.modforge.tr
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.modforge.build.GitHubBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun RestoreDialog(onRestored: () -> Unit) {
    val context = LocalContext.current
    var found by remember { mutableStateOf(emptyList<GitHubBackup.Remote>()) }
    LaunchedEffect(Unit) {
        runCatching { dev.modforge.build.ReleasePublisher.start(context.applicationContext) }
        if (GitHubBackup.declined) return@LaunchedEffect
        found = withContext(Dispatchers.IO) { runCatching { GitHubBackup.missing(context) }.getOrDefault(emptyList()) }
    }
    if (found.isEmpty()) return
    AlertDialog(
        onDismissRequest = { GitHubBackup.declined = true; found = emptyList() },
        title = { Text(tr("Перенести проекты?", "Import projects?")) },
        text = { Text(tr("На GitHub есть копии, которых нет в приложении: ", "GitHub has backups that aren't in the app: ") + found.joinToString { it.modId }) },
        confirmButton = {
            TextButton(onClick = {
                GitHubBackup.restoreAsync(context, found, onRestored)
                found = emptyList()
            }) { Text(tr("Перенести", "Import")) }
        },
        dismissButton = { TextButton(onClick = { GitHubBackup.declined = true; found = emptyList() }) { Text(tr("Не сейчас", "Not now")) } },
    )
}
