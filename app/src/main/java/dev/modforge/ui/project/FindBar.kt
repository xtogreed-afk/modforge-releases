package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.editor.Found
import dev.modforge.editor.SearchOptions
import dev.modforge.editor.Searcher

@Stable
class FindState {
    var open by mutableStateOf(false)
    var showReplace by mutableStateOf(false)
    var query by mutableStateOf("")
    var replacement by mutableStateOf("")
    var caseSensitive by mutableStateOf(false)
    var wholeWord by mutableStateOf(false)
    var regex by mutableStateOf(false)
    var current by mutableIntStateOf(-1)
    var focusTick by mutableIntStateOf(0)
    var wantFocus = false

    val options: SearchOptions get() = SearchOptions(caseSensitive, wholeWord, regex)

    fun show(doc: DocState?, withReplace: Boolean = false) {
        if (doc != null && doc.loaded) {
            val sel = doc.tfv.selection
            if (!sel.collapsed) {
                val s = doc.tfv.text.substring(sel.min, sel.max)
                if ('\n' !in s && s.length <= 100) query = s
            }
        }
        if (withReplace) showReplace = true
        open = true
        wantFocus = true
        focusTick++
    }
}

internal fun stepMatch(doc: DocState, find: FindState, found: Found, forward: Boolean, fromCursor: Boolean = false) {
    val m = found.ranges
    if (m.isEmpty()) {
        find.current = -1
        return
    }
    val i = if (fromCursor) -1 else m.indexOfFirst { it.first == find.current }
    val cur = doc.tfv.selection.min
    val t = when {
        i >= 0 -> m[(i + (if (forward) 1 else m.size - 1)) % m.size]
        forward -> m.firstOrNull { it.first >= cur } ?: m.first()
        else -> m.lastOrNull { it.first < cur } ?: m.last()
    }
    find.current = t.first
    doc.select(t.first, t.last + 1)
}

internal fun replaceCurrent(doc: DocState, find: FindState, onMessage: (String) -> Unit) {
    if (doc.readOnly) { onMessage(tr("Файл открыт только для просмотра", "This file is read-only")); return }
    val re = Searcher.compile(find.query, find.options).regex ?: return
    Searcher.checkReplacement(re, find.replacement, find.regex)?.let { onMessage(it); return }
    val text = doc.tfv.text
    val f = Searcher.findAll(text, re)
    if (f.ranges.none { it.first == find.current }) {
        stepMatch(doc, find, f, forward = true)
        return
    }
    val e = try {
        Searcher.replaceOne(text, find.current, re, find.replacement, find.regex)
    } catch (x: IllegalArgumentException) {
        onMessage(x.message ?: tr("Не удалось заменить", "Couldn't replace"))
        return
    }
    if (e == null) return
    doc.edit(TextFieldValue(e.text, TextRange(e.cursor)), newStep = true)
    val f2 = Searcher.findAll(e.text, re)
    val next = f2.ranges.firstOrNull { it.first >= e.cursor } ?: f2.ranges.firstOrNull()
    if (next != null) {
        find.current = next.first
        doc.select(next.first, next.last + 1)
    } else {
        find.current = -1
    }
}

internal fun replaceAllInDoc(doc: DocState, find: FindState, onMessage: (String) -> Unit) {
    if (doc.readOnly) { onMessage(tr("Файл открыт только для просмотра", "This file is read-only")); return }
    val re = Searcher.compile(find.query, find.options).regex ?: return
    val r = Searcher.replaceAll(doc.tfv.text, re, find.replacement, find.regex)
    if (r.error != null) { onMessage(r.error); return }
    if (r.count == 0) { onMessage(tr("Совпадений нет", "No matches")); return }
    val cursor = doc.tfv.selection.min.coerceAtMost(r.text.length)
    doc.edit(TextFieldValue(r.text, TextRange(cursor)), newStep = true)
    find.current = -1
    onMessage(tr("Заменено: ${r.count}", "Replaced: ${r.count}"))
}

@Composable
internal fun FindBar(
    doc: DocState,
    find: FindState,
    found: Found,
    error: String?,
    onMessage: (String) -> Unit,
    onProjectSearch: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(find.focusTick) {
        if (find.wantFocus) {
            find.wantFocus = false
            runCatching { focus.requestFocus() }
        }
    }

    val idx = found.ranges.indexOfFirst { it.first == find.current }
    val count = when {
        error != null -> "!"
        find.query.isEmpty() -> ""
        found.ranges.isEmpty() -> "0"
        else -> "${if (idx >= 0) idx + 1 else "–"}/${found.ranges.size}${if (found.truncated) "+" else ""}"
    }
    val none = found.ranges.isEmpty()

    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 4.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { find.showReplace = !find.showReplace }, modifier = Modifier.size(36.dp)) {
                Icon(if (find.showReplace) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight, tr("Замена", "Replace"))
            }
            CompactField(
                value = find.query, onValueChange = { find.query = it }, hint = tr("Найти", "Find"),
                modifier = Modifier.weight(1f), isError = error != null, focus = focus,
                imeAction = ImeAction.Search, onAction = { stepMatch(doc, find, found, forward = true) },
            )
            Text(
                count, style = MaterialTheme.typography.labelMedium,
                color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp).widthIn(min = 28.dp),
            )
            IconButton(onClick = { stepMatch(doc, find, found, forward = false) }, enabled = !none, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.KeyboardArrowUp, tr("Предыдущее", "Previous"))
            }
            IconButton(onClick = { stepMatch(doc, find, found, forward = true) }, enabled = !none, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.KeyboardArrowDown, tr("Следующее", "Next"))
            }
            IconButton(onClick = { find.open = false }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Close, tr("Закрыть поиск", "Close search"))
            }
        }
        Row(
            Modifier.padding(start = 40.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(selected = find.caseSensitive, onClick = { find.caseSensitive = !find.caseSensitive }, label = { Text("Aa") })
            FilterChip(selected = find.wholeWord, onClick = { find.wholeWord = !find.wholeWord }, label = { Text(tr("Слово", "Word")) })
            FilterChip(selected = find.regex, onClick = { find.regex = !find.regex }, label = { Text(".*") })
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { find.open = false; onProjectSearch() }) { Text(tr("В проекте", "In project")) }
        }
        if (error != null) {
            Text(
                error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 44.dp, top = 2.dp),
            )
        }
        if (find.showReplace) {
            Row(Modifier.padding(start = 40.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                CompactField(
                    value = find.replacement, onValueChange = { find.replacement = it }, hint = tr("Заменить на", "Replace with"),
                    modifier = Modifier.weight(1f), imeAction = ImeAction.Done,
                    onAction = { replaceCurrent(doc, find, onMessage) },
                )
                TextButton(onClick = { replaceCurrent(doc, find, onMessage) }, enabled = !none) { Text(tr("Заменить", "Replace")) }
                TextButton(onClick = { replaceAllInDoc(doc, find, onMessage) }, enabled = !none) { Text(tr("Все", "All")) }
            }
        }
    }
}

@Composable
internal fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    focus: FocusRequester? = null,
    imeAction: ImeAction = ImeAction.Search,
    onAction: () -> Unit = {},
) {
    val shape = MaterialTheme.shapes.small
    Box(
        modifier
            .heightIn(min = 40.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (isError) Modifier.border(1.dp, MaterialTheme.colorScheme.error, shape) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 14.sp)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(onAny = { onAction() }),
            modifier = (if (focus != null) Modifier.focusRequester(focus) else Modifier).fillMaxWidth(),
        )
    }
}
