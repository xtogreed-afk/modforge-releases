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
import dev.modforge.data.Mc
import dev.modforge.generator.LangKind
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.RegDraft
import dev.modforge.generator.RegKind
import dev.modforge.generator.RegistryWriter

@Composable
private fun CheckRow(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CodeBox(text: String) {
    Text(
        text,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(10.dp),
    )
}

@Composable
fun RegistryDialog(
    mcVersion: String,
    modId: String,
    loaderId: String,
    mainClassPath: String?,
    registered: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (RegDraft, LangRequest?) -> String?,
) {
    var kind by remember { mutableStateOf(RegKind.BLOCK) }
    var name by remember { mutableStateOf("") }
    var hardness by remember { mutableStateOf("1.5") }
    var resistance by remember { mutableStateOf("6.0") }
    var light by remember { mutableStateOf("0") }
    var stack by remember { mutableStateOf("64") }
    var requiresTool by remember { mutableStateOf(false) }
    var blockItem by remember { mutableStateOf(true) }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val h = hardness.trim().replace(',', '.').toFloatOrNull()
    val r = resistance.trim().replace(',', '.').toFloatOrNull()
    val l = light.trim().toIntOrNull()
    val st = stack.trim().toIntOrNull()
    val draft = RegDraft(
        kind = kind,
        name = name.trim(),
        hardness = h ?: Float.NaN,
        resistance = r ?: Float.NaN,
        requiresTool = requiresTool,
        light = l ?: -1,
        blockItem = blockItem,
        maxStack = st ?: 0,
    )
    val langRequest = LangRequest(if (kind == RegKind.BLOCK) LangKind.BLOCK else LangKind.ITEM, name.trim(), en.trim(), ru.trim())
    val langProblem = LangWriter.checkRequest(langRequest)
    val problem: String? = when {
        !RegistryWriter.supports(loaderId) -> "Этот загрузчик пока не поддержан"
        mainClassPath == null -> "Не найден главный класс мода"
        name.isEmpty() -> "Укажите имя"
        name.trim() in registered -> "«${name.trim()}» уже зарегистрирован"
        kind == RegKind.BLOCK && (h == null || r == null || l == null) -> "Прочность, взрывоустойчивость и свет: числа"
        kind == RegKind.ITEM && st == null -> "Размер стопки: целое число"
        else -> RegistryWriter.validate(draft)
    } ?: langProblem

    val ok = name.isNotEmpty() && RegistryWriter.checkName(name.trim()) == null
    val regPath = mainClassPath?.let { RegistryWriter.path(it, kind) }
    val assets = "src/main/resources/assets/$modId"
    val hasModel = ok && if (kind == RegKind.BLOCK) fileExists("$assets/blockstates/${name.trim()}.json") else fileExists("$assets/models/item/${name.trim()}.json")
    val hasLoot = ok && fileExists("src/main/resources/data/$modId/${Mc.lootDir(mcVersion)}/blocks/${name.trim()}.json")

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
                Text("Регистрация в коде", style = MaterialTheme.typography.titleLarge)

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RegKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Имя (id без namespace)") },
                    supportingText = { Text("$modId:${name.ifEmpty { "<имя>" }}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == RegKind.BLOCK) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = hardness, onValueChange = { hardness = it; error = null },
                            label = { Text("Прочность") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = resistance, onValueChange = { resistance = it; error = null },
                            label = { Text("Взрывоуст.") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = light, onValueChange = { light = it; error = null },
                            label = { Text("Свет 0–15") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CheckRow(requiresTool, "Нужен подходящий инструмент, чтобы блок что-то выбросил") { requiresTool = it; error = null }
                    CheckRow(blockItem, "Предмет-блок (чтобы блок можно было получить и поставить)") { blockItem = it; error = null }
                } else {
                    OutlinedTextField(
                        value = stack, onValueChange = { stack = it; error = null },
                        label = { Text("Размер стопки 1–64") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })

                if (ok && regPath != null) {
                    Text("Будет изменено", style = MaterialTheme.typography.labelLarge)
                    CodeBox(
                        (if (fileExists(regPath)) "дополнить  " else "создать  ") + regPath.substringAfterLast('/') + "\n" +
                            "вызов в  " + mainClassPath.substringAfterLast('/'),
                    )
                    Text("Не обязательно для регистрации", style = MaterialTheme.typography.labelLarge)
                    Text(
                        buildString {
                            append(if (hasModel) "Модель: есть" else "Модель: нет, в игре будет фиолетово-чёрный куб")
                            if (kind == RegKind.BLOCK) append("\n").append(if (hasLoot) "Лут-таблица: есть" else "Лут-таблица: нет, блок ничего не выбросит")
                            append("\nРецепт: если нужен, создаётся отдельно")
                        },
                        style = MaterialTheme.typography.bodySmall,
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
                        onClick = { error = onCreate(draft, if (en.isBlank() && ru.isBlank()) null else langRequest) },
                    ) { Text("Создать") }
                }
            }
        }
    }
}
