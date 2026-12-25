package dev.modforge.ui.project

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import dev.modforge.ui.components.appear
import dev.modforge.ui.components.pressScale
import dev.modforge.ui.components.pulse
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.modforge.ModForgeApp
import dev.modforge.ui.settings.IndexControls
import dev.modforge.ui.settings.SettingsScreen
import dev.modforge.data.ProjectMeta
import dev.modforge.editor.BuiltIndex
import dev.modforge.editor.ClassIndex
import dev.modforge.editor.Completer
import dev.modforge.editor.Hit
import dev.modforge.editor.IndexBuilder
import dev.modforge.editor.ProjectSearch
import dev.modforge.editor.ReplaceReport
import dev.modforge.editor.SearchFile
import dev.modforge.editor.SearchOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilledTonalButton
import dev.modforge.editor.ProjectIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private class Node(val rel: String, val name: String, val depth: Int, val isDir: Boolean, val file: File)

private val HIDDEN = setOf(".git", ".gradle", "build", ".idea", ".modforge.json")

private val TEXT_NAMES = setOf("LICENSE", "README", "NOTICE", "CREDITS")
private val TEXT_EXT = setOf(
    "java", "kt", "kts", "gradle", "json", "mcmeta", "toml", "properties", "yml", "yaml", "cfg", "md", "txt",
    "xml", "tpl", "gitignore", "gitkeep",

    "pro", "gitattributes", "editorconfig", "conf", "ini", "sh", "bat", "lang", "accesswidener",
    "mcfunction", "snbt", "vsh", "fsh", "glsl", "csv", "svg",
)
private const val MAX_EDIT_BYTES = 1_500_000L

private fun isEditable(f: File): Boolean {
    if (!f.isFile || f.length() > MAX_EDIT_BYTES) return false
    val ext = f.name.substringAfterLast('.', "").lowercase()
    return ext in TEXT_EXT || f.name == "gradlew" || f.name in TEXT_NAMES
}

private fun flatten(root: File, expanded: Set<String>, hidden: Set<String>): List<Node> {
    val out = ArrayList<Node>()
    fun walk(dir: File, rel: String, depth: Int) {
        val kids = dir.listFiles().orEmpty()
            .filter { it.name !in hidden }
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        for (k in kids) {
            val r = if (rel.isEmpty()) k.name else "$rel/${k.name}"
            out += Node(r, k.name, depth, k.isDirectory, k)
            if (k.isDirectory && r in expanded) walk(k, r, depth + 1)
        }
    }
    walk(root, "", 0)
    return out
}

@Composable
private fun shownHidden(): Set<String> {
    val settings = (LocalContext.current.applicationContext as ModForgeApp).settings
    return if (settings.showService) emptySet() else HIDDEN
}

private fun topLevelItems(root: File): List<String> =
    root.list().orEmpty().filter { it !in HIDDEN }

private fun allFiles(root: File): List<Node> {
    val rootPath = root.canonicalPath
    return root.walkTopDown()
        .onEnter { it.name !in HIDDEN }
        .filter { it.isFile && isEditable(it) }
        .map { f ->
            val rel = f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/')
            Node(rel, f.name, 0, false, f)
        }
        .sortedBy { it.rel.lowercase() }
        .toList()
}

