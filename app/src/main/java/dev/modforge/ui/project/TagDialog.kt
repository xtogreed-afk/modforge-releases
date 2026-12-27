package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfSheet
import dev.modforge.ui.components.MfBottomAction
import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.generator.TagDraft
import dev.modforge.generator.TagRegistry
import dev.modforge.generator.TagWriter

@Composable
fun TagDialog(
    mcVersion: String,
    modId: String,
    blocks: List<String>,
    items: List<String>,
    readExisting: (String) -> String?,
    onDismiss: () -> Unit,
    onSave: (path: String, content: String) -> String?,
) {
    var registry by remember { mutableStateOf(TagRegistry.BLOCK) }
    var namespace by remember { mutableStateOf("minecraft") }
    var name by remember { mutableStateOf("mineable/pickaxe") }
    var entries by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val values = entries.split('\n', ',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
    val draft = TagDraft(registry, namespace.trim(), name.trim(), values, replace)
    val path = TagWriter.relativePath(mcVersion, registry, draft.namespace, draft.name)

    val validation = TagWriter.validate(draft)
    val existing = if (validation == null) readExisting(path) else null
    val result = if (validation == null) runCatching { TagWriter.build(draft, mcVersion, existing) }.let {
        it.getOrNull() to it.exceptionOrNull()?.message
    } else null to null
    val problem = validation ?: result.second

    val hints = if (registry == TagRegistry.BLOCK) blocks else if (registry == TagRegistry.ITEM) items else emptyList()

    MfSheet(tr("Тег", "Tag"), onDismiss, subtitle = tr("Группы блоков и предметов", "Groups of blocks and items")) {
            MfDraft(registry, namespace, name, entries, replace)
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagRegistry.values().forEach { r ->
                        FilterChip(selected = r == registry, onClick = { registry = r; error = null }, label = { Text(r.label) })
                    }
                }

                Text(tr("Частые теги", "Common tags"), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TagWriter.COMMON[registry].orEmpty().forEach { (ns, n) ->
                        FilterChip(
                            selected = namespace.trim() == ns && name.trim() == n,
                            onClick = { namespace = ns; name = n; error = null },
                            label = { Text("$ns:$n") },
                        )
                    }
                    FilterChip(
                        selected = namespace.trim() == modId,
                        onClick = { namespace = modId; error = null },
                        label = { Text(tr("свой ($modId)", "own ($modId)")) },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = namespace, onValueChange = { namespace = it; error = null },
                        label = { Text("Namespace") }, singleLine = true, modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = name, onValueChange = { name = it; error = null },
                        label = { Text(tr("Имя тега", "Tag name")) }, singleLine = true, modifier = Modifier.weight(2f),
                    )
                }
                Text(path.removePrefix("src/main/resources/"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)

                OutlinedTextField(
                    value = entries,
                    onValueChange = { entries = it; error = null },
                    label = { Text(tr("Записи: по одной в строке", "Entries: one per line")) },
                    supportingText = { Text(tr("id, #другой_тег; «?» в конце — запись необязательна (для чужих модов)", "id, #other_tag; trailing “?” makes an entry optional (for other mods)")) },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (hints.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        hints.take(30).forEach { id ->
                            FilterChip(
                                selected = false,
                                onClick = { entries = (if (entries.isBlank() || entries.endsWith("\n")) entries else entries + "\n") + "$modId:$id\n"; error = null },
                                label = { Text(id) },
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = replace, onCheckedChange = { replace = it; error = null })
                    Text(tr("replace: убрать записи из других источников", "replace: drop entries from other sources"), style = MaterialTheme.typography.bodyMedium)
                }

                val built = result.first
                if (built != null) {
                    Text(
                        if (built.merged) tr("Файл уже есть: будет дополнен (новых записей: ${built.added})", "File exists and will be extended (new entries: ${built.added})") else tr("Будет создан новый файл", "A new file will be created"),
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        built.content,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .horizontalScroll(rememberScrollState())
                            .padding(10.dp),
                    )
                }

                val shown = error ?: if (values.isEmpty()) null else problem
                if (shown != null) Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

                MfBottomAction(if (built?.merged == true) tr("Дополнить", "Append") else tr("Создать", "Create"), enabled = built != null && problem == null && !(built.merged && built.added == 0)) { if (built != null) error = onSave(path, built.content) }
            }
    }
}
