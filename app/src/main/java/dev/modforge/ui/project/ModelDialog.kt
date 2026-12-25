package dev.modforge.ui.project

import androidx.compose.foundation.background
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.GeneratedFile
import dev.modforge.generator.LangKind
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.ModelKind
import dev.modforge.generator.ModelWriter

@Composable
fun ModelDialog(
    mcVersion: String,
    modId: String,
    blockNames: List<String>,
    itemNames: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (List<GeneratedFile>, LangRequest?) -> String?,
) {
    var kind by remember { mutableStateOf(ModelKind.BLOCK_ALL) }
    var name by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val problem = if (name.isEmpty()) "Укажите имя" else ModelWriter.checkName(name)
    val langRequest = LangRequest(if (kind.isBlock) LangKind.BLOCK else LangKind.ITEM, name, en.trim(), ru.trim())
    val langProblem = LangWriter.checkRequest(langRequest)
    val files = if (problem == null) ModelWriter.build(modId, name, kind, mcVersion) else emptyList()
    val textures = if (problem == null) ModelWriter.textures(modId, name, kind) else emptyList()
    val names = if (kind.isBlock) blockNames else itemNames
    val hints = remember(name, names) { names.filter { name.isEmpty() || it.contains(name.lowercase()) }.take(24) }
    val prefix = "src/main/resources/assets/$modId/"

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().padding(12.dp),
        ) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Модель блока или предмета", style = MaterialTheme.typography.titleLarge)

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModelKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Имя (id без namespace)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Hints(hints) { name = it; error = null }

                LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })

                if (files.isNotEmpty()) {
                    Text("Будут созданы", style = MaterialTheme.typography.labelLarge)
                    Text(
                        files.joinToString("\n") { it.path.removePrefix(prefix) },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                    Text("Текстуры положите сами (PNG)", style = MaterialTheme.typography.labelLarge)
                    Text(
                        textures.joinToString("\n") { it.removePrefix(prefix) },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                    Text(
                        "Без текстуры в игре будет фиолетово-чёрная клетка.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val shown = error ?: problem ?: langProblem
                if (shown != null && name.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(
                        enabled = problem == null && langProblem == null,
                        onClick = {
                            val clash = files.firstOrNull { fileExists(it.path) }
                            error = if (clash != null) "Уже есть: ${clash.path.removePrefix(prefix)}" else onCreate(files, if (en.isBlank() && ru.isBlank()) null else langRequest)
                        },
                    ) { Text("Создать") }
                }
            }
        }
    }
}