internal fun editableFiles(root: File): List<SearchFile> {
    val rootPath = root.canonicalPath
    return root.walkTopDown()
        .onEnter { it.name !in HIDDEN }
        .filter { it.isFile && isEditable(it) }
        .map { f ->
            SearchFile(f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/'), f)
        }
        .sortedBy { it.rel.lowercase() }
        .toList()
}

private fun parentDirs(rel: String): List<String> {
    val parts = rel.split('/').dropLast(1)
    return parts.indices.map { parts.take(it + 1).joinToString("/") }
}

private val MAIN_ENTRY = Regex("""\bModInitializer\b""")

private fun findMainFile(root: File, pkg: String?): String? {
    val src = File(root, "src")
    if (!src.isDirectory) return null
    val rootPath = root.canonicalPath
    val pkgPath = pkg?.replace('.', '/')
    var best: Pair<Int, String>? = null
    for (f in src.walkTopDown().onEnter { it.name != "build" }.filter { it.isFile && it.extension == "java" }) {
        val rel = f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/')
        var score = 1
        if (pkgPath != null && "/$pkgPath/" in "/$rel") score += 2
        if ("/mixin/" in rel) score -= 1
        val head = runCatching { f.useLines { it.take(80).joinToString("\n") } }.getOrDefault("")

        if ("@Mod(" in head || MAIN_ENTRY.containsMatchIn(head) || "@Mod\n" in head) score += 4
        if (best == null || score > best.first) best = score to rel
    }
    return best?.second
}

private fun badgeLetter(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "java" -> "J"
    "kt", "kts" -> "K"
    "json", "mcmeta" -> "{}"
    "toml" -> "T"
    "xml" -> "<>"
    "gradle" -> "G"
    "md" -> "M"
    "properties" -> "P"
    "yml", "yaml" -> "Y"
    else -> "•"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeScreen(modId: String, openMain: Boolean, onBack: () -> Unit) {
    val app = LocalContext.current.applicationContext as ModForgeApp
    val repo = app.repo
    val root = remember(modId) { repo.projectDir(modId) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var meta by remember { mutableStateOf<ProjectMeta?>(null) }
    var built by remember { mutableStateOf<BuiltIndex?>(null) }
    var indexKey by remember { mutableStateOf("") }
    var indexProgress by remember { mutableStateOf<Float?>(0f) }
    var indexVersion by remember { mutableIntStateOf(0) }

    LaunchedEffect(modId) { meta = withContext(Dispatchers.IO) { repo.loadMeta(modId) } }

    LaunchedEffect(meta, indexVersion) {
        val m = meta ?: return@LaunchedEffect
        val key = ClassIndex.key(m.config.loaderId, m.config.mcVersion, m.config.mappingId)
        indexKey = key
        val first = built == null
        if (first) indexProgress = 0f
        val r = withContext(Dispatchers.IO) {
            ProjectIndex.build(app.filesDir, app.assets, key, root) { p -> if (first) indexProgress = p }
        }
        built = r
        indexProgress = null
    }
    val completer = remember(built) { Completer(built?.index) }

    var tabs by rememberSaveable(modId) { mutableStateOf(listOf<String>()) }
    var active by rememberSaveable(modId) { mutableStateOf<String?>(null) }
    var expanded by rememberSaveable(modId) {
        mutableStateOf(listOf("src", "src/main", "src/main/java", "src/main/resources"))
    }
    var refresh by remember { mutableIntStateOf(0) }
    var showNew by remember { mutableStateOf(false) }
    var showRecipe by remember { mutableStateOf(false) }
    var showLoot by remember { mutableStateOf(false) }
    var showModel by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var showTexture by remember { mutableStateOf(false) }
    var texturePath by remember { mutableStateOf<String?>(null) }
    var showLang by remember { mutableStateOf(false) }
    var showRegistry by remember { mutableStateOf(false) }
    var showPreset by remember { mutableStateOf(false) }
    var showMob by remember { mutableStateOf(false) }
    var presetStart by remember { mutableStateOf(dev.modforge.generator.PresetKind.ORE) }
    LaunchedEffect(dev.modforge.ui.home.OpenPreset.modId) {
        if (dev.modforge.ui.home.OpenPreset.modId == modId) {
            presetStart = dev.modforge.ui.home.OpenPreset.kind
            showPreset = true
            dev.modforge.ui.home.OpenPreset.modId = null
        }
    }
    var showMixin by remember { mutableStateOf(false) }
    var showSnippets by remember { mutableStateOf(false) }
    val snippetStore = remember { dev.modforge.generator.SnippetStore(File(app.filesDir, "snippets.json")) }
    var userSnippets by remember { mutableStateOf(listOf<dev.modforge.generator.Snippet>()) }
    LaunchedEffect(Unit) { userSnippets = withContext(Dispatchers.IO) { snippetStore.load() } }
    var showTag by remember { mutableStateOf(false) }
    var showAdv by remember { mutableStateOf(false) }
    var showMeta by remember { mutableStateOf(false) }
    var showBuild by remember { mutableStateOf(false) }
    LaunchedEffect(dev.modforge.build.OpenBuild.modId) {
        if (dev.modforge.build.OpenBuild.modId == modId) {
            showBuild = true
            dev.modforge.build.OpenBuild.modId = null
        }
    }
    var barTab by remember { mutableStateOf<BarTab?>(null) }
    val buildSettings = remember { dev.modforge.build.BuildSettings(app) }
    var menuOpen by remember { mutableStateOf(false) }
    var menuPage by remember { mutableIntStateOf(0) }
    val find = remember(modId) { FindState() }
    var showProjectSearch by remember { mutableStateOf(false) }

    var pendingJump by remember { mutableStateOf<Triple<String, Int, Int>?>(null) }

    var buildState by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var buildJob by remember { mutableStateOf<Job?>(null) }
    var showIndexDialog by remember { mutableStateOf(false) }
    var bannerDismissed by rememberSaveable(modId) { mutableStateOf(false) }

    fun startIndexBuild() {
        val m = meta ?: return
        if (buildJob?.isActive == true) return
        buildState = "Подготовка" to 0f
        buildJob = scope.launch {
            try {
                val n = IndexBuilder.build(
                    filesDir = app.filesDir, cacheDir = app.cacheDir,
                    loaderId = m.config.loaderId, mc = m.config.mcVersion, mappingId = m.config.mappingId,
                ) { stage, p -> buildState = stage to p }
                indexVersion++
                snackbar.showSnackbar("Индекс Minecraft готов: классов $n")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar("Не удалось собрать индекс: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                buildState = null
            }
        }
    }

    val docs = remember(modId) { HashMap<String, DocState>() }
    fun docFor(rel: String): DocState = docs.getOrPut(rel) { DocState(rel, File(root, rel)) }

    fun open(rel: String) {

        if (rel.endsWith(".png") && !dev.modforge.editor.FileOps.isService(rel) && dev.modforge.editor.TexturePaths.parse(rel) != null) {
            texturePath = rel
            showTexture = true
            scope.launch { drawer.close() }
            return
        }
        if (rel !in tabs) tabs = tabs + rel
        active = rel
        expanded = (expanded + parentDirs(rel)).distinct()
        scope.launch { drawer.close() }
    }

    fun saveDoc(d: DocState): Boolean {
        val r = d.save()
        if (r == 1 && d.rel.endsWith(".java")) indexVersion++
        if (r == -1) scope.launch { snackbar.showSnackbar(d.error ?: "Не удалось сохранить") }
        return r != -1
    }

    fun saveAll(): Boolean = docs.values.map { saveDoc(it) }.all { it }

    suspend fun reloadDocs(rels: Collection<String>) {
        for (rel in rels) docs[rel]?.reload()
        if (rels.any { it.endsWith(".java") }) indexVersion++
    }

    fun openHit(h: Hit, q: String, o: SearchOptions, repl: String) {
        find.query = q
        find.caseSensitive = o.caseSensitive
        find.wholeWord = o.wholeWord
        find.regex = o.regex
        find.replacement = repl
        find.open = true
        find.wantFocus = false
        showProjectSearch = false
        open(h.rel)
        pendingJump = Triple(h.rel, h.start, h.end)
    }

    fun projectReplace(files: List<SearchFile>, re: Regex, repl: String, regexMode: Boolean) {
        showProjectSearch = false
        scope.launch {
            val rep: ReplaceReport = withContext(Dispatchers.IO) { ProjectSearch.replaceInFiles(files, re, repl, regexMode) }
            reloadDocs(rep.originals.keys)
            refresh++
            if (rep.count == 0) {
                snackbar.showSnackbar(rep.failed.firstOrNull() ?: "Замен не было")
                return@launch
            }
            val fails = if (rep.failed.isEmpty()) "" else ". Не удалось: ${rep.failed.size}"
            val r = snackbar.showSnackbar(
                "Заменено: ${rep.count} в файлах: ${rep.originals.size}$fails",
                actionLabel = "Отменить", duration = SnackbarDuration.Long,
            )
            if (r == SnackbarResult.ActionPerformed) {
                saveAll()
                val (done, skipped) = withContext(Dispatchers.IO) { ProjectSearch.restore(root, rep) }
                reloadDocs(done)
                refresh++
                snackbar.showSnackbar(
                    "Замена отменена в файлах: ${done.size}" +
                        if (skipped.isEmpty()) "" else ". Пропущено (менялись после замены): ${skipped.joinToString { it.substringAfterLast('/') }}",
                )
            }
        }
    }

    fun closeTab(rel: String) {
        docs[rel]?.let { saveDoc(it) }
        docs.remove(rel)
        val i = tabs.indexOf(rel)
        tabs = tabs - rel
        if (active == rel) active = tabs.getOrNull((i - 1).coerceAtLeast(0))
    }

    fun writeLangEntries(entries: Map<String, Map<String, String>>): String? {
        val cfgModId = meta?.config?.modId ?: return "Проект ещё не загружен"
        return try {
            val prepared = entries.map { (locale, e) ->
                val rel = dev.modforge.generator.LangWriter.path(cfgModId, locale)
                if (rel in tabs) docs[rel]?.let { saveDoc(it) }
                val f = File(root, rel)
                Triple(rel, f, dev.modforge.generator.LangWriter.merge(if (f.isFile) f.readText(Charsets.UTF_8) else null, e))
            }
            prepared.forEach { (rel, f, text) ->
                if (rel in tabs) closeTab(rel)
                f.parentFile?.mkdirs()
                f.writeText(text, Charsets.UTF_8)
            }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать lang: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun writeLang(req: dev.modforge.generator.LangRequest?): String? {
        if (req == null) return null
        val cfgModId = meta?.config?.modId ?: return "Проект ещё не загружен"
        return writeLangEntries(dev.modforge.generator.LangWriter.entriesFor(cfgModId, req))
    }

    fun createTag(path: String, content: String): String? = try {
        if (path in tabs) { docs[path]?.let { saveDoc(it) }; closeTab(path) }
        File(root, path).apply { parentFile?.mkdirs(); writeText(content, Charsets.UTF_8) }
        showTag = false
        refresh++
        open(path)
        null
    } catch (e: Exception) {
        "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
    }

    fun createMixin(d: dev.modforge.generator.MixinDraft): String? {
        val cfg = meta?.config ?: return "Проект ещё не загружен"
        return try {
            val cfgRel = dev.modforge.generator.MixinWriter.configPath(cfg.modId)
            val metaRel = dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile }
            listOf(cfgRel, metaRel).forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
            fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
            val plan = dev.modforge.generator.MixinWriter.build(
                cfg.modId, cfg.packageName, cfg.loaderId, cfg.mcVersion, cfg.mappingId, d, read(cfgRel), read(metaRel),
            )
            val javaFile = File(root, plan.javaPath)
            if (javaFile.exists()) return "Файл уже есть: ${plan.javaPath}"
            if (cfgRel in tabs) closeTab(cfgRel)
            if (metaRel in tabs) closeTab(metaRel)
            javaFile.parentFile?.mkdirs()
            javaFile.writeText(plan.javaSource, Charsets.UTF_8)
            File(root, plan.configPath).apply { parentFile?.mkdirs(); writeText(plan.configText, Charsets.UTF_8) }
            if (plan.metaPath != null && plan.metaText != null) {
                File(root, metaRel).writeText(plan.metaText, Charsets.UTF_8)
            }
            showMixin = false
            refresh++
            indexVersion++
            open(plan.javaPath)
            val tip = plan.notes.firstOrNull() ?: "Миксин записан в ${plan.configPath.substringAfterLast('/')}"
            scope.launch { snackbar.showSnackbar(tip) }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun createAdvancement(d: dev.modforge.generator.AdvDraft, en: dev.modforge.generator.AdvText, ru: dev.modforge.generator.AdvText): String? {
        val cfg = meta?.config ?: return "Проект ещё не загружен"
        return try {
            val rel = dev.modforge.generator.AdvancementWriter.relativePath(cfg.modId, cfg.mcVersion, d.name)
            if (File(root, rel).exists()) return "Такой файл уже есть"
            dev.modforge.generator.AdvancementWriter.checkTexts(en, ru)?.let { return it }
            val json = dev.modforge.generator.AdvancementWriter.build(cfg.modId, cfg.mcVersion, d)
            val langError = writeLangEntries(dev.modforge.generator.AdvancementWriter.langEntries(cfg.modId, d.name, en, ru))
            if (langError != null) return langError
            File(root, rel).apply { parentFile?.mkdirs(); writeText(json, Charsets.UTF_8) }
            showAdv = false
            refresh++
            open(rel)
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    val clip = remember(modId) { dev.modforge.editor.TreeClipboard() }
    var nameAsk by remember { mutableStateOf<NameAsk?>(null) }
    var deleteAsk by remember { mutableStateOf<List<String>?>(null) }
    var folderAsk by remember { mutableStateOf<FolderAsk?>(null) }

    var newFileIn by remember { mutableStateOf<String?>(null) }
    var showSettings by rememberSaveable(modId) { mutableStateOf(false) }
    val selection = remember(modId) { dev.modforge.editor.TreeSelection() }

    fun treeToast(msg: String) { scope.launch { snackbar.showSnackbar(msg) } }

    fun treeChanged(moves: List<dev.modforge.editor.Moved> = emptyList(), deleted: List<String> = emptyList()) {
        fun gone(p: String) = deleted.any { d -> p == d || p.startsWith("$d/") }
        fun moved(p: String): String = moves.firstNotNullOfOrNull { it.remap(p) } ?: p

        val changed = docs.keys.filter { gone(it) || moved(it) != it }.map { it to docs.remove(it)!! }
        changed.filterNot { (rel, _) -> gone(rel) }.forEach { (rel, d) ->
            val to = moved(rel)
            docs[to] = d.movedTo(to, File(root, to))
        }

        val at = tabs.indexOf(active)
        val next = active?.takeUnless { gone(it) }
            ?: tabs.take(at.coerceAtLeast(0)).lastOrNull { !gone(it) }
            ?: tabs.firstOrNull { !gone(it) }
        tabs = tabs.filterNot { gone(it) }.map { moved(it) }.distinct()
        active = next?.let { moved(it) }
        pendingJump = pendingJump?.takeUnless { gone(it.first) }?.let { Triple(moved(it.first), it.second, it.third) }
        expanded = expanded.filterNot { gone(it) }.map { moved(it) }
        clip.remap(moves)
        clip.forget(deleted)
        refresh++
        indexVersion++
    }

    fun <T> treeRun(op: () -> T, failed: () -> Unit = {}, done: (T) -> Unit) {

        if (!saveAll()) return
        scope.launch {
            val r = try {
                withContext(Dispatchers.IO) { op() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed()
                snackbar.showSnackbar((e as? dev.modforge.editor.FileOpException)?.message ?: "Не получилось: ${e.message ?: e.javaClass.simpleName}")
                return@launch
            }
            done(r)
        }
    }

    fun treeNew(dir: String, name: String) {
        val path = if (dir.isEmpty()) name else "$dir/$name"
        treeRun({ dev.modforge.editor.FileOps.create(root, path, isDir = true) }) { created ->
            expanded = (expanded + parentDirs(created) + created).distinct()
            refresh++
        }
    }

    fun treeRename(rel: String, newName: String) =
        treeRun({ dev.modforge.editor.FileOps.rename(root, rel, newName) }) { m -> treeChanged(listOf(m)) }

    fun treeDuplicate(rel: String) =
        treeRun({ dev.modforge.editor.FileOps.duplicate(root, rel) }) { m ->
            refresh++
            indexVersion++
            treeToast("Создана копия: ${m.to.substringAfterLast('/')}")
        }

    fun treePaste(dir: String) =
        treeRun({ clip.paste(root, dir) }) { p ->
            if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
            if (p.cut) treeChanged(p.moves) else { refresh++; indexVersion++ }
            treeToast(
                when {
                    p.moves.isEmpty() -> "Файлы уже в этой папке"
                    p.cut -> "Перенесено: ${p.moves.size}"
                    else -> "Скопировано: ${p.moves.size}"
                },
            )
        }

    fun selectionToClipboard(mode: dev.modforge.editor.TreeClipboard.Mode) {
        clip.put(mode, selection.paths.toList())
        selection.clear()
        treeToast(clip.summary.orEmpty())
    }

    fun treeDelete(rels: List<String>) {
        selection.clear()

        treeRun(
            { dev.modforge.editor.Trash.of(app.filesDir, modId).put(root, rels) },
            failed = { treeChanged(deleted = rels.filterNot { File(root, it).exists() }) },
        ) { gone ->
            treeChanged(deleted = gone)
            treeToast("В корзину: ${gone.size}")
        }
    }

    fun treeTransfer(ask: FolderAsk, dir: String) {
        selection.clear()
        treeRun(
            {
                if (ask.move) dev.modforge.editor.FileOps.move(root, ask.rels, dir)
                else dev.modforge.editor.FileOps.copy(root, ask.rels, dir)
            },

            failed = { treeChanged(deleted = ask.rels.filterNot { File(root, it).exists() }) },
        ) { done ->
            if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
            if (ask.move) treeChanged(done) else { refresh++; indexVersion++ }
            treeToast((if (ask.move) "Перенесено: " else "Скопировано: ") + done.size)
        }
    }

    fun treeDuplicateMany() {
        val rels = selection.paths.toList()
        selection.clear()
        treeRun(
            { rels.map { dev.modforge.editor.FileOps.duplicate(root, it) } },
            failed = { refresh++; indexVersion++ },
        ) { copies ->
            refresh++
            indexVersion++
            treeToast("Создано копий: ${copies.size}")
        }
    }

    var managerDir by rememberSaveable(modId) { mutableStateOf<String?>(null) }
    var importDir by rememberSaveable(modId) { mutableStateOf<String?>(null) }
    var exportRels by rememberSaveable(modId) { mutableStateOf<ArrayList<String>?>(null) }
    var transferText by remember { mutableStateOf<String?>(null) }
    var transferJob by remember { mutableStateOf<Job?>(null) }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val dir = importDir
        importDir = null
        if (dir == null || uris.isEmpty()) return@rememberLauncherForActivityResult
        transferText = "Импорт…"
        transferJob = scope.launch {
            var message: String? = null
            try {
                val r = withContext(Dispatchers.IO) {
                    SafTransfer.importInto(app, root, dir, uris) { n -> transferText = "Импорт: $n из ${uris.size}" }
                }
                if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
                message = "Импортировано: ${r.done}" + (r.error?.let { ". Не удалось: ${uris.size - r.done} ($it)" } ?: "")
            } finally {

                transferText = null
                refresh++
                indexVersion++
            }
            message?.let { snackbar.showSnackbar(it) }
        }
    }

    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val rels = exportRels
        exportRels = null
        if (uri == null || rels == null) return@rememberLauncherForActivityResult
        transferText = "Экспорт…"
        transferJob = scope.launch {
            val message = try {
                val n = withContext(Dispatchers.IO) {
                    SafTransfer.export(app, root, rels, uri, wrapper = modId.takeIf { rels.isEmpty() }) { done, total ->
                        transferText = "Экспорт: $done из $total"
                    }
                }
                "Экспортировано файлов: $n"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                "Не удалось экспортировать: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                transferText = null
            }
            snackbar.showSnackbar(message)
        }
    }

    fun launchSystem(launch: () -> Unit) {
        try {
            launch()
        } catch (e: android.content.ActivityNotFoundException) {
            treeToast("В системе нет окна выбора файлов")
        }
    }

    fun startImport(dir: String) {
        importDir = dir
        launchSystem { importPicker.launch(arrayOf("*/*")) }
    }

    fun startExport(rels: List<String>) {
        if (!saveAll()) return
        exportRels = ArrayList(rels)
        launchSystem { exportPicker.launch(null) }
    }

    val selectionActions = SelectionActions(
        onClose = { selection.clear() },
        onSelectAll = { selection.selectAll(topLevelItems(root)) },
        onCut = { selectionToClipboard(dev.modforge.editor.TreeClipboard.Mode.CUT) },
        onCopy = { selectionToClipboard(dev.modforge.editor.TreeClipboard.Mode.COPY) },
        onDuplicate = { treeDuplicateMany() },
        onDelete = { deleteAsk = selection.paths.sorted() },
        onMoveTo = { folderAsk = FolderAsk(selection.paths.sorted(), move = true) },
        onCopyTo = { folderAsk = FolderAsk(selection.paths.sorted(), move = false) },
        onExport = { startExport(selection.paths.sorted()) },
        onExportAll = { startExport(emptyList()) },
    )

    fun treeCopyPath(text: String) {
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("path", text))
        treeToast("Скопировано: $text")
    }

    val treeActions = TreeActions(
        clipSummary = { clip.summary },
        onNew = { dir, isDir -> if (isDir) nameAsk = NameAsk(null, dir) else newFileIn = dir },
        onCut = { rel -> clip.put(dev.modforge.editor.TreeClipboard.Mode.CUT, listOf(rel)); treeToast(clip.summary.orEmpty()) },
        onCopy = { rel -> clip.put(dev.modforge.editor.TreeClipboard.Mode.COPY, listOf(rel)); treeToast(clip.summary.orEmpty()) },
        onPaste = { dir -> treePaste(dir) },
        onDuplicate = { rel -> treeDuplicate(rel) },
        onCopyPath = { text -> treeCopyPath(text) },
        onRename = { rel -> nameAsk = NameAsk(rel, dev.modforge.editor.FileOps.parentOf(rel)) },
        onMoveTo = { rel -> folderAsk = FolderAsk(listOf(rel), move = true) },
        onCopyTo = { rel -> folderAsk = FolderAsk(listOf(rel), move = false) },
        onImport = { dir -> startImport(dir) },
        onExport = { rel -> startExport(listOf(rel)) },
        onDelete = { rel -> deleteAsk = listOf(rel) },
        onSelect = { rel -> selection.toggle(rel) },
    )

    fun saveMetadata(m: dev.modforge.generator.ModMeta, icon: ByteArray?): String? {
        val current = meta ?: return "Проект ещё не загружен"
        val cfg = current.config
        return try {
            val rel = dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile }
            if (rel in tabs) docs[rel]?.let { saveDoc(it) }
            val file = File(root, rel)
            val text = dev.modforge.generator.MetaWriter.apply(cfg.loaderId, cfg.modId, file.readText(Charsets.UTF_8), m)
            if (icon != null) dev.modforge.generator.MetaWriter.checkIcon(icon)?.let { return it }
            if (rel in tabs) closeTab(rel)
            file.writeText(text, Charsets.UTF_8)
            if (icon != null) {
                File(root, dev.modforge.generator.MetaWriter.iconFile(cfg.loaderId, cfg.modId)).apply { parentFile?.mkdirs(); writeBytes(icon) }
            }
            val updated = current.copy(
                config = cfg.copy(
                    modName = m.name, description = m.description, license = m.license,
                    author = m.authors.firstOrNull() ?: cfg.author,
                ),
            )
            runCatching { repo.saveMeta(updated) }
            meta = updated
            showMeta = false
            refresh++
            scope.launch { snackbar.showSnackbar("Метаданные сохранены") }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun createRegistry(d: dev.modforge.generator.RegDraft, lang: dev.modforge.generator.LangRequest?): String? {
        val cfg = meta?.config ?: return "Проект ещё не загружен"
        val mainRel = findMainFile(root, cfg.packageName) ?: return "Не найден главный класс мода"
        return try {
            val mainFile = File(root, mainRel)
            if (mainRel in tabs) docs[mainRel]?.let { saveDoc(it) }
            val kinds = dev.modforge.generator.RegKind.values()
            val rels = kinds.associateWith { dev.modforge.generator.RegistryWriter.path(mainRel, it) }
            rels.values.forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
            fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
            val regRel = rels.getValue(d.kind)
            val otherRel = rels.getValue(kinds.first { it != d.kind })
            val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
            val res = dev.modforge.generator.RegistryWriter.apply(
                ctx, d, mainRel.substringAfterLast('/').removeSuffix(".java"),
                mainFile.readText(Charsets.UTF_8), read(regRel), read(otherRel),
            )
            val langError = writeLang(lang)
            if (langError != null) return langError
            File(root, regRel).apply { parentFile?.mkdirs(); writeText(res.registrySrc, Charsets.UTF_8) }
            if (regRel in tabs) closeTab(regRel)
            res.mainSrc?.let {
                if (mainRel in tabs) closeTab(mainRel)
                mainFile.writeText(it, Charsets.UTF_8)
            }
            showRegistry = false
            refresh++
            indexVersion++
            open(regRel)
            res.notes.firstOrNull()?.let { note -> scope.launch { snackbar.showSnackbar(note) } }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun createPreset(d: dev.modforge.generator.PresetDraft, lang: dev.modforge.generator.LangRequest?): String? {
        val cfg = meta?.config ?: return "Проект ещё не загружен"
        val mainRel = findMainFile(root, cfg.packageName) ?: return "Не найден главный класс мода"
        return try {
            val plan = dev.modforge.generator.PresetWriter.build(cfg.modId, cfg.mcVersion, cfg.loaderId, d)
            plan.files.firstOrNull { File(root, it.path).exists() }?.let { return "Файл уже есть: ${it.path}" }
            val mainFile = File(root, mainRel)
            val mainClass = mainRel.substringAfterLast('/').removeSuffix(".java")
            if (mainRel in tabs) docs[mainRel]?.let { saveDoc(it) }
            val kinds = dev.modforge.generator.RegKind.values()
            val rels = kinds.associateWith { dev.modforge.generator.RegistryWriter.path(mainRel, it) }
            val wgRel = dev.modforge.generator.WorldGenWriter.path(mainRel)
            (rels.values + wgRel).forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
            fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
            val regRel = rels.getValue(plan.reg.kind)
            val otherRel = rels.getValue(kinds.first { it != plan.reg.kind })
            val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
            val mainText = mainFile.readText(Charsets.UTF_8)
            val reg = dev.modforge.generator.RegistryWriter.apply(ctx, plan.reg, mainClass, mainText, read(regRel), read(otherRel))
            var newMain = reg.mainSrc
            var wgSrc: String? = null
            val notes = reg.notes.toMutableList()
            val gen = plan.oreGen
            if (gen != null && dev.modforge.generator.WorldGenWriter.usesJavaHook(cfg.loaderId)) {
                val wg = dev.modforge.generator.WorldGenWriter.apply(ctx, gen, mainClass, newMain ?: mainText, read(wgRel))
                wgSrc = wg.src
                wg.mainSrc?.let { newMain = it }
                notes += wg.notes
            }
            val langError = writeLang(lang)
            if (langError != null) return langError
            plan.files.forEach { gf ->
                val f = File(root, gf.path)
                f.parentFile?.mkdirs()
                f.writeText(gf.content, Charsets.UTF_8)
            }
            File(root, regRel).apply { parentFile?.mkdirs(); writeText(reg.registrySrc, Charsets.UTF_8) }
            if (regRel in tabs) closeTab(regRel)
            wgSrc?.let { text ->
                File(root, wgRel).apply { parentFile?.mkdirs(); writeText(text, Charsets.UTF_8) }
                if (wgRel in tabs) closeTab(wgRel)
            }
            newMain?.let {
                if (mainRel in tabs) closeTab(mainRel)
                mainFile.writeText(it, Charsets.UTF_8)
            }
            showPreset = false
            refresh++
            indexVersion++
            open(regRel)
            val tip = if (plan.needsTexture.isNotEmpty()) "Нарисуйте текстуру: ${plan.needsTexture.first().removePrefix("src/main/resources/assets/")}" else null
            (notes + listOfNotNull(tip)).firstOrNull()?.let { note -> scope.launch { snackbar.showSnackbar(note) } }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    fun createMob(d: dev.modforge.generator.MobDraft, model: dev.modforge.generator.BbModel, lang: Pair<String, String>): String? {
        val cfg = meta?.config ?: return "Проект ещё не загружен"
        val mainRel = findMainFile(root, cfg.packageName) ?: return "Не найден главный класс мода"
        return try {
            val writer = dev.modforge.generator.MobWriter
            val metaRel = "src/main/resources/${cfg.loaderId}.mod.json"
            listOf(mainRel, writer.centralPath(mainRel), writer.clientPath(mainRel), metaRel)
                .forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
            fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
            val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
            val plan = writer.build(
                ctx, d, model, mainRel, read(mainRel) ?: return "Не удалось прочитать главный класс",
                read(writer.centralPath(mainRel)), read(metaRel),
            )
            plan.files.firstOrNull { File(root, it.path).exists() }?.let { return "Файл уже есть: ${it.path}" }
            val png = File(root, plan.texturePath)
            if (model.texture != null && png.exists()) return "Файл уже есть: ${plan.texturePath}"

            val names = listOf("en_us" to lang.first, "ru_ru" to lang.second).filter { it.second.isNotBlank() }.map { (code, title) ->
                val rel = "src/main/resources/assets/${cfg.modId}/lang/$code.json"
                val old = read(rel)
                val json = if (old.isNullOrBlank()) linkedMapOf<String, Any?>() else LinkedHashMap<String, Any?>(
                    kotlinx.serialization.json.Json.parseToJsonElement(old).let { it as kotlinx.serialization.json.JsonObject }
                        .mapValues { (_, v) -> (v as kotlinx.serialization.json.JsonPrimitive).content },
                )
                json["entity.${cfg.modId}.${d.name}"] = title.trim()
                rel to dev.modforge.generator.Json.pretty(json) + "\n"
            }
            (plan.files.map { it.path to it.content } + plan.updates.map { it.path to it.content } + names).forEach { (rel, text) ->
                File(root, rel).apply { parentFile?.mkdirs(); writeText(text, Charsets.UTF_8) }
                if (rel in tabs) closeTab(rel)
            }
            model.texture?.let { png.parentFile?.mkdirs(); png.writeBytes(it) }
            showMob = false
            refresh++
            indexVersion++
            open(writer.centralPath(mainRel))
            val tip = plan.notes.firstOrNull() ?: "Готово. В игре: /summon ${cfg.modId}:${d.name}"
            scope.launch { snackbar.showSnackbar(tip) }
            null
        } catch (e: IllegalArgumentException) {
            e.message
        } catch (e: Exception) {
            "Не удалось записать: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    LaunchedEffect(meta) {
        val m = meta ?: return@LaunchedEffect
        expanded = (expanded + (("src/main/java/" + m.config.packageName.replace('.', '/')).split('/').let { parts ->
            parts.indices.map { parts.take(it + 1).joinToString("/") }
        })).distinct()
        if (openMain && tabs.isEmpty()) {
            val main = withContext(Dispatchers.IO) { findMainFile(root, m.config.packageName) }
            if (main != null) open(main)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { saveAll() }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen) { saveAll(); onBack() }

    if (selection.active && drawer.isOpen) BackHandler { selection.clear() }

    LaunchedEffect(drawer.currentValue) { if (drawer.currentValue == DrawerValue.Closed) selection.clear() }
    LaunchedEffect(refresh) { selection.retain { File(root, it).exists() } }

    val doc = active?.let { docFor(it) }
    if (doc != null) LaunchedEffect(doc) { if (!doc.loaded) doc.load() }
    LaunchedEffect(pendingJump, active, doc?.loaded) {
        val j = pendingJump ?: return@LaunchedEffect
        val d = docs[j.first] ?: return@LaunchedEffect
        if (active != j.first || !d.loaded) return@LaunchedEffect
        pendingJump = null
        find.current = j.second
        d.select(j.second, j.third)
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(320.dp)) {

                Box(Modifier.fillMaxSize()) {
                    ProjectDrawer(
                        root = root, refreshKey = refresh, expanded = expanded, activeRel = active,
                        onToggleDir = { rel -> expanded = if (rel in expanded) expanded - rel else expanded + rel },
                        onOpen = ::open,
                        onNewFile = { showNew = true },
                        onTextSearch = { scope.launch { drawer.close() }; showProjectSearch = true },
                        tree = treeActions,
                        selection = selection,
                        selectionActions = selectionActions,
                        onManager = {
                            selection.clear()
                            managerDir = ""
                            scope.launch { drawer.close() }
                        },
                    )
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
            }
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { saveAll(); onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { scope.launch { drawer.open() } }) {
                                Icon(Icons.AutoMirrored.Rounded.MenuOpen, "Файлы проекта")
                            }
                            Column(Modifier.weight(1f, fill = false)) {
                                Text(
                                    meta?.config?.modName ?: modId,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                                )
                                val bs = buildState
                                val p = indexProgress
                                if (bs != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(progress = { bs.second }, modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "${bs.first} ${(bs.second * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                } else if (p != null) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        CircularProgressIndicator(progress = { p }, modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "Индексация ${(p * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                } else {
                                    meta?.let {
                                        Text(
                                            "${it.loaderName} ${it.config.mcVersion}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { doc?.let(::saveDoc) }, enabled = doc?.dirty == true) {
                            Icon(Icons.Rounded.Save, "Сохранить")
                        }
                        IconButton(onClick = { doc?.undo() }, enabled = doc?.canUndo == true) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, "Отменить")
                        }
                        IconButton(onClick = { doc?.redo() }, enabled = doc?.canRedo == true) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, "Повторить")
                        }
                        IconButton(onClick = { find.show(doc, withReplace = true) }, enabled = doc != null) {
                            Icon(Icons.Rounded.Search, "Найти и заменить в файле")
                        }
                    },
                )
            },
            bottomBar = {
                val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                if (!imeOpen) IdeBottomBar(
                    buildRunning = dev.modforge.build.BuildController.running,
                    onTab = {
                        if (it == BarTab.Source) saveAll()
                        barTab = it
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
                val b = built
                if (b != null && (!b.hasLoaderIndex || b.index.isSample) && buildState == null && !bannerDismissed) {
                    IndexBanner(
                        text = "Нет индекса Minecraft — подсказки только по Java и проекту",
                        onDownload = { showIndexDialog = true },
                        onDismiss = { bannerDismissed = true },
                    )
                }
                buildState?.let { LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth()) }
                if (tabs.isNotEmpty()) {
                    TabStrip(
                        tabs = tabs, active = active, dirty = { docs[it]?.dirty == true },
                        onSelect = { active = it }, onClose = ::closeTab,
                    )
                }
                if (doc != null) {
                    Breadcrumbs(
                        rel = doc.rel,
                        hint = hintLabel(built, indexKey),
                        onHint = {
                            val bi = built
                            if (bi != null && (!bi.hasLoaderIndex || bi.index.isSample)) showIndexDialog = true
                            else scope.launch {
                                snackbar.showSnackbar(
                                    if (bi == null) "Индекс ещё собирается"
                                    else "Подсказки: $indexKey, классов в индексе: ${bi.index.size}",
                                )
                            }
                        },
                    )
                    HorizontalDivider()
                    EditorPane(doc, completer, snackbar, find, Modifier.weight(1f).fillMaxWidth())
                } else {
                    EmptyState(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onOpenFile = { scope.launch { drawer.open() } },
                        onNewFile = { showNew = true },
                        onMain = {
                            scope.launch {
                                val main = withContext(Dispatchers.IO) { findMainFile(root, meta?.config?.packageName) }
                                if (main != null) open(main) else snackbar.showSnackbar("Главный класс не найден")
                            }
                        },
                    )
                }
            }
        }
    }

    if (showProjectSearch) {
        ProjectSearchDialog(
            root = root,
            initial = find,
            onBeforeSearch = { saveAll() },
            onDismiss = { showProjectSearch = false },
            onOpenHit = ::openHit,
            onReplace = ::projectReplace,
        )
    }

    if (showIndexDialog) {
        val running = buildJob?.isActive == true
        AlertDialog(
            onDismissRequest = { showIndexDialog = false },
            title = { Text("Индекс Minecraft") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Приложение скачает клиент игры ${meta?.config?.mcVersion ?: ""} и маппинги " +
                            "(${meta?.config?.mappingId ?: "Mojang"}), разберёт классы и сохранит индекс на устройстве. " +
                            "Нужен интернет, около 30–40 МБ; выполняется один раз для этой версии.",
                    )
                    Text(
                        "В индекс попадут классы игры. Классы самого загрузчика (Forge, Fabric API) в него не входят.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    buildState?.let {
                        Text("${it.first} ${(it.second * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                        LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (running) TextButton(onClick = { buildJob?.cancel(); showIndexDialog = false }) { Text("Отменить загрузку") }
                else TextButton(onClick = { showIndexDialog = false; startIndexBuild() }) { Text("Скачать и собрать") }
            },
            dismissButton = { TextButton(onClick = { showIndexDialog = false }) { Text(if (running) "Свернуть" else "Позже") } },
        )
    }

    val recipeMeta = meta
    if (showRecipe && recipeMeta != null) {
        val cfg = recipeMeta.config
        val modItems = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) dev.modforge.generator.CommonItems.fromLang(lang.readText(Charsets.UTF_8), cfg.modId) else emptyList()
        }
        RecipeDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            recipesDir = dev.modforge.data.Mc.recipesDir(cfg.mcVersion),
            modItems = modItems,
            fileExists = { File(root, it).exists() },
            onDismiss = { showRecipe = false },
            onCreate = { rel, json ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeText(json, Charsets.UTF_8)
                    showRecipe = false
                    refresh++
                    open(rel)
                    null
                } catch (e: Exception) {
                    "Не удалось создать: ${e.message ?: e.javaClass.simpleName}"
                }
            },
        )
    }

    if (showLoot && recipeMeta != null) {
        val cfg = recipeMeta.config
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        LootDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            lootDir = dev.modforge.data.Mc.lootDir(cfg.mcVersion),
            blockNames = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            modItems = remember(langText) { dev.modforge.generator.CommonItems.fromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { showLoot = false },
            onCreate = { rel, json ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeText(json, Charsets.UTF_8)
                    showLoot = false
                    refresh++
                    open(rel)
                    null
                } catch (e: Exception) {
                    "Не удалось создать: ${e.message ?: e.javaClass.simpleName}"
                }
            },
        )
    }

    if (showModel && recipeMeta != null) {
        val cfg = recipeMeta.config
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        ModelDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            blockNames = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            itemNames = remember(langText) { dev.modforge.generator.CommonItems.itemsFromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { showModel = false },
            onCreate = { files, lang ->
                val langError = writeLang(lang)
                if (langError != null) langError else try {
                    files.forEach { gf ->
                        val f = File(root, gf.path)
                        f.parentFile?.mkdirs()
                        f.writeText(gf.content, Charsets.UTF_8)
                    }
                    showModel = false
                    refresh++
                    open(files.first().path)
                    null
                } catch (e: Exception) {
                    "Не удалось создать: ${e.message ?: e.javaClass.simpleName}"
                }
            },
        )
    }

    barTab?.let { t ->
        IdeBottomSheet(
            tab = t,
            st = BarState(
                hasMeta = meta != null,
                hasDoc = doc != null,
                isJava = doc?.lang == dev.modforge.editor.Lang.JAVA && doc?.readOnly == false,
                hasActive = active != null,
                modId = meta?.config?.modId ?: modId,
                settings = buildSettings,
                projectDir = root,
                outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "builds/${meta?.config?.modId ?: modId}"),
                safetyDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "restore-backups"),
                snapshotFile = dev.modforge.build.SyncSnapshot.file(app.filesDir, meta?.config?.modId ?: modId),
            ),
            a = BarActions(
                findInFile = { find.show(doc, withReplace = true) },
                projectSearch = { showProjectSearch = true },
                files = { scope.launch { drawer.open() } },
                recipe = { showRecipe = true },
                loot = { showLoot = true },
                model = { showModel = true },
                importAsset = { showImport = true },
                texture = { texturePath = null; showTexture = true },
                registry = { showRegistry = true },
                preset = { showPreset = true },
                mob = { showMob = true },
                mixin = { showMixin = true },
                tag = { showTag = true },
                adv = { showAdv = true },
                build = { showBuild = true },
                newFile = { showNew = true },
                meta = { showMeta = true },
                lang = { showLang = true },
                settings = { showSettings = true },
                fixImports = {
                    doc?.let { d -> val msg = fixImports(d, completer); scope.launch { snackbar.showSnackbar(msg) } }
                },
                snippets = { showSnippets = true },
                index = { showIndexDialog = true },
                closeFile = { active?.let(::closeTab) },
                projectRestored = {
                    docs.clear()
                    tabs = emptyList()
                    active = null
                    refresh++
                    indexVersion++
                },
            ),
            onDismiss = { barTab = null },
        )
    }

    if (showBuild && recipeMeta != null) {
        BuildDialog(
            modId = recipeMeta.config.modId,
            loaderId = recipeMeta.config.loaderId,
            mcVersion = recipeMeta.config.mcVersion,
            projectDir = root,
            outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "builds/${recipeMeta.config.modId}"),
            settings = remember { dev.modforge.build.BuildSettings(app) },
            beforeBuild = { saveAll() },
            onDismiss = { showBuild = false },
            onOpenProblem = { rel, off ->
                showBuild = false
                open(rel)
                pendingJump = Triple(rel, off, off + 1)
            },
        )
    }

    if (showRegistry && recipeMeta != null) {
        val cfg = recipeMeta.config
        val mainRel = remember(refresh) { findMainFile(root, cfg.packageName) }
        val registered = remember(refresh, mainRel) {
            if (mainRel == null) emptyList() else dev.modforge.generator.RegKind.values().flatMap { k ->
                val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
            }
        }
        RegistryDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mainClassPath = mainRel,
            registered = registered,
            fileExists = { File(root, it).exists() },
            onDismiss = { showRegistry = false },
            onCreate = { draft, lang -> createRegistry(draft, lang) },
        )
    }

    if (showPreset && recipeMeta != null) {
        val cfg = recipeMeta.config
        val mainRel = remember(refresh) { findMainFile(root, cfg.packageName) }
        val regNames = remember(refresh, mainRel) {
            if (mainRel == null) emptyList<String>() to emptyList<String>() else {
                fun names(k: dev.modforge.generator.RegKind): List<String> {
                    val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                    return dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
                }
                val blocks = names(dev.modforge.generator.RegKind.BLOCK)
                (blocks + names(dev.modforge.generator.RegKind.ITEM)) to blocks
            }
        }
        PresetDialog(
            initial = presetStart,
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mainClassPath = mainRel,
            registered = regNames.first,
            blocks = regNames.second,
            fileExists = { File(root, it).exists() },
            onDismiss = { showPreset = false },
            onCreate = { draft, lang -> createPreset(draft, lang) },
        )
    }

    if (showMob && recipeMeta != null) {
        val cfg = recipeMeta.config
        MobDialog(
            unsupported = dev.modforge.generator.MobWriter.unsupported(
                dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId),
            ),
            onDismiss = { showMob = false },
            onCreate = { draft, model, lang -> createMob(draft, model, lang) },
        )
    }

    if (showMixin && recipeMeta != null) {
        val cfg = recipeMeta.config
        val b = built
        MixinDialog(
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mcVersion = cfg.mcVersion,
            mappingId = cfg.mappingId,
            basePackage = cfg.packageName,
            index = b?.index,
            indexReal = b != null && b.hasLoaderIndex && !b.index.isSample,
            fileExists = { File(root, it).exists() },
            readFile = { rel -> File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null } },
            onDismiss = { showMixin = false },
            onCreate = { d -> createMixin(d) },
        )
    }

    if (showSnippets && recipeMeta != null && doc != null && doc.lang == dev.modforge.editor.Lang.JAVA) {
        val cfg = recipeMeta.config
        val sctx = remember(cfg) {
            dev.modforge.generator.SnippetCtx(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId, cfg.packageName)
        }
        val all = remember(sctx, userSnippets) { dev.modforge.generator.SnippetLibrary.builtin(sctx) + userSnippets }
        val cur = doc.tfv
        val selectedText = if (cur.selection.collapsed) "" else cur.text.substring(
            minOf(cur.selection.start, cur.selection.end).coerceIn(0, cur.text.length),
            maxOf(cur.selection.start, cur.selection.end).coerceIn(0, cur.text.length),
        )
        SnippetDialog(
            snippets = all,
            ctx = sctx,
            selection = selectedText,
            onInsert = { sn ->
                val now = doc.tfv
                val e = dev.modforge.generator.SnippetLibrary.insert(
                    now.text, now.selection.start, now.selection.end, sn, sctx,
                ) { text, fqn -> completer.importEdit(text, fqn) }
                doc.edit(
                    androidx.compose.ui.text.input.TextFieldValue(e.text, androidx.compose.ui.text.TextRange(e.cursor)),
                    newStep = true,
                )
                doc.suppressedText = e.text
                doc.reveal(e.cursor)
                showSnippets = false
            },
            onSaveUser = { title, body ->
                val err = snippetStore.add(title, body)
                if (err == null) userSnippets = snippetStore.load()
                err
            },
            onDelete = { id -> snippetStore.delete(id); userSnippets = snippetStore.load() },
            onDismiss = { showSnippets = false },
        )
    }

    if (showTag && recipeMeta != null) {
        val cfg = recipeMeta.config
        val names = remember(refresh) {
            val mainRel = findMainFile(root, cfg.packageName)
            fun reg(k: dev.modforge.generator.RegKind): List<String> {
                if (mainRel == null) return emptyList()
                val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                return dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
            }
            val b = reg(dev.modforge.generator.RegKind.BLOCK)
            b to (b + reg(dev.modforge.generator.RegKind.ITEM))
        }
        TagDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            blocks = names.first,
            items = names.second,
            readExisting = { rel -> File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null } },
            onDismiss = { showTag = false },
            onSave = { path, content -> createTag(path, content) },
        )
    }

    if (showAdv && recipeMeta != null) {
        val cfg = recipeMeta.config
        val existingAdv = remember(refresh) {
            File(root, "src/main/resources/data/${cfg.modId}/${dev.modforge.generator.AdvancementWriter.dir(cfg.mcVersion)}")
                .listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
                .map { it.name.removeSuffix(".json") }.sorted()
        }
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        AdvancementDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            existing = existingAdv,
            modItems = remember(langText) { dev.modforge.generator.CommonItems.fromLang(langText, cfg.modId) },
            modBlocks = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { showAdv = false },
            onCreate = { d, en, ru -> createAdvancement(d, en, ru) },
        )
    }

    if (showMeta && recipeMeta != null) {
        val cfg = recipeMeta.config
        val parsed = remember(refresh) {
            runCatching {
                val f = File(root, dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile })
                dev.modforge.generator.MetaWriter.read(cfg.loaderId, f.readText(Charsets.UTF_8))
            }
        }
        val loaded = parsed.getOrNull()
        if (loaded == null) {
            LaunchedEffect(Unit) {
                showMeta = false
                snackbar.showSnackbar(parsed.exceptionOrNull()?.message ?: "Не удалось прочитать файл метаданных")
            }
        } else {
            val iconBytes = remember(refresh) {
                loaded.icon.takeIf { it.isNotBlank() && !it.contains("..") }
                    ?.let { File(root, "src/main/resources/$it") }?.takeIf { it.isFile && it.length() < 1_000_000 }?.readBytes()
            }
            MetadataDialog(
                loaderId = cfg.loaderId,
                modId = cfg.modId,
                initial = loaded,
                currentIcon = iconBytes,
                onDismiss = { showMeta = false },
                onSave = { m, icon -> saveMetadata(m, icon) },
            )
        }
    }

    managerDir?.let { dir ->
        FileManagerScreen(
            root = root,
            dir = dir,
            refreshKey = refresh,
            hidden = shownHidden(),
            title = meta?.config?.modName ?: modId,
            tree = treeActions,
            selection = selection,
            selectionActions = selectionActions,
            snackbar = snackbar,
            onDir = { managerDir = it },
            onOpen = { rel ->
                val file = File(root, rel)
                val texture = rel.endsWith(".png") && !dev.modforge.editor.FileOps.isService(rel) &&
                    dev.modforge.editor.TexturePaths.parse(rel) != null
                if (isEditable(file) || texture) {
                    selection.clear()
                    managerDir = null
                    open(rel)
                } else treeToast("Этот файл редактор не открывает. Его можно выгрузить: «Экспорт в папку»")
            },
            onClose = { selection.clear(); managerDir = null },
        )
    }

    LaunchedEffect(showSettings) { if (showSettings) saveAll() }
    if (showSettings) SettingsScreen(
        filesRestored = { refresh++; indexVersion++ },
        onBack = { showSettings = false },
        modId = meta?.config?.modId ?: modId,
        index = IndexControls(
            download = { showIndexDialog = true },
            status = buildState?.let { "${it.first} ${(it.second * 100).toInt()}%" },
            changed = { indexVersion++ },
        ),
    )

    transferText?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { transferJob?.cancel() }) { Text("Отмена") } },
        )
    }

    nameAsk?.let { ask ->
        val rel = ask.rel
        val oldName = rel?.substringAfterLast('/').orEmpty()
        val base = if (ask.dir.isEmpty()) root else File(root, ask.dir)
        NameDialog(
            title = if (rel == null) "Новая папка" else "Переименовать",
            label = if (rel == null) "Имя" else "Новое имя",
            initial = oldName,

            selectLength = if (rel != null && File(root, rel).isFile && oldName.lastIndexOf('.') > 0) oldName.lastIndexOf('.') else oldName.length,
            confirm = if (rel == null) "Создать" else "Переименовать",
            hint = if (rel == null) "Можно с папками: item/custom" else null,
            validate = { v ->
                if (rel != null) dev.modforge.editor.FileOps.checkRename(root, rel, v)
                else v.split('/').firstNotNullOfOrNull { part -> dev.modforge.editor.FileOps.checkName(part)?.let { e -> "«$part»: $e" } }
                    ?: if (File(base, v).exists()) "«$v» уже есть" else null
            },
            onDismiss = { nameAsk = null },
            onOk = { v ->
                nameAsk = null
                if (rel != null) treeRename(rel, v) else treeNew(ask.dir, v)
            },
        )
    }

    deleteAsk?.let { rels ->
        DeleteDialog(
            root = root,
            rels = rels,
            onDismiss = { deleteAsk = null },
            onOk = { deleteAsk = null; treeDelete(rels) },
        )
    }

    folderAsk?.let { ask ->
        FolderPickerDialog(
            root = root,
            ask = ask,
            hidden = HIDDEN,
            onDismiss = { folderAsk = null },
            onOk = { dir -> folderAsk = null; treeTransfer(ask, dir) },
        )
    }

    if (showLang && recipeMeta != null) {
        val cfg = recipeMeta.config
        val assetsDir = File(root, "src/main/resources/assets/${cfg.modId}")
        val fromModels = remember(refresh) {
            fun names(dir: String) = File(assetsDir, dir).listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.map { it.name.removeSuffix(".json") }.orEmpty().sorted()
            names("models/block") to names("models/item")
        }
        LangDialog(
            modId = cfg.modId,
            blockNames = fromModels.first,
            itemNames = fromModels.second,
            onDismiss = { showLang = false },
            onCreate = { req ->
                val langError = writeLang(req)
                if (langError == null) { showLang = false; refresh++ }
                langError
            },
        )
    }

    if (showImport && recipeMeta != null) {
        val cfg = recipeMeta.config
        ImportDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            fileExists = { File(root, it).exists() },
            onDismiss = { showImport = false },
            onCreate = { files, lang ->
                val langError = writeLang(lang)
                if (langError != null) langError else try {
                    files.forEach { pf ->
                        val f = File(root, pf.path)
                        f.parentFile?.mkdirs()
                        f.writeBytes(pf.bytes)
                    }
                    showImport = false
                    refresh++
                    files.firstOrNull { it.path.endsWith(".json") }?.let { open(it.path) }
                    null
                } catch (e: Exception) {
                    "Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}"
                }
            },
        )
    }

    if (showTexture && recipeMeta != null) {
        val cfg = recipeMeta.config
        val assetsRel = "src/main/resources/assets/${cfg.modId}"
        val existing = remember(refresh) {
            listOf("block", "item").flatMap { d ->
                File(root, "$assetsRel/textures/$d").listFiles()
                    ?.filter { it.isFile && it.extension == "png" }
                    ?.sortedBy { it.name }
                    ?.map { "$assetsRel/textures/$d/${it.name}" }
                    ?: emptyList()
            }.filter { dev.modforge.editor.TexturePaths.parse(it) != null }
        }

        val missing = remember(refresh) {
            val refs = sortedSetOf<String>()
            listOf("block", "item").forEach { d ->
                File(root, "$assetsRel/models/$d").listFiles()
                    ?.filter { it.isFile && it.extension == "json" }
                    ?.forEach { f ->
                        try {
                            refs.addAll(dev.modforge.generator.ModelImport.textureRefs(f.readText(Charsets.UTF_8), cfg.modId))
                        } catch (e: Exception) {
                        }
                    }
            }
            refs.filter { !File(root, it).exists() && dev.modforge.editor.TexturePaths.parse(it) != null }
        }
        TextureEditorDialog(
            modId = cfg.modId,
            existing = existing,
            missing = missing,
            initialPath = texturePath,
            readFile = { rel -> try { File(root, rel).readBytes() } catch (e: Exception) { null } },
            fileExists = { File(root, it).exists() },
            onDismiss = { showTexture = false; texturePath = null },
            onSave = { rel, png ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeBytes(png)
                    refresh++
                    null
                } catch (e: Exception) {
                    "Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}"
                }
            },
        )
    }

    val newFileOpen = showNew || newFileIn != null
    LaunchedEffect(newFileOpen) { if (newFileOpen) saveAll() }
    if (newFileOpen) {
        NewFileDialog(
            root = root,
            suggestedDir = newFileIn?.let { if (it.isEmpty()) "" else "$it/" }
                ?: meta?.config?.packageName?.let { "src/main/java/${it.replace('.', '/')}/" } ?: "src/main/java/",
            packageName = meta?.config?.packageName,
            onDismiss = { showNew = false; newFileIn = null },
            onCreated = { rel ->
                showNew = false
                newFileIn = null
                managerDir = null
                refresh++
                if (rel.endsWith(".java")) indexVersion++
                open(rel)
            },
        )
    }
}

