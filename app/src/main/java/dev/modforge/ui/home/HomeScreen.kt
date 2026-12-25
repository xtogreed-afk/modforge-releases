package dev.modforge.ui.home

import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.foundation.clickable
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import dev.modforge.ui.components.appear
import dev.modforge.ui.components.pressScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.ui.text.font.FontWeight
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
import dev.modforge.ui.components.Badges
import dev.modforge.ui.components.BlockLogo
import dev.modforge.ui.components.ShapeBadge
import androidx.compose.runtime.LaunchedEffect

private val homeTab = androidx.compose.runtime.mutableIntStateOf(0)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    onNewProject: () -> Unit,
    onOpenProject: (String) -> Unit,
    refreshKey: Int,
    versions: VersionsState,
    onRefreshVersions: () -> Unit,
    mdk: MdkCacheState,
    onPrefetchMdk: () -> Unit,
    onSupport: () -> Unit,
    onSettings: () -> Unit,
) {
    AskNotificationsOnce()
    val repo = (LocalContext.current.applicationContext as ModForgeApp).repo
    var projects by remember { mutableStateOf<List<ProjectMeta>>(emptyList()) }
    LaunchedEffect(refreshKey) { projects = repo.listProjects() }

    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var notices by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(
                    "Проекты" to Icons.Rounded.Folder, "Обзор" to Icons.Rounded.Explore,
                ).forEachIndexed { i, (name, icon) ->
                    NavigationBarItem(
                        selected = homeTab.intValue == i, onClick = { homeTab.intValue = i },
                        icon = { Icon(icon, null) }, label = { Text(name) },
                    )
                }
            }
        },
    ) { pad ->
        when (homeTab.intValue) {
        0 -> LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Мои проекты", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
                    FilledTonalIconButton(onClick = { tools = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Apps, "Инструменты")
                    }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalIconButton(onClick = { notices = true }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Notifications, "Уведомления")
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = onNewProject, modifier = Modifier.weight(1f).height(72.dp).pressScale(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(36.dp, 12.dp, 36.dp, 12.dp),
                    ) {
                        Icon(Icons.Rounded.Add, null)
                        Spacer(Modifier.width(12.dp))
                        Text("Новый проект", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.width(12.dp))
                    Box {
                        FilledTonalIconButton(
                            onClick = { menu = true }, modifier = Modifier.size(72.dp),
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp, 36.dp, 12.dp, 36.dp),
                        ) { Icon(Icons.Rounded.MoreVert, "Ещё") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Настройки") }, onClick = { menu = false; onSettings() })
                            DropdownMenuItem(text = { Text("Обновить версии") }, onClick = { menu = false; onRefreshVersions() })
                        }
                    }
                }
            }
            item { HomeLink(Icons.Rounded.Construction, "Версии и MDK", "Версии игры и загрузчиков, офлайн-шаблоны.") { tools = true } }
            item {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.primaryContainer) {
                    Text(
                        "Проекты  ${projects.size}", Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        color = colors.onPrimaryContainer, fontWeight = FontWeight.Bold,
                    )
                }
            }
            if (projects.isEmpty()) {
                item { Text("Пока пусто. Нажмите «Новый проект».", color = colors.onSurfaceVariant) }
            }
            items(projects, key = { it.config.modId }) { p ->
                Box(Modifier.animateItem().appear(1).pressScale()) { ProjectCard(p) { onOpenProject(p.config.modId) } }
            }
        }
        else -> ExploreTab(projects.map { it.config.modId to it.config.modName }, Modifier.fillMaxSize().padding(pad), onNewProject, onOpenProject)
        }
    }

    if (tools) ModalBottomSheet(onDismissRequest = { tools = false }) {
        LazyColumn(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp, 0.dp, 20.dp, 32.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { Text("Аккаунт и инструменты", style = MaterialTheme.typography.headlineSmall) }
            item {
                HomeLink(Icons.Rounded.Settings, "Настройки", "Тема, редактор, сервисы и хранилище.") { tools = false; onSettings() }
            }
            item {
                HomeLink(Icons.Rounded.Save, "Сделать бэкап", "Сохранить изменения прямо сейчас.") {
                    tools = false
                    android.widget.Toast.makeText(context, "Сохраняю изменения…", android.widget.Toast.LENGTH_SHORT).show()
                    val app = context.applicationContext
                    kotlin.concurrent.thread { dev.modforge.build.GitHubBackup.run(app, manual = true) }
                }
            }
            item {
                HomeLink(Icons.Rounded.Folder, "Открыть загрузки", "Копии лежат в папке ModForge.") {
                    tools = false
                    runCatching { context.startActivity(android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)) }
                }
            }
            item { VersionsCard(versions, onRefreshVersions) }
            item { MdkCacheCard(mdk, onPrefetchMdk) }
            item { SupportCard { tools = false; onSupport() } }
            item {
                HomeLink(Icons.Rounded.Star, "Поставить звезду", "Открыть проект на GitHub.") {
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
            item { Text("Уведомления", style = MaterialTheme.typography.headlineSmall) }
            if (jars.isEmpty()) item {
                Text("Пока ничего. Готовые сборки появятся здесь.", Modifier.padding(vertical = 24.dp))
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
                    Text("Сборка готова: ${jar.name}", fontWeight = FontWeight.Bold)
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
internal fun HomeLink(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow,
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = MaterialTheme.shapes.large, color = colors.primary) {
                Icon(icon, null, Modifier.padding(12.dp).size(24.dp), tint = colors.onPrimary)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun ProjectCard(p: ProjectMeta, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(
                Icons.Rounded.Construction, MaterialTheme.colorScheme.tertiaryContainer,
                MaterialTheme.colorScheme.onTertiaryContainer, shape = Badges.clover(), size = 48.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(p.config.modName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "${p.loaderName} ${p.config.mcVersion} · ${p.fileCount} файлов" +
                        if (p.source.startsWith("mdk")) " · MDK" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(p.config.modId, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun VersionsCard(v: VersionsState, onRefresh: () -> Unit) {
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
                    Text("Версии Minecraft и загрузчиков", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            v.refreshing -> "Загружаю из интернета…"
                            live -> "Из интернета, обновлено " +
                                android.text.format.DateUtils.getRelativeTimeSpanString(
                                    v.updatedAt, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
                                )
                            else -> "Встроенный снимок (без интернета)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRefresh, enabled = !v.refreshing) { Icon(Icons.Rounded.Refresh, "Обновить версии") }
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
private fun MdkCacheCard(m: MdkCacheState, onPrefetch: () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Официальные MDK для офлайна", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        when {
                            m.running -> "Скачиваю ${m.label}… (${m.done}/${m.total})"
                            m.cached == 0 -> "Пока ничего не сохранено: без интернета будет встроенный шаблон"
                            else -> "Сохранено на устройстве: ${m.cached}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onPrefetch, enabled = !m.running) {
                    Icon(Icons.Rounded.Download, "Скачать MDK для офлайна")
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
                Text("Поддержать проект", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    if (until != null) "Подписка активна до " + java.text.DateFormat.getDateInstance().format(java.util.Date(until * 1000))
                    else "Подписка открывает историю сборок и копии",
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
