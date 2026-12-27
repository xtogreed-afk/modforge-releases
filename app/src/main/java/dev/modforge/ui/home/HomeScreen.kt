package dev.modforge.ui.home

import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ListItem
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.DockedSearchBar
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.LargeFlexibleTopAppBar
import dev.modforge.tr
import dev.modforge.ui.components.sharedBadge
import dev.modforge.ui.components.isWideScreen
import dev.modforge.ui.components.BadgeSource
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.School
import dev.modforge.ui.components.tourTarget
import dev.modforge.ui.components.Tour
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import dev.modforge.ui.components.appear
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.rounded.Search
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.modforge.ModForgeApp
import dev.modforge.ui.boot.MdkCacheState
import dev.modforge.ui.boot.VersionsState
import dev.modforge.ui.components.WaveIndeterminate
import dev.modforge.support.SupportStore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.IconButton
import dev.modforge.data.ProjectMeta
import dev.modforge.ui.components.ActionCard
import dev.modforge.ui.components.EmptyState
import dev.modforge.ui.components.SectionHeader
import dev.modforge.ui.theme.Spacing
import dev.modforge.ui.components.BlockLogo
import androidx.compose.runtime.LaunchedEffect

private val homeTab = androidx.compose.runtime.mutableIntStateOf(0)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onNewProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOverview: (String) -> Unit,
    refreshKey: Int,
    onSupport: () -> Unit,
    onSettings: () -> Unit,
) {
    AskNotificationsOnce()
    val repo = (LocalContext.current.applicationContext as ModForgeApp).repo
    var projects by remember { mutableStateOf<List<ProjectMeta>>(emptyList()) }
    var reload by remember { mutableStateOf(0) }
    LaunchedEffect(refreshKey, reload) { projects = repo.listProjects() }
    val transfer = rememberProjectTransfer(repo) { reload++ }

    var marked by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    val selected = marked.filter { id -> projects.any { it.config.modId == id } }
    val selecting = homeTab.intValue == 0 && selected.isNotEmpty()
    var deleting by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    fun toggle(id: String) { marked = ArrayList(if (id in marked) marked - id else marked + id) }
    BackHandler(enabled = selecting) { marked = ArrayList() }

    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var notices by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val wide = isWideScreen()
    val haptic = LocalHapticFeedback.current
    val sections = listOf(tr("Проекты", "Projects") to Icons.Rounded.Folder, tr("Шаблоны", "Templates") to Icons.Rounded.Explore)
    fun select(i: Int) {
        if (homeTab.intValue != i) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
        homeTab.intValue = i
        marked = ArrayList()
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = if (homeTab.intValue == 0) Modifier.nestedScroll(scroll.nestedScrollConnection) else Modifier,
        topBar = {
            if (selecting) TopAppBar(
                title = { Text(tr("Выбрано: ${selected.size}", "Selected: ${selected.size}")) },
                navigationIcon = {
                    IconButton(onClick = { marked = ArrayList() }) { Icon(Icons.Rounded.Close, tr("Отменить выбор", "Clear selection")) }
                },
                actions = {
                    IconButton(onClick = { marked = ArrayList(projects.map { it.config.modId }) }) {
                        Icon(Icons.Rounded.SelectAll, tr("Выбрать все", "Select all"))
                    }
                    IconButton(onClick = { transfer.export(selected) }) { Icon(Icons.Rounded.Share, tr("Экспорт в zip", "Export to zip")) }
                    IconButton(onClick = { deleting = ArrayList(selected) }) { Icon(Icons.Rounded.Delete, tr("Удалить", "Delete")) }
                },
            ) else if (homeTab.intValue == 0) LargeFlexibleTopAppBar(
                title = { Text(tr("Мои проекты", "My projects")) },
                actions = {
                    IconButton(onClick = { notices = true }) { Icon(Icons.Rounded.Notifications, tr("Уведомления", "Notifications")) }
                    IconButton(onClick = onSettings, modifier = Modifier.tourTarget("settings")) { Icon(Icons.Rounded.Settings, tr("Настройки", "Settings")) }
                    IconButton(onClick = { tools = true }, modifier = Modifier.tourTarget("tools")) { Icon(Icons.Rounded.MoreVert, tr("Инструменты", "Tools")) }
                },
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            if (!wide) NavigationBar {
                sections.forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(
                        selected = homeTab.intValue == i, onClick = { select(i) },
                        modifier = if (i == 1) Modifier.tourTarget("templates") else Modifier,
                    icon = { Icon(icon, null) }, label = { Text(name) },
                    )
                }
            }
        },
    ) { pad ->
        Row(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
        if (wide) NavigationRail {
            sections.forEachIndexed { i, (name, icon) ->
                NavigationRailItem(
                    selected = homeTab.intValue == i, onClick = { select(i) },
                    modifier = if (i == 1) Modifier.tourTarget("templates") else Modifier,
                    icon = { Icon(icon, null) }, label = { Text(name) },
                )
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when (homeTab.intValue) {
                0 -> {
                    val q = query.trim()
                    val shown = if (q.isEmpty()) projects else projects.filter { p ->
                        listOf(p.config.modName, p.config.modId, p.loaderName, p.config.mcVersion)
                            .any { it.contains(q, ignoreCase = true) }
                    }
                    val lastId = remember(projects) { LastProject.get(context) }
                    val last = projects.firstOrNull { it.config.modId == lastId } ?: projects.firstOrNull()
                    LazyColumn(
                        Modifier.widthIn(max = 840.dp).fillMaxSize().align(Alignment.TopCenter),
                        contentPadding = PaddingValues(start = Spacing.xl, top = Spacing.s, end = Spacing.xl, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (projects.size > 1) item {
                            DockedSearchBar(
                                inputField = {
                                    SearchBarDefaults.InputField(
                                        query = query, onQueryChange = { query = it }, onSearch = { searching = false },
                                        expanded = searching, onExpandedChange = { searching = it },
                                        placeholder = { Text(tr("Поиск по модам", "Search mods")) },
                                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                                        trailingIcon = {
                                            if (searching || query.isNotEmpty()) IconButton(onClick = { query = ""; searching = false }) {
                                                Icon(Icons.Rounded.Close, tr("Очистить поиск", "Clear search"))
                                            }
                                        },
                                    )
                                },
                                expanded = searching,
                                onExpandedChange = { searching = it },
                                modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.m),
                            ) {
                                Column(Modifier.verticalScroll(rememberScrollState())) {
                                    shown.forEach { p ->
                                        ListItem(
                                            headlineContent = { Text(p.config.modName) },
                                            supportingContent = { Text("${p.loaderName} ${p.config.mcVersion}") },
                                            modifier = Modifier.clickable {
                                                searching = false
                                                BadgeSource.fromContinue = false
                                                onOverview(p.config.modId)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        if (last != null && q.isEmpty()) item(key = "continue") {
                            Box(Modifier.padding(bottom = Spacing.m).appear(0)) {
                                ContinueCard(
                                    last,
                                    onOpen = { BadgeSource.fromContinue = true; onOverview(last.config.modId) },
                                    onBuild = { dev.modforge.build.OpenBuild.modId = last.config.modId },
                                )
                            }
                        }
                        item { Box(Modifier.padding(bottom = Spacing.s)) { SectionHeader(tr("Проекты", "Projects"), shown.size) } }
                        if (projects.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Construction, tr("Пока пусто", "Nothing here yet"), tr("Нажмите «+», чтобы создать или импортировать мод.", "Tap + to create or import a mod.")) }
                        } else if (shown.isEmpty()) {
                            item { EmptyState(Icons.Rounded.Search, tr("Ничего не найдено", "Nothing found"), tr("Попробуйте другое название или версию.", "Try a different name or version.")) }
                        }
                        items(shown, key = { it.config.modId }) { p ->
                            Box(Modifier.animateItem().appear(1)) {
                                val i = shown.indexOf(p)
                                val id = p.config.modId
                                ProjectCard(
                                    p, first = i == 0, last = i == shown.lastIndex,
                                    selecting = selecting, selected = id in selected,
                                    onToggle = { toggle(id) },
                                    onExport = { transfer.export(listOf(id)) },
                                    onDelete = { deleting = arrayListOf(id) },
                                ) { BadgeSource.fromContinue = false; onOverview(id) }
                            }
                        }
                    }
                    if (!selecting) HomeFab(
                        onNew = onNewProject,
                        onImport = { transfer.import() },
                        onTemplates = { showPresets(); homeTab.intValue = 1 },
                        modifier = Modifier.align(Alignment.BottomEnd),
                        buttonModifier = Modifier.tourTarget("add"),
                    )
                }
                else -> ExploreTab(
                    projects.map { it.config.modId to it.config.modName },
                    Modifier.widthIn(max = 840.dp).fillMaxSize().align(Alignment.TopCenter), onNewProject, onOpenProject,
                )
            }
        }
        }
    }

    deleting?.let { ids ->
        DeleteProjectsDialog(
            repo, ids,
            names = projects.filter { it.config.modId in ids }.map { it.config.modName },
            onDismiss = { deleting = null },
            onDone = { deleting = null; marked = ArrayList(); reload++ },
        )
    }

    if (tools) ModalBottomSheet(onDismissRequest = { tools = false }) {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 0.dp, 20.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text(tr("Инструменты", "Tools"), style = MaterialTheme.typography.headlineSmallEmphasized) }
            item {
                ActionCard(Icons.Rounded.Folder, tr("Открыть загрузки", "Open downloads"), tr("Копии лежат в папке ModForge.", "Copies are in the ModForge folder.")) {
                    tools = false
                    runCatching { context.startActivity(android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                }
            }
            item {
                ActionCard(Icons.Rounded.School, tr("Обучение", "Tutorial"), tr("Показать подсказки ещё раз.", "Show the hints again.")) {
                    tools = false
                    query = ""
                    homeTab.intValue = 0
                    Tour.start()
                }
            }
            item { SupportCard { tools = false; onSupport() } }
            item {
                ActionCard(Icons.Rounded.Star, tr("Поставить звезду", "Leave a star"), tr("Открыть проект на GitHub.", "Open the project on GitHub.")) {
                    tools = false
                    val link = android.net.Uri.parse("https://github.com/xtogreed-afk/modforge-releases")
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, link)) }
                }
            }
        }
    }

    if (notices) ModalBottomSheet(onDismissRequest = { notices = false }) {
        val jars = remember {
            java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "builds")
                .walkTopDown().filter { it.isFile && it.name.endsWith(".jar") && !it.name.endsWith("-sources.jar") }
                .sortedByDescending { it.lastModified() }.take(20).toList()
        }
        LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(24.dp, 0.dp, 24.dp, 32.dp)) {
            item { Text(tr("Уведомления", "Notifications"), style = MaterialTheme.typography.headlineSmallEmphasized) }
            if (jars.isEmpty()) item {
                Text(tr("Пока ничего. Готовые сборки появятся здесь.", "Nothing yet. Finished builds will show up here."), Modifier.padding(vertical = 24.dp))
            }
            items(jars) { jar ->
                val builds = java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "builds")
                val id = jar.relativeTo(builds).invariantSeparatorsPath.substringBefore('/')
                val exists = projects.any { it.config.modId == id }
                Column(
                    Modifier.fillMaxWidth().clickable(enabled = exists) {
                        notices = false
                        dev.modforge.build.OpenBuild.modId = id
                    }.padding(vertical = 10.dp),
                ) {
                    Text(tr("Сборка готова: ${jar.name}", "Build ready: ${jar.name}"), style = MaterialTheme.typography.bodyLargeEmphasized)
                    Text(
                        java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(jar.lastModified())),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }

}

@Composable
private fun ProjectCard(
    p: ProjectMeta,
    first: Boolean,
    last: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onToggle: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val outer = MaterialTheme.shapes.large
    val inner = CornerSize(4.dp)
    var shape: CornerBasedShape = outer
    if (!first) shape = shape.copy(topStart = inner, topEnd = inner)
    if (!last) shape = shape.copy(bottomStart = inner, bottomEnd = inner)
    Card(
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
        modifier = Modifier.fillMaxWidth().clip(shape)
            .combinedClickable(onLongClick = onToggle, onClick = if (selecting) onToggle else onClick),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ModBadge(p, size = 48.dp, modifier = if (BadgeSource.fromContinue) Modifier else Modifier.sharedBadge(p.config.modId))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(p.config.modName, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    tr("${p.loaderName} ${p.config.mcVersion} · ${p.fileCount} файлов", "${p.loaderName} ${p.config.mcVersion} · ${p.fileCount} files") +
                        if (p.source.startsWith("mdk")) " · MDK" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(p.config.modId, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
            }
            if (selecting) Checkbox(checked = selected, onCheckedChange = { onToggle() })
            else Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, tr("Действия с проектом", "Project actions")) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(tr("Экспорт в zip", "Export to zip")) },
                        leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menu = false; onExport() },
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Удалить", "Delete")) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
internal fun VersionsCard(v: VersionsState, onRefresh: () -> Unit) {
    val live = v.source == "live"
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (live) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Версии Minecraft и загрузчиков", "Minecraft and loader versions"), style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(
                        when {
                            v.refreshing -> tr("Загружаю из интернета…", "Loading from the internet…")
                            live -> tr("Из интернета, обновлено ", "From the internet, updated ") +
                                android.text.format.DateUtils.getRelativeTimeSpanString(
                                    v.updatedAt, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
                                )
                            else -> tr("Встроенный снимок (без интернета)", "Built-in snapshot (offline)")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRefresh, enabled = !v.refreshing) { Icon(Icons.Rounded.Refresh, tr("Обновить версии", "Refresh versions")) }
            }
            if (v.refreshing) {
                Spacer(Modifier.height(8.dp))
                WaveIndeterminate(Modifier.fillMaxWidth().padding(end = 12.dp))
            }
            v.message?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 12.dp))
            }
        }
    }
}

