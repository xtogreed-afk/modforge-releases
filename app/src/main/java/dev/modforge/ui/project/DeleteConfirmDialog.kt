package dev.modforge.ui.project

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.modforge.build.DeleteConfirm

@Composable
fun DeleteConfirmDialog() {
    val r = DeleteConfirm.pending ?: return
    AlertDialog(
        onDismissRequest = { r.answer.complete(false) },
        title = { Text("Удалить файлы на GitHub?") },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(
                    if (r.paths.isEmpty()) "Не удалось прочитать состав ${r.repo}. Всё, чего нет в проекте, может удалиться из ветки."
                    else "В ${r.repo} есть файлы, которых нет в проекте (${r.paths.size}):\n\n" + r.paths.take(100).joinToString("\n") +
                        if (r.paths.size > 100) "\n…и ещё ${r.paths.size - 100}" else "",
                )
            }
        },
        confirmButton = { TextButton({ r.answer.complete(true) }) { Text("Удалить и отправить") } },
        dismissButton = { TextButton({ r.answer.complete(false) }) { Text("Отмена") } },
    )
}
