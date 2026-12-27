package dev.modforge.ui.project

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.modforge.editor.Diagnosis
import dev.modforge.editor.Fix
import dev.modforge.editor.FixResult
import dev.modforge.editor.SourceRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class BuildDoctorActions(
    val diagnose: (List<String>) -> List<Diagnosis>,
    val apply: (Fix) -> FixResult,
    val undo: (FixResult) -> Boolean,
    val rebuild: () -> Unit,
)

private object DoctorMemory {
    var run by mutableStateOf(0L)
    var found by mutableStateOf<List<Diagnosis>?>(null)
    val done = mutableStateMapOf<String, FixResult>()

    fun enter(startedAt: Long) {
        if (run == startedAt) return
        run = startedAt
        found = null
        done.clear()
    }
}

@Composable
fun BuildDoctorCards(startedAt: Long, lines: List<String>, actions: BuildDoctorActions, onOpenSource: ((SourceRef) -> Unit)?) {
    val found by produceState(DoctorMemory.found.takeIf { DoctorMemory.run == startedAt }, startedAt, lines.size) {
        DoctorMemory.enter(startedAt)
        if (DoctorMemory.done.isEmpty()) {
            DoctorMemory.found = withContext(Dispatchers.Default) { runCatching { actions.diagnose(lines) }.getOrDefault(emptyList()) }
        }
        value = DoctorMemory.found
    }
    val items = found.orEmpty()
    if (items.isEmpty()) return

    Text(tr("Простыми словами", "In plain words"), style = MaterialTheme.typography.titleMediumEmphasized)
    items.forEach { d -> DoctorCard(d, actions, onOpenSource) }
    if (DoctorMemory.done.values.any { it.applied }) {
        Button(shapes = ButtonDefaults.shapes(), onClick = actions.rebuild, modifier = Modifier.fillMaxWidth()) { Text(tr("Собрать заново", "Rebuild")) }
    }
}

@Composable
private fun DoctorCard(d: Diagnosis, actions: BuildDoctorActions, onOpenSource: ((SourceRef) -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    val done = DoctorMemory.done[d.key]
    var failed by remember(d.key) { mutableStateOf<String?>(null) }
    Surface(shape = MaterialTheme.shapes.medium, color = cs.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.title, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(d.text, style = MaterialTheme.typography.bodySmall)
            val rel = d.rel
            if (rel != null) Text(
                rel.substringAfterLast('/') + (d.line?.let { tr(", строка $it", ", line $it") } ?: ""),
                style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
            )
            if (done != null) {
                Row {
                    Text("✓ ${done.message}", Modifier.weight(1f).padding(top = 12.dp), color = cs.primary, style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = {
                        if (actions.undo(done)) DoctorMemory.done.remove(d.key) else failed = tr("Отменить не удалось", "Couldn't undo")
                    }) { Text(tr("Отменить", "Undo")) }
                }
            } else {
                d.fixes.forEach { fix ->
                    Button(shapes = ButtonDefaults.shapes(), onClick = {
                        val r = actions.apply(fix)
                        if (r.applied) DoctorMemory.done[d.key] = r else failed = r.message
                    }) { Text(tr("Исправить: ${fix.label}", "Fix: ${fix.label}")) }
                }
                if (d.retry) Button(shapes = ButtonDefaults.shapes(), onClick = actions.rebuild) { Text(tr("Собрать ещё раз", "Build again")) }
            }
            failed?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.error) }
            val line = d.line
            if (rel != null && line != null && onOpenSource != null) {
                TextButton(onClick = { onOpenSource(SourceRef(rel, line, null, 0, 0)) }) { Text(tr("Открыть код", "Open code")) }
            }
        }
    }
}
