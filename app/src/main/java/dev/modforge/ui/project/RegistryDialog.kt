package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
            .clip(MaterialTheme.shapes.small)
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
        !RegistryWriter.supports(loaderId) -> tr("Этот загрузчик пока не поддержан", "This loader isn't supported yet")
        mainClassPath == null -> tr("Не найден главный класс мода", "Mod main class not found")
        name.isEmpty() -> tr("Укажите имя", "Enter a name")
        name.trim() in registered -> tr("«${name.trim()}» уже зарегистрирован", "“${name.trim()}” is already registered")
        kind == RegKind.BLOCK && (h == null || r == null || l == null) -> tr("Прочность, взрывоустойчивость и свет: числа", "Hardness, blast resistance and light must be numbers")
        kind == RegKind.ITEM && st == null -> tr("Размер стопки: целое число", "Stack size must be a whole number")
        else -> RegistryWriter.validate(draft)
    } ?: langProblem

    val ok = name.isNotEmpty() && RegistryWriter.checkName(name.trim()) == null
    val regPath = mainClassPath?.let { RegistryWriter.path(it, kind) }
    val assets = "src/main/resources/assets/$modId"
    val hasModel = ok && if (kind == RegKind.BLOCK) fileExists("$assets/blockstates/${name.trim()}.json") else fileExists("$assets/models/item/${name.trim()}.json")
    val hasLoot = ok && fileExists("src/main/resources/data/$modId/${Mc.lootDir(mcVersion)}/blocks/${name.trim()}.json")

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Регистрация в коде", "Register in code"), onDismiss, subtitle = tr("Java-код для нового объекта", "Java code for a new object")) { insets ->
            MfDraft(kind, name, hardness, resistance, light, stack, requiresTool, blockItem, en, ru)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RegKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text(tr("Имя (id без namespace)", "Name (id without namespace)")) },
                    supportingText = { Text(tr("$modId:${name.ifEmpty { "<имя>" }}", "$modId:${name.ifEmpty { "<name>" }}")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == RegKind.BLOCK) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = hardness, onValueChange = { hardness = it; error = null },
                            label = { Text(tr("Прочность", "Hardness")) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = resistance, onValueChange = { resistance = it; error = null },
                            label = { Text(tr("Взрывоуст.", "Blast res.")) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = light, onValueChange = { light = it; error = null },
                            label = { Text(tr("Свет 0–15", "Light 0–15")) }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    CheckRow(requiresTool, tr("Нужен подходящий инструмент, чтобы блок что-то выбросил", "Requires the correct tool to drop anything")) { requiresTool = it; error = null }
                    CheckRow(blockItem, tr("Предмет-блок (чтобы блок можно было получить и поставить)", "Block item (so the block can be obtained and placed)")) { blockItem = it; error = null }
                } else {
                    OutlinedTextField(
                        value = stack, onValueChange = { stack = it; error = null },
                        label = { Text(tr("Размер стопки 1–64", "Stack size 1–64")) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })

                if (ok && regPath != null) {
                    Text(tr("Будет изменено", "Will be changed"), style = MaterialTheme.typography.labelLarge)
                    CodeBox(
                        (if (fileExists(regPath)) tr("дополнить  ", "update     ") else tr("создать  ", "create     ")) + regPath.substringAfterLast('/') + "\n" +
                            tr("вызов в  ", "call in    ") + mainClassPath.substringAfterLast('/'),
                    )
                    Text(tr("Не обязательно для регистрации", "Not required for registration"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        buildString {
                            append(if (hasModel) tr("Модель: есть", "Model: yes") else tr("Модель: нет, в игре будет фиолетово-чёрный куб", "Model: none, you'll see a purple-and-black cube in game"))
                            if (kind == RegKind.BLOCK) append("\n").append(if (hasLoot) tr("Лут-таблица: есть", "Loot table: yes") else tr("Лут-таблица: нет, блок ничего не выбросит", "Loot table: none, the block will drop nothing"))
                            append(tr("\nРецепт: если нужен, создаётся отдельно", "\nRecipe: create separately if needed"))
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val shown = error ?: problem
                if (shown != null && name.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Создать", "Create"), enabled = problem == null) { error = onCreate(draft, if (en.isBlank() && ru.isBlank()) null else langRequest) }
            }
        }
    }
}
