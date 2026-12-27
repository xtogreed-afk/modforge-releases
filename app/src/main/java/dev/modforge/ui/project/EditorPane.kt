package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.withFrameNanos
import dev.modforge.editor.Found
import dev.modforge.editor.Searcher
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import dev.modforge.editor.Diagnostic
import dev.modforge.editor.Linter
import dev.modforge.editor.Severity
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.ui.theme.LocalDarkTheme
import dev.modforge.ModForgeApp
import dev.modforge.editor.SymbolBar
import dev.modforge.editor.writeTextSafe
import dev.modforge.editor.FileOps
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.modforge.editor.Completer
import dev.modforge.editor.Completion
import dev.modforge.editor.Editing
import dev.modforge.editor.Lang
import dev.modforge.editor.SuggestKind
import dev.modforge.editor.Suggestion
import dev.modforge.editor.Tok
import dev.modforge.editor.Tokenizer
import dev.modforge.editor.Token
import dev.modforge.editor.HighlightWindow
import dev.modforge.editor.UndoBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class Palette(
    val comment: Color, val string: Color, val key: Color, val number: Color,
    val keyword: Color, val type: Color, val annotation: Color, val section: Color,
)

internal val DarkPalette = Palette(
    comment = Color(0xFF7F8A94), string = Color(0xFF9ECE6A), key = Color(0xFF7DCFFF), number = Color(0xFFFF9E64),
    keyword = Color(0xFFBB9AF7), type = Color(0xFF2AC3DE), annotation = Color(0xFFE0AF68), section = Color(0xFFE0AF68),
)
internal val LightPalette = Palette(
    comment = Color(0xFF6B7780), string = Color(0xFF3F7D20), key = Color(0xFF0B6FA4), number = Color(0xFFB45309),
    keyword = Color(0xFF7C3AED), type = Color(0xFF0E7490), annotation = Color(0xFF9A6700), section = Color(0xFF9A6700),
)

internal val MarkBg = Color(0x66FFC107)
internal val CurrentMarkBg = Color(0xCCFF9800)

internal val ErrorBg = Color(0x66F44336)
internal val WarnBg = Color(0x66FF9800)
private val ErrorNum = Color(0xFFEF5350)
private val WarnNum = Color(0xFFFFA726)

private class LintResult(val text: String, val items: List<Diagnostic>)

private class Suggested(val text: String, val cursor: Int, val completion: Completion)

private class TokenCache(private val lang: Lang) {
    private var text: String? = null
    private var tokens: List<Token> = emptyList()
    fun get(t: String): List<Token> {
        if (t != text) {
            tokens = Tokenizer.tokenize(t, lang)
            text = t
        }
        return tokens
    }
}

internal fun problemLines(text: String, problems: List<Diagnostic>): Map<Int, Severity> {
    val m = HashMap<Int, Severity>()
    var line = 0
    var pos = 0
    for (d in problems.sortedBy { it.start }) {
        val s = d.start.coerceIn(0, text.length)
        while (pos < s) { if (text[pos] == '\n') line++; pos++ }
        if (m[line] != Severity.ERROR) m[line] = d.severity
    }
    return m
}

