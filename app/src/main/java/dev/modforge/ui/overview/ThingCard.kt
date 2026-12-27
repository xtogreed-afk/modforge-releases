package dev.modforge.ui.overview

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.modforge.editor.ThingInfo
import dev.modforge.editor.writeTextSafe
import dev.modforge.generator.LangKind
import dev.modforge.generator.LangRequest
import dev.modforge.generator.LangWriter
import dev.modforge.generator.ModelKind
import dev.modforge.generator.ModelWriter
import dev.modforge.ui.project.CreateKind
import dev.modforge.ui.theme.Spacing
import java.io.File

private fun saveNames(root: File, modId: String, t: ThingInfo, ru: String, en: String): String? = try {
    val kind = if (t.isBlock) LangKind.BLOCK else LangKind.ITEM
    LangWriter.checkRequest(LangRequest(kind, t.id, en, ru)) ?: run {
        LangWriter.entriesFor(modId, LangRequest(kind, t.id, en, ru)).map { (locale, entries) ->
            val f = File(root, LangWriter.path(modId, locale))
            f to LangWriter.merge(if (f.isFile) f.readText(Charsets.UTF_8) else null, entries)
        }.forEach { (f, text) -> f.parentFile?.mkdirs(); f.writeTextSafe(text) }
        null
    }
} catch (e: Exception) {
    tr("Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
}

private fun createModel(root: File, modId: String, mc: String, t: ThingInfo): String? = try {
    ModelWriter.build(modId, t.id, if (t.isBlock) ModelKind.BLOCK_ALL else ModelKind.ITEM, mc).forEach {
        val f = File(root, it.path)
        if (!f.exists()) { f.parentFile?.mkdirs(); f.writeTextSafe(it.content) }
    }
    null
} catch (e: Exception) {
    tr("Не удалось создать модель: ${e.message ?: e.javaClass.simpleName}", "Couldn't create model: ${e.message ?: e.javaClass.simpleName}")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThingCard(
    root: File,
    modId: String,
    mc: String,
    thing: ThingInfo,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
    onEditor: (file: String?, create: CreateKind?, arg: String?) -> Unit,
) {
    var ru by remember(thing.id, thing.isBlock, thing.nameRu) { mutableStateOf(thing.nameRu) }
    var en by remember(thing.id, thing.isBlock, thing.nameEn) { mutableStateOf(thing.nameEn) }
    var error by remember(thing.id) { mutableStateOf<String?>(null) }
    fun go(file: String? = null, create: CreateKind? = null, arg: String? = null) {
        onDismiss()
        onEditor(file, create, arg)
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding()
                .padding(horizontal = Spacing.xl).padding(bottom = Spacing.l),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(
                    root, thing.texturePath.takeIf { thing.hasTexture },
                    if (thing.isBlock) Icons.Rounded.ViewInAr else Icons.Rounded.Inventory2, Modifier.size(72.dp),
                )
                Spacer(Modifier.width(Spacing.l))
                Column {
                    Text(thing.nameRu.ifBlank { thing.nameEn }.ifBlank { thing.id }, style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(
                        tr("${if (thing.isBlock) "Блок" else "Предмет"} · $modId:${thing.id}", "${if (thing.isBlock) "Block" else "Item"} · $modId:${thing.id}"),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (thing.missing.isNotEmpty()) {
                Text(tr("Не хватает: ${thing.missing.joinToString()}", "Missing: ${thing.missing.joinToString()}"), color = MaterialTheme.colorScheme.error)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            OutlinedTextField(ru, { ru = it }, label = { Text(tr("Название по-русски", "Russian name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(en, { en = it }, label = { Text(tr("Название по-английски", "English name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if ((ru.trim() != thing.nameRu && ru.isNotBlank()) || (en.trim() != thing.nameEn && en.isNotBlank())) {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = {
                    error = saveNames(root, modId, thing, ru, en)
                    if (error == null) onChanged()
                }) { Text(tr("Сохранить название", "Save name")) }
            }

            Section(tr("Текстура", "Texture"), emptyList(), if (thing.hasTexture) tr("Изменить", "Edit") else tr("Нарисовать", "Draw"), { go(file = thing.texturePath) })
            if (thing.models.isEmpty()) {
                Section(tr("Модель", "Model"), emptyList(), tr("Создать простую", "Create simple"), {
                    error = createModel(root, modId, mc, thing)
                    if (error == null) onChanged()
                })
            } else Section(tr("Модель", "Model"), thing.models, null, {}) { go(file = it) }
            Section(tr("Как получить: рецепты", "How to get: recipes"), thing.makes, tr("Добавить", "Add"), { go(create = CreateKind.RECIPE, arg = "$modId:${thing.id}") }) { go(file = it) }
            if (thing.usedIn.isNotEmpty()) Section(tr("Участвует в рецептах", "Used in recipes"), thing.usedIn, null, {}) { go(file = it) }
            if (thing.isBlock) Section(
                tr("Что выпадает", "Drops"), listOfNotNull(thing.loot), if (thing.loot == null) tr("Настроить", "Set up") else null,
                { go(create = CreateKind.LOOT, arg = thing.id) },
            ) { go(file = it) }
            Section(tr("Теги", "Tags"), thing.tags, tr("Добавить", "Add"), { go(create = CreateKind.TAG) }) { go(file = it) }
            Section(tr("Достижения", "Advancements"), thing.advancements, tr("Добавить", "Add"), { go(create = CreateKind.ADVANCEMENT) }) { go(file = it) }
            thing.codeFile?.let { file ->
                Section(tr("Код", "Code"), emptyList(), tr("Открыть ${file.substringAfterLast('/')}", "Open ${file.substringAfterLast('/')}"), { go(file = file, arg = thing.codeLine.toString()) })
            }
        }
    }
}

@Composable
private fun Section(title: String, files: List<String>, action: String?, onAction: () -> Unit, onFile: (String) -> Unit = {}) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (action != null) TextButton(onClick = onAction) { Text(action) }
        }
        files.forEach { path ->
            TextButton(onClick = { onFile(path) }) { Text(path.substringAfterLast('/').removeSuffix(".json")) }
        }
    }
}