private fun hintLabel(b: BuiltIndex?, key: String): String = when {
    b == null -> "Индексация…"
    !b.hasLoaderIndex -> "Java + проект"
    b.index.isSample -> "Тестовый индекс"
    else -> key
}

@Composable
private fun TabStrip(
    tabs: List<String>,
    active: String?,
    dirty: (String) -> Boolean,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(tabs, key = { it }) { rel ->
            val name = rel.substringAfterLast('/')
            val sel = rel == active
            Surface(
                shape = RoundedCornerShape(50),
                color = animateColorAsState(
                    if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, label = "tab",
                ).value,
                contentColor = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.animateItem().pressScale().animateContentSize().clip(RoundedCornerShape(50)).clickable { onSelect(rel) },
            ) {
                Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        badgeLetter(name), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black,
                        fontSize = 11.sp, color = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        name + if (dirty(rel)) " •" else "",
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal,
                    )
                    IconButton(onClick = { onClose(rel) }, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, "Закрыть", Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Breadcrumbs(rel: String, hint: String, onHint: () -> Unit) {
    val parts = rel.split('/')
    val shown = if (parts.size > 5) listOf("…") + parts.takeLast(4) else parts
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            shown.forEachIndexed { i, p ->
                if (i > 0) Icon(
                    Icons.Rounded.ChevronRight, null, Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    p, maxLines = 1,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (i == shown.lastIndex) FontWeight.Bold else FontWeight.Normal,
                    color = if (i == shown.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onHint),
        ) {
            Text(
                hint, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun IndexBanner(text: String, onDownload: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, top = 4.dp, bottom = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onDownload) { Text("Скачать") }
            IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, "Скрыть") }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier, onOpenFile: () -> Unit, onNewFile: () -> Unit, onMain: () -> Unit) {
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(72.dp).pulse()) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Description, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Файл не открыт", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Выберите файл в дереве проекта",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        EmptyAction(Icons.Rounded.FolderOpen, "Открыть файл", onOpenFile)
        EmptyAction(Icons.Rounded.Code, "Главный класс мода", onMain)
        EmptyAction(Icons.AutoMirrored.Rounded.NoteAdd, "Новый файл", onNewFile)
    }
}

@Composable
private fun EmptyAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().appear().pressScale().clip(MaterialTheme.shapes.large).clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ProjectDrawer(
    root: File,
    refreshKey: Int,
    expanded: List<String>,
    activeRel: String?,
    onToggleDir: (String) -> Unit,
    onOpen: (String) -> Unit,
    onNewFile: () -> Unit,
    onTextSearch: () -> Unit,
    tree: TreeActions,
    selection: dev.modforge.editor.TreeSelection,
    selectionActions: SelectionActions,
    onManager: () -> Unit,
) {
    var menuRel by remember { mutableStateOf<String?>(null) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        if (selection.active) TreeSelectionBar(selection.count, selectionActions)
        else Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!searching) FilledTonalIconButton(onClick = {}) { Icon(Icons.Rounded.Description, "Файлы") }
            else IconButton(onClick = { searching = false }) { Icon(Icons.Rounded.Description, "Файлы") }
            if (searching) FilledTonalIconButton(onClick = {}) { Icon(Icons.Rounded.Search, "Поиск") }
            else IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Поиск файла по имени") }
            IconButton(onClick = onTextSearch) { Icon(Icons.Rounded.FindInPage, "Поиск по тексту в проекте") }
            IconButton(onClick = onManager) { Icon(Icons.Rounded.FolderOpen, "Файловый менеджер") }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNewFile) { Icon(Icons.Rounded.Add, "Новый файл") }
        }
        HorizontalDivider()

        if (searching && !selection.active) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text("Имя файла") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
            val all = remember(refreshKey, searching) { allFiles(root) }
            val found = remember(query, all) {
                if (query.isBlank()) emptyList() else all.filter { it.rel.contains(query.trim(), ignoreCase = true) }.take(100)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(found, key = { it.rel }) { n ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpen(n.rel) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(n.name, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Text(
                            n.rel.substringBeforeLast('/', ""),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            val hidden = shownHidden()
            val nodes = remember(refreshKey, expanded, root, hidden) { flatten(root, expanded.toSet(), hidden) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(nodes, key = { it.rel }) { n ->
                    val editable = n.isDir || isEditable(n.file)
                    val sel = n.rel == activeRel
                    val open = n.rel in expanded
                    val selecting = selection.active
                    val covered = selecting && selection.covered(n.rel)
                    val checked = covered || n.rel in selection.paths
                    Row(
                        Modifier
                            .animateItem(
                                fadeInSpec = tween(FOLDER_ANIM_MS),
                                fadeOutSpec = tween(FOLDER_ANIM_MS / 2),
                                placementSpec = tween(FOLDER_ANIM_MS, easing = FastOutSlowInEasing),
                            )
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                            .clip(RoundedCornerShape(50))
                            .background(
                                when {
                                    checked -> MaterialTheme.colorScheme.secondaryContainer
                                    sel -> MaterialTheme.colorScheme.primaryContainer
                                    menuRel == n.rel -> MaterialTheme.colorScheme.surfaceVariant
                                    else -> androidx.compose.ui.graphics.Color.Transparent
                                },
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selecting) selection.toggle(n.rel)
                                    else if (editable) { if (n.isDir) onToggleDir(n.rel) else onOpen(n.rel) }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    if (selecting) selection.toggle(n.rel) else menuRel = n.rel
                                },
                            )
                            .semantics { if (selecting) selected = checked }
                            .padding(start = 8.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting && dev.modforge.editor.FileOps.isService(n.rel)) Spacer(Modifier.width(28.dp))
                        else if (selecting) {

                            Icon(
                                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                                Modifier.size(20.dp),
                                tint = when {
                                    covered -> MaterialTheme.colorScheme.outline
                                    checked -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Spacer(Modifier.width((n.depth * 16).dp))
                        if (n.isDir) {
                            FolderChevron(
                                open,

                                (if (selecting) Modifier.clip(RoundedCornerShape(50)).clickable { onToggleDir(n.rel) } else Modifier)
                                    .size(if (selecting) 28.dp else 18.dp),
                                description = if (selecting) (if (open) "Свернуть" else "Развернуть") else null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                            FolderIcon(n.rel, Modifier.size(20.dp), open = open)
                        } else {
                            Spacer(Modifier.width(22.dp))
                            Surface(shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(22.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        badgeLetter(n.name), fontSize = 10.sp, fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            n.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontFamily = if (n.isDir) FontFamily.Default else FontFamily.Monospace,
                            color = when {
                                checked -> MaterialTheme.colorScheme.onSecondaryContainer
                                sel -> MaterialTheme.colorScheme.onPrimaryContainer
                                dev.modforge.editor.FileOps.isService(n.rel) -> MaterialTheme.colorScheme.onSurfaceVariant
                                editable -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.outline
                            },
                        )
                        if (menuRel == n.rel) TreeMenu(n.rel, n.isDir, tree) { menuRel = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewFileDialog(
    root: File,
    suggestedDir: String,
    packageName: String?,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
) {
    var path by remember { mutableStateOf(suggestedDir) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Новый файл") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = path, onValueChange = { path = it; error = null },
                    label = { Text("Путь от корня проекта") },
                    singleLine = true, isError = error != null,
                    supportingText = { Text(error ?: "Например: …/item/ModItems.java") },
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val rel = path.trim().trimStart('/')
                val err = validateNewPath(root, rel)
                if (err != null) { error = err; return@TextButton }
                val f = File(root, rel)
                try {
                    f.parentFile?.mkdirs()
                    f.writeText(initialContent(rel, packageName), Charsets.UTF_8)
                    onCreated(rel)
                } catch (e: Exception) {
                    error = "Не удалось создать: ${e.message ?: e.javaClass.simpleName}"
                }
            }) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private fun validateNewPath(root: File, rel: String): String? {
    if (rel.isEmpty() || rel.endsWith("/")) return "Укажите имя файла"
    if (rel.split('/').any { it == ".." || it == "." || it.isEmpty() }) return "Недопустимый путь"
    if (rel.any { it == '\\' || it == ':' || it == '*' || it == '?' || it == '"' || it == '<' || it == '>' || it == '|' })
        return "В имени есть недопустимые символы"
    val f = File(root, rel)
    val canonRoot = root.canonicalPath
    if (!f.canonicalPath.startsWith(canonRoot + File.separator)) return "Путь выходит за пределы проекта"
    if (f.exists()) return "Такой файл уже есть"
    if (!rel.substringAfterLast('/').contains('.')) return "Нужно расширение, например .java"
    return null
}

private fun initialContent(rel: String, packageName: String?): String {
    if (!rel.endsWith(".java")) return ""
    val name = rel.substringAfterLast('/').removeSuffix(".java")
    val pkg = if (rel.startsWith("src/main/java/")) {
        rel.removePrefix("src/main/java/").substringBeforeLast('/', "").replace('/', '.')
    } else packageName.orEmpty()
    val head = if (pkg.isNotEmpty()) "package $pkg;\n\n" else ""
    return head + "public class $name {\n    \n}\n"
}
