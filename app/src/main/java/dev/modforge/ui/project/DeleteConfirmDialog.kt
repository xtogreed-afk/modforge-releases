package dev.modforge.ui.project

import dev.modforge.tr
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
        title = { Text(tr("Удалить файлы на GitHub?", "Delete files on GitHub?")) },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(
                    if (r.paths.isEmpty()) tr("Не удалось прочитать состав ${r.repo}. Всё, чего нет в проекте, может удалиться из ветки.", "Couldn't read the contents of ${r.repo}. Anything not in the project may be deleted from the branch.")
                    else tr("В ${r.repo} есть файлы, которых нет в проекте (${r.paths.size}):\n\n", "${r.repo} has files that aren't in the project (${r.paths.size}):\n\n") + r.paths.take(100).joinToString("\n") +
                        if (r.paths.size > 100) tr("\n…и ещё ${r.paths.size - 100}", "\n…and ${r.paths.size - 100} more") else "",
                )
            }
        },
        confirmButton = { TextButton({ r.answer.complete(true) }) { Text(tr("Удалить и отправить", "Delete and push")) } },
        dismissButton = { TextButton({ r.answer.complete(false) }) { Text(tr("Отмена", "Cancel")) } },
    )
}
