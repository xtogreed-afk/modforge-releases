package dev.modforge.ui.project

import dev.modforge.ui.components.appear
import dev.modforge.ui.components.pressScale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.modforge.build.BuildController
import dev.modforge.build.AuthExpiredException
import dev.modforge.build.BuildException
import dev.modforge.build.BuildListener
import dev.modforge.build.BuildPhase
import dev.modforge.build.BuildSettings
import dev.modforge.build.LatestJar
import dev.modforge.build.LogLine
import dev.modforge.build.RemoteBuilder
import dev.modforge.build.RemoteConfig
import dev.modforge.build.StepState
import dev.modforge.build.SyncDiff
import dev.modforge.build.SyncSnapshot
import dev.modforge.build.formatSize
import dev.modforge.ui.login.GitHubLoginPanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class BarTab(val title: String, val icon: ImageVector) {
    Search("Поиск", Icons.Rounded.Search),
    Create("Создать", Icons.Rounded.Add),
    Source("Сборка", Icons.Rounded.CloudUpload),
    More("Ещё", Icons.Rounded.MoreHoriz),
}

class BarState(
    val hasMeta: Boolean, val hasDoc: Boolean, val isJava: Boolean, val hasActive: Boolean,
    val modId: String, val settings: BuildSettings,
    val projectDir: File, val snapshotFile: File, val outDir: File, val safetyDir: File,
) {

    fun repoText(): String =
        settings.repoFor(modId).ifBlank { if (settings.login.isNotBlank()) "${settings.login}/modforge-$modId" else "" }

    fun remoteConfig(): RemoteConfig? {
        val parsed = RemoteConfig.parseRepo(repoText())
        if (settings.token.isBlank() || parsed == null) return null
        return RemoteConfig(
            parsed.first, parsed.second, settings.branch, settings.token,
            createIfMissing = settings.login.isNotBlank() && parsed.first.equals(settings.login, ignoreCase = true),
        )
    }
}

class BarActions(
    val findInFile: () -> Unit, val projectSearch: () -> Unit, val files: () -> Unit,
    val recipe: () -> Unit, val loot: () -> Unit, val model: () -> Unit, val importAsset: () -> Unit,
    val texture: () -> Unit, val registry: () -> Unit, val preset: () -> Unit, val mob: () -> Unit, val mixin: () -> Unit,
    val tag: () -> Unit, val adv: () -> Unit,
    val build: () -> Unit,
    val newFile: () -> Unit, val meta: () -> Unit, val lang: () -> Unit, val fixImports: () -> Unit,
    val snippets: () -> Unit, val index: () -> Unit, val closeFile: () -> Unit,

    val projectRestored: () -> Unit,
    val settings: () -> Unit,
)

@Composable
fun IdeBottomBar(buildRunning: Boolean, onTab: (BarTab) -> Unit) {
    NavigationBar {
        BarTab.values().forEach { t ->
            NavigationBarItem(
                modifier = Modifier.appear(t.ordinal).pressScale(),
                selected = false,
                onClick = { onTab(t) },
                icon = {
                    BadgedBox(badge = { if (buildRunning && t == BarTab.Source) Badge() }) {
                        Icon(t.icon, t.title)
                    }
                },
                label = { Text(t.title) },
            )
        }
    }
}

@Composable
private fun PushOnlyBlock(st: BarState, enabled: Boolean, onPushed: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("") }

    fun send() {
        if (busy) return
        busy = true
        message = null
        stage = "Подключаюсь к GitHub"
        scope.launch {
            val s = st.settings
            message = try {
                val parsed = RemoteConfig.parseRepo(st.repoText())
                if (s.token.isBlank() || parsed == null) throw BuildException("Нужен вход в GitHub и репозиторий")
                val cfg = RemoteConfig(
                    parsed.first, parsed.second, s.branch, s.token,
                    createIfMissing = s.login.isNotBlank() && parsed.first.equals(s.login, ignoreCase = true),
                )
                val listener = object : BuildListener {
                    override fun log(line: LogLine) { stage = line.text }
                    override fun logAll(lines: List<LogLine>) {}
                    override fun steps(steps: List<StepState>) {}
                }
                val p = RemoteBuilder.pushOnly(st.projectDir, st.modId, cfg, listener, onPushed = { SyncSnapshot.save(st.snapshotFile, it) })
                onPushed()
                when {
                    !p.committed -> "Репозиторий уже совпадает с проектом, отправлять нечего"
                    p.changed >= 0 -> "Отправлено: коммит ${p.sha.take(7)} в ${cfg.branch}, изменений: ${p.changed}. Сборка не запускалась"
                    else -> "Отправлено: коммит ${p.sha.take(7)} в ${cfg.branch}. Сборка не запускалась"
                }
            } catch (e: AuthExpiredException) {
                s.signOut()
                "Сессия GitHub истекла, войди заново"
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                e.message ?: "Не вышло отправить"
            }
            busy = false
        }
    }

    val sub = if (busy) stage else message ?: "Коммит с меткой [skip ci]: репозиторий обновится, сборка не запустится"
    SheetRow(Icons.Rounded.Upload, "Отправить без сборки", sub, enabled = enabled && !busy, onClick = ::send)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
}

