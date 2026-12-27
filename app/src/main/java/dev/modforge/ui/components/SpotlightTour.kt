package dev.modforge.ui.components

import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import android.content.SharedPreferences
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.modforge.tr
import dev.modforge.Stats
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private class TourStep(val key: String, val tap: Boolean, val title: String, val text: String)

object Tour {
    internal val targets = mutableStateMapOf<String, Rect>()
    internal var index by mutableIntStateOf(-1)
        private set
    private var prefs: SharedPreferences? = null
    private var app: Context? = null

    internal fun load(context: Context) {
        if (prefs != null) return
        app = context.applicationContext
        val p = context.applicationContext.getSharedPreferences("tour", Context.MODE_PRIVATE)
        prefs = p
        index = p.getInt("step", 0)
    }

    internal fun go(step: Int) {
        index = step
        prefs?.edit()?.putInt("step", step)?.apply()
    }

    fun start() = go(0)

    internal fun finish(completed: Boolean = false) {
        app?.let { Stats.event(it, if (completed) "tutorial_complete" else "tutorial_skip", "step" to index.toString()) }
        go(-1)
    }
}

private fun steps() = listOf(
    TourStep("templates", false, tr("Шаблоны", "Templates"), tr("Здесь готовые заготовки для модов.", "Ready-made starting points for mods.")),
    TourStep("tools", false, tr("Инструменты", "Tools"), tr("Загрузки, поддержка проекта и повтор этого обучения.", "Downloads, project support and this tutorial again.")),
    TourStep("settings", false, tr("Настройки", "Settings"), tr("Тема, язык и другие параметры.", "Theme, language and other options.")),
    TourStep("add", true, tr("Создадим первый мод", "Let's create your first mod"), tr("Нажмите «+».", "Tap +.")),
    TourStep("new_project", true, tr("Новый проект", "New project"), tr("Нажмите «Новый проект».", "Tap New project.")),
    TourStep("wiz_Loader", false, tr("Загрузчик", "Loader"), tr("Это то, на чём работает мод. Выберите загрузчик и нажмите «Далее».", "It's what the mod runs on. Pick a loader, then tap Next.")),
    TourStep("wiz_Version", false, tr("Версия игры", "Game version"), tr("Выберите версию Minecraft и нажмите «Далее».", "Pick a Minecraft version, then tap Next.")),
    TourStep("wiz_Details", false, tr("Данные мода", "Mod details"), tr("Заполните название и автора, затем нажмите «Создать проект».", "Fill in the name and author, then tap Create project.")),
    TourStep("wiz_finish", true, tr("Проект готов", "Project is ready"), tr("Нажмите «Открыть мод».", "Tap Open mod.")),
    TourStep("ov_editor", true, tr("Ваш мод", "Your mod"), tr("Это обзор проекта. Нажмите «Редактор», чтобы увидеть код.", "This is the project overview. Tap Editor to see the code.")),
    TourStep("ide_files", false, tr("Файлы проекта", "Project files"), tr("Здесь дерево файлов: открывайте и создавайте их.", "The file tree: open and create files.")),
    TourStep("ide_Create", false, tr("Создать", "Create"), tr("Мастерская: предметы, блоки, рецепты и другое без ручного кода.", "The workshop: items, blocks, recipes and more without writing code.")),
    TourStep("ide_Search", false, tr("Поиск", "Search"), tr("Ищет по открытому файлу или по всему проекту.", "Searches the open file or the whole project.")),
    TourStep("ide_palette", false, tr("Командная палитра", "Command palette"), tr("Быстрый доступ к любому действию и файлу.", "Quick access to any action or file.")),
    TourStep("ide_run", true, tr("Сборка", "Build"), tr("Теперь соберём мод в jar. Нажмите ▶.", "Now let's build the mod into a jar. Tap ▶.")),
    TourStep("build_repo", false, tr("Репозиторий", "Repository"), tr("Мод собирается на GitHub: проект отправляется в этот репозиторий. Если его нет, приложение создаст приватный.", "The mod is built on GitHub: the project is pushed to this repository. If it doesn't exist, the app creates a private one.")),
    TourStep("build_login", false, tr("Вход в GitHub", "GitHub sign-in"), tr("Нажмите «Войти через GitHub», вставьте код на странице GitHub и вернитесь сюда. Нужен аккаунт GitHub.", "Tap Sign in with GitHub, paste the code on the GitHub page and come back. You need a GitHub account.")),
    TourStep("build_start", false, tr("Запуск", "Start"), tr("Когда всё заполнено, нажмите «Собрать».", "Once everything is filled in, tap Build.")),
    TourStep("build_progress", false, tr("Ход сборки", "Build progress"), tr("Здесь видно, что происходит. Окно можно закрыть: сборка продолжится, прогресс будет в уведомлении.", "This shows what's happening. You can close the window: the build keeps running and shows in a notification.")),
    TourStep("build_failed", false, tr("Ошибки", "Errors"), tr("Здесь причины ошибки. Нажмите на строку с файлом, чтобы перейти к коду, исправьте и соберите снова.", "These are the causes. Tap a line with a file to jump to the code, fix it and build again.")),
    TourStep("build_done", false, tr("Мод готов", "Mod is ready"), tr("Jar можно отправить или сохранить. Обучение пройдено!", "You can share or save the jar. Tutorial complete!")),
)

@Composable
fun Modifier.tourTarget(key: String): Modifier {
    DisposableEffect(key) { onDispose { Tour.targets.remove(key) } }
    return onGloballyPositioned { Tour.targets[key] = it.boundsInRoot() }
        .pointerInput(key) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val up = waitForUpOrCancellation(PointerEventPass.Initial)
                val current = steps().getOrNull(Tour.index)
                if (up != null && current != null && current.tap && current.key == key) Tour.go(Tour.index + 1)
            }
        }
}

