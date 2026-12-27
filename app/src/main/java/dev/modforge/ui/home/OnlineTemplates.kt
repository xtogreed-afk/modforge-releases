package dev.modforge.ui.home

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import dev.modforge.ModForgeApp
import dev.modforge.data.DocsVersions
import dev.modforge.data.Mc
import dev.modforge.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

private enum class Docs(val title: String, val repo: String) {
    FABRIC("Fabric", "FabricMC/fabric-docs"),
    NEOFORGE("NeoForge", "neoforged/Documentation"),
    FORGE("Forge", "MinecraftForge/Documentation");

    fun raw(ref: String, path: String) = "https://raw.githubusercontent.com/$repo/$ref/$path"
}

private val words = mapOf(
    "меч" to "tool", "кирк" to "tool", "топор" to "tool", "инструмент" to "tool", "брон" to "armor",
    "щит" to "shield", "еда" to "food", "блок" to "block", "предмет" to "item", "команд" to "command",
    "зель" to "potion", "рецепт" to "recipe", "моб" to "entit", "сущност" to "entit", "звук" to "sound",
    "жидк" to "fluid", "топлив" to "fuel", "частиц" to "particle", "сеть" to "network", "чар" to "enchant",
)

private val trees = HashMap<String, List<String>>()
private var fabricLatest: String? = null
private var neoLabels: Map<String, String>? = null
private var forgeBranches: List<String>? = null

private fun tree(docs: Docs, ref: String): List<String> = trees.getOrPut("${docs.repo}@$ref") {
    Json.parseToJsonElement(Http.get("https://api.github.com/repos/${docs.repo}/git/trees/$ref?recursive=1"))
        .jsonObject["tree"]!!.jsonArray.map { it.jsonObject["path"]!!.jsonPrimitive.content }
        .filter { it.endsWith(".md") }
}

private fun place(docs: Docs, version: String): DocsVersions.Place = when (docs) {
    Docs.FABRIC -> {
        val latest = fabricLatest ?: Regex("""def minecraftVersion = "([^"]+)"""")
            .find(Http.get(docs.raw("HEAD", "reference/latest/build.gradle")))?.groupValues?.get(1).orEmpty()
            .also { fabricLatest = it }
        DocsVersions.fabric(tree(docs, "HEAD"), latest, version)
    }
    Docs.NEOFORGE -> {
        val labels = neoLabels ?: Json.parseToJsonElement(Http.get(docs.raw("HEAD", "version_labels.json"))).jsonObject
            .mapValues { it.value.jsonObject["label"]!!.jsonPrimitive.content }
            .also { neoLabels = it }
        DocsVersions.neoForge(labels, version)
    }
    Docs.FORGE -> {
        val branches = forgeBranches ?: Json.parseToJsonElement(
            Http.get("https://api.github.com/repos/${docs.repo}/branches?per_page=100")
        ).jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }.also { forgeBranches = it }
        DocsVersions.forge(branches, version)
    }
}

private fun find(docs: Docs, version: String, query: String): Pair<DocsVersions.Place, List<String>> {
    val at = place(docs, version)
    val q = query.trim().lowercase()
    val key = words.entries.firstOrNull { it.key in q }?.value ?: q
    return at to tree(docs, at.ref).filter { it.startsWith(at.root) && key in it.removePrefix(at.root).lowercase() }.take(15)
}

private fun region(text: String, name: String): String {
    val lines = text.lines()
    val from = lines.indexOfFirst { name in it }
    if (from < 0) return text
    val rest = lines.drop(from + 1)
    val to = rest.indexOfFirst { name in it || "#endregion" in it }
    return rest.take(if (to < 0) rest.size else to).joinToString("\n").trimIndent()
}

private fun codeBlocks(docs: Docs, ref: String, path: String): List<String> {
    val page = Http.get(docs.raw(ref, path))
    val pattern = Regex(
        """```[^\n]*\n([\s\S]*?)```|@\[code([^\]]*)\]\(@/([^)]+)\)|<<<\s*@/([^\s#{\[]+)(?:#([\w-]+))?"""
    )
    val files = HashMap<String, String>()
    fun file(p: String) = files.getOrPut(p) { runCatching { Http.get(docs.raw(ref, p)) }.getOrDefault("") }
    return pattern.findAll(page).take(20).map { m ->
        val (inline, options, included, snippet, name) = m.destructured
        when {
            included.isNotEmpty() -> {
                val mark = Regex("""transclude\w*=(\S+)""").find(options)?.groupValues?.get(1)
                if (mark == null) file(included) else region(file(included), mark)
            }
            snippet.isNotEmpty() -> if (name.isEmpty()) file(snippet) else region(file(snippet), "#region $name")
            else -> inline
        }.trimEnd()
    }.filter { it.isNotBlank() }.toList()
}

