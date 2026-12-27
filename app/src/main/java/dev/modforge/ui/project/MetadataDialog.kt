package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.DepKind
import dev.modforge.generator.MetaDep
import dev.modforge.generator.MetaWriter
import dev.modforge.generator.ModMeta

private fun decode(bytes: ByteArray?) = bytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }

@Composable
fun MetadataDialog(
    loaderId: String,
    modId: String,
    initial: ModMeta,
    currentIcon: ByteArray?,
    onDismiss: () -> Unit,
    onSave: (ModMeta, ByteArray?) -> String?,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var authors by remember { mutableStateOf(initial.authors.joinToString(", ")) }
    var license by remember { mutableStateOf(initial.license) }
    var homepage by remember { mutableStateOf(initial.homepage) }
    var sources by remember { mutableStateOf(initial.sources) }
    var issues by remember { mutableStateOf(initial.issues) }
    var environment by remember { mutableStateOf(initial.environment) }
    var icon by remember { mutableStateOf(initial.icon) }
    var newIcon by remember { mutableStateOf<ByteArray?>(null) }
    var iconError by remember { mutableStateOf<String?>(null) }
    var deps by remember { mutableStateOf(initial.deps) }
    var error by remember { mutableStateOf<String?>(null) }

    val core = MetaWriter.coreIds(loaderId)
    val kinds = MetaWriter.kindsFor(loaderId)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        val problem = if (bytes == null) tr("Не удалось прочитать файл", "Couldn't read the file") else MetaWriter.checkIcon(bytes)
        if (problem != null) {
            iconError = problem
        } else {
            iconError = null
            newIcon = bytes
            icon = MetaWriter.iconRef(loaderId, modId)
            error = null
        }
    }

    val shownIcon = remember(newIcon, currentIcon) { decode(newIcon ?: currentIcon) }

    val meta = ModMeta(
        name = name.trim(),
        description = description.trim(),
        authors = authors.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        license = license.trim(),
        homepage = homepage.trim(),
        sources = sources.trim(),
        issues = issues.trim(),
        environment = environment,
        icon = icon,
        deps = deps.map { it.copy(id = it.id.trim(), versions = it.versions.trim()) },
    )
    val problem = MetaWriter.validate(loaderId, meta, initial)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Метаданные мода", "Mod metadata"), onDismiss, subtitle = tr("Описание, значок и зависимости", "Description, icon and dependencies")) { insets ->
            MfDraft(name, description, authors, license, homepage, sources, issues, environment, icon, newIcon, iconError, deps)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(MetaWriter.path(loaderId).removePrefix("src/main/resources/"), style = MaterialTheme.typography.bodySmall)

                OutlinedTextField(
                    value = name, onValueChange = { name = it; error = null },
                    label = { Text(tr("Название", "Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = description, onValueChange = { description = it; error = null },
                    label = { Text(tr("Описание", "Description")) }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = authors, onValueChange = { authors = it; error = null },
                    label = { Text(tr("Авторы через запятую", "Authors, comma-separated")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = license, onValueChange = { license = it; error = null },
                    label = { Text(tr("Лицензия", "License")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = homepage, onValueChange = { homepage = it; error = null },
                    label = { Text(tr("Сайт", "Website")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (MetaWriter.hasSources(loaderId)) {
                    OutlinedTextField(
                        value = sources, onValueChange = { sources = it; error = null },
                        label = { Text(tr("Исходники", "Source code")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = issues, onValueChange = { issues = it; error = null },
                    label = { Text(tr("Баг-трекер", "Issue tracker")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )

                if (MetaWriter.hasEnvironment(loaderId)) {
                    Text(tr("Где работает мод", "Where the mod runs"), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("*" to tr("Везде", "Both sides"), "client" to tr("Только клиент", "Client only"), "server" to tr("Только сервер", "Server only")).forEach { (v, label) ->
                            FilterChip(selected = environment == v, onClick = { environment = v; error = null }, label = { Text(label) })
                        }
                    }
                }

                Text(tr("Значок мода", "Mod icon"), style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (shownIcon != null && icon.isNotBlank()) {
                        Image(shownIcon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(64.dp))
                    }
                    Column {
                        Row {
                            TextButton(onClick = { picker.launch(arrayOf("image/png")) }) { Text(tr("Выбрать PNG", "Choose PNG")) }
                            if (icon.isNotBlank()) TextButton(onClick = { icon = ""; newIcon = null; error = null }) { Text(tr("Убрать", "Remove")) }
                        }
                        Text(
                            if (icon.isBlank()) tr("Значка нет. Нужен квадратный PNG, лучше 128×128", "No icon. Use a square PNG, ideally 128×128") else icon,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                iconError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

                Text(tr("Зависимости", "Dependencies"), style = MaterialTheme.typography.labelLarge)
                deps.forEachIndexed { index, d ->
                    val locked = d.id in core
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = d.id,
                                onValueChange = { v -> deps = deps.toMutableList().also { it[index] = d.copy(id = v) }; error = null },
                                label = { Text("id") }, singleLine = true, readOnly = locked, modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = d.versions,
                                onValueChange = { v -> deps = deps.toMutableList().also { it[index] = d.copy(versions = v) }; error = null },
                                label = { Text(tr("Версия", "Version")) }, singleLine = true, modifier = Modifier.weight(1f),
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (locked) {
                                Text(tr("Обязательна для запуска", "Required to launch"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            } else {
                                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    kinds.forEach { k ->
                                        FilterChip(
                                            selected = d.kind == k,
                                            onClick = { deps = deps.toMutableList().also { it[index] = d.copy(kind = k) }; error = null },
                                            label = { Text(k.label, fontSize = 12.sp) },
                                        )
                                    }
                                }
                                TextButton(onClick = { deps = deps.toMutableList().also { it.removeAt(index) }; error = null }) { Text(tr("Удалить", "Delete")) }
                            }
                        }
                    }
                }
                Text(tr("Добавить", "Add"), style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MetaWriter.commonDeps(loaderId).filter { (id, _) -> deps.none { it.id == id } }.forEach { (id, v) ->
                        AssistChip(
                            onClick = { deps = deps + MetaDep(id, v, DepKind.REQUIRED); error = null },
                            label = { Text(id, fontSize = 12.sp) },
                        )
                    }
                    AssistChip(
                        onClick = { deps = deps + MetaDep("", "*", DepKind.REQUIRED); error = null },
                        label = { Text(tr("Другая…", "Other…"), fontSize = 12.sp) },
                    )
                }

                val shown = error ?: problem
                if (shown != null) Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

                MfBottomAction(tr("Сохранить", "Save"), enabled = problem == null) { error = onSave(meta, newIcon) }
            }
        }
    }
}