@Composable
fun TourOverlay(dialog: Boolean = false) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { Tour.load(context) }
    val steps = steps()
    val index = Tour.index
    if (index >= steps.size) {
        LaunchedEffect(index) { Tour.finish(completed = true) }
        return
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val current = steps.getOrNull(index)?.takeIf { it.key.startsWith("build_") == dialog }
    val bounds = current?.let { Tour.targets[it.key] }?.takeIf { !it.isEmpty }
    val step = current?.takeIf { bounds != null }

    val add = steps.indexOfFirst { it.key == "add" }
    val finish = steps.indexOfFirst { it.key == "wiz_finish" }
    val lost = step == null && index > add && index <= finish && Tour.targets.containsKey("add")
    LaunchedEffect(lost, index) {
        if (lost) {
            delay(1200)
            Tour.go(add)
        }
    }
    val ahead = if (dialog && current != null && step == null) {
        (index + 1 until steps.size).firstOrNull { Tour.targets[steps[it].key]?.isEmpty == false }
    } else null
    LaunchedEffect(ahead) {
        if (ahead != null) {
            delay(600)
            Tour.go(ahead)
        }
    }
    BackHandler(enabled = step != null) { Tour.finish() }

    Layout(
        modifier = Modifier.fillMaxSize().onGloballyPositioned { origin = it.positionInRoot() },
        content = {
            if (step != null && bounds != null) {
                val rect = bounds.translate(-origin.x, -origin.y)
                val accent = MaterialTheme.colorScheme.primaryContainer
                val next = { Tour.go(index + 1) }
                Canvas(
                    Modifier.fillMaxSize()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                ) {
                    val hole = rect.inflate(6.dp.toPx())
                    val radius = CornerRadius(16.dp.toPx())
                    drawRect(Color.Black.copy(alpha = 0.75f))
                    drawRoundRect(Color.Transparent, hole.topLeft, hole.size, radius, blendMode = BlendMode.Clear)
                    drawRoundRect(accent, hole.topLeft, hole.size, radius, style = Stroke(2.dp.toPx()))

                    val below = rect.center.y < size.height / 2
                    val margin = 16.dp.toPx()
                    val width = minOf(size.width - margin * 2, 360.dp.toPx()).coerceAtLeast(0f)
                    val left = (rect.center.x - width / 2).coerceIn(margin, maxOf(margin, size.width - margin - width))
                    val gap = 72.dp.toPx()
                    val from = Offset(left + width / 2, if (below) hole.bottom + gap - 6.dp.toPx() else hole.top - gap + 6.dp.toPx())
                    val to = Offset(rect.center.x, if (below) hole.bottom + 6.dp.toPx() else hole.top - 6.dp.toPx())
                    drawLine(accent, from, to, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                    val angle = atan2(to.y - from.y, to.x - from.x)
                    val head = 14.dp.toPx()
                    val tip = Path().apply {
                        moveTo(to.x, to.y)
                        lineTo(to.x - head * cos(angle - 0.5f), to.y - head * sin(angle - 0.5f))
                        lineTo(to.x - head * cos(angle + 0.5f), to.y - head * sin(angle + 0.5f))
                        close()
                    }
                    drawPath(tip, accent)
                }
                Box(Modifier.fillMaxSize()) {
                    val density = LocalDensity.current
                    val areas = if (!step.tap) listOf(null) else with(density) {
                        val h = rect.inflate(6.dp.toPx())
                        val far = 10_000f
                        listOf(
                            Rect(0f, 0f, far, h.top), Rect(0f, h.bottom, far, far),
                            Rect(0f, h.top, h.left, h.bottom), Rect(h.right, h.top, far, h.bottom),
                        )
                    }
                    areas.forEach { area ->
                        val place = if (area == null) Modifier.fillMaxSize() else with(density) {
                            Modifier.offset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
                                .size(area.width.coerceAtLeast(0f).toDp(), area.height.coerceAtLeast(0f).toDp())
                        }
                        Box(place.pointerInput(index) { detectTapGestures { if (!step.tap) next() } })
                    }
                }
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(
                        Modifier.pointerInput(index) { detectTapGestures { if (!step.tap) next() } }.padding(start = 20.dp, top = 16.dp, end = 12.dp, bottom = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(step.title, style = MaterialTheme.typography.titleMedium)
                        Text(step.text, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${index + 1}/${steps.size} · " +
                                    if (step.tap) tr("нажмите на элемент", "tap the highlighted item") else tr("нажмите, чтобы продолжить", "tap to continue"),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(onClick = { Tour.finish() }) { Text(tr("Пропустить", "Skip")) }
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        if (bounds == null || measurables.size < 3) return@Layout layout(w, h) {}
        val rect = bounds.translate(-origin.x, -origin.y)
        val margin = 16.dp.roundToPx()
        val width = minOf(w - margin * 2, 360.dp.roundToPx()).coerceAtLeast(0)
        val canvas = measurables[0].measure(constraints)
        val blockers = measurables[1].measure(constraints)
        val card = measurables[2].measure(Constraints(minWidth = width, maxWidth = width, maxHeight = h))
        val x = (rect.center.x.roundToInt() - width / 2).coerceIn(margin, maxOf(margin, w - margin - width))
        val away = 6.dp.roundToPx() + 72.dp.roundToPx()
        val y = if (rect.center.y < h / 2) rect.bottom.roundToInt() + away else rect.top.roundToInt() - away - card.height
        layout(w, h) {
            canvas.place(0, 0)
            blockers.place(0, 0)
            card.place(x, y.coerceIn(0, maxOf(0, h - card.height)))
        }
    }
}
