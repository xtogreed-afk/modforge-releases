package dev.modforge.ui.home

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import dev.modforge.ui.components.ActionCard
import dev.modforge.ui.theme.Spacing
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.Stairs
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.ModForgeApp
import dev.modforge.data.Mc
import dev.modforge.generator.FoodSpec
import dev.modforge.generator.PresetKind
import dev.modforge.generator.RegContext
import dev.modforge.generator.RegDraft
import dev.modforge.generator.RegKind
import dev.modforge.generator.RegistryWriter
import dev.modforge.generator.Snippet
import dev.modforge.generator.SnippetCtx
import dev.modforge.generator.SnippetLibrary

object OpenPreset {
    var modId by mutableStateOf<String?>(null)
    var kind = PresetKind.FOOD
}

private enum class Section(val title: String) { PRESETS(tr("Шаблоны", "Templates")), EXAMPLES(tr("Примеры", "Examples")), DOCS(tr("Справка", "Docs")) }

private object ExploreState {
    var section by mutableStateOf(Section.PRESETS)
    var loader by mutableStateOf("fabric")
    var version by mutableStateOf<String?>(null)
    var mapping by mutableStateOf<String?>(null)
    var category by mutableStateOf(REGISTRY)
}

internal fun showPresets() {
    ExploreState.section = Section.PRESETS
}

private val REGISTRY = tr("Регистрация", "Registration")

private class Example(val title: String, val category: String, val code: String, val note: String = "")

private fun withImports(imports: List<String>, body: String) =
    if (imports.isEmpty()) body else imports.distinct().sorted().joinToString("\n") { "import $it;" } + "\n\n" + body

private fun example(s: Snippet, c: SnippetCtx): Example {
    val body = s.body
        .replace("@Mixin({{cursor}}.class)", "@Mixin(TargetClass.class)")
        .replace("method = \"{{cursor}}\"", "method = \"methodName\"")
        .replace("literal(\"{{cursor}}\")", tr("literal(\"Привет!\")", "literal(\"Hello!\")"))
        .replace("{{selection}}", tr("// ваш код", "// your code"))
        .replace("{{cursor}}", "")
    return Example(s.title, s.category, withImports(s.imports, SnippetLibrary.fill(body, c)), SnippetLibrary.fill(s.note, c))
}

private fun registration(title: String, c: SnippetCtx, draft: RegDraft): Example? = runCatching {
    val main = "package ${c.packageName};\n\npublic class ExampleMod {\n}\n"
    val result = RegistryWriter.apply(RegContext(c.loaderId, c.mcVersion, c.mappingId, c.modId), draft, "ExampleMod", main, null, null)
    Example(title, REGISTRY, result.registrySrc.trimEnd(), tr("Файл ${result.registryClass}.java. Вызов из главного класса приложение добавляет само.", "File ${result.registryClass}.java. The app adds the call from the main class itself."))
}.getOrNull()

private fun examplesFor(c: SnippetCtx): List<Example> = listOfNotNull(
    registration(tr("Предмет", "Item"), c, RegDraft(RegKind.ITEM, "candy")),
    registration(tr("Еда", "Food"), c, RegDraft(RegKind.ITEM, "berry_pie", food = FoodSpec(6, 0.6f))),
    registration(tr("Блок с предметом", "Block with item"), c, RegDraft(RegKind.BLOCK, "ruby_block", requiresTool = true)),
) + SnippetLibrary.builtin(c).map { example(it, c) }

private fun presetIcon(kind: PresetKind) = when (kind) {
    PresetKind.ORE -> Icons.Rounded.Diamond
    PresetKind.SLAB -> Icons.Rounded.Layers
    PresetKind.STAIRS -> Icons.Rounded.Stairs
    PresetKind.FOOD -> Icons.Rounded.Restaurant
}

private val TOKEN = Regex(
    """(//[^\n]*|/\*[\s\S]*?\*/)|("(?:\\.|[^"\\\n])*")|(@\w+)""" +
        """|\b(import|package|public|private|protected|static|final|abstract|class|interface|new|return|void|int|boolean|float|if|else|try|catch|this|null|true|false)\b""" +
        """|\b(\d+(?:\.\d+)?[fFL]?)\b""",
)

@Composable
private fun highlight(code: String): AnnotatedString {
    val c = MaterialTheme.colorScheme
    return remember(code, c) {
        buildAnnotatedString {
            append(code)
            TOKEN.findAll(code).forEach { m ->
                val style = when {
                    m.groups[1] != null -> SpanStyle(color = c.outline)
                    m.groups[2] != null -> SpanStyle(color = c.tertiary)
                    m.groups[3] != null -> SpanStyle(color = c.secondary, fontWeight = FontWeight.Bold)
                    m.groups[4] != null -> SpanStyle(color = c.primary, fontWeight = FontWeight.Bold)
                    else -> SpanStyle(color = c.error)
                }
                addStyle(style, m.range.first, m.range.last + 1)
            }
        }
    }
}