@Composable
internal fun MdkCacheCard(m: MdkCacheState, onPrefetch: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Официальные MDK для офлайна", "Official MDKs for offline use"), style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(
                        when {
                            m.running -> tr("Скачиваю ${m.label}… (${m.done}/${m.total})", "Downloading ${m.label}… (${m.done}/${m.total})")
                            m.cached == 0 -> tr("Пока ничего не сохранено: без интернета будет встроенный шаблон", "Nothing saved yet: offline, the built-in template is used")
                            else -> tr("Сохранено на устройстве: ${m.cached}", "Saved on device: ${m.cached}")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onPrefetch, enabled = !m.running) {
                    Icon(Icons.Rounded.Download, tr("Скачать MDK для офлайна", "Download MDKs for offline use"))
                }
            }
            if (m.running) {
                Spacer(Modifier.height(8.dp))
                WaveIndeterminate(Modifier.fillMaxWidth().padding(end = 12.dp))
            }
            m.message?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 12.dp))
            }
        }
    }
}

@Composable
private fun SupportCard(onClick: () -> Unit) {
    val ctx = LocalContext.current
    val until = remember { SupportStore(ctx).activeUntilSec() }
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (until != null) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.tertiaryContainer,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Favorite, null)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(tr("Поддержать проект", "Support the project"), style = MaterialTheme.typography.titleSmallEmphasized)
                Text(
                    if (until != null) tr("Подписка активна до ", "Subscription active until ") + java.text.DateFormat.getDateInstance().format(java.util.Date(until * 1000))
                    else tr("Подписка открывает историю сборок и копии", "Subscription unlocks build history and backups"),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun AskNotificationsOnce() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val prefs = dev.modforge.notify.NotifyPrefs(ctx)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !prefs.asked) {
            prefs.asked = true
            ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
