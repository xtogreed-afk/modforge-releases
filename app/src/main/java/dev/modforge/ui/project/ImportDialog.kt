package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfSheet
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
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
                error = tr("Не удалось прочитать файл: ${e.message ?: e.javaClass.simpleName}", "Couldn't read the file: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    val data = bytes
    val problem = when {
        data == null -> tr("Выберите файл", "Choose a file")
        name.isEmpty() -> tr("Укажите имя (a-z, 0-9, _)", "Enter a name (a-z, 0-9, _)")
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

    MfSheet(tr("Импорт модели или текстуры", "Import model or texture"), onDismiss, subtitle = tr("Файлы из памяти телефона", "Files from your phone")) {
            MfDraft(kind, bytes, picked, name, wrap, en, ru)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImportKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { picker.launch(arrayOf("*/*")) }) { Text(if (picked.isEmpty()) tr("Выбрать файл", "Choose file") else tr("Выбрать другой", "Choose another")) }
                if (picked.isNotEmpty() && data != null) {
                    Text(tr("$picked, ${data.size / 1024 + 1} КБ", "$picked, ${data.size / 1024 + 1} KB"), style = MaterialTheme.typography.bodySmall)
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text(tr("Имя в проекте (id без namespace)", "Name in project (id without namespace)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == ImportKind.BLOCK_MODEL) {
                    Row(
                        Modifier.fillMaxWidth().clickable { wrap = !wrap },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = wrap, onCheckedChange = { wrap = it })
                        Text(tr("Создать blockstate и модель предмета", "Create blockstate and item model"), style = MaterialTheme.typography.bodyMedium)
                    }
                }

                if (isModel) {
                    LangFields(en, ru, { en = it; error = null }, { ru = it; error = null })
                }

                if (files.isNotEmpty()) {
                    Text(tr("Будут созданы", "Will be created"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        files.joinToString("\n") { it.path.removePrefix(prefix) },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                }
                if (refs.isNotEmpty()) {
                    Text(tr("Текстуры из модели", "Textures used by the model"), style = MaterialTheme.typography.labelLarge)
                    Text(
                        refs.joinToString("\n") { (if (fileExists(it)) tr("есть  ", "yes   ") else tr("нет   ", "no    ")) + it.removePrefix(prefix) },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(10.dp),
                    )
                    Text(
                        tr("Для строк «нет» импортируйте PNG с тем же именем. Имя файла должно совпасть с путём в модели.", "For rows marked “no”, import a PNG with the same name. The file name must match the path in the model."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                val shown = error ?: problem ?: langProblem
                if (shown != null && (data != null || error != null)) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Добавить", "Add"), enabled = ready) {
                            val clash = files.firstOrNull { fileExists(it.path) }
                            error = if (clash != null) tr("Уже есть: ${clash.path.removePrefix(prefix)}", "Already exists: ${clash.path.removePrefix(prefix)}") else onCreate(files, if (isModel && (en.isNotBlank() || ru.isNotBlank())) langRequest else null)
                        }
            }
    }
}
