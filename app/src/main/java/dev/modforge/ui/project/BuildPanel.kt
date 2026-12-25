package dev.modforge.ui.project

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.build.BuildPhase
import dev.modforge.build.BuildUiState
import dev.modforge.build.Level
import dev.modforge.build.LogLine
import dev.modforge.build.StepState
import dev.modforge.build.formatElapsed
import dev.modforge.build.formatSize
import dev.modforge.editor.BuildErrorLinks
import dev.modforge.editor.SourceRef
import dev.modforge.launcher.ZalithLayout
import dev.modforge.ui.components.WaveProgress
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TIME = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
private val TASK = Regex("""^> Task (\S+?)(?: (UP-TO-DATE|FROM-CACHE|NO-SOURCE|SKIPPED|FAILED))?\s*$""")
private val SRC = Regex("""([^/\s]+\.(?:kt|java|kts|xml|gradle)):(\d+)(?::\d+)?:?\s*(.*)""")

@Composable
private fun levelColor(level: Level): Color = when (level) {
    Level.STEP -> MaterialTheme.colorScheme.primary
    Level.WARN -> MaterialTheme.colorScheme.tertiary
    Level.ERROR -> MaterialTheme.colorScheme.error
    Level.INFO -> MaterialTheme.colorScheme.onSurface
}

private val LOG_HEIGHT = 380.dp