@Composable
internal fun CodeBlock(code: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier.fillMaxWidth().background(colors.primary.copy(alpha = 0.08f)).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { clipboard.setText(AnnotatedString(code)); copied = true }) {
                    Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (copied) tr("Скопировано", "Copied") else tr("Копировать", "Copy"))
                }
            }
            Text(
                highlight(code), Modifier.horizontalScroll(rememberScrollState()).padding(16.dp), softWrap = false,
                fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SectionTabs() {
    val colors = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Section.values().forEach { sec ->
            val selected = ExploreState.section == sec
            Surface(
                onClick = { ExploreState.section = sec }, shape = MaterialTheme.shapes.extraLarge,
                color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    sec.title, Modifier.padding(vertical = 10.dp),
                    color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                    style = if (selected) MaterialTheme.typography.labelLargeEmphasized else MaterialTheme.typography.labelLarge,
                    textAlign = TextAlign.Center, maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(o == selected, { onSelect(o) }, { Text(label(o)) }) }
    }
}

@Composable
private fun ExampleCard(e: Example, key: String) {
    var open by remember(key) { mutableStateOf(false) }
    Surface(
        onClick = { open = !open }, shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(e.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (open) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand"))
            }
            if (open) {
                if (e.note.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(e.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                CodeBlock(e.code)
            }
        }
    }
}

@Composable
internal fun ExploreTab(projects: List<Pair<String, String>>, modifier: Modifier, onNewProject: () -> Unit, onOpen: (String) -> Unit) {
    var picking by remember { mutableStateOf<PresetKind?>(null) }
    var versionMenu by remember { mutableStateOf(false) }
    val repo = (LocalContext.current.applicationContext as ModForgeApp).repo
    val matrix by repo.matrixFlow.collectAsState()

    val loader = matrix.loaders.firstOrNull { it.id == ExploreState.loader } ?: matrix.loaders.firstOrNull()
    val entries = loader?.entries.orEmpty().sortedWith { a, b -> Mc.compare(b.mc, a.mc) }
    val entry = entries.firstOrNull { it.mc == ExploreState.version } ?: entries.firstOrNull()
    val mappings = entry?.mappings.orEmpty()
    val mapping = mappings.firstOrNull { it.id == ExploreState.mapping } ?: mappings.firstOrNull()
    val ctx = if (loader != null && entry != null) SnippetCtx(loader.id, entry.mc, mapping?.id, "mymod", "com.example.mymod") else null
    val examples = remember(ctx) { ctx?.let { examplesFor(it) }.orEmpty() }
    val categories = examples.map { it.category }.distinct()
    val category = ExploreState.category.takeIf { it in categories } ?: categories.firstOrNull().orEmpty()

    LazyColumn(modifier, contentPadding = PaddingValues(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        item { Text(tr("Шаблоны", "Templates"), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.headlineMediumEmphasized) }
        item { SectionTabs() }
        when (ExploreState.section) {
            Section.PRESETS -> {
                item {
                    Text(
                        tr("Коснитесь шаблона и выберите проект: код подстроится под его версию и загрузчик.", "Tap a template and pick a project: the code adapts to its version and loader."),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                itemsIndexed(PresetKind.values().toList()) { i, k ->
                    Box(Modifier) { ActionCard(presetIcon(k), k.label, k.hint) { picking = k } }
                }
            }
            Section.EXAMPLES -> {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChipRow(matrix.loaders.map { it.id }, loader?.id.orEmpty(), { id -> matrix.loaders.first { it.id == id }.name }) {
                            ExploreState.loader = it
                        }
                        Box {
                            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { versionMenu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Minecraft ${entry?.mc.orEmpty()}")
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Rounded.ExpandMore, null)
                            }
                            DropdownMenu(expanded = versionMenu, onDismissRequest = { versionMenu = false }) {
                                entries.forEach { e ->
                                    DropdownMenuItem(text = { Text(e.mc) }, onClick = { versionMenu = false; ExploreState.version = e.mc })
                                }
                            }
                        }
                        if (mappings.size > 1) {
                            ChipRow(mappings.map { it.id }, mapping?.id.orEmpty(), { id -> mappings.first { it.id == id }.name }) {
                                ExploreState.mapping = it
                            }
                        }
                        ChipRow(categories, category, { it }) { ExploreState.category = it }
                    }
                }
                items(examples.filter { it.category == category }) { e ->
                    ExampleCard(e, "${ctx?.loaderId}/${ctx?.mcVersion}/${ctx?.mappingId}/${e.category}/${e.title}")
                }
            }
            Section.DOCS -> item { OnlineTemplates() }
        }
    }

    picking?.let { kind ->
        AlertDialog(
            onDismissRequest = { picking = null },
            title = { Text(tr("В какой проект добавить?", "Add to which project?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (projects.isEmpty()) Text(tr("Проектов пока нет. Сначала создайте проект.", "No projects yet. Create one first."))
                    projects.forEach { (id, name) ->
                        TextButton(onClick = {
                            picking = null
                            OpenPreset.kind = kind
                            OpenPreset.modId = id
                            onOpen(id)
                        }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                    }
                }
            },
            confirmButton = {
                if (projects.isEmpty()) TextButton(onClick = { picking = null; onNewProject() }) { Text(tr("Новый проект", "New project")) }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}
