package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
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
                            require(out.size() <= MAX_MODEL_BYTES) { tr("Файл больше 4 МБ", "File is larger than 4 MB") }
                        }
                        out.toByteArray()
                    } ?: error(tr("Не удалось открыть файл", "Couldn't open the file"))
                    BbModel.parse(bytes.toString(Charsets.UTF_8))
                }
            }
            model = result.getOrNull()
            error = result.exceptionOrNull()?.let { it.message ?: tr("Не удалось прочитать модель", "Couldn't read the model") }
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
        MfScreen(tr("Конструктор мобов", "Mob builder"), onDismiss, subtitle = tr("Модель, поведение и появление", "Model, behavior and spawning")) { insets ->
            MfDraft(model, name, en, ru, hostile, health, damage, speed, drop, dropMin, dropMax, weight, groupMin, groupMax)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (unsupported != null) {
                    Text(unsupported, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onDismiss) { Text(tr("Закрыть", "Close")) }
                    return@Column
                }
                OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model == null) tr("Выбрать модель .bbmodel", "Choose .bbmodel model") else tr("Модель загружена · выбрать другую", "Model loaded · choose another"))
                }
                Text(
                    tr("В Blockbench: Modded Entity, Box UV. Кости с именами head, left_leg, right_leg, left_arm, right_arm будут двигаться.", "In Blockbench: Modded Entity, Box UV. Bones named head, left_leg, right_leg, left_arm, right_arm will be animated."),
                    style = MaterialTheme.typography.bodySmall,
                )
                model?.let { m ->
                    MobPreview(m, ru.ifBlank { en.ifBlank { name.ifBlank { tr("Без имени", "Unnamed") } } }, hostile, health, damage, speed)
                }
                Field(tr("Имя (id), например stone_golem", "Name (id), e.g. stone_golem"), name, number = false) { name = it }
                OutlinedTextField(en, { en = it }, label = { Text(tr("Название по-английски", "English name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(ru, { ru = it }, label = { Text(tr("Название по-русски", "Russian name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = hostile, onClick = { hostile = true }, label = { Text(tr("Враждебный", "Hostile")) })
                    FilterChip(selected = !hostile, onClick = { hostile = false }, label = { Text(tr("Мирный", "Passive")) })
                }
                Field(tr("Здоровье (20 = 10 сердец)", "Health (20 = 10 hearts)"), health) { health = it }
                if (hostile) Field(tr("Урон", "Damage"), damage) { damage = it }
                Field(tr("Скорость (зомби 0.23)", "Speed (zombie 0.23)"), speed) { speed = it }
                Field(tr("Что выпадает, например minecraft:bone", "Drops, e.g. minecraft:bone"), drop, number = false) { drop = it }
                if (drop.isNotBlank()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(tr("От", "Min"), dropMin, Modifier.weight(1f)) { dropMin = it }
                    Field(tr("До", "Max"), dropMax, Modifier.weight(1f)) { dropMax = it }
                }
                Field(tr("Частота спавна (0 — только /summon)", "Spawn weight (0 = /summon only)"), weight) { weight = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(tr("Стая от", "Group min"), groupMin, Modifier.weight(1f)) { groupMin = it }
                    Field(tr("до", "max"), groupMax, Modifier.weight(1f)) { groupMax = it }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                MfBottomAction(tr("Создать", "Create"), enabled = model != null && name.isNotBlank()) {
                            val d = draft()
                            val m = model
                            error = when {
                                d == null -> tr("Проверьте числа в полях", "Check the number fields")
                                m == null -> tr("Выберите модель", "Choose a model")
                                else -> MobWriter.validate(d) ?: onCreate(d, m, en to ru)
                            }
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
                    texture, tr("Текстура модели", "Model texture"), Modifier.size(96.dp),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
                )
            }
            Text(title, style = MaterialTheme.typography.titleLargeEmphasized)
            Text(if (hostile) tr("Враждебный", "Hostile") else tr("Мирный", "Passive"), style = MaterialTheme.typography.labelLarge)
            Text("♥".repeat(hearts) + if (hp > 20) "  ($health)" else "", color = MaterialTheme.colorScheme.error)
            Text(
                (if (hostile) tr("Урон $damage · ", "Damage $damage · ") else "") + tr("скорость $speed · хитбокс ${box.first} × ${box.second}", "speed $speed · hitbox ${box.first} × ${box.second}"),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
