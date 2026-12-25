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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.AdvDraft
import dev.modforge.generator.AdvFrame
import dev.modforge.generator.AdvText
import dev.modforge.generator.AdvTrigger
import dev.modforge.generator.AdvancementWriter
import dev.modforge.generator.CommonItems

@Composable
fun AdvancementDialog(
    mcVersion: String,
    modId: String,

    existing: List<String>,
    modItems: List<String>,
    modBlocks: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (AdvDraft, AdvText, AdvText) -> String?,
) {
    var name by remember { mutableStateOf("") }
    var parent by remember { mutableStateOf(existing.firstOrNull()?.let { "$modId:$it" } ?: "") }
    var trigger by remember { mutableStateOf(AdvTrigger.INVENTORY) }
    var target by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("minecraft:diamond") }
    var frame by remember { mutableStateOf(AdvFrame.TASK) }
    var toast by remember { mutableStateOf(true) }
    var announce by remember { mutableStateOf(true) }
    var hidden by remember { mutableStateOf(false) }
    var xp by remember { mutableStateOf("0") }
    var titleEn by remember { mutableStateOf("") }
    var descEn by remember { mutableStateOf("") }
    var titleRu by remember { mutableStateOf("") }
    var descRu by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val draft = AdvDraft(
        name = name.trim(), parent = parent.trim(), trigger = trigger, target = target.trim(), icon = icon.trim(),
        frame = frame, toast = toast, announce = announce, hidden = hidden, experience = xp.trim().toIntOrNull() ?: -1,
    )
    val en = AdvText(titleEn, descEn)
    val ru = AdvText(titleRu, descRu)
    val rel = AdvancementWriter.relativePath(modId, mcVersion, name.trim())
    val validation = AdvancementWriter.validate(draft)
    val preview = if (validation == null) AdvancementWriter.build(modId, mcVersion, draft) else ""

    val problem: String? = when {
        name.isEmpty() -> "Укажите имя"
        validation != null -> validation
        fileExists(rel) -> "Такой файл уже есть"
        else -> AdvancementWriter.checkTexts(en, ru)
    }

    val targetPool = remember(modItems, modBlocks, trigger) {
        when (trigger) {
            AdvTrigger.PLACED -> modBlocks.map { "$modId:$it" }
            AdvTrigger.INVENTORY, AdvTrigger.CONSUME -> modItems + modBlocks.map { "$modId:$it" }
            else -> emptyList()
        }
    }
    val typed = target.trim().lowercase()
    val targetHints = (targetPool + if (trigger == AdvTrigger.PLACED || trigger == AdvTrigger.KILLED) emptyList() else CommonItems.vanilla.filter { !it.startsWith("#") })
        .distinct().filter { typed.isEmpty() || it.contains(typed) }.take(24)
    val iconTyped = icon.trim().lowercase()
    val iconHints = (modItems + CommonItems.vanilla.filter { !it.startsWith("#") })
        .distinct().filter { iconTyped.isEmpty() || it.contains(iconTyped) }.take(24)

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
                Text("Достижение", style = MaterialTheme.typography.titleLarge)

                OutlinedTextField(
                    value = name, onValueChange = { name = it; error = null },
                    label = { Text("Имя (id без namespace)") },
                    supportingText = { Text(rel.removePrefix("src/main/resources/")) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = parent, onValueChange = { parent = it; error = null },
                    label = { Text("Родитель (пусто — корневое)") },
                    supportingText = { Text(if (parent.isBlank()) "Корневое: вкладка со своим фоном" else "namespace:имя достижения") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Hints(existing.map { "$modId:$it" }) { parent = it; error = null }

                Text("Когда выдаётся", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvTrigger.values().forEach { t ->
                        FilterChip(selected = t == trigger, onClick = { trigger = t; target = ""; error = null }, label = { Text(t.label) })
                    }
                }
                trigger.targetLabel?.let { label ->
                    OutlinedTextField(
                        value = target, onValueChange = { target = it; error = null },
                        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Hints(targetHints) { target = it; error = null }
                }

                OutlinedTextField(
                    value = icon, onValueChange = { icon = it; error = null },
                    label = { Text("Значок (предмет)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                Hints(iconHints) { icon = it; error = null }

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdvFrame.values().forEach { f ->
                        FilterChip(selected = f == frame, onClick = { frame = f; error = null }, label = { Text(f.label) })
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = toast, onCheckedChange = { toast = it })
                    Text("Всплывающее окно", style = MaterialTheme.typography.bodyMedium)
                    Checkbox(checked = announce, onCheckedChange = { announce = it })
                    Text("Сообщение в чат", style = MaterialTheme.typography.bodyMedium)
                    Checkbox(checked = hidden, onCheckedChange = { hidden = it })
                    Text("Скрытое", style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    value = xp, onValueChange = { xp = it.filter(Char::isDigit).take(6); error = null },
                    label = { Text("Награда: опыт") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Тексты (хотя бы один язык, оба поля)", style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(value = titleEn, onValueChange = { titleEn = it; error = null }, label = { Text("Title (English)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = descEn, onValueChange = { descEn = it; error = null }, label = { Text("Description (English)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = titleRu, onValueChange = { titleRu = it; error = null }, label = { Text("Название (русский)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = descRu, onValueChange = { descRu = it; error = null }, label = { Text("Описание (русский)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                if (preview.isNotEmpty()) {
                    Text(
                        preview,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    )
                }

                val shown = error ?: problem
                if (shown != null && name.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(
                        enabled = problem == null,
                        onClick = { error = onCreate(draft, en, ru) },
                    ) { Text("Создать") }
                }
            }
        }
    }
}
