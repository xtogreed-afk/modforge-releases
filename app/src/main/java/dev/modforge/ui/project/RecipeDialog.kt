package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.material.icons.automirrored.rounded.ArrowForward

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.generator.CommonItems
import dev.modforge.generator.RecipeDraft
import dev.modforge.generator.RecipeKind
import dev.modforge.generator.RecipeWriter

@Composable
fun RecipeDialog(
    mcVersion: String,
    modId: String,
    recipesDir: String,
    modItems: List<String>,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onCreate: (relPath: String, json: String) -> String?,
    initialResult: String = "",
) {
    var kind by remember { mutableStateOf(RecipeKind.SHAPED) }
    var cells by remember { mutableStateOf(List(9) { "" }) }
    var selected by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf(initialResult) }
    var countText by remember { mutableStateOf("1") }
    var expText by remember { mutableStateOf("0.1") }
    var timeText by remember { mutableStateOf(RecipeKind.SMELTING.defaultTime.toString()) }
    var fileName by remember { mutableStateOf("") }
    var fileEdited by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val draft = RecipeDraft(
        kind = kind,
        cells = cells,
        result = result,
        count = countText.toIntOrNull() ?: 0,
        experience = expText.replace(',', '.').toDoubleOrNull() ?: -1.0,
        cookingTime = timeText.toIntOrNull() ?: 0,
    )
    val problem = RecipeWriter.validate(draft)
    val autoName = RecipeWriter.defaultFileName(draft)
    val name = if (fileEdited) fileName else autoName
    val nameProblem = if (name.isEmpty()) tr("Укажите имя файла", "Enter a file name") else RecipeWriter.checkFileName(name)
    val rel = RecipeWriter.relativePath(modId, recipesDir, name)
    val preview = if (problem == null) RecipeWriter.build(draft, mcVersion) else ""

    val cellIndexes = (0 until kind.slots).toList()
    if (selected !in cellIndexes) selected = 0

    val all = remember(modItems) { (modItems + CommonItems.vanilla).distinct() }
    val typed = cells[selected].trim().lowercase()
    val hints = remember(typed, all) {
        all.filter { typed.isEmpty() || it.contains(typed.removePrefix("#")) }.take(24)
    }
    val resultTyped = result.trim().lowercase()
    val resultHints = remember(resultTyped, all) {
        all.filter { !it.startsWith("#") && (resultTyped.isEmpty() || it.contains(resultTyped)) }.take(24)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Новый рецепт", "New recipe"), onDismiss, subtitle = tr("Крафт и переплавка", "Crafting and smelting")) { insets ->
            MfDraft(kind, cells, selected, result, countText, expText, timeText, fileName, fileEdited)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RecipeKind.values().forEach { k ->
                        FilterChip(
                            selected = k == kind,
                            onClick = {
                                kind = k
                                if (k.cooking) timeText = k.defaultTime.toString()
                                error = null
                            },
                            label = { Text(k.label) },
                        )
                    }
                }

                Text(
                    if (kind.slots > 1) tr("Ингредиенты: нажмите ячейку", "Ingredients: tap a slot") else tr("Ингредиент", "Ingredient"),
                    style = MaterialTheme.typography.labelLarge,
                )
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                if (kind.usesGrid) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (r in 0..2) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                for (c in 0..2) {
                                    val i = r * 3 + c
                                    Cell(cells[i], i == selected) { selected = i }
                                }
                            }
                        }
                    }
                } else if (kind == RecipeKind.SMITHING) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(tr("Шаблон", "Template"), tr("Основа", "Base"), tr("Добавка", "Addition")).forEachIndexed { i, label ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Cell(cells[i], i == selected) { selected = i }
                                Text(label, fontSize = 11.sp)
                            }
                        }
                    }
                } else {
                    Cell(cells[0], true) { }
                }
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ArrowForward, tr("получается", "makes"),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Cell(result, false) { }
                        Text(if (kind.cooking) "×1" else "×${countText.ifBlank { "0" }}", style = MaterialTheme.typography.labelLarge)
                    }
                }

                OutlinedTextField(
                    value = cells[selected],
                    onValueChange = { v -> cells = cells.toMutableList().also { it[selected] = v }; error = null },
                    label = { Text(if (kind.usesGrid) tr("Предмет в ячейке ${selected + 1} (пусто — нет)", "Item in slot ${selected + 1} (blank = none)") else if (kind.slots > 1) tr("Предмет в ячейке ${selected + 1}", "Item in slot ${selected + 1}") else tr("Предмет", "Item")) },
                    supportingText = { Text(tr("namespace:name или #тег. Без namespace — minecraft:", "namespace:name or #tag. No namespace means minecraft:")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Hints(hints) { h -> cells = cells.toMutableList().also { it[selected] = h }; error = null }

                OutlinedTextField(
                    value = result,
                    onValueChange = { result = it; error = null },
                    label = { Text(tr("Результат", "Result")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Hints(resultHints) { h -> result = h; error = null }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = countText,
                        onValueChange = { countText = it.filter(Char::isDigit).take(2); error = null },
                        label = { Text(tr("Кол-во", "Count")) },
                        singleLine = true,
                        enabled = !kind.cooking,
                        modifier = Modifier.width(100.dp),
                    )
                    if (kind.cooking) {
                        OutlinedTextField(
                            value = expText,
                            onValueChange = { expText = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(6); error = null },
                            label = { Text(tr("Опыт", "XP")) },
                            singleLine = true,
                            modifier = Modifier.width(100.dp),
                        )
                        OutlinedTextField(
                            value = timeText,
                            onValueChange = { timeText = it.filter(Char::isDigit).take(5); error = null },
                            label = { Text(tr("Тики", "Ticks")) },
                            singleLine = true,
                            modifier = Modifier.width(110.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { fileName = it; fileEdited = true; error = null },
                    label = { Text(tr("Имя файла", "File name")) },
                    supportingText = { Text(rel, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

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
                if (shown != null) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Создать", "Create"), enabled = problem == null && nameProblem == null) {
                            if (fileExists(rel)) {
                                error = tr("Такой файл уже есть", "This file already exists")
                            } else {
                                error = onCreate(rel, preview)
                            }
                        }
            }
        }
    }
}

@Composable
private fun Cell(value: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(64.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) scheme.primaryContainer else scheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            value.trim().removePrefix("#").substringAfter(':'),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun Hints(items: List<String>, onPick: (String) -> Unit) {
    if (items.isEmpty()) return
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { h ->
            AssistChip(onClick = { onPick(h) }, label = { Text(h.removePrefix("minecraft:"), fontSize = 12.sp) })
        }
    }
}
