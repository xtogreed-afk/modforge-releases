package dev.modforge.ui.project

import dev.modforge.ui.components.isWideScreen
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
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
    LaunchedEffect(modId) { dev.modforge.ui.home.LastProject.set(app, modId) }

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
    val dialogs = remember(modId) { IdeDialogState() }
    LaunchedEffect(dev.modforge.ui.home.OpenPreset.modId) {
        if (dev.modforge.ui.home.OpenPreset.modId == modId) {
            dialogs.presetStart = dev.modforge.ui.home.OpenPreset.kind
            dialogs.preset = true
            dev.modforge.ui.home.OpenPreset.modId = null
        }
    }
    val snippetStore = remember { dev.modforge.generator.SnippetStore(File(app.filesDir, "snippets.json")) }
    var userSnippets by remember { mutableStateOf(listOf<dev.modforge.generator.Snippet>()) }
    LaunchedEffect(Unit) { userSnippets = withContext(Dispatchers.IO) { snippetStore.load() } }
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
            dialogs.texturePath = rel
            dialogs.texture = true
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
        dialogs.tag = false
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
            dialogs.mixin = false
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
            dialogs.adv = false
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
            dialogs.meta = false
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
            dialogs.registry = false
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
            dialogs.preset = false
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
            dialogs.mob = false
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

    fun openTool(kind: CreateKind) {
        when (kind) {
            CreateKind.REGISTRY -> dialogs.registry = true
            CreateKind.PRESET -> dialogs.preset = true
            CreateKind.MOB -> dialogs.mob = true
            CreateKind.RECIPE -> dialogs.recipe = true
            CreateKind.LOOT -> dialogs.loot = true
            CreateKind.TAG -> dialogs.tag = true
            CreateKind.ADVANCEMENT -> dialogs.adv = true
            CreateKind.TEXTURE -> { dialogs.texturePath = null; dialogs.texture = true }
            CreateKind.MODEL -> dialogs.model = true
            CreateKind.IMPORT -> dialogs.importAsset = true
            CreateKind.MIXIN -> dialogs.mixin = true
            CreateKind.BUILD -> showBuild = true
            CreateKind.WORKSHOP -> dialogs.workshop = true
        }
    }

    LaunchedEffect(meta, ProjectRequest.modId) {
        if (meta == null || ProjectRequest.modId != modId) return@LaunchedEffect
        val file = ProjectRequest.file
        val create = ProjectRequest.create
        ProjectRequest.modId = null
        if (file != null) open(file)
        if (create != null) openTool(create)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { saveAll() }

    val wide = isWideScreen()
    var sidePanel by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(wide) { if (wide) drawer.close() }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }

    val unsaved = docs.values.any { it.dirty }
    BackHandler(enabled = !drawer.isOpen && unsaved) { saveAll(); onBack() }

    if (selection.active && (drawer.isOpen || wide && sidePanel)) BackHandler { selection.clear() }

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

    fun showFiles() {
        if (wide) sidePanel = !sidePanel else scope.launch { drawer.open() }
    }

    val fileTree: @Composable () -> Unit = {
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
    }

    Row(Modifier.fillMaxSize()) {
    if (wide && sidePanel) Surface(Modifier.width(300.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Box(Modifier.statusBarsPadding().navigationBarsPadding()) { fileTree() }
    }
    Box(Modifier.weight(1f).fillMaxHeight()) {
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !wide,
        drawerContent = {
            ModalDrawerSheet(Modifier.width(320.dp)) {

                Box(Modifier.fillMaxSize()) {
                    if (!wide) fileTree()
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
                }
            }
        },
    ) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                IdeTopBar(
                    title = meta?.config?.modName ?: modId,
                    subtitle = meta?.let { "${it.loaderName} ${it.config.mcVersion}" },
                    buildState = buildState,
                    indexProgress = indexProgress,
                    onBack = { saveAll(); onBack() },
                    onFiles = { showFiles() },
                    onPalette = { dialogs.palette = true },
                )
            },
            bottomBar = {
                val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                if (!imeOpen) IdeBottomBar(
                    buildRunning = dev.modforge.build.BuildController.running,
                    onTab = {
                        if (it == BarTab.Source) saveAll()

                        if (it == BarTab.Create && meta != null) dialogs.workshop = true else barTab = it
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
                    EditorPane(doc, completer, snackbar, find, { saveDoc(doc) }, Modifier.weight(1f).fillMaxWidth())
                } else {
                    IdeEmptyState(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onOpenFile = { showFiles() },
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
    meta?.let { m ->
        IdeGeneratorDialogs(
            dialogs = dialogs, cfg = m.config, root = root, refresh = refresh, onFilesChanged = { refresh++ },
            open = ::open, writeLang = ::writeLang, doc = doc, completer = completer, built = built,
            snippetStore = snippetStore, userSnippets = userSnippets, onUserSnippets = { userSnippets = it },
            createRegistry = ::createRegistry, createPreset = ::createPreset, createMob = ::createMob,
            createMixin = ::createMixin, createTag = ::createTag, createAdvancement = ::createAdvancement,
            saveMetadata = ::saveMetadata, snackbar = snackbar,
        )
    }

    if (dialogs.palette) {
        val actions = buildList {
            fun cmd(title: String, keywords: String, run: () -> Unit) = add(PaletteAction(title, keywords, run))
            if (doc != null) {
                cmd("Сохранить файл", "save") { saveDoc(doc) }
                cmd("Найти и заменить в файле", "find replace поиск") { find.show(doc, withReplace = true) }
                cmd("Исправить импорты", "import") {
                    val msg = fixImports(doc, completer)
                    scope.launch { snackbar.showSnackbar(msg) }
                }
                cmd("Закрыть файл", "close вкладка") { closeTab(doc.rel) }
            }
            cmd("Поиск по проекту", "grep найти текст") { showProjectSearch = true }
            cmd("Новый файл", "new создать класс") { showNew = true }
            cmd("Файлы проекта", "дерево tree") { showFiles() }
            cmd("Настройки", "settings тема шрифт") { showSettings = true }
            if (meta != null) {
                cmd("Сборка", "build jar github") { openTool(CreateKind.BUILD) }
                cmd("Мастерская", "создать добавить") { openTool(CreateKind.WORKSHOP) }
                cmd("Блок или предмет", "регистрация item block") { openTool(CreateKind.REGISTRY) }
                cmd("Заготовки", "preset руда еда") { openTool(CreateKind.PRESET) }
                cmd("Моб", "mob entity bbmodel") { openTool(CreateKind.MOB) }
                cmd("Рецепт", "recipe крафт") { openTool(CreateKind.RECIPE) }
                cmd("Лут-таблица", "loot дроп") { openTool(CreateKind.LOOT) }
                cmd("Теги", "tag") { openTool(CreateKind.TAG) }
                cmd("Достижение", "advancement") { openTool(CreateKind.ADVANCEMENT) }
                cmd("Текстуры", "texture png рисовать") { openTool(CreateKind.TEXTURE) }
                cmd("Модель", "model json") { openTool(CreateKind.MODEL) }
                cmd("Импорт модели или текстуры", "import asset") { openTool(CreateKind.IMPORT) }
                cmd("Mixin", "миксин") { openTool(CreateKind.MIXIN) }
                cmd("Метаданные мода", "версия автор значок") { dialogs.meta = true }
                cmd("Название в игре", "lang перевод") { dialogs.lang = true }
                cmd("Сниппеты", "snippet") { dialogs.snippets = true }
            }
        }
        CommandPalette(root, tabs, actions, onOpen = ::open, onClose = { dialogs.palette = false })
    }

    if (dialogs.workshop) Workshop(
        onClose = { dialogs.workshop = false },
        onPick = { dialogs.workshop = false; openTool(it) },
    )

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
                files = { showFiles() },
                build = { showBuild = true },
                newFile = { showNew = true },
                meta = { dialogs.meta = true },
                lang = { dialogs.lang = true },
                settings = { showSettings = true },
                fixImports = {
                    doc?.let { d -> val msg = fixImports(d, completer); scope.launch { snackbar.showSnackbar(msg) } }
                },
                snippets = { dialogs.snippets = true },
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
