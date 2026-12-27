package dev.modforge.ui.project

import dev.modforge.tr
import dev.modforge.ui.components.isWideScreen
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import dev.modforge.editor.AutoSave
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.modforge.ui.settings.IndexControls
import dev.modforge.ui.settings.SettingsScreen
import androidx.compose.material3.LinearProgressIndicator
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeScreen(modId: String, openMain: Boolean, onBack: () -> Unit) {
    val vm: IdeViewModel = viewModel()
    val app = vm.app
    val repo = vm.repo
    val root = vm.root
    val snackbar = vm.snackbar
    val dialogs = vm.dialogs
    val find = vm.find
    val selection = vm.selection
    val completer = vm.completer
    val snippetStore = vm.snippetStore
    val clip = vm.clip
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    LaunchedEffect(vm) { vm.drawerCloseRequests.collect { launch { drawer.close() } } }

    LaunchedEffect(dev.modforge.ui.home.OpenPreset.modId) {
        if (dev.modforge.ui.home.OpenPreset.modId == modId) {
            dialogs.presetStart = dev.modforge.ui.home.OpenPreset.kind
            dialogs.preset = true
            dev.modforge.ui.home.OpenPreset.modId = null
        }
    }
    LaunchedEffect(dev.modforge.build.OpenBuild.modId) {
        if (dev.modforge.build.OpenBuild.modId == modId) {
            vm.showBuild = true
            dev.modforge.build.OpenBuild.modId = null
        }
    }

    val importPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), vm::importFiles)
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree(), vm::exportFiles)

    fun launchSystem(launch: () -> Unit) {
        try {
            launch()
        } catch (e: android.content.ActivityNotFoundException) {
            vm.treeToast(tr("В системе нет окна выбора файлов", "No file picker on this system"))
        }
    }

    fun startImport(dir: String) {
        vm.importDir = dir
        launchSystem { importPicker.launch(arrayOf("*/*")) }
    }

    fun startExport(rels: List<String>) {
        if (!vm.saveAll()) return
        vm.exportRels = ArrayList(rels)
        launchSystem { exportPicker.launch(null) }
    }

    val selectionActions = SelectionActions(
        onClose = { selection.clear() },
        onSelectAll = { selection.selectAll(topLevelItems(root)) },
        onCut = { vm.selectionToClipboard(dev.modforge.editor.TreeClipboard.Mode.CUT) },
        onCopy = { vm.selectionToClipboard(dev.modforge.editor.TreeClipboard.Mode.COPY) },
        onDuplicate = { vm.treeDuplicateMany() },
        onDelete = { vm.deleteAsk = selection.paths.sorted() },
        onMoveTo = { vm.folderAsk = FolderAsk(selection.paths.sorted(), move = true) },
        onCopyTo = { vm.folderAsk = FolderAsk(selection.paths.sorted(), move = false) },
        onExport = { startExport(selection.paths.sorted()) },
        onExportAll = { startExport(emptyList()) },
    )

    val treeActions = TreeActions(
        clipSummary = { clip.summary },
        onNew = { dir, isDir -> if (isDir) vm.nameAsk = NameAsk(null, dir) else vm.newFileIn = dir },
        onCut = { rel -> clip.put(dev.modforge.editor.TreeClipboard.Mode.CUT, listOf(rel)); vm.treeToast(clip.summary.orEmpty()) },
        onCopy = { rel -> clip.put(dev.modforge.editor.TreeClipboard.Mode.COPY, listOf(rel)); vm.treeToast(clip.summary.orEmpty()) },
        onPaste = { dir -> vm.treePaste(dir) },
        onDuplicate = { rel -> vm.treeDuplicate(rel) },
        onCopyPath = { text -> vm.treeCopyPath(text) },
        onRename = { rel -> vm.nameAsk = NameAsk(rel, dev.modforge.editor.FileOps.parentOf(rel)) },
        onMoveTo = { rel -> vm.folderAsk = FolderAsk(listOf(rel), move = true) },
        onCopyTo = { rel -> vm.folderAsk = FolderAsk(listOf(rel), move = false) },
        onImport = { dir -> startImport(dir) },
        onExport = { rel -> startExport(listOf(rel)) },
        onDelete = { rel -> vm.deleteAsk = listOf(rel) },
        onSelect = { rel -> selection.toggle(rel) },
    )

    LaunchedEffect(
        vm.meta, vm.refresh, vm.indexVersion, vm.playedTick, vm.firstPrefs.hidden, vm.showBuild,
        dialogs.preset, dialogs.registry, dialogs.texture, dialogs.recipe, dialogs.model,
        dev.modforge.build.BuildController.ui.phase,
    ) { vm.updateFirstMod() }

    LaunchedEffect(vm.meta, ProjectRequest.modId) { vm.takeProjectRequest() }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.saveAll() }
    val wide = isWideScreen()
    var sidePanel by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(wide) { if (wide) drawer.close() }

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    val unsaved = vm.docs.values.any { it.dirty }
    BackHandler(enabled = !drawer.isOpen && unsaved) { vm.saveAll(); onBack() }
    if (selection.active && (drawer.isOpen || wide && sidePanel)) BackHandler { selection.clear() }
    LaunchedEffect(drawer.currentValue) { if (drawer.currentValue == DrawerValue.Closed) selection.clear() }
    LaunchedEffect(vm.refresh) { selection.retain { File(root, it).exists() } }

    val doc = vm.active?.let { vm.docFor(it) }
    if (doc != null) LaunchedEffect(doc) { if (!doc.loaded) doc.load() }

    if (doc != null) {
        LaunchedEffect(doc, doc.loaded) {
            if (doc.loaded) AutoSave.watch(snapshotFlow { doc.tfv.text }, save = { vm.autoSave(doc) }, settled = vm::refreshIndex)
        }
        DisposableEffect(doc) {
            onDispose {
                vm.autoSave(doc)
                vm.refreshIndex()
            }
        }
    }
    LaunchedEffect(vm.pendingJump, vm.active, doc?.loaded) {
        val j = vm.pendingJump ?: return@LaunchedEffect
        val d = vm.docs[j.first] ?: return@LaunchedEffect
        if (vm.active != j.first || !d.loaded) return@LaunchedEffect
        vm.pendingJump = null
        find.current = j.second
        d.select(j.second, j.third)
    }

    fun showFiles() {
        if (wide) sidePanel = !sidePanel else scope.launch { drawer.open() }
    }

    val fileTree: @Composable () -> Unit = {
        ProjectDrawer(
            root = root, refreshKey = vm.refresh, expanded = vm.expanded, activeRel = vm.active,
            onToggleDir = { rel -> vm.expanded = if (rel in vm.expanded) vm.expanded - rel else vm.expanded + rel },
            onOpen = vm::open,
            onNewFile = { vm.showNew = true },
            onTextSearch = { scope.launch { drawer.close() }; vm.showProjectSearch = true },
            tree = treeActions,
            selection = selection,
            selectionActions = selectionActions,
            onManager = {
                selection.clear()
                vm.managerDir = ""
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
                    buildRunning = dev.modforge.build.BuildController.running && dev.modforge.build.BuildController.modId == vm.meta?.config?.modId,
                    buildProgress = { dev.modforge.build.BuildController.ui.progress },
                    onRun = { if (vm.meta != null) { vm.runNow = true; vm.showBuild = true } },
                    onRunSettings = { if (vm.meta != null) vm.openTool(CreateKind.BUILD) },
                    title = vm.meta?.config?.modName ?: modId,
                    subtitle = vm.meta?.let { "${it.loaderName} ${it.config.mcVersion}" },
                    buildState = vm.buildState,
                    indexProgress = vm.indexProgress,
                    onBack = { vm.saveAll(); onBack() },
                    onFiles = { showFiles() },
                    onPalette = { dialogs.palette = true },
                )
            },
            bottomBar = {
                val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                if (!imeOpen) IdeBottomBar(
                    onTab = { t ->
                        when {
                            t == BarTab.More -> vm.showMore = true
                            t == BarTab.Search -> if (doc != null && doc.loaded) find.show(doc) else vm.showProjectSearch = true
                            vm.meta == null -> scope.launch { snackbar.showSnackbar(tr("Проект ещё загружается", "Project is still loading")) }
                            t == BarTab.Create -> dialogs.workshop = true
                            else -> vm.openTool(CreateKind.BUILD)
                        }
                    },
                )
            },
        ) { pad ->
            Column(Modifier.padding(pad).consumeWindowInsets(pad).imePadding().fillMaxSize()) {
                val b = vm.built
                if (b != null && (!b.hasLoaderIndex || b.index.isSample) && vm.buildState == null && !vm.bannerDismissed) {
                    IndexBanner(
                        text = tr("Нет индекса Minecraft — подсказки только по Java и проекту", "No Minecraft index: suggestions from Java and project only"),
                        onDownload = { vm.showIndexDialog = true },
                        onDismiss = { vm.bannerDismissed = true },
                    )
                }
                val first = vm.firstMod
                if (first != null && !vm.firstPrefs.hidden && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
                    FirstModCard(
                        first,
                        onStep = vm::doFirstStep,
                        onPlayed = vm::markPlayed,
                        onHide = { vm.firstPrefs.hidden = true },
                    )
                }
                if (vm.tabs.isNotEmpty()) {
                    TabStrip(
                        tabs = vm.tabs, active = vm.active, dirty = { vm.docs[it]?.dirty == true },
                        onSelect = { vm.active = it }, onClose = vm::closeTab,
                        onCloseOthers = { keep -> vm.tabs.filter { it != keep }.forEach(vm::closeTab); vm.active = keep },
                    )
                }
                if (doc != null) {
                    Breadcrumbs(
                        rel = doc.rel,
                        hint = hintLabel(vm.built, vm.indexKey),
                        onHint = {
                            val bi = vm.built
                            if (bi != null && (!bi.hasLoaderIndex || bi.index.isSample)) vm.showIndexDialog = true
                            else scope.launch {
                                snackbar.showSnackbar(
                                    if (bi == null) tr("Индекс ещё собирается", "Index is still building")
                                    else tr("Подсказки: ${vm.indexKey}, классов в индексе: ${bi.index.size}", "Suggestions: ${vm.indexKey}, classes in index: ${bi.index.size}"),
                                )
                            }
                        },
                    )
                    HorizontalDivider()
                    EditorPane(
                        doc, completer, snackbar, find, { vm.saveDoc(doc) }, Modifier.weight(1f).fillMaxWidth(),
                        onProjectSearch = { vm.showProjectSearch = true },
                    )
                } else {
                    IdeEmptyState(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onOpenFile = { showFiles() },
                        onNewFile = { vm.showNew = true },
                        onMain = { scope.launch { vm.openMainClass() } },
                    )
                }
            }
        }
    }

    }
    }

    if (vm.showProjectSearch) {
        ProjectSearchDialog(
            root = root,
            initial = find,
            onBeforeSearch = { vm.saveAll() },
            onDismiss = { vm.showProjectSearch = false },
            onOpenHit = vm::openHit,
            onReplace = vm::projectReplace,
        )
    }

    if (vm.showIndexDialog) {
        val running = vm.buildJob?.isActive == true
        AlertDialog(
            onDismissRequest = { vm.showIndexDialog = false },
            title = { Text(tr("Индекс Minecraft", "Minecraft index")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Приложение скачает клиент игры ${vm.meta?.config?.mcVersion ?: ""} и маппинги ", "The app will download the ${vm.meta?.config?.mcVersion ?: ""} game client and mappings ") +
                            tr("(${vm.meta?.config?.mappingId ?: "Mojang"}), разберёт классы и сохранит индекс на устройстве. ", "(${vm.meta?.config?.mappingId ?: "Mojang"}), parse the classes and save the index on your device. ") +
                            tr("Нужен интернет, около 30–40 МБ; выполняется один раз для этой версии.", "Needs internet, about 30–40 MB; done once per version."),
                    )
                    Text(
                        tr("В индекс попадут классы игры. Классы самого загрузчика (Forge, Fabric API) в него не входят.", "The index includes game classes only, not the loader's own (Forge, Fabric API)."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    vm.buildState?.let {
                        Text("${it.first} ${(it.second * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                        LinearProgressIndicator(progress = { it.second }, modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {
                if (running) TextButton(onClick = { vm.buildJob?.cancel(); vm.showIndexDialog = false }) { Text(tr("Отменить загрузку", "Cancel download")) }
                else TextButton(onClick = { vm.showIndexDialog = false; vm.startIndexBuild() }) { Text(tr("Скачать и собрать", "Download and build")) }
            },
            dismissButton = { TextButton(onClick = { vm.showIndexDialog = false }) { Text(if (running) tr("Свернуть", "Hide") else tr("Позже", "Later")) } },
        )
    }

    val recipeMeta = vm.meta
    vm.meta?.let { m ->
        IdeGeneratorDialogs(
            dialogs = dialogs, cfg = m.config, root = root, refresh = vm.refresh, onFilesChanged = { vm.refresh++ },
            open = vm::open, writeLang = vm::writeLang, doc = doc, completer = completer, built = vm.built,
            snippetStore = snippetStore, userSnippets = vm.userSnippets, onUserSnippets = { vm.userSnippets = it },
            createRegistry = vm::createRegistry, createPreset = vm::createPreset, createMob = vm::createMob,
            createMixin = vm::createMixin, createTag = vm::createTag, createAdvancement = vm::createAdvancement,
            saveMetadata = vm::saveMetadata, snackbar = snackbar,
        )
    }

    if (dialogs.palette) {
        val actions = buildList {
            fun cmd(title: String, keywords: String, run: () -> Unit) = add(PaletteAction(title, keywords, run))
            if (doc != null) {
                cmd(tr("Сохранить файл", "Save file"), "save") { vm.saveDoc(doc) }
                cmd(tr("Найти и заменить в файле", "Find and replace in file"), tr("find replace поиск", "find replace search")) { find.show(doc, withReplace = true) }
                cmd(tr("Исправить импорты", "Fix imports"), "import") {
                    val msg = fixImports(doc, completer)
                    scope.launch { snackbar.showSnackbar(msg) }
                }
                cmd(tr("Закрыть файл", "Close file"), tr("close вкладка", "close tab")) { vm.closeTab(doc.rel) }
            }
            cmd(tr("Поиск по проекту", "Search in project"), tr("grep найти текст", "grep find text")) { vm.showProjectSearch = true }
            cmd(tr("Новый файл", "New file"), tr("new создать класс", "new create class")) { vm.showNew = true }
            cmd(tr("Файлы проекта", "Project files"), tr("дерево tree", "tree")) { showFiles() }
            cmd(tr("Настройки", "Settings"), tr("settings тема шрифт", "settings theme font")) { vm.showSettings = true }
            if (vm.meta != null) {
                cmd(tr("Сборка", "Build"), "build jar github") { vm.openTool(CreateKind.BUILD) }
                cmd(tr("Мастерская", "Workshop"), tr("создать добавить", "create add")) { vm.openTool(CreateKind.WORKSHOP) }
                cmd(tr("Блок или предмет", "Block or item"), tr("регистрация item block", "register item block")) { vm.openTool(CreateKind.REGISTRY) }
                cmd(tr("Заготовки", "Presets"), tr("preset руда еда", "preset ore food")) { vm.openTool(CreateKind.PRESET) }
                cmd(tr("Моб", "Mob"), "mob entity bbmodel") { vm.openTool(CreateKind.MOB) }
                cmd(tr("Рецепт", "Recipe"), tr("recipe крафт", "recipe craft")) { vm.openTool(CreateKind.RECIPE) }
                cmd(tr("Лут-таблица", "Loot table"), tr("loot дроп", "loot drop")) { vm.openTool(CreateKind.LOOT) }
                cmd(tr("Теги", "Tags"), "tag") { vm.openTool(CreateKind.TAG) }
                cmd(tr("Достижение", "Advancement"), "advancement") { vm.openTool(CreateKind.ADVANCEMENT) }
                cmd(tr("Текстуры", "Textures"), tr("texture png рисовать", "texture png draw")) { vm.openTool(CreateKind.TEXTURE) }
                cmd(tr("Модель", "Model"), "model json") { vm.openTool(CreateKind.MODEL) }
                cmd(tr("Импорт модели или текстуры", "Import model or texture"), "import asset") { vm.openTool(CreateKind.IMPORT) }
                cmd("Mixin", tr("миксин", "mixin")) { vm.openTool(CreateKind.MIXIN) }
                cmd(tr("Метаданные мода", "Mod metadata"), tr("версия автор значок", "version author icon")) { dialogs.meta = true }
                cmd(tr("Название в игре", "In-game name"), tr("lang перевод", "lang translation")) { dialogs.lang = true }
                cmd(tr("Сниппеты", "Snippets"), "snippet") { dialogs.snippets = true }
                cmd(tr("Подсказки первого мода", "First mod tips"), tr("обучение помощь новичок", "tutorial help beginner")) { vm.firstPrefs.hidden = false }
            }
        }
        CommandPalette(root, vm.tabs, actions, onOpen = vm::open, onClose = { dialogs.palette = false })
    }

    if (dialogs.workshop) Workshop(
        onClose = { dialogs.workshop = false },
        onPick = { dialogs.workshop = false; vm.openTool(it) },
    )

    if (vm.showMore) IdeMoreSheet(
        isJava = doc?.lang == dev.modforge.editor.Lang.JAVA && doc?.readOnly == false,
        hasMeta = vm.meta != null,
        onFixImports = {
            doc?.let { d -> val msg = fixImports(d, completer); scope.launch { snackbar.showSnackbar(msg) } }
        },
        onSnippets = { dialogs.snippets = true },
        onIndex = { vm.showIndexDialog = true },
        onSettings = { vm.showSettings = true },
        onDismiss = { vm.showMore = false },
    )

    if (vm.showBuild && recipeMeta != null) {
        BuildDialog(
            modId = recipeMeta.config.modId,
            loaderId = recipeMeta.config.loaderId,
            mcVersion = recipeMeta.config.mcVersion,
            projectDir = root,
            outDir = File(app.getExternalFilesDir(null) ?: app.filesDir, "builds/${recipeMeta.config.modId}"),
            settings = remember { dev.modforge.build.BuildSettings(app) },
            beforeBuild = { vm.saveAll() },
            onDismiss = { vm.showBuild = false },
            completer = completer,
            expectedVars = repo.matrix.loaders.firstOrNull { it.id == recipeMeta.config.loaderId }
                ?.entries?.firstOrNull { it.mc == recipeMeta.config.mcVersion }?.vars.orEmpty(),
            onFilesFixed = { rels, renamed ->
                if (renamed != null) vm.treeChanged(listOf(dev.modforge.editor.Moved(renamed.first, renamed.second)))
                scope.launch { vm.reloadDocs(rels); vm.refresh++ }
            },
            autoStart = vm.runNow,
            onAutoStarted = { vm.runNow = false },
            onProjectRestored = vm::projectRestored,
            onOpenProblem = { rel, off ->
                vm.showBuild = false
                vm.open(rel)
                vm.pendingJump = Triple(rel, off, off + 1)
            },
        )
    }

    vm.managerDir?.let { dir ->
        FileManagerScreen(
            root = root,
            dir = dir,
            refreshKey = vm.refresh,
            hidden = shownHidden(),
            title = vm.meta?.config?.modName ?: modId,
            tree = treeActions,
            selection = selection,
            selectionActions = selectionActions,
            snackbar = snackbar,
            onDir = { vm.managerDir = it },
            onOpen = { rel ->
                val file = File(root, rel)
                val texture = rel.endsWith(".png") && !dev.modforge.editor.FileOps.isService(rel) &&
                    dev.modforge.editor.TexturePaths.parse(rel) != null
                if (isEditable(file) || texture) {
                    selection.clear()
                    vm.managerDir = null
                    vm.open(rel)
                } else vm.treeToast(tr("Этот файл редактор не открывает. Его можно выгрузить: «Экспорт в папку»", "The editor can't open this file. You can save it with “Export to folder”"))
            },
            onClose = { selection.clear(); vm.managerDir = null },
        )
    }

    LaunchedEffect(vm.showSettings) { if (vm.showSettings) vm.saveAll() }
    if (vm.showSettings) SettingsScreen(
        filesRestored = { vm.refresh++; vm.indexVersion++ },
        onBack = { vm.showSettings = false },
        modId = vm.meta?.config?.modId ?: modId,
        index = IndexControls(
            download = { vm.showIndexDialog = true },
            status = vm.buildState?.let { "${it.first} ${(it.second * 100).toInt()}%" },
            changed = { vm.indexVersion++ },
        ),
    )

    vm.transferText?.let { text ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text(text) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = { TextButton(onClick = { vm.transferJob?.cancel() }) { Text(tr("Отмена", "Cancel")) } },
        )
    }

    vm.nameAsk?.let { ask ->
        val rel = ask.rel
        val oldName = rel?.substringAfterLast('/').orEmpty()
        val base = if (ask.dir.isEmpty()) root else File(root, ask.dir)
        NameDialog(
            title = if (rel == null) tr("Новая папка", "New folder") else tr("Переименовать", "Rename"),
            label = if (rel == null) tr("Имя", "Name") else tr("Новое имя", "New name"),
            initial = oldName,
            selectLength = if (rel != null && File(root, rel).isFile && oldName.lastIndexOf('.') > 0) oldName.lastIndexOf('.') else oldName.length,
            confirm = if (rel == null) tr("Создать", "Create") else tr("Переименовать", "Rename"),
            hint = if (rel == null) tr("Можно с папками: item/custom", "Folders allowed: item/custom") else null,
            validate = { v ->
                if (rel != null) dev.modforge.editor.FileOps.checkRename(root, rel, v)
                else v.split('/').firstNotNullOfOrNull { part -> dev.modforge.editor.FileOps.checkName(part)?.let { e -> "«$part»: $e" } }
                    ?: if (File(base, v).exists()) tr("«$v» уже есть", "“$v” already exists") else null
            },
            onDismiss = { vm.nameAsk = null },
            onOk = { v ->
                vm.nameAsk = null
                if (rel != null) vm.treeRename(rel, v) else vm.treeNew(ask.dir, v)
            },
        )
    }

    vm.deleteAsk?.let { rels ->
        DeleteDialog(
            root = root,
            rels = rels,
            onDismiss = { vm.deleteAsk = null },
            onOk = { vm.deleteAsk = null; vm.treeDelete(rels) },
        )
    }

    vm.folderAsk?.let { ask ->
        FolderPickerDialog(
            root = root,
            ask = ask,
            hidden = HIDDEN,
            onDismiss = { vm.folderAsk = null },
            onOk = { dir -> vm.folderAsk = null; vm.treeTransfer(ask, dir) },
        )
    }

    val newFileOpen = vm.showNew || vm.newFileIn != null
    LaunchedEffect(newFileOpen) { if (newFileOpen) vm.saveAll() }
    if (newFileOpen) {
        NewFileDialog(
            root = root,
            suggestedDir = vm.newFileIn?.let { if (it.isEmpty()) "" else "$it/" }
                ?: vm.meta?.config?.packageName?.let { "src/main/java/${it.replace('.', '/')}/" } ?: "src/main/java/",
            packageName = vm.meta?.config?.packageName,
            onDismiss = { vm.showNew = false; vm.newFileIn = null },
            onCreated = { rel ->
                vm.showNew = false
                vm.newFileIn = null
                vm.managerDir = null
                vm.refresh++
                if (rel.endsWith(".java")) vm.indexVersion++
                vm.open(rel)
            },
        )
    }
}
