package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.LangKind
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.ModelWriter

@Composable
internal fun LangFields(en: String, ru: String, onEn: (String) -> Unit, onRu: (String) -> Unit) {
    Text(tr("Название в игре (необязательно)", "In-game name (optional)"), style = MaterialTheme.typography.labelLarge)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = en,
            onValueChange = onEn,
            label = { Text("English") },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            value = ru,
            onValueChange = onRu,
            label = { Text(tr("Русский", "Russian")) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun LangDialog(
    modId: String,
    blockNames: List<String>,
    itemNames: List<String>,
    onDismiss: () -> Unit,
    onCreate: (LangRequest) -> String?,
) {
    var kind by remember { mutableStateOf(LangKind.BLOCK) }
    var name by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val request = LangRequest(kind, name.trim(), en.trim(), ru.trim())
    val problem = when {
        name.isEmpty() -> tr("Укажите имя", "Enter a name")
        ModelWriter.checkName(name) != null -> ModelWriter.checkName(name)
        en.isBlank() && ru.isBlank() -> tr("Введите хотя бы одно название", "Enter at least one in-game name")
        else -> LangWriter.checkRequest(request)
    }
    val names = if (kind == LangKind.BLOCK) blockNames else itemNames
    val hints = remember(name, names) { names.filter { name.isEmpty() || it.contains(name.lowercase()) }.take(24) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Название в игре", "In-game name"), onDismiss, subtitle = tr("Русский и английский", "Russian and English")) { insets ->
            MfDraft(kind, name, en, ru)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LangKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text(tr("Имя (id без namespace)", "Name (id without namespace)")) },
                    supportingText = { Text(if (name.isEmpty()) tr("Ключ: ${kind.prefix}.$modId.<имя>", "Key: ${kind.prefix}.$modId.<name>") else LangWriter.key(kind, modId, name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Hints(hints) { name = it; error = null }

                LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })

                val shown = error ?: problem
                if (shown != null && name.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Сохранить", "Save"), enabled = problem == null) { error = onCreate(request) }
            }
        }
    }
}
