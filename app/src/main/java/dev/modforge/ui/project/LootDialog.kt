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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.CommonItems
import dev.modforge.generator.LootDraft
import dev.modforge.generator.LootKind
import dev.modforge.generator.LootWriter

@Composable
fun LootDialog(
    mcVersion: String,
    modId: String,
    lootDir: String,
    blockNames: List<String>,
    modItems: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (relPath: String, json: String) -> String?,
    initialBlock: String = "",
) {
    var kind by remember { mutableStateOf(LootKind.SELF) }
    var block by remember { mutableStateOf(initialBlock) }
    var drop by remember { mutableStateOf("") }
    var minText by remember { mutableStateOf("1") }
    var maxText by remember { mutableStateOf("1") }
    var error by remember { mutableStateOf<String?>(null) }

    val draft = LootDraft(kind, block.trim(), drop, minText.toIntOrNull() ?: 0, maxText.toIntOrNull() ?: 0)
    val problem = if (block.isEmpty()) tr("Укажите имя блока", "Enter the block name") else LootWriter.validate(draft)
    val rel = LootWriter.relativePath(modId, lootDir, block.trim())
    val preview = if (problem == null) LootWriter.build(modId, draft, mcVersion) else ""

    val blockHints = remember(block, blockNames) {
        blockNames.filter { block.isEmpty() || it.contains(block.trim().lowercase()) }.take(24)
    }
    val all = remember(modItems) { (modItems + CommonItems.vanilla).distinct().filter { !it.startsWith("#") } }
    val dropTyped = drop.trim().lowercase()
    val dropHints = remember(dropTyped, all) {
        all.filter { dropTyped.isEmpty() || it.contains(dropTyped) }.take(24)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Лут-таблица блока", "Block loot table"), onDismiss, subtitle = tr("Что выпадает из блока", "What the block drops")) { insets ->
            MfDraft(kind, block, drop, minText, maxText)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LootKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }

                OutlinedTextField(
                    value = block,
                    onValueChange = { block = it; error = null },
                    label = { Text(tr("Имя блока (id без namespace)", "Block name (id without namespace)")) },
                    supportingText = { Text(rel, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Hints(blockHints) { block = it; error = null }

                if (kind != LootKind.SELF) {
                    OutlinedTextField(
                        value = drop,
                        onValueChange = { drop = it; error = null },
                        label = { Text(tr("Что выпадает", "Drops")) },
                        supportingText = { Text(tr("namespace:name. Без namespace — minecraft:", "namespace:name. No namespace means minecraft:")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Hints(dropHints) { drop = it; error = null }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = minText,
                            onValueChange = { minText = it.filter(Char::isDigit).take(2); error = null },
                            label = { Text(tr("Мин.", "Min")) },
                            singleLine = true,
                            modifier = Modifier.width(100.dp),
                        )
                        OutlinedTextField(
                            value = maxText,
                            onValueChange = { maxText = it.filter(Char::isDigit).take(2); error = null },
                            label = { Text(tr("Макс.", "Max")) },
                            singleLine = true,
                            modifier = Modifier.width(100.dp),
                        )
                    }
                }

                if (preview.isNotEmpty()) {
                    Text(
                        preview,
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

                val shown = error ?: problem
                if (shown != null && block.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Создать", "Create"), enabled = problem == null) {
                            error = if (fileExists(rel)) tr("Такой файл уже есть", "This file already exists") else onCreate(rel, preview)
                        }
            }
        }
    }
}
