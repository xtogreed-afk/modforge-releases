package dev.modforge.ui.project

import android.app.Application
import android.net.Uri
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.modforge.ModForgeApp
import dev.modforge.build.LatestJar
import dev.modforge.data.ProjectMeta
import dev.modforge.editor.BuildErrorLinks
import dev.modforge.editor.BuiltIndex
import dev.modforge.editor.ClassIndex
import dev.modforge.editor.Completer
import dev.modforge.editor.FirstMod
import dev.modforge.editor.FirstModState
import dev.modforge.editor.Hit
import dev.modforge.editor.IndexBuilder
import dev.modforge.editor.ProjectIndex
import dev.modforge.editor.ProjectSearch
import dev.modforge.editor.ReplaceReport
import dev.modforge.editor.SearchFile
import dev.modforge.editor.SearchOptions
import dev.modforge.editor.TreeClipboard
import dev.modforge.editor.TreeSelection
import dev.modforge.generator.PresetKind
import dev.modforge.generator.Snippet
import dev.modforge.generator.SnippetStore
import dev.modforge.tr
import dev.modforge.ui.home.LastProject
import dev.modforge.ui.nav.Routes
import java.io.File
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class IdeViewModel(application: Application, private val handle: SavedStateHandle) : AndroidViewModel(application) {
    val app = application as ModForgeApp
    val repo = app.repo
    val modId: String = checkNotNull(handle.get<String>(Routes.ARG_ID))
    private val openMain: Boolean = handle[Routes.ARG_MAIN] ?: false
    val root: File = repo.projectDir(modId)

    private fun <T> saved(key: String, initial: T) = object : ReadWriteProperty<Any?, T> {
        private var state by mutableStateOf(handle.get<T>(key) ?: initial)
        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state
        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state = value
            handle[key] = if (value is List<*>) ArrayList(value) else value
        }
    }

    val snackbar = SnackbarHostState()

    private val drawerCloses = Channel<Unit>(Channel.CONFLATED)
    val drawerCloseRequests = drawerCloses.receiveAsFlow()
    fun closeDrawer() { drawerCloses.trySend(Unit) }

    var meta by mutableStateOf<ProjectMeta?>(null)
    var built by mutableStateOf<BuiltIndex?>(null)
        private set
    val completer by derivedStateOf { Completer(built?.index) }
    var indexKey by mutableStateOf("")
        private set
    var indexProgress by mutableStateOf<Float?>(0f)
        private set
    var indexVersion by mutableIntStateOf(0)
    private var indexStale = false

    var buildState by mutableStateOf<Pair<String, Float>?>(null)
    var buildJob by mutableStateOf<Job?>(null)

    var tabs by saved("tabs", listOf<String>())
    var active by saved<String?>("active", null)
    var expanded by saved("expanded", listOf("src", "src/main", "src/main/java", "src/main/resources"))
    var refresh by mutableIntStateOf(0)
    val docs = HashMap<String, DocState>()
    fun docFor(rel: String): DocState = docs.getOrPut(rel) { DocState(rel, File(root, rel)) }

    val find = FindState()
    var pendingJump by mutableStateOf<Triple<String, Int, Int>?>(null)

    val dialogs = IdeDialogState()
    var showNew by mutableStateOf(false)
    var showBuild by mutableStateOf(false)
    var runNow by mutableStateOf(false)
    var showMore by mutableStateOf(false)
    var showProjectSearch by mutableStateOf(false)
    var showIndexDialog by mutableStateOf(false)
    var showSettings by saved("showSettings", false)
    var bannerDismissed by saved("bannerDismissed", false)

    val snippetStore = SnippetStore(File(app.filesDir, "snippets.json"))
    var userSnippets by mutableStateOf(listOf<Snippet>())

    val clip = TreeClipboard()
    val selection = TreeSelection()
    var nameAsk by mutableStateOf<NameAsk?>(null)
    var deleteAsk by mutableStateOf<List<String>?>(null)
    var folderAsk by mutableStateOf<FolderAsk?>(null)
    var newFileIn by mutableStateOf<String?>(null)

    var managerDir by saved<String?>("managerDir", null)
    var importDir by saved<String?>("importDir", null)
    var exportRels by saved<List<String>?>("exportRels", null)
    var transferText by mutableStateOf<String?>(null)
        private set
    var transferJob: Job? = null
        private set

    val firstPrefs = FirstModPrefs(app)
    var firstMod by mutableStateOf<FirstModState?>(null)
        private set
    var playedTick by mutableIntStateOf(0)
        private set

    fun markPlayed() { firstPrefs.setPlayed(modId); playedTick++ }

    fun startIndexBuild() {
        val m = meta ?: return
        if (buildJob?.isActive == true) return
        buildState = tr("Подготовка", "Preparing") to 0f
        buildJob = viewModelScope.launch {
            try {
                val n = IndexBuilder.build(
                    filesDir = app.filesDir, cacheDir = app.cacheDir,
                    loaderId = m.config.loaderId, mc = m.config.mcVersion, mappingId = m.config.mappingId,
                ) { stage, p -> buildState = stage to p }
                indexVersion++
                snackbar.showSnackbar(tr("Индекс Minecraft готов: классов $n", "Minecraft index ready: $n classes"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snackbar.showSnackbar(tr("Не удалось собрать индекс: ${e.message ?: e.javaClass.simpleName}", "Couldn't build the index: ${e.message ?: e.javaClass.simpleName}"))
            } finally {
                buildState = null
            }
        }
    }

    fun open(rel: String) {
        if (rel.endsWith(".png") && !dev.modforge.editor.FileOps.isService(rel) && dev.modforge.editor.TexturePaths.parse(rel) != null) {
            dialogs.texturePath = rel
            dialogs.texture = true
            closeDrawer()
            return
        }
        if (rel !in tabs) tabs = tabs + rel
        active = rel
        expanded = (expanded + parentDirs(rel)).distinct()
        closeDrawer()
    }

    fun saveDoc(d: DocState): Boolean {
        val r = d.save()
        if (r == 1 && d.rel.endsWith(".java")) indexVersion++
        if (r == -1) viewModelScope.launch { snackbar.showSnackbar(d.error ?: tr("Не удалось сохранить", "Couldn't save")) }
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
        viewModelScope.launch {
            val rep: ReplaceReport = withContext(Dispatchers.IO) { ProjectSearch.replaceInFiles(files, re, repl, regexMode) }
            reloadDocs(rep.originals.keys)
            refresh++
            if (rep.count == 0) {
                snackbar.showSnackbar(rep.failed.firstOrNull() ?: tr("Замен не было", "Nothing replaced"))
                return@launch
            }
            val fails = if (rep.failed.isEmpty()) "" else tr(". Не удалось: ${rep.failed.size}", ". Failed: ${rep.failed.size}")
            val r = snackbar.showSnackbar(
                tr("Заменено: ${rep.count} в файлах: ${rep.originals.size}$fails", "Replaced: ${rep.count} in files: ${rep.originals.size}$fails"),
                actionLabel = tr("Отменить", "Undo"), duration = SnackbarDuration.Long,
            )
            if (r == SnackbarResult.ActionPerformed) {
                saveAll()
                val (done, skipped) = withContext(Dispatchers.IO) { ProjectSearch.restore(root, rep) }
                reloadDocs(done)
                refresh++
                snackbar.showSnackbar(
                    tr("Замена отменена в файлах: ${done.size}", "Replacement undone in files: ${done.size}") +
                        if (skipped.isEmpty()) "" else tr(". Пропущено (менялись после замены): ${skipped.joinToString { it.substringAfterLast('/') }}", ". Skipped (changed after replacing): ${skipped.joinToString { it.substringAfterLast('/') }}"),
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

    fun openTool(kind: CreateKind) {
        when (kind) {
            CreateKind.REGISTRY -> dialogs.registry = true
            CreateKind.PRESET -> dialogs.preset = true
            CreateKind.MOB -> dialogs.mob = true
            CreateKind.RECIPE -> { dialogs.recipeResult = ""; dialogs.recipe = true }
            CreateKind.LOOT -> { dialogs.lootBlock = ""; dialogs.loot = true }
            CreateKind.TAG -> dialogs.tag = true
            CreateKind.ADVANCEMENT -> dialogs.adv = true
            CreateKind.TEXTURE -> { dialogs.texturePath = null; dialogs.texture = true }
            CreateKind.MODEL -> dialogs.model = true
            CreateKind.IMPORT -> dialogs.importAsset = true
            CreateKind.MIXIN -> dialogs.mixin = true
            CreateKind.BUILD -> { saveAll(); showBuild = true }
            CreateKind.META -> dialogs.meta = true
            CreateKind.LANG -> dialogs.lang = true
            CreateKind.WORKSHOP -> dialogs.workshop = true
        }
    }

    fun doFirstStep(step: dev.modforge.editor.FirstStep) {
        when (step) {
            dev.modforge.editor.FirstStep.ITEM -> {
                dialogs.presetStart = dev.modforge.generator.PresetKind.FOOD
                openTool(CreateKind.PRESET)
            }
            dev.modforge.editor.FirstStep.TEXTURE ->
                openTool(if (firstMod?.needsModel == true) CreateKind.MODEL else CreateKind.TEXTURE)
            dev.modforge.editor.FirstStep.RECIPE -> openTool(CreateKind.RECIPE)
            dev.modforge.editor.FirstStep.BUILD, dev.modforge.editor.FirstStep.PLAY -> openTool(CreateKind.BUILD)
        }
    }

    fun autoSave(d: DocState) {
        if (docs[d.rel] !== d || !d.file.exists()) return
        val r = d.save()
        if (r == 1 && d.rel.endsWith(".java")) indexStale = true
        if (r == -1) viewModelScope.launch { snackbar.showSnackbar(d.error ?: tr("Не удалось сохранить", "Couldn't save")) }
    }
    fun refreshIndex() {
        if (indexStale) { indexStale = false; indexVersion++ }
    }

    suspend fun openMainClass() {
        val main = withContext(Dispatchers.IO) { findMainFile(root, meta?.config?.packageName) }
        if (main != null) open(main) else snackbar.showSnackbar(tr("Главный класс не найден", "Main class not found"))
    }

    fun projectRestored() {
        docs.clear()
        tabs = emptyList()
        active = null
        refresh++
        indexVersion++
    }

    suspend fun updateFirstMod() {
        val id = meta?.config?.modId
        firstMod = if (id == null || firstPrefs.hidden) null else withContext(Dispatchers.IO) {
            runCatching {
                val out = File(app.getExternalFilesDir(null) ?: app.filesDir, "builds/$id")
                val jar = LatestJar.local(out)
                FirstMod.state(root, id, jar?.lastModified(), firstPrefs.played(modId))
            }.getOrNull()
        }
    }

    fun takeProjectRequest() {
        if (meta == null || ProjectRequest.modId != modId) return
        val file = ProjectRequest.file
        val create = ProjectRequest.create
        val arg = ProjectRequest.arg
        ProjectRequest.modId = null
        viewModelScope.launch {
            if (file != null) {
                open(file)
                val line = arg?.toIntOrNull()
                if (line != null) {
                    val off = withContext(Dispatchers.IO) {
                        runCatching { BuildErrorLinks.offsetOf(File(root, file).readText(Charsets.UTF_8).replace("\r\n", "\n"), line, null) }.getOrNull()
                    }
                    if (off != null) pendingJump = Triple(file, off, off)
                }
            }
            if (create != null) {
                if (create == CreateKind.PRESET && arg == "FOOD") dialogs.presetStart = PresetKind.FOOD
                openTool(create)
                if (create == CreateKind.RECIPE) dialogs.recipeResult = arg.orEmpty()
                if (create == CreateKind.LOOT) dialogs.lootBlock = arg.orEmpty()
            }
        }
    }

    fun importFiles(uris: List<Uri>) {
        val dir = importDir
        importDir = null
        if (dir == null || uris.isEmpty()) return
        transferText = tr("Импорт…", "Importing…")
        transferJob = viewModelScope.launch {
            var message: String? = null
            try {
                val r = withContext(Dispatchers.IO) {
                    SafTransfer.importInto(app, root, dir, uris) { n -> transferText = tr("Импорт: $n из ${uris.size}", "Importing: $n of ${uris.size}") }
                }
                if (dir.isNotEmpty()) expanded = (expanded + parentDirs("$dir/_")).distinct()
                message = tr("Импортировано: ${r.done}", "Imported: ${r.done}") + (r.error?.let { tr(". Не удалось: ${uris.size - r.done} ($it)", ". Failed: ${uris.size - r.done} ($it)") } ?: "")
            } finally {
                transferText = null
                refresh++
                indexVersion++
            }
            message?.let { snackbar.showSnackbar(it) }
        }
    }

    fun exportFiles(uri: Uri?) {
        val rels = exportRels
        exportRels = null
        if (uri == null || rels == null) return
        transferText = tr("Экспорт…", "Exporting…")
        transferJob = viewModelScope.launch {
            val message = try {
                val n = withContext(Dispatchers.IO) {
                    SafTransfer.export(app, root, rels, uri, wrapper = modId.takeIf { rels.isEmpty() }) { done, total ->
                        transferText = tr("Экспорт: $done из $total", "Exporting: $done of $total")
                    }
                }
                tr("Экспортировано файлов: $n", "Files exported: $n")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tr("Не удалось экспортировать: ${e.message ?: e.javaClass.simpleName}", "Couldn't export: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                transferText = null
            }
            snackbar.showSnackbar(message)
        }
    }

    init {
        LastProject.set(app, modId)
        viewModelScope.launch { userSnippets = withContext(Dispatchers.IO) { snippetStore.load() } }
        viewModelScope.launch {
            val m = withContext(Dispatchers.IO) { repo.loadMeta(modId) } ?: return@launch
            meta = m
            val parts = ("src/main/java/" + m.config.packageName.replace('.', '/')).split('/')
            expanded = (expanded + parts.indices.map { parts.take(it + 1).joinToString("/") }).distinct()
            if (openMain && tabs.isEmpty()) {
                val main = withContext(Dispatchers.IO) { findMainFile(root, m.config.packageName) }
                if (main != null) open(main)
            }
        }
        viewModelScope.launch {
            snapshotFlow { meta to indexVersion }.collectLatest { (m, _) ->
                if (m == null) return@collectLatest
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
        }
    }
}