internal fun highlight(
    text: String, lang: Lang, p: Palette,
    marks: List<IntRange> = emptyList(), current: Int = -1,
    problems: List<Diagnostic> = emptyList(),
    tokens: List<Token> = Tokenizer.tokenize(text, lang),
    window: IntRange? = null,
): AnnotatedString = buildAnnotatedString {
    append(text)
    fun visible(a: Int, b: Int) = window == null || (b > window.first && a <= window.last)
    for (t in if (window == null) tokens else HighlightWindow.slice(tokens, window)) {
        val c = when (t.kind) {
            Tok.COMMENT -> p.comment
            Tok.STRING -> p.string
            Tok.KEY -> p.key
            Tok.NUMBER -> p.number
            Tok.KEYWORD -> p.keyword
            Tok.TYPE -> p.type
            Tok.ANNOTATION -> p.annotation
            Tok.SECTION -> p.section
        }
        addStyle(SpanStyle(color = c), t.start, t.end)
    }
    for (d in problems) {
        val a = d.start.coerceIn(0, text.length)
        val b = d.end.coerceIn(0, text.length)
        if (b <= a || !visible(a, b)) continue
        addStyle(
            SpanStyle(
                background = if (d.severity == Severity.ERROR) ErrorBg else WarnBg,
                textDecoration = TextDecoration.Underline,
            ),
            a, b,
        )
    }
    for (r in marks) {
        if (r.first >= text.length) break
        if (!visible(r.first, r.last + 1)) continue
        addStyle(
            SpanStyle(background = if (r.first == current) CurrentMarkBg else MarkBg),
            r.first, minOf(r.last + 1, text.length),
        )
    }
}