private val LOADING = tr("Загружаю…", "Loading…")

private object DocsState {
    val docs = mutableStateOf(Docs.FABRIC)
    val chosen = mutableStateOf<String?>(null)
    val place = mutableStateOf<DocsVersions.Place?>(null)
    val query = mutableStateOf("")
    val pages = mutableStateOf(listOf<String>())
    val opened = mutableStateOf<String?>(null)
    val code = mutableStateOf(listOf<String>())
    val status = mutableStateOf("")
}

@Composable
internal fun OnlineTemplates() {
    val browser = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var docs by DocsState.docs
    val repo = (LocalContext.current.applicationContext as ModForgeApp).repo
    val matrix by repo.matrixFlow.collectAsState()
    val versions = remember(matrix, docs) {
        val ids = when (docs) {
            Docs.FABRIC -> listOf("fabric")
            Docs.NEOFORGE -> listOf("neoforge")
            Docs.FORGE -> listOf("forge")
        }
        matrix.loaders.filter { it.id in ids }.flatMap { l -> l.entries.map { it.mc } }.distinct()
            .filter { Mc.compare(it, "1.20.1") >= 0 }
            .sortedWith { a, b -> Mc.compare(b, a) }
    }
    var chosen by DocsState.chosen
    val version = chosen ?: versions.firstOrNull() ?: "1.20.1"
    var menu by remember { mutableStateOf(false) }
    var place by DocsState.place
    var query by DocsState.query
    var pages by DocsState.pages
    var opened by DocsState.opened
    var code by DocsState.code
    var status by DocsState.status
    DisposableEffect(Unit) { onDispose { if (status == LOADING) status = "" } }

    fun <T> load(work: () -> T, done: (T) -> Unit) {
        status = LOADING
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { work() } }
                .onSuccess { status = ""; done(it) }
                .onFailure { status = tr("Не удалось загрузить: ${it.message}", "Couldn't load: ${it.message}") }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Docs.values().forEach {
                FilterChip(docs == it, { docs = it; chosen = null; pages = emptyList(); place = null; opened = null; status = "" }, { Text(it.title) })
            }
        }
        Box {
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("Версия игры: $version", "Game version: $version")) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                versions.forEach { v ->
                    DropdownMenuItem(
                        text = { Text(v) },
                        onClick = { menu = false; chosen = v; pages = emptyList(); place = null; opened = null; status = "" },
                    )
                }
            }
        }
        val search = {
            val d = docs
            opened = null
            pages = emptyList()
            place = null
            val v = version
            load({ find(d, v, query) }) { (at, found) ->
                if (d == docs && v == (chosen ?: versions.firstOrNull())) {
                    place = at
                    pages = found
                    if (found.isEmpty()) status = tr("Ничего не найдено", "Nothing found")
                }
            }
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("меч, броня, еда, блок…", "tool, armor, food, block…")) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (query.isNotBlank()) search() }),
        )
        Button(enabled = query.isNotBlank(), onClick = search) { Text(tr("Найти", "Search")) }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
        place?.let {
            Text(
                if (it.exact) tr("Документация для ${it.shown}", "Documentation for ${it.shown}")
                else tr("Для $version отдельной документации нет — показана для ${it.shown}. Код может потребовать правок.", "No separate docs for $version, showing ${it.shown}. The code may need changes."),
                style = MaterialTheme.typography.bodySmall,
                color = if (it.exact) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
        }
        pages.forEach { path ->
            val at = place ?: return@forEach
            OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                val d = docs
                opened = path
                code = emptyList()
                load({ codeBlocks(d, at.ref, path) }) { code = it; if (it.isEmpty()) status = tr("На странице нет кода", "No code on this page") }
            }) { Text(path.removePrefix(at.root).removeSuffix(".md")) }
            if (opened == path) {
                TextButton(onClick = { browser.openUri("https://github.com/${docs.repo}/blob/${at.ref}/$path") }) { Text(tr("Открыть страницу целиком", "Open full page")) }
                code.forEach { CodeBlock(it) }
            }
        }
    }
}
