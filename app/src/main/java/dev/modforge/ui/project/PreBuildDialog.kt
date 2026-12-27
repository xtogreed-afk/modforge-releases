package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.editor.FileProblems
import dev.modforge.editor.Severity

private sealed interface Row2 {
    class Head(val rel: String, val count: Int) : Row2
    class Item(val rel: String, val line: Int, val start: Int, val message: String, val error: Boolean) : Row2
}

@Composable
fun PreBuildProblemsDialog(
    files: List<FileProblems>,
    onOpen: (rel: String, offset: Int) -> Unit,
    onBuildAnyway: () -> Unit,
    onDismiss: () -> Unit,
) {
    val all = remember(files) { files.sumOf { it.items.size } }
    val errors = remember(files) { files.sumOf { f -> f.items.count { it.second.severity == Severity.ERROR } } }
    val rows = remember(files) {
        val out = ArrayList<Row2>()
        var shown = 0
        for (f in files) {
            if (shown >= 100) break
            out += Row2.Head(f.rel, f.items.size)
            for ((line, d) in f.items) {
                if (shown >= 100) break
                out += Row2.Item(f.rel, line, d.start, d.message, d.severity == Severity.ERROR)
                shown++
            }
        }
        out
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Найдены проблемы: $all", "Problems found: $all")) },
        text = {
            Column {
                Text(
                    (if (errors > 0) tr("Ошибок: $errors. ", "Errors: $errors. ") else "") +
                        tr("Сборка на GitHub с такими ошибками почти наверняка упадёт. Нажмите на пункт, чтобы перейти к месту.", "A GitHub build will almost certainly fail with these errors. Tap an item to jump to it."),
                    style = MaterialTheme.typography.bodySmall,
                )
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).padding(top = 8.dp)) {
                    items(rows.size) { idx ->
                        when (val r = rows[idx]) {
                            is Row2.Head -> Text(
                                "${r.rel} (${r.count})",
                                fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                            )
                            is Row2.Item -> Row(Modifier.fillMaxWidth().clickable { onOpen(r.rel, r.start) }.padding(vertical = 4.dp)) {
                                Text(
                                    "${r.line}",
                                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                                    color = if (r.error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.padding(end = 10.dp),
                                )
                                Text(r.message, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (all > 100) item {
                        Text(tr("…и ещё ${all - 100}", "…and ${all - 100} more"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Исправить", "Fix")) } },
        dismissButton = { TextButton(onClick = onBuildAnyway) { Text(tr("Всё равно собрать", "Build anyway")) } },
    )
}