@Stable
class DocState(val rel: String, val file: File) {
    var tfv by mutableStateOf(TextFieldValue(""))
    var saved by mutableStateOf("")
    var loaded by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var suppressedText by mutableStateOf<String?>(null)
    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)
    var revealOffset by mutableIntStateOf(-1)
    var revealTick by mutableIntStateOf(0)

    private val undoStack = ArrayList<TextFieldValue>()
    private val redoStack = ArrayList<TextFieldValue>()
    private var lastPush = 0L

    val readOnly: Boolean = FileOps.isService(rel)

    val dirty: Boolean by derivedStateOf { loaded && tfv.text != saved }
    val lang: Lang = Lang.of(file.name)

    suspend fun load() {
        try {
            val t = withContext(Dispatchers.IO) { file.readText(Charsets.UTF_8).replace("\r\n", "\n") }
            saved = t
            tfv = TextFieldValue(t)
            loaded = true
        } catch (e: Exception) {
            error = tr("Не удалось открыть файл: ${e.message ?: e.javaClass.simpleName}", "Couldn't open file: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    suspend fun reload() {
        try {
            val t = withContext(Dispatchers.IO) { file.readText(Charsets.UTF_8).replace("\r\n", "\n") }
            val sel = tfv.selection
            undoStack.clear()
            redoStack.clear()
            lastPush = 0L
            canUndo = false
            canRedo = false
            suppressedText = null
            saved = t
            tfv = TextFieldValue(t, TextRange(sel.start.coerceAtMost(t.length), sel.end.coerceAtMost(t.length)))
            error = null
            loaded = true
        } catch (e: Exception) {
            error = tr("Не удалось открыть файл: ${e.message ?: e.javaClass.simpleName}", "Couldn't open file: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun select(start: Int, end: Int) {
        val n = tfv.text.length
        tfv = TextFieldValue(tfv.text, TextRange(start.coerceIn(0, n), end.coerceIn(0, n)))
        reveal(start)
    }

    fun reveal(offset: Int) {
        revealOffset = offset
        revealTick++
    }

    fun edit(new: TextFieldValue, newStep: Boolean = false) {
        if (readOnly && new.text != tfv.text) return
        if (new.text != tfv.text) {
            val now = System.currentTimeMillis()
            if (newStep || undoStack.isEmpty() || now - lastPush > 700) {
                undoStack.add(tfv)
                UndoBudget.trim(undoStack) { it.text.length }
            }
            lastPush = if (newStep) 0L else now
            redoStack.clear()
        }
        tfv = new
        canUndo = undoStack.isNotEmpty()
        canRedo = redoStack.isNotEmpty()
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        redoStack.add(tfv)
        tfv = undoStack.removeAt(undoStack.lastIndex)
        lastPush = 0L
        canUndo = undoStack.isNotEmpty()
        canRedo = true
    }

    fun redo() {
        if (redoStack.isEmpty()) return
        undoStack.add(tfv)
        tfv = redoStack.removeAt(redoStack.lastIndex)
        lastPush = 0L
        canUndo = true
        canRedo = redoStack.isNotEmpty()
    }

    fun movedTo(newRel: String, newFile: File): DocState = DocState(newRel, newFile).also {
        it.tfv = tfv
        it.saved = saved
        it.loaded = loaded
        it.error = error
        it.undoStack.addAll(undoStack)
        it.redoStack.addAll(redoStack)
        it.canUndo = canUndo
        it.canRedo = canRedo
    }

    fun save(): Int {
        if (readOnly || !loaded || tfv.text == saved) return 0
        return try {
            file.writeTextSafe(tfv.text)
            saved = tfv.text
            1
        } catch (e: Exception) {
            error = tr("Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
            -1
        }
    }
}

@Composable
fun EditorPane(
    doc: DocState,
    completer: Completer?,
    snackbar: SnackbarHostState,
    find: FindState,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onProjectSearch: () -> Unit = {},
) {
    val lang = doc.lang
    val settings = (LocalContext.current.applicationContext as ModForgeApp).settings
    val symbols = remember(settings.symbols) { SymbolBar.parse(settings.symbols) }
    val palette = if (LocalDarkTheme.current) DarkPalette else LightPalette
    val tfv = doc.tfv
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imeOpen = WindowInsets.ime.getBottom(density) > 0

    var suggested by remember(doc) { mutableStateOf<Suggested?>(null) }
    val suggest = !doc.readOnly && settings.completion && lang == Lang.JAVA && completer != null && doc.loaded &&
        tfv.selection.collapsed && tfv.text != doc.suppressedText
    LaunchedEffect(doc, suggest, tfv.text, tfv.selection, completer) {
        if (!suggest || completer == null) {
            suggested = null
            return@LaunchedEffect
        }
        val t = tfv.text
        val cursor = tfv.selection.start
        suggested = withContext(Dispatchers.Default) { completer.complete(t, cursor) }?.let { Suggested(t, cursor, it) }
    }
    val completion: Completion? = if (suggest) suggested?.completion else null

    val compiled = remember(find.query, find.caseSensitive, find.wholeWord, find.regex) {
        Searcher.compile(find.query, find.options)
    }
    val found = remember(compiled, tfv.text, find.open, doc.loaded) {
        val re = compiled.regex
        if (find.open && doc.loaded && re != null) Searcher.findAll(tfv.text, re) else Found.EMPTY
    }
    val findError = compiled.error ?: found.error

    var lint by remember(doc) { mutableStateOf(LintResult("", emptyList())) }
    LaunchedEffect(doc, doc.loaded, tfv.text) {
        if (!doc.loaded) return@LaunchedEffect
        delay(400)
        val t = doc.tfv.text
        val r = withContext(Dispatchers.Default) { Linter.check(t, doc.file.name) }
        lint = LintResult(t, r)
    }
    val problems: List<Diagnostic> = if (lint.text == tfv.text) lint.items else emptyList()

    val big = tfv.text.length > HighlightWindow.LIMIT
    var window by remember(doc) { mutableStateOf(HighlightWindow.START) }
    var laidOutLength by remember(doc) { mutableIntStateOf(0) }
    val tokenCache = remember(doc, lang) { TokenCache(lang) }
    val shownWindow = if (big) window else null
    val transformation = remember(tokenCache, palette, found, find.current, problems, shownWindow) {
        VisualTransformation {
            TransformedText(
                highlight(it.text, lang, palette, found.ranges, find.current, problems, tokenCache.get(it.text), shownWindow),
                OffsetMapping.Identity,
            )
        }
    }

    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val layoutHolder = remember { arrayOfNulls<TextLayoutResult>(1) }

    BackHandler(enabled = find.open) { find.open = false }

    LaunchedEffect(doc, big) {
        if (!big) return@LaunchedEffect
        snapshotFlow { Triple(if (vScroll.isScrollInProgress) -1 else vScroll.value, laidOutLength, viewport.height) }
            .collect { (y, _, height) ->
                val l = layoutHolder[0] ?: return@collect
                if (y < 0 || height <= 0) return@collect
                val from = l.getLineStart(l.getLineForVerticalPosition(y.toFloat()))
                val to = l.getLineEnd(l.getLineForVerticalPosition((y + height).toFloat()))
                if (!HighlightWindow.covers(window, from, to, l.layoutInput.text.length)) {
                    window = HighlightWindow.around(from, to)
                }
            }
    }

    LaunchedEffect(doc, doc.loaded, find.open, find.query, find.caseSensitive, find.wholeWord, find.regex) {
        if (!find.open || !doc.loaded || found.ranges.isEmpty()) {
            find.current = -1
            return@LaunchedEffect
        }
        stepMatch(doc, find, found, forward = true, fromCursor = true)
    }

    LaunchedEffect(doc.revealTick) {
        val off = doc.revealOffset
        if (off < 0) return@LaunchedEffect
        doc.revealOffset = -1
        var layout: TextLayoutResult? = null
        for (i in 0 until 8) {
            withFrameNanos { }
            val c = layoutHolder[0]
            if (doc.loaded && c != null && c.layoutInput.text.length == doc.tfv.text.length) {
                layout = c
                break
            }
        }
        val l = layout ?: return@LaunchedEffect
        val rect = l.getCursorRect(off.coerceIn(0, l.layoutInput.text.length))
        val lineH = rect.bottom - rect.top
        val y = rect.top + with(density) { 8.dp.toPx() }
        val vh = viewport.height.toFloat()
        if (vh > 0f && (y < vScroll.value + lineH || y + 2 * lineH > vScroll.value + vh - with(density) { 88.dp.toPx() })) {
            vScroll.animateScrollTo((y - vh / 3f).toInt().coerceAtLeast(0))
        }
        val vw = viewport.width - with(density) { 44.dp.toPx() }
        val x = rect.left
        if (vw > 0f && (x < hScroll.value + 8f || x > hScroll.value + vw - 48f)) {
            hScroll.animateScrollTo((x - vw / 3f).toInt().coerceAtLeast(0))
        }
    }

    fun onChange(new: TextFieldValue) {
        val old = doc.tfv
        val auto = if (new.selection.collapsed && old.selection.collapsed)
            Editing.autoIndent(old.text, old.selection.start, new.text, new.selection.start) else null
        doc.edit(if (auto != null) TextFieldValue(auto.text, TextRange(auto.cursor)) else new)
    }

    fun applySuggestion(s: Suggestion) {
        val now = suggested ?: return
        if (now.text != doc.tfv.text || now.cursor != doc.tfv.selection.start) return
        val c = now.completion
        val r = completer?.apply(doc.tfv.text, c, s) ?: return
        doc.edit(TextFieldValue(r.text, TextRange(r.cursor)))
        doc.suppressedText = r.text
    }

    fun insertSymbol(s: String, back: Int) {
        val cur = doc.tfv
        val e = Editing.insert(cur.text, cur.selection.start, cur.selection.end, s, back)
        doc.edit(TextFieldValue(e.text, TextRange(e.cursor)))
    }

    Column(modifier) {
        if (find.open && doc.loaded) {
            FindBar(
                doc = doc, find = find, found = found, error = findError,
                onMessage = { msg -> scope.launch { snackbar.showSnackbar(msg) } },
                onProjectSearch = onProjectSearch,
            )
            HorizontalDivider()
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                doc.error != null -> Text(
                    doc.error!!, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp),
                )
                !doc.loaded -> Spacer(Modifier.fillMaxSize())
                else -> {
                    val fontSize = settings.fontSize
                    val wrap = settings.wrapLines
                    val textStyle = TextStyle(
                        fontFamily = FontFamily.Monospace, fontSize = fontSize.sp, lineHeight = (fontSize * 10 / 7).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    val lineCount = remember(tfv.text) { tfv.text.count { it == '\n' } + 1 }
                    val badLines = remember(problems, tfv.text) { problemLines(tfv.text, problems) }
                    var wrapped by remember(doc) { mutableStateOf<TextLayoutResult?>(null) }
                    val rows = wrapped?.takeIf { wrap }
                    val gutter = remember(lineCount, badLines, rows) {
                        buildAnnotatedString {
                            fun number(i: Int) {
                                val sev = badLines[i - 1]
                                if (sev == null) append(i.toString())
                                else withStyle(SpanStyle(color = if (sev == Severity.ERROR) ErrorNum else WarnNum, fontWeight = FontWeight.Bold)) {
                                    append(i.toString())
                                }
                            }
                            if (rows == null) {
                                for (i in 1..lineCount) {
                                    if (i > 1) append('\n')
                                    number(i)
                                }
                            } else {
                                val text = rows.layoutInput.text.text
                                var line = 1
                                var start = 0
                                var row = 0
                                while (line <= lineCount) {
                                    val at = rows.getLineForOffset(start)
                                    while (row < at) { append('\n'); row++ }
                                    number(line)
                                    val end = text.indexOf('\n', start)
                                    if (end < 0) break
                                    start = end + 1
                                    line++
                                }
                            }
                        }
                    }
                    BoxWithConstraints(
                        Modifier.fillMaxSize().onSizeChanged { viewport = it }.pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var size = settings.fontSize.toFloat()
                                var pinching = false
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    if (event.changes.count { it.pressed } >= 2) pinching = true
                                    if (pinching) {
                                        val zoom = event.calculateZoom()
                                        val old = settings.fontSize
                                        size = (size * zoom).coerceIn(5f, 32f)
                                        settings.fontSize = size.roundToInt()
                                        if (settings.fontSize != old) {
                                            val k = settings.fontSize.toFloat() / old
                                            val y = vScroll.value * k
                                            val x = hScroll.value * k
                                            scope.launch {
                                                withFrameNanos { }
                                                vScroll.scrollTo(y.toInt())
                                                hScroll.scrollTo(x.toInt())
                                            }
                                        }
                                        event.changes.forEach { it.consume() }
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        },
                    ) {
                        val minH = maxHeight
                        val minW = maxWidth - 44.dp
                        Row(Modifier.fillMaxSize().verticalScroll(vScroll)) {
                            Text(
                                gutter,
                                style = textStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    textAlign = TextAlign.End,
                                ),
                                modifier = Modifier.widthIn(min = 44.dp).padding(start = 4.dp, end = 8.dp, top = 8.dp),
                            )
                            BasicTextField(
                                value = tfv,
                                onValueChange = ::onChange,
                                readOnly = doc.readOnly,
                                textStyle = textStyle,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                visualTransformation = transformation,
                                onTextLayout = { layoutHolder[0] = it; laidOutLength = it.layoutInput.text.length; if (wrap) wrapped = it },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false,
                                ),
                                modifier = (if (wrap) Modifier.weight(1f) else Modifier.horizontalScroll(hScroll).widthIn(min = minW))
                                    .heightIn(min = minH)
                                    .padding(top = 8.dp, end = 16.dp, bottom = 120.dp),
                            )
                        }
                    }
                }
            }
            if (!imeOpen && doc.loaded && !doc.readOnly) EditorToolbar(
                doc = doc, onSave = onSave, onFind = { find.show(doc, withReplace = true) },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
            )
        }
        if (problems.isNotEmpty() && doc.loaded) {
            ProblemBar(doc, problems)
        }
        Column(Modifier.background(MaterialTheme.colorScheme.surfaceContainer)) {
            if (completion != null) {
                SuggestionRow(completion.items, ::applySuggestion)
                HorizontalDivider()
            }
            if (doc.readOnly) Text(
                tr("Служебный файл: только просмотр", "System file: read-only"),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            ) else if (imeOpen || symbols.isNotEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                if (imeOpen && doc.loaded) HistoryButtons(doc, onSave)
                LazyRow(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(symbols) { key -> KeyChip(key.label) { insertSymbol(key.insert, key.cursorBack) } }
                }
            }
        }
    }
}

fun fixImports(doc: DocState, completer: Completer?): String {
    if (doc.readOnly) return tr("Файл открыт только для просмотра", "This file is read-only")
    val c = completer ?: return tr("Подсказки недоступны", "Suggestions unavailable")
    val m = c.missingImports(doc.tfv.text)
    if (m.unique.isEmpty()) {
        return if (m.ambiguous.isEmpty()) tr("Недостающих импортов нет", "No missing imports")
        else tr("Есть классы с одинаковым именем: ${m.ambiguous.keys.joinToString()} — выберите их из подсказок", "Some classes share a name: ${m.ambiguous.keys.joinToString()}. Pick them from suggestions")
    }
    val old = doc.tfv
    val newText = c.addImports(old.text, m.unique.map { it.name })
    val shift = newText.length - old.text.length
    doc.edit(TextFieldValue(newText, TextRange(old.selection.start + shift)))
    doc.suppressedText = newText
    return tr("Добавлено импортов: ${m.unique.size}", "Imports added: ${m.unique.size}") +
        if (m.ambiguous.isEmpty()) "" else tr(". Выберите вручную: ${m.ambiguous.keys.joinToString()}", ". Pick manually: ${m.ambiguous.keys.joinToString()}")
}

@Composable
private fun ProblemBar(doc: DocState, problems: List<Diagnostic>) {
    val text = doc.tfv.text
    val cursor = doc.tfv.selection.start
    val here = problems.firstOrNull { cursor >= it.start && cursor <= it.end }
    val next = problems.firstOrNull { it.start > cursor } ?: problems.first()
    val shown = here ?: next
    val line = remember(text, shown.start) {
        var n = 1
        for (k in 0 until shown.start.coerceIn(0, text.length)) if (text[k] == '\n') n++
        n
    }
    val errors = problems.count { it.severity == Severity.ERROR }
    val head = buildString {
        if (errors > 0) append(tr("Ошибок: $errors", "Errors: $errors"))
        if (problems.size > errors) { if (isNotEmpty()) append(", "); append(tr("предупреждений: ${problems.size - errors}", "warnings: ${problems.size - errors}")) }
    }
    Surface(color = MaterialTheme.colorScheme.errorContainer) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                Text(
                    tr("$head · строка $line", "$head · line $line"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.75f),
                )
                Text(
                    shown.message, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            TextButton(onClick = { doc.select(next.start, next.end.coerceAtLeast(next.start + 1)) }) { Text(tr("Далее", "Next")) }
        }
    }
}

@Composable
private fun SuggestionRow(list: List<Suggestion>, onPick: (Suggestion) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(list) { s ->
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.clickable { onPick(s) },
            ) {
                Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when (s.kind) {
                            SuggestKind.CLASS -> "C"
                            SuggestKind.PACKAGE -> "▸"
                            SuggestKind.FIELD -> "f"
                            SuggestKind.METHOD -> "m"
                            SuggestKind.EVENT -> "e"
                            SuggestKind.KEYWORD -> "k"
                        },
                        fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Column {
                        Text(s.label, fontFamily = FontFamily.Monospace, fontSize = 13.sp, maxLines = 1)
                        if (s.detail.isNotEmpty()) {
                            Text(
                                s.detail, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.7f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyChip(label: String, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.clickable {
            haptic.performHapticFeedback(HapticFeedbackType.KeyboardTap)
            onClick()
        },
    ) {
        Text(
            label, fontFamily = FontFamily.Monospace, fontSize = 15.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(min = 18.dp),
            textAlign = TextAlign.Center,
        )
    }
}
