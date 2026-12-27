package dev.modforge.ui.project

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.modforge.editor.FirstModState
import dev.modforge.editor.FirstStep

class FirstModPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("first_mod", Context.MODE_PRIVATE)
    private var hiddenState by mutableStateOf(prefs.getBoolean("hidden", false))

    var hidden: Boolean
        get() = hiddenState
        set(v) { hiddenState = v; prefs.edit().putBoolean("hidden", v).apply() }

    fun played(modId: String) = prefs.getBoolean("played_$modId", false)
    fun setPlayed(modId: String) = prefs.edit().putBoolean("played_$modId", true).apply()
}

@Composable
fun FirstModCard(state: FirstModState, onStep: (FirstStep) -> Unit, onPlayed: () -> Unit, onHide: () -> Unit, large: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    var all by rememberSaveable { mutableStateOf(false) }
    val step = state.current
    val total = FirstStep.values().size
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        shape = MaterialTheme.shapes.medium, color = cs.secondaryContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                if (step == null) tr("Первый мод готов!", "Your first mod is ready!") else tr("Первый мод: шаг ${step.ordinal + 1} из $total", "First mod: step ${step.ordinal + 1} of $total"),
                style = MaterialTheme.typography.labelMedium,
            )
            LinearProgressIndicator(progress = { state.done.size / total.toFloat() }, modifier = Modifier.fillMaxWidth())
            if (all) FirstStep.values().forEach {
                Text(
                    (if (it in state.done) "✓ " else "${it.ordinal + 1}. ") + it.title,
                    style = if (it == step) MaterialTheme.typography.bodySmallEmphasized else MaterialTheme.typography.bodySmall,
                )
            }
            if (step != null) {
                Text(step.title, style = if (large) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.titleSmallEmphasized)
                val noModel = step == FirstStep.TEXTURE && state.needsModel
                Text(
                    if (noModel) tr("У «${state.item}» ещё нет модели. Создайте её, потом нарисуйте текстуру с тем же именем.", "“${state.item}” has no model yet. Create one, then draw a texture with the same name.") else step.hint,
                    style = if (large) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                )
            }
            if (large && step != null) Button(
                shapes = ButtonDefaults.shapes(), onClick = { onStep(step) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (step == FirstStep.TEXTURE && state.needsModel) tr("Создать модель", "Create model") else step.action)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { all = !all }) { Text(if (all) tr("Свернуть", "Collapse") else tr("Все шаги", "All steps")) }
                TextButton(onClick = onHide) { Text(if (step == null) tr("Закрыть", "Close") else tr("Скрыть", "Hide")) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    if (!large && step != null) Button(shapes = ButtonDefaults.shapes(), onClick = { onStep(step) }) {
                        Text(if (step == FirstStep.TEXTURE && state.needsModel) tr("Создать модель", "Create model") else step.action)
                    }
                    if (step == FirstStep.PLAY) TextButton(onClick = onPlayed) { Text(tr("Проверил", "I tested it")) }
                }
            }
        }
    }
}
