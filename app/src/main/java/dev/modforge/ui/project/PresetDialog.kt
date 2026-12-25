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
import dev.modforge.generator.BlockClass
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.PresetDraft
import dev.modforge.generator.PresetKind
import dev.modforge.generator.PresetWriter
import dev.modforge.generator.RecipeWriter
import dev.modforge.generator.RegistryWriter
import dev.modforge.generator.WorldGenWriter

private val COMMON_BASES = listOf(
    "minecraft:stone", "minecraft:cobblestone", "minecraft:stone_bricks", "minecraft:bricks",
    "minecraft:oak_planks", "minecraft:sandstone", "minecraft:deepslate_bricks",
)

private val COMMON_DROPS = listOf(
    "minecraft:diamond", "minecraft:emerald", "minecraft:redstone", "minecraft:lapis_lazuli", "minecraft:coal",
)

@Composable
private fun PresetCheck(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PresetCode(text: String) {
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
private fun NumberField(value: String, label: String, decimal: Boolean = false, modifier: Modifier = Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
fun PresetDialog(
    mcVersion: String,
    modId: String,
    loaderId: String,
    mainClassPath: String?,
    registered: List<String>,

    blocks: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (PresetDraft, LangRequest?) -> String?,
    initial: PresetKind = PresetKind.ORE,
) {
    var kind by remember { mutableStateOf(initial) }
    var name by remember { mutableStateOf("") }
    var base by remember { mutableStateOf("minecraft:stone") }
    var drop by remember { mutableStateOf("minecraft:diamond") }
    var dropMin by remember { mutableStateOf("1") }
    var dropMax by remember { mutableStateOf("1") }
    var vein by remember { mutableStateOf("8") }
    var veins by remember { mutableStateOf("8") }
    var minY by remember { mutableStateOf("-64") }
    var maxY by remember { mutableStateOf("64") }
    var nutrition by remember { mutableStateOf("4") }
    var saturation by remember { mutableStateOf("0.3") }
    var alwaysEdible by remember { mutableStateOf(false) }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun i(s: String) = s.trim().toIntOrNull()
    fun f(s: String) = s.trim().replace(',', '.').toFloatOrNull()

    val numbersOk = when (kind) {
        PresetKind.ORE -> listOf(dropMin, dropMax, vein, veins, minY, maxY).all { i(it) != null }
        PresetKind.FOOD -> i(nutrition) != null && f(saturation) != null
        else -> true
    }
    val draft = PresetDraft(
        kind = kind,
        name = name.trim(),
        base = base.trim(),
        dropItem = drop.trim(),
        dropMin = i(dropMin) ?: 0,
        dropMax = i(dropMax) ?: 0,
        veinSize = i(vein) ?: 0,
        veinsPerChunk = i(veins) ?: 0,
        minY = i(minY) ?: 0,
        maxY = i(maxY) ?: 0,
        nutrition = i(nutrition) ?: -1,
        saturation = f(saturation) ?: Float.NaN,
        alwaysEdible = alwaysEdible,
    )
    val langRequest = LangRequest(
        if (kind.isBlock) dev.modforge.generator.LangKind.BLOCK else dev.modforge.generator.LangKind.ITEM,
        name.trim(), en.trim(), ru.trim(),
    )

    val baseProblem = if (kind == PresetKind.STAIRS || kind == PresetKind.SLAB) {
        val n = RecipeWriter.normalize(base)
        val ns = n.substringBefore(':')
        when {
            ns != "minecraft" && ns != modId -> "Основа: только блок игры (minecraft:...) или блок этого мода ($modId:...)"
            kind == PresetKind.STAIRS && ns == modId && n.substringAfter(':') !in blocks -> "Основа «${n.substringAfter(':')}» не зарегистрирована в коде"
            else -> null
        }
    } else null

    val validation = PresetWriter.validate(draft)
    val plan = if (name.isNotEmpty() && numbersOk && validation == null && baseProblem == null) {
        runCatching { PresetWriter.build(modId, mcVersion, loaderId, draft) }.getOrNull()
    } else null
    val existing = plan?.files?.map { it.path }?.filter(fileExists).orEmpty()

    val problem: String? = when {
        !RegistryWriter.supports(loaderId) -> "Этот загрузчик пока не поддержан"
        mainClassPath == null -> "Не найден главный класс мода"
        name.isEmpty() -> "Укажите имя"
        name.trim() in registered -> "«${name.trim()}» уже зарегистрирован"
        !numbersOk -> "Числа: целые (насыщение с точкой)"
        baseProblem != null -> baseProblem
        validation != null -> validation
        existing.isNotEmpty() -> "Файл уже есть: ${existing.first()}"
        else -> null
    } ?: LangWriter.checkRequest(langRequest)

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
                Text("Готовые заготовки", style = MaterialTheme.typography.titleLarge)

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PresetKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }
                Text(kind.hint, style = MaterialTheme.typography.bodySmall)

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Имя (id без namespace)") },
                    supportingText = { Text("$modId:${name.ifEmpty { "<имя>" }}") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                when (kind) {
                    PresetKind.ORE -> {
                        OutlinedTextField(
                            value = drop, onValueChange = { drop = it; error = null },
                            label = { Text("Что выпадает") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            COMMON_DROPS.forEach { id ->
                                FilterChip(selected = drop.trim() == id, onClick = { drop = id; error = null }, label = { Text(id.substringAfter(':')) })
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            NumberField(dropMin, "Мин.", modifier = Modifier.weight(1f)) { dropMin = it; error = null }
                            NumberField(dropMax, "Макс.", modifier = Modifier.weight(1f)) { dropMax = it; error = null }
                        }
                        Text("Генерация в мире", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            NumberField(vein, "Размер жилы", modifier = Modifier.weight(1f)) { vein = it; error = null }
                            NumberField(veins, "Жил на чанк", modifier = Modifier.weight(1f)) { veins = it; error = null }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            NumberField(minY, "Высота от", modifier = Modifier.weight(1f)) { minY = it; error = null }
                            NumberField(maxY, "Высота до", modifier = Modifier.weight(1f)) { maxY = it; error = null }
                        }
                    }
                    PresetKind.SLAB, PresetKind.STAIRS -> {
                        OutlinedTextField(
                            value = base, onValueChange = { base = it; error = null },
                            label = { Text("Блок-основа (рецепт и текстура)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            COMMON_BASES.forEach { id ->
                                FilterChip(selected = base.trim() == id, onClick = { base = id; error = null }, label = { Text(id.substringAfter(':')) })
                            }
                            blocks.forEach { n ->
                                FilterChip(selected = base.trim() == "$modId:$n", onClick = { base = "$modId:$n"; error = null }, label = { Text(n) })
                            }
                        }
                    }
                    PresetKind.FOOD -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            NumberField(nutrition, "Сытность 0–20", modifier = Modifier.weight(1f)) { nutrition = it; error = null }
                            NumberField(saturation, "Насыщение", decimal = true, modifier = Modifier.weight(1f)) { saturation = it; error = null }
                        }
                        PresetCheck(alwaysEdible, "Можно есть при полной сытости") { alwaysEdible = it; error = null }
                    }
                }

                LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })

                if (plan != null && mainClassPath != null) {
                    Text("Будет создано", style = MaterialTheme.typography.labelLarge)
                    val reg = plan.reg
                    PresetCode(
                        buildString {
                            append("код      ").append(RegistryWriter.path(mainClassPath, reg.kind).substringAfterLast('/')).append('\n')
                            if (plan.oreGen != null && WorldGenWriter.usesJavaHook(loaderId)) {
                                append("код      ").append(WorldGenWriter.CLASS).append(".java\n")
                            }
                            plan.files.forEach { append("файл     ").append(it.path.removePrefix("src/main/resources/")).append('\n') }
                        }.trimEnd(),
                    )
                    if (reg.blockClass == BlockClass.STAIRS) {
                        Text("Лестница строится из блока ${reg.baseBlock}.", style = MaterialTheme.typography.bodySmall)
                    }
                    if (plan.needsTexture.isNotEmpty()) {
                        Text("Нарисуйте текстуру (Редактор текстур):", style = MaterialTheme.typography.labelLarge)
                        PresetCode(plan.needsTexture.joinToString("\n") { it.removePrefix("src/main/resources/") })
                    }
                    plan.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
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
