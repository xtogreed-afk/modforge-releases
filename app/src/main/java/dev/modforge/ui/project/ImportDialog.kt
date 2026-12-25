package dev.modforge.ui.project

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.ImportKind
import dev.modforge.generator.LangKind
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.ModelImport
import dev.modforge.generator.ModelWriter
import dev.modforge.generator.ProjectFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ImportDialog(
    mcVersion: String,
    modId: String,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (List<ProjectFile>, LangRequest?) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var kind by remember { mutableStateOf(ImportKind.BLOCK_MODEL) }
    var bytes by remember { mutableStateOf<ByteArray?>(null) }
    var picked by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var wrap by remember { mutableStateOf(true) }
    var en by remember { mutableStateOf("") }
    var ru by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val label = displayName(context, uri)
                    val data = context.contentResolver.openInputStream(uri)?.use { input ->
                        val buf = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(chunk)
                            if (n < 0) break
                            buf.write(chunk, 0, n)
                            if (buf.size() > ModelImport.MAX_BYTES) break
                        }
                        buf.toByteArray()
                    }
                    label to data
                }
                picked = result.first
                bytes = result.second
                name = ModelImport.sanitizeName(result.first)
                error = null
                val ext = result.first.substringAfterLast('.', "").lowercase()
                if (ext == "png" && kind.ext == "json") kind = ImportKind.BLOCK_TEXTURE
                if (ext == "json" && kind.ext == "png") kind = ImportKind.BLOCK_MODEL
            } catch (e: Exception) {
                error = "Не удалось прочитать файл: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    val data = bytes
    val problem = when {
        data == null -> "Выберите файл"
        name.isEmpty() -> "Укажите имя (a-z, 0-9, _)"
        ModelWriter.checkName(name) != null -> ModelWriter.checkName(name)
        else -> ModelImport.check(kind, data)
    }
    val isModel = kind == ImportKind.BLOCK_MODEL || kind == ImportKind.ITEM_MODEL
    val langRequest = LangRequest(if (kind == ImportKind.BLOCK_MODEL) LangKind.BLOCK else LangKind.ITEM, name, en.trim(), ru.trim())
    val langProblem = if (isModel) LangWriter.checkRequest(langRequest) else null
    val ready = problem == null && data != null && langProblem == null

    val files: List<ProjectFile> = data.takeIf { ready }?.let { d ->
        buildList<ProjectFile> {
            add(ProjectFile(ModelImport.targetPath(modId, kind, name), d))
            if (kind == ImportKind.BLOCK_MODEL && wrap) {
                ModelWriter.blockWrapper(modId, name, mcVersion).forEach { add(ProjectFile(it.path, it.content.toByteArray(Charsets.UTF_8))) }
            }
            if (kind == ImportKind.ITEM_MODEL) {
                ModelWriter.itemDefinition(modId, name, mcVersion).forEach { add(ProjectFile(it.path, it.content.toByteArray(Charsets.UTF_8))) }
            }
        }
    } ?: emptyList()
    val refs = data?.takeIf { ready && kind.ext == "json" }
        ?.let { ModelImport.textureRefs(it.toString(Charsets.UTF_8), modId) } ?: emptyList()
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
                Text("Импорт модели или текстуры", style = MaterialTheme.typography.titleLarge)

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImportKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                FilledTonalButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(if (picked.isEmpty()) "Выбрать файл" else "Выбрать другой") }
                if (picked.isNotEmpty() && data != null) {
                    Text("$picked, ${data.size / 1024 + 1} КБ", style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Имя в проекте (id без namespace)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == ImportKind.BLOCK_MODEL) {
                    Row(
                        Modifier.fillMaxWidth().clickable { wrap = !wrap },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = wrap, onCheckedChange = { wrap = it })
                        Text("Создать blockstate и модель предмета", style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (isModel) {
                    LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })
                }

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
                }
                if (refs.isNotEmpty()) {
                    Text("Текстуры из модели", style = MaterialTheme.typography.labelLarge)
                    Text(
                        refs.joinToString("\n") { (if (fileExists(it)) "есть  " else "нет   ") + it.removePrefix(prefix) },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                    Text(
                        "Для строк «нет» импортируйте PNG с тем же именем. Имя файла должно совпасть с путём в модели.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val shown = error ?: problem ?: langProblem
                if (shown != null && (data != null || error != null)) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Отмена") }
                    TextButton(
                        enabled = ready,
                        onClick = {
                            val clash = files.firstOrNull { fileExists(it.path) }
                            error = if (clash != null) "Уже есть: ${clash.path.removePrefix(prefix)}" else onCreate(files, if (isModel && (en.isNotBlank() || ru.isNotBlank())) langRequest else null)
                        },
                    ) { Text("Добавить") }
                }
            }
        }
    }
}