@Composable
fun BuildProgressView(
    ui: BuildUiState,
    modId: String,
    onStop: () -> Unit,
    onCopy: (String) -> Unit,
    saveMessage: String?,
    onSaveAs: (File) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit,
    gameTest: GameTestState? = null,

    onOpenSource: ((SourceRef) -> Boolean)? = null,
) {
    val cs = MaterialTheme.colorScheme
    val phase = ui.phase
    val running = phase == BuildPhase.Running
    val failed = phase == BuildPhase.Failed || phase == BuildPhase.Cancelled
    val steps = ui.stepList
    val warnings = remember(ui.lines.size) { ui.lines.count { it.level == Level.WARN } }
    val errors = remember(ui.lines.size) { ui.lines.count { it.level == Level.ERROR } }
    val tasks = remember(ui.lines.size) { parseTasks(ui.lines) }
    val upToDate = tasks.count { it.status == "UP-TO-DATE" }
    val cached = tasks.count { it.status == "FROM-CACHE" }

    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf("") }
    var level by remember { mutableStateOf<Level?>(null) }
    var confirmStop by remember { mutableStateOf(false) }
    var showExtra by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val uri = LocalUriHandler.current
    val ctx = LocalContext.current
    val openSource: ((SourceRef) -> Unit)? = onOpenSource?.let { go ->
        { ref: SourceRef ->
            if (!go(ref)) Toast.makeText(ctx, "Файла ${ref.path.substringAfterLast('/')} нет в проекте", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(running) { while (running) { now = System.currentTimeMillis(); delay(1000) } }
    LaunchedEffect(copied) { if (copied) { delay(1500); copied = false } }
    val elapsed = (if (ui.endedAt > 0) ui.endedAt else now) - ui.startedAt
    val copy: (String) -> Unit = { onCopy(it); copied = true }

    val (bg, fg) = when {
        failed -> cs.errorContainer to cs.onErrorContainer
        phase == BuildPhase.Success -> cs.tertiaryContainer to cs.onTertiaryContainer
        else -> cs.primaryContainer to cs.onPrimaryContainer
    }
    val bgA by animateColorAsState(bg, label = "heroBg")
    val fgA by animateColorAsState(fg, label = "heroFg")
    val shown by animateFloatAsState(if (phase == BuildPhase.Success) 1f else ui.progress, label = "pct")

    val title = when (phase) {
        BuildPhase.Running -> "Идёт сборка"
        BuildPhase.Success -> "Мод собран"
        BuildPhase.Failed -> "Сборка не удалась"
        BuildPhase.Cancelled -> "Сборка остановлена"
        BuildPhase.Form -> ""
    }
    val subtitle = when (phase) {
        BuildPhase.Running -> ui.currentStep.ifBlank { "Подготовка" }
        BuildPhase.Success -> ui.outcome?.jars?.let(ZalithLayout::mainJar)?.let(ZalithLayout::installName) ?: modId
        BuildPhase.Failed -> ui.outcome?.failure ?: ui.error ?: "Неизвестная ошибка"
        BuildPhase.Cancelled -> "Остановлено вами, запуск на GitHub отменён"
        BuildPhase.Form -> ""
    }

    Column(
        Modifier.fillMaxWidth().fillMaxHeight(0.9f).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = RoundedCornerShape(24.dp), color = bgA, contentColor = fgA) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        StatusBadge(phase, fgA)
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            AnimatedContent(subtitle, label = "subtitle") {
                                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${(shown * 100).toInt()}%", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            Text(formatElapsed(elapsed), style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                        }
                    }
                    if (running) {
                        WaveProgress(ui.progress)
                    } else {
                        LinearProgressIndicator(
                            progress = { shown },
                            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                            color = fgA,
                            trackColor = fgA.copy(alpha = 0.18f),
                        )
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (steps.isNotEmpty()) Pill("${steps.count { it.done }}/${steps.size} шагов", fgA) { tab = 1 }
                        if (upToDate > 0) Pill("UP-TO-DATE $upToDate", fgA) { tab = 2 }
                        if (cached > 0) Pill("из кэша $cached", fgA) { tab = 2 }
                        if (warnings > 0) Pill("⚠ $warnings", fgA) { tab = 3 }
                        if (errors > 0) Pill("✕ $errors", fgA) { tab = 3 }
                    }
                }
            }

            ui.outcome?.let { o ->
                if (o.success) {

                    val main = ZalithLayout.mainJar(o.jars)
                    val extra = o.jars.filter { it != main }
                    if (gameTest != null && main != null) GameTestCard(gameTest, main)
                    saveMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = cs.primary) }
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        main?.let { jar ->
                            TextButton(onClick = { onSaveAs(jar) }) {
                                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Сохранить jar (${formatSize(jar.length())})")
                            }
                        }
                        if (extra.isNotEmpty()) {
                            TextButton(onClick = { showExtra = !showExtra }) {
                                Text(if (showExtra) "Скрыть исходники" else "Исходники (${extra.size})")
                            }
                        }
                    }
                    if (showExtra) extra.forEach { jar -> JarCard(jar) { onSaveAs(jar) } }
                }
                if (!running) {
                    TextButton(onClick = { runCatching { uri.openUri(o.runUrl) } }) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Открыть запуск на GitHub")
                    }
                }
            }

            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Журнал") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(if (steps.isEmpty()) "Шаги" else "Шаги ${steps.size}") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(if (tasks.isEmpty()) "Задачи" else "Задачи ${tasks.size}") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text(if (warnings + errors == 0) "Проблемы" else "Проблемы ${warnings + errors}") })
            }

            Box(Modifier.fillMaxWidth().height(LOG_HEIGHT)) {
                AnimatedContent(tab, label = "tab") { t ->
                    when (t) {
                        0 -> LogTab(ui.lines, running, filter, { filter = it }, level, { level = it }, copy, openSource)
                        1 -> StepsTab(steps)
                        2 -> TasksTab(tasks)
                        else -> ProblemsTab(ui.lines, copy, openSource)
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { copy(ui.asText()) }, enabled = ui.lines.isNotEmpty()) {
                Icon(Icons.Rounded.ContentCopy, "Копировать журнал")
            }
            AnimatedVisibility(copied) { Text("Скопировано", style = MaterialTheme.typography.labelMedium, color = cs.primary) }
            Spacer(Modifier.weight(1f))
            if (running) {
                TextButton(onClick = onClose) { Text("Свернуть") }
                Button(
                    onClick = { confirmStop = true },
                    colors = ButtonDefaults.buttonColors(containerColor = cs.error, contentColor = cs.onError),
                ) {
                    Icon(Icons.Rounded.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Остановить")
                }
            } else {
                TextButton(onClick = onClose) { Text("Закрыть") }
                FilledTonalButton(onClick = onBack) { Text(if (phase == BuildPhase.Success) "Новая сборка" else "Повторить") }
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text("Остановить сборку?") },
            text = { Text("Запуск на GitHub тоже будет отменён.") },
            confirmButton = { TextButton(onClick = { confirmStop = false; onStop() }) { Text("Остановить") } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("Продолжить") } },
        )
    }
}

@Composable
private fun StatusBadge(phase: BuildPhase, tint: Color) {
    Box(Modifier.size(48.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Crossfade(phase, label = "badge") { p ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (p) {
                    BuildPhase.Running -> CircularProgressIndicator(Modifier.size(26.dp), color = tint, strokeWidth = 3.dp)
                    BuildPhase.Success -> Icon(Icons.Rounded.CheckCircle, null, Modifier.size(28.dp), tint = tint)
                    BuildPhase.Failed -> Icon(Icons.Rounded.Error, null, Modifier.size(28.dp), tint = tint)
                    BuildPhase.Cancelled -> Icon(Icons.Rounded.Cancel, null, Modifier.size(28.dp), tint = tint)
                    BuildPhase.Form -> {}
                }
            }
        }
    }
}