@Composable
private fun LatestJarBlock(st: BarState, enabled: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var forSaveAs by remember { mutableStateOf<File?>(null) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/java-archive")) { uri ->
        val f = forSaveAs
        if (uri != null && f != null) {
            message = try {
                ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                "Сохранено: ${JarExport.cleanName(f)}"
            } catch (e: java.io.IOException) {
                "Не сохранилось: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }
    val local = remember(busy, message) { LatestJar.local(st.outDir) }

    fun grab() {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            var note = ""
            var jar: File? = null
            var fromGitHub = false
            val s = st.settings
            val parsed = RemoteConfig.parseRepo(st.repoText())
            if (s.token.isNotBlank() && parsed != null) {
                try {
                    val r = LatestJar.fetch(RemoteConfig(parsed.first, parsed.second, s.branch, s.token), st.modId, st.outDir)
                    jar = r.jar
                    fromGitHub = !r.fromCache
                } catch (e: AuthExpiredException) {
                    s.signOut()
                    note = "Сессия GitHub истекла, войди заново"
                } catch (e: BuildException) {
                    note = e.message ?: "Не вышло связаться с GitHub"
                }
            } else {
                note = "Нет входа в GitHub или не указан репозиторий"
            }
            if (jar == null) jar = LatestJar.local(st.outDir)?.also { note = "$note. Взял последний скачанный" }
            val j = jar
            if (j == null) {
                message = "$note. Готовых jar на телефоне нет"
            } else {
                message = try {
                    val shown = withContext(Dispatchers.IO) { JarExport.toDownloads(ctx, j) }
                    val how = if (fromGitHub) "скачан с GitHub" else "уже был на телефоне"
                    if (shown == null) {
                        forSaveAs = j
                        saveAs.launch(JarExport.cleanName(j))
                        "Выбери, куда сохранить ${JarExport.cleanName(j)}"
                    } else {
                        (if (note.isBlank()) "" else "$note. ") + "Готово: $shown ($how)"
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    "Не сохранилось: ${e.message ?: e.javaClass.simpleName}"
                }
            }
            busy = false
        }
    }

    val sub = message ?: local?.let {
        val ago = android.text.format.DateUtils.getRelativeTimeSpanString(
            it.lastModified(), System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
        )
        "На телефоне: ${JarExport.cleanName(it)} · ${formatSize(it.length())} · $ago"
    } ?: "Скачается из последней успешной сборки на GitHub"
    SheetRow(Icons.Rounded.Download, "Забрать последний jar в Загрузки", sub, enabled = enabled && !busy, onClick = ::grab)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
}

@Composable
private fun GitHubBlock(st: BarState, locked: Boolean) {
    val settings = st.settings
    var login by remember { mutableStateOf(settings.login) }
    var repoText by remember { mutableStateOf(st.repoText()) }
    var branch by remember { mutableStateOf(settings.branch) }
    val repoBad = repoText.isNotBlank() && RemoteConfig.parseRepo(repoText) == null
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (login.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("GitHub: $login", style = MaterialTheme.typography.bodyMedium)
                TextButton(enabled = !locked, onClick = { settings.signOut(); login = "" }) { Text("Выйти") }
            }
        } else {
            GitHubLoginPanel(settings) {
                login = settings.login
                if (repoText.isBlank()) repoText = "$login/modforge-${st.modId}"
            }
        }
        OutlinedTextField(
            value = repoText,
            onValueChange = {
                repoText = it
                if (it.isBlank() || RemoteConfig.parseRepo(it) != null) settings.setRepoFor(st.modId, it)
            },
            enabled = !locked, singleLine = true, isError = repoBad,
            label = { Text("Репозиторий (владелец/имя)") },
            supportingText = { if (repoBad) Text("Нужно «владелец/имя» или ссылка на репозиторий") },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = branch,
            onValueChange = { branch = it; if (it.isNotBlank()) settings.branch = it },
            enabled = !locked, singleLine = true,
            label = { Text("Ветка") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (locked) Text("Пока идёт сборка, настройки закрыты", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun SheetRow(
    icon: ImageVector, title: String, sub: String? = null,
    enabled: Boolean = true, onClick: (() -> Unit)? = null,
) {
    val a = if (enabled) 1f else 0.38f
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = a))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = a))
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = a))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdeBottomSheet(tab: BarTab, st: BarState, a: BarActions, onDismiss: () -> Unit) {
    val go: (() -> Unit) -> (() -> Unit) = { f -> { onDismiss(); f() } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().imePadding().padding(bottom = 12.dp)) {
            Text(tab.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            when (tab) {
                BarTab.Search -> {
                    SheetRow(Icons.Rounded.FindInPage, "Найти в файле", enabled = st.hasDoc, onClick = go(a.findInFile))
                    SheetRow(Icons.Rounded.Search, "Поиск по проекту", onClick = go(a.projectSearch))
                    SheetRow(Icons.Rounded.FolderOpen, "Файлы проекта", onClick = go(a.files))
                }
                BarTab.Create -> {
                    val on = st.hasMeta
                    SheetRow(Icons.Rounded.Description, "Рецепт", enabled = on, onClick = go(a.recipe))
                    SheetRow(Icons.Rounded.Inventory2, "Лут-таблица блока", enabled = on, onClick = go(a.loot))
                    SheetRow(Icons.Rounded.ViewInAr, "Модель блока или предмета", enabled = on, onClick = go(a.model))
                    SheetRow(Icons.Rounded.FolderOpen, "Импорт модели или текстуры", enabled = on, onClick = go(a.importAsset))
                    SheetRow(Icons.Rounded.Brush, "Редактор текстур", enabled = on, onClick = go(a.texture))
                    SheetRow(Icons.Rounded.Add, "Регистрация блока или предмета", enabled = on, onClick = go(a.registry))
                    SheetRow(Icons.Rounded.Star, "Готовые заготовки", enabled = on, onClick = go(a.preset))
                    SheetRow(Icons.Rounded.Star, "Конструктор мобов", enabled = on, onClick = go(a.mob))
                    SheetRow(Icons.Rounded.Extension, "Шаблоны Mixin", enabled = on, onClick = go(a.mixin))
                    SheetRow(Icons.Rounded.Tag, "Теги", enabled = on, onClick = go(a.tag))
                    SheetRow(Icons.Rounded.EmojiEvents, "Достижения", enabled = on, onClick = go(a.adv))
                }
                BarTab.Source -> {
                    val ui = BuildController.ui
                    val phase = if (BuildController.modId == st.modId) ui.phase else BuildPhase.Form
                    val (head, sub) = when (phase) {
                        BuildPhase.Running -> "Идёт сборка" to ui.currentStep.ifBlank { "Подготовка" }
                        BuildPhase.Success -> "Последняя сборка готова" to "Jar можно забрать в окне сборки"
                        BuildPhase.Failed -> "Последняя сборка упала" to "Журнал и ошибки в окне сборки"
                        BuildPhase.Cancelled -> "Сборку остановили" to "Можно запустить заново"
                        BuildPhase.Form -> "Сборок пока не было" to "Проект уйдёт в твой репозиторий на GitHub"
                    }
                    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                        Text(head, style = MaterialTheme.typography.titleMedium)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (phase == BuildPhase.Running) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { ui.progress }, modifier = Modifier.fillMaxWidth())
                        }
                    }
                    var syncTick by remember { mutableStateOf(0) }
                    val diff by produceState<SyncDiff?>(null, st.projectDir, phase, syncTick) {
                        value = withContext(Dispatchers.IO) { SyncSnapshot.diff(st.projectDir, st.snapshotFile) }
                    }
                    val d = diff
                    val (dTitle, dSub) = when {
                        d == null -> "Считаю изменения…" to null
                        !d.everSent -> "Проект ещё не отправлялся" to "Файлов: ${d.total}"
                        d.changed == 0 -> "Всё отправлено" to "С прошлой отправки изменений нет"
                        else -> "Изменений с прошлой отправки: ${d.changed}" to listOfNotNull(
                            d.modified.takeIf { it > 0 }?.let { "изменено $it" },
                            d.added.takeIf { it > 0 }?.let { "новых $it" },
                            d.removed.takeIf { it > 0 }?.let { "удалено $it" },
                        ).joinToString(", ")
                    }
                    SheetRow(Icons.Rounded.Edit, dTitle, dSub)
                    SheetRow(
                        Icons.Rounded.CloudUpload,
                        if (phase == BuildPhase.Running) "Открыть окно сборки" else "Собрать на GitHub",
                        enabled = st.hasMeta, onClick = go(a.build),
                    )
                    PushOnlyBlock(st, enabled = phase != BuildPhase.Running, onPushed = { syncTick++ })
                    LatestJarBlock(st, enabled = phase != BuildPhase.Running)
                    HistoryBlock(st, enabled = phase != BuildPhase.Running, onRestored = { a.projectRestored(); syncTick++ })
                    GitHubBlock(st, locked = phase == BuildPhase.Running)
                }
                BarTab.More -> {
                    SheetRow(Icons.Rounded.Add, "Новый файл", onClick = go(a.newFile))
                    SheetRow(Icons.Rounded.Tune, "Метаданные мода", enabled = st.hasMeta, onClick = go(a.meta))
                    SheetRow(Icons.Rounded.Language, "Название в игре (lang)", enabled = st.hasMeta, onClick = go(a.lang))
                    SheetRow(Icons.Rounded.Code, "Добавить недостающие import", enabled = st.hasDoc && st.isJava, onClick = go(a.fixImports))
                    SheetRow(Icons.Rounded.Description, "Сниппеты", enabled = st.hasMeta && st.hasDoc && st.isJava, onClick = go(a.snippets))
                    SheetRow(Icons.Rounded.Storage, "Индекс Minecraft", onClick = go(a.index))
                    SheetRow(Icons.Rounded.Settings, "Настройки", onClick = go(a.settings))
                    SheetRow(Icons.Rounded.Close, "Закрыть файл", enabled = st.hasActive, onClick = go(a.closeFile))
                }
            }
        }
    }
}
