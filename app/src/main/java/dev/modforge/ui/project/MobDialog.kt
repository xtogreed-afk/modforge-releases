package dev.modforge.ui.project

import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.asImageBitmap

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.modforge.generator.BbModel
import dev.modforge.generator.MobDraft
import dev.modforge.generator.MobWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_MODEL_BYTES = 4 * 1024 * 1024

@Composable
fun MobDialog(
    unsupported: String?,
    onDismiss: () -> Unit,
    onCreate: (MobDraft, BbModel, Pair<String, String>) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var model by remember { mutableStateOf<BbModel?>(null) }
    var name by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var hostile by remember { mutableStateOf(true) }
    var health by remember { mutableStateOf("20") }
    var damage by remember { mutableStateOf("3") }
    var speed by remember { mutableStateOf("0.25") }
    var drop by remember { mutableStateOf("") }
    var dropMin by remember { mutableStateOf("0") }
    var dropMax by remember { mutableStateOf("2") }
    var weight by remember { mutableStateOf("20") }
    var groupMin by remember { mutableStateOf("1") }
    var groupMax by remember { mutableStateOf("3") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(65536)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            require(out.size() <= MAX_MODEL_BYTES) { "Файл больше 4 МБ" }
                        }
                        out.toByteArray()
                    } ?: error("Не удалось открыть файл")
                    BbModel.parse(bytes.toString(Charsets.UTF_8))
                }
            }
            model = result.getOrNull()
            error = result.exceptionOrNull()?.let { it.message ?: "Не удалось прочитать модель" }
        }
    }

    fun draft(): MobDraft? {
        fun float(s: String) = s.trim().replace(',', '.').toFloatOrNull()
        fun int(s: String) = s.trim().toIntOrNull()
        return MobDraft(
            name.trim(), hostile, float(health) ?: return null, float(damage) ?: return null, float(speed) ?: return null,
            drop.trim(), int(dropMin) ?: return null, int(dropMax) ?: return null,
            int(weight) ?: return null, int(groupMin) ?: return null, int(groupMax) ?: return null,
        )
    }

    @Composable
    fun Field(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = true, onChange: (String) -> Unit) {
        OutlinedTextField(
            value = value, onValueChange = { onChange(it); error = null }, label = { Text(label) }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Ascii),
            modifier = modifier,
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        ToolSurface(onDismiss) {
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Конструктор мобов", style = MaterialTheme.typography.titleLarge)
                if (unsupported != null) {
                    Text(unsupported, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onDismiss) { Text("Закрыть") }
                    return@Column
                }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model == null) "Выбрать модель .bbmodel" else "Модель загружена · выбрать другую")
                }
                Text(
                    "В Blockbench: Modded Entity, Box UV. Кости с именами head, left_leg, right_leg, left_arm, right_arm будут двигаться.",
                    style = MaterialTheme.typography.bodySmall,
                )
                model?.let { m ->
                    MobPreview(m, ru.ifBlank { en.ifBlank { name.ifBlank { "Без имени" } } }, hostile, health, damage, speed)
                }
                Field("Имя (id), например stone_golem", name, number = false) { name = it }
                OutlinedTextField(en, { en = it }, label = { Text("Название по-английски") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ru, { ru = it }, label = { Text("Название по-русски") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = hostile, onClick = { hostile = true }, label = { Text("Враждебный") })
                    FilterChip(selected = !hostile, onClick = { hostile = false }, label = { Text("Мирный") })
                }
                Field("Здоровье (20 = 10 сердец)", health) { health = it }
                if (hostile) Field("Урон", damage) { damage = it }
                Field("Скорость (зомби 0.23)", speed) { speed = it }
                Field("Что выпадает, например minecraft:bone", drop, number = false) { drop = it }
                if (drop.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("От", dropMin, Modifier.weight(1f)) { dropMin = it }
                    Field("До", dropMax, Modifier.weight(1f)) { dropMax = it }
                }
                Field("Частота спавна (0 — только /summon)", weight) { weight = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field("Стая от", groupMin, Modifier.weight(1f)) { groupMin = it }
                    Field("до", groupMax, Modifier.weight(1f)) { groupMax = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(
                        enabled = model != null && name.isNotBlank(),
                        onClick = {
                            val d = draft()
                            val m = model
                            error = when {
                                d == null -> "Проверьте числа в полях"
                                m == null -> "Выберите модель"
                                else -> MobWriter.validate(d) ?: onCreate(d, m, en to ru)
                            }
                        },
                    ) { Text("Создать") }
                }
            }
        }
    }
}

@Composable
private fun MobPreview(model: BbModel, title: String, hostile: Boolean, health: String, damage: String, speed: String) {
    val texture = remember(model) {
        model.texture?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }?.asImageBitmap()
    }
    val box = remember(model) { model.size() }
    val hp = health.trim().replace(',', '.').toFloatOrNull() ?: 0f
    val hearts = (hp / 2).toInt().coerceIn(0, 10)
    Surface(
        shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (texture != null) {
                androidx.compose.foundation.Image(
                    texture, "Текстура модели", Modifier.size(96.dp),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
                )
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(if (hostile) "Враждебный" else "Мирный", style = MaterialTheme.typography.labelLarge)
            Text("♥".repeat(hearts) + if (hp > 20) "  ($health)" else "", color = MaterialTheme.colorScheme.error)
            Text(
                (if (hostile) "Урон $damage · " else "") + "скорость $speed · хитбокс ${box.first} × ${box.second}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