@Composable
private fun Pill(text: String, tint: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = CircleShape, color = tint.copy(alpha = 0.14f), contentColor = tint) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun JarCard(jar: File, onSave: () -> Unit) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(jar.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatSize(jar.length()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = onSave) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Сохранить как…")
            }
        }
    }
}

@Composable
private fun EmptyState(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LogTab(
    lines: List<LogLine>,
    running: Boolean,
    filter: String,
    onFilter: (String) -> Unit,
    level: Level?,
    onLevel: (Level?) -> Unit,
    onCopy: (String) -> Unit,
    onOpenSource: ((SourceRef) -> Unit)?,
) {
    val visible = remember(lines.size, filter, level) {
        lines.filter { (level == null || it.level == level) && (filter.isBlank() || it.text.contains(filter, ignoreCase = true)) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = filter, onValueChange = onFilter, singleLine = true, shape = CircleShape,
            placeholder = { Text("Фильтр журнала") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (filter.isNotEmpty()) IconButton(onClick = { onFilter("") }) { Icon(Icons.Rounded.Close, "Очистить") } },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = level == null, onClick = { onLevel(null) }, label = { Text("Все") })
            FilterChip(selected = level == Level.STEP, onClick = { onLevel(Level.STEP) }, label = { Text("Этапы") })
            FilterChip(selected = level == Level.WARN, onClick = { onLevel(Level.WARN) }, label = { Text("Предупреждения") })
            FilterChip(selected = level == Level.ERROR, onClick = { onLevel(Level.ERROR) }, label = { Text("Ошибки") })
        }
        LogList(visible, live = running && filter.isBlank() && level == null, onCopy = onCopy, onOpenSource = onOpenSource, modifier = Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun LogList(lines: List<LogLine>, live: Boolean, onCopy: (String) -> Unit, onOpenSource: ((SourceRef) -> Unit)?, modifier: Modifier) {
    val cs = MaterialTheme.colorScheme
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(state) { snapshotFlow { state.lastScrolledBackward }.collect { if (it) follow = false } }
    LaunchedEffect(state) { snapshotFlow { state.canScrollForward }.collect { if (!it) follow = true } }
    LaunchedEffect(lines.size) { if (live && follow && lines.isNotEmpty()) state.scrollToItem(lines.lastIndex) }

    Box(modifier.clip(RoundedCornerShape(16.dp)).background(cs.surfaceContainerHigh)) {
        if (lines.isEmpty()) {
            EmptyState("Пока пусто")
        } else {
            LazyColumn(state = state, contentPadding = PaddingValues(8.dp)) {
                items(lines.size) { i ->
                    val l = lines.getOrNull(i) ?: return@items
                    val c = levelColor(l.level)
                    val tinted = l.level == Level.WARN || l.level == Level.ERROR
                    val ref = if (onOpenSource != null) remember(l.text) { BuildErrorLinks.find(l.text) } else null
                    Text(
                        buildAnnotatedString {
                            val prefix = if (l.ts > 0) TIME.format(Date(l.ts)) + "  " else ""
                            if (prefix.isNotEmpty()) withStyle(SpanStyle(color = cs.onSurfaceVariant)) { append(prefix) }
                            append(l.text)
                            if (ref != null) addStyle(SpanStyle(textDecoration = TextDecoration.Underline), prefix.length + ref.start, prefix.length + ref.end)
                        },
                        color = c,
                        fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp,
                        fontWeight = if (l.level == Level.STEP) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (tinted) c.copy(alpha = 0.10f) else Color.Transparent)
                            .combinedClickable(onClick = { if (ref != null) onOpenSource?.invoke(ref) }, onLongClick = { onCopy(l.text) })
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
        }
        AnimatedVisibility(!follow && live, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)) {
            SmallFloatingActionButton(onClick = {
                follow = true
                scope.launch { if (lines.isNotEmpty()) state.scrollToItem(lines.lastIndex) }
            }) { Icon(Icons.Rounded.KeyboardArrowDown, "Вниз") }
        }
    }
}

@Composable
private fun StepsTab(steps: List<StepState>) {
    if (steps.isEmpty()) {
        EmptyState("Шаги появятся после запуска")
        return
    }
    val state = rememberLazyListState()
    val runIdx = steps.indexOfFirst { it.running }
    LaunchedEffect(runIdx) { if (runIdx >= 0) state.animateScrollToItem((runIdx - 2).coerceAtLeast(0)) }
    LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(steps.size) { i -> StepRow(steps[i]) }
    }
}

@Composable
private fun StepRow(s: StepState) {
    val cs = MaterialTheme.colorScheme
    val skipped = s.done && s.conclusion == "skipped"
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (s.running) cs.primaryContainer.copy(alpha = 0.45f) else Color.Transparent)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            when {
                s.failed -> Icon(Icons.Rounded.Cancel, null, tint = cs.error)
                skipped -> Icon(Icons.Rounded.RemoveCircleOutline, null, tint = cs.outline)
                s.done -> Icon(Icons.Rounded.CheckCircle, null, tint = cs.primary)
                s.running -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else -> Icon(Icons.Rounded.RadioButtonUnchecked, null, tint = cs.outlineVariant)
            }
        }
        Text(
            s.name,
            style = MaterialTheme.typography.bodyMedium,
            color = when { s.failed -> cs.error; skipped || !(s.done || s.running) -> cs.onSurfaceVariant; else -> cs.onSurface },
            fontWeight = if (s.running) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ProblemsTab(lines: List<LogLine>, onCopy: (String) -> Unit, onOpenSource: ((SourceRef) -> Unit)?) {
    val items = remember(lines.size) {
        lines.filter { it.level == Level.WARN || it.level == Level.ERROR }.distinctBy { it.text }
    }
    if (items.isEmpty()) {
        EmptyState("Проблем нет")
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
            items(items.size) { i -> ProblemCard(items[i], onCopy, onOpenSource) }
        }
    }
}

@Composable
private fun ProblemCard(l: LogLine, onCopy: (String) -> Unit, onOpenSource: ((SourceRef) -> Unit)?) {
    val cs = MaterialTheme.colorScheme
    val isErr = l.level == Level.ERROR
    val tint = if (isErr) cs.error else cs.tertiary
    val ref = if (onOpenSource != null) remember(l.text) { BuildErrorLinks.find(l.text) } else null
    val m = SRC.find(l.text)
    val head = m?.let { "${it.groupValues[1]}:${it.groupValues[2]}" }
    val body = (m?.groupValues?.get(3)?.ifBlank { null } ?: l.text).removePrefix("warning: ").removePrefix("error: ")
    Surface(shape = RoundedCornerShape(14.dp), color = tint.copy(alpha = 0.10f)) {
        Row(
            Modifier.fillMaxWidth().combinedClickable(onClick = { if (ref != null) onOpenSource?.invoke(ref) }, onLongClick = { onCopy(l.text) }).padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(if (isErr) Icons.Rounded.Error else Icons.Rounded.Warning, null, Modifier.size(20.dp), tint = tint)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (head != null) Text(
                    head, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = tint,
                    textDecoration = if (ref != null) TextDecoration.Underline else null,
                )
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private class TaskRow(val name: String, val status: String?)

private fun parseTasks(lines: List<LogLine>): List<TaskRow> =
    lines.mapNotNull { l -> TASK.find(l.text)?.let { TaskRow(it.groupValues[1], it.groupValues[2].ifBlank { null }) } }

@Composable
private fun TasksTab(tasks: List<TaskRow>) {
    if (tasks.isEmpty()) {
        EmptyState("Задачи Gradle появятся после завершения сборки")
        return
    }
    val cs = MaterialTheme.colorScheme
    val upToDate = tasks.count { it.status == "UP-TO-DATE" }
    val cached = tasks.count { it.status == "FROM-CACHE" }
    val executed = tasks.count { it.status == null }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "UP-TO-DATE: $upToDate · из кэша: $cached · выполнено: $executed · всего: ${tasks.size}",
            style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(tasks.size) { i ->
                val t = tasks[i]
                val (label, color) = when (t.status) {
                    "UP-TO-DATE" -> "UP-TO-DATE" to cs.primary
                    "FROM-CACHE" -> "FROM-CACHE" to cs.tertiary
                    "FAILED" -> "FAILED" to cs.error
                    null -> "выполнено" to cs.onSurface
                    else -> t.status.orEmpty() to cs.outline
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(t.name, Modifier.weight(1f), fontFamily = FontFamily.Monospace, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Surface(shape = CircleShape, color = color.copy(alpha = 0.14f), contentColor = color) {
                        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 3.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}
