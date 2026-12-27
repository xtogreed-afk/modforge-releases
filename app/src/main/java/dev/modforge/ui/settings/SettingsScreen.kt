package dev.modforge.ui.settings

import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import dev.modforge.ui.components.MfSection
import androidx.compose.material3.AlertDialog
import dev.modforge.L10n
import dev.modforge.tr
import android.Manifest
import dev.modforge.build.GitHubBackup
import dev.modforge.notify.AppUpdate
import androidx.compose.material.icons.rounded.Star
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Info
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.core.app.NotificationManagerCompat
import dev.modforge.notify.NotifyPrefs
import dev.modforge.notify.Notifications
import dev.modforge.notify.Push
import dev.modforge.notify.VersionCheckJob
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.ModForgeApp
import dev.modforge.editor.SymbolBar
import dev.modforge.ui.support.SupportScreen
import kotlin.math.roundToInt

private enum class SettingsPage(val title: String, val sub: String, val icon: ImageVector) {
    APPEARANCE(tr("Внешний вид", "Appearance"), tr("Тема, цвета и анимации", "Theme, colors and animations"), Icons.Rounded.DarkMode),
    NOTIFICATIONS(tr("Уведомления и обновления", "Notifications and updates"), tr("Новые версии Minecraft, MDK и ModForge", "New Minecraft, MDK and ModForge versions"), Icons.Rounded.Notifications),
    EDITOR(tr("Редактор", "Editor"), tr("Шрифт, символы и подсказки кода", "Font, symbols and code suggestions"), Icons.Rounded.Code),
    FILES(tr("Файлы и хранилище", "Files and storage"), tr("Корзина, кэш, версии и MDK", "Trash, cache, versions and MDKs"), Icons.Rounded.Folder),
    GITHUB(tr("GitHub и копии", "GitHub and backups"), tr("Вход, репозитории и бэкап", "Sign-in, repositories and backup"), Icons.Rounded.AccountCircle),
    SUPPORT(tr("Поддержка", "Support"), tr("Подписка и ключ", "Subscription and key"), Icons.Rounded.Star),
    ABOUT(tr("О приложении", "About"), tr("Версия, приватность и журнал ошибок", "Version, privacy and error log"), Icons.Rounded.Info),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modId: String? = null,
    index: IndexControls? = null,
    filesRestored: () -> Unit = {},
    handleRootBack: Boolean = true,
    downloads: (@Composable () -> Unit)? = null,
) {
    val settings = (LocalContext.current.applicationContext as ModForgeApp).settings
    val wallpaperColors = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var support by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val back = { if (page != null) page = null else onBack() }
    BackHandler(enabled = handleRootBack || page != null, onBack = back)
    val mainScroll = rememberScrollState()
    val barState = rememberTopAppBarState()
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(barState)
    LaunchedEffect(page) { barState.heightOffset = 0f; barState.contentOffset = 0f }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(page?.title ?: tr("Настройки", "Settings")) },
                navigationIcon = {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
                },
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                if (!settings.animations) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    val side = if (targetState != null) 1 else -1
                    (slideInHorizontally { side * it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -side * it / 4 } + fadeOut())
                }
            },
            modifier = Modifier.fillMaxSize().padding(pad),
            label = "settings",
        ) { current ->
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(if (current == null) mainScroll else rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                if (current == null) {
                    var query by rememberSaveable { mutableStateOf("") }
                    OutlinedTextField(
                        value = query, onValueChange = { query = it }, singleLine = true, shape = CircleShape,
                        placeholder = { Text(tr("Поиск по настройкам", "Search settings")) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, tr("Очистить", "Clear")) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    val q = query.trim()
                    if (q.isNotEmpty()) {
                        val found = SettingsPage.values().filter { p ->
                            listOf(p.title, p.sub, keywords(p)).any { it.contains(q, ignoreCase = true) }
                        }
                        if (found.isEmpty()) Text(tr("Ничего не найдено", "Nothing found"), Modifier.padding(24.dp))
                        else Group(tr("Найдено", "Results"), found) { page = it }
                    } else {
                    Group(tr("Приложение", "App"), listOf(SettingsPage.APPEARANCE, SettingsPage.NOTIFICATIONS)) { page = it }
                    Group(tr("Проекты", "Projects"), listOf(SettingsPage.EDITOR, SettingsPage.FILES, SettingsPage.GITHUB)) { page = it }
                    Group("ModForge", listOf(SettingsPage.SUPPORT, SettingsPage.ABOUT)) { page = it }
                    }
                } else Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        when (current) {
                        SettingsPage.APPEARANCE -> {
                            LanguageRows(settings)
                            Text(tr("Тема", "Theme"), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized)
                            Column(Modifier.selectableGroup()) {
                                ThemeMode.values().forEach { mode ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .selectable(settings.theme == mode, role = Role.RadioButton) { settings.theme = mode }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(selected = settings.theme == mode, onClick = null)
                                        Text(mode.title)
                                    }
                                }
                            }
                            ThemePreview()
                            Text(tr("Цвета", "Colors"), Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized)
                            Column(Modifier.selectableGroup()) {
                                val sources = ColorSource.values().filter { wallpaperColors || it != ColorSource.WALLPAPER }
                                val current = settings.colorSource.takeIf { it in sources } ?: ColorSource.GREEN
                                sources.forEach { source ->
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .selectable(current == source, role = Role.RadioButton) { settings.colorSource = source }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        RadioButton(selected = current == source, onClick = null)
                                        Text(source.title)
                                    }
                                }
                            }
                            if (settings.colorSource == ColorSource.CUSTOM) ColorPicker(settings.seedColor) { settings.seedColor = it }
                            SwitchRow(tr("Анимации", "Animations"), tr("Выключите, если телефон притормаживает", "Turn off if your phone lags"), checked = settings.animations) {
                                settings.animations = it
                            }
                        }
                        SettingsPage.NOTIFICATIONS -> {
                            Subtitle(tr("Уведомления", "Notifications"))
                            NotificationRows()
                            dev.modforge.owner.OwnerTestPush()
                            Subtitle(tr("Обновления ModForge", "ModForge updates"))
                            val context = LocalContext.current
                            TextButton(onClick = { AppUpdate.check(context, report = true) }) { Text(tr("Проверить обновления", "Check for updates")) }
                        }
                        SettingsPage.EDITOR -> {
                            Subtitle(tr("Текст", "Text"))
                            FontSizeRow(settings)
                            SwitchRow(tr("Переносить длинные строки", "Wrap long lines"), tr("Без горизонтальной прокрутки", "No horizontal scrolling"), checked = settings.wrapLines) {
                                settings.wrapLines = it
                            }
                            Subtitle(tr("Символы", "Symbols"))
                            SymbolsRow(settings)
                            Subtitle(tr("Подсказки кода", "Code suggestions"))
                            SwitchRow(tr("Подсказки кода", "Code suggestions"), tr("Классы, методы и поля над клавиатурой", "Classes, methods and fields above the keyboard"), checked = settings.completion) {
                                settings.completion = it
                            }
                            IndexService(index)
                        }
                        SettingsPage.FILES -> {
                            Subtitle(tr("Файлы", "Files"))
                            SwitchRow(
                                tr("Показывать служебные файлы", "Show system files"), tr(".git, .gradle, build, .idea, .modforge.json — только для просмотра", ".git, .gradle, build, .idea, .modforge.json — view only"),
                                checked = settings.showService,
                            ) { settings.showService = it }
                            SwitchRow(tr("Подтверждать удаление", "Confirm deletion"), tr("Всегда включено", "Always on"), checked = true, enabled = false) {}
                            Subtitle(tr("Хранилище", "Storage"))
                            TrashService(modId, filesRestored)
                            CacheService(busy = index?.status != null)
                            if (downloads != null) {
                                Subtitle(tr("Версии и MDK", "Versions and MDKs"))
                                Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { downloads() }
                            }
                        }
                        SettingsPage.GITHUB -> {
                            Subtitle(tr("Аккаунт и репозитории", "Account and repositories"))
                            GitHubService(modId)
                            Subtitle(tr("Бэкап", "Backup"))
                            val context = LocalContext.current
                            var auto by remember { mutableStateOf(GitHubBackup.enabled(context)) }
                            SwitchRow(tr("Автобэкап на GitHub", "Auto backup to GitHub"), tr("Каждые 20 минут, нужен вход в GitHub", "Every 20 minutes, requires GitHub sign-in"), checked = auto) {
                                auto = it
                                GitHubBackup.setEnabled(context, it)
                            }
                            val last = GitHubBackup.lastTime(context)
                            Text(
                                if (last == 0L) tr("Копий на GitHub ещё не было", "No GitHub backups yet")
                                else tr("Последняя копия: ", "Last backup: ") + java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(last)),
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = {
                                val app = context.applicationContext
                                kotlin.concurrent.thread { GitHubBackup.run(app, manual = true) }
                            }) { Text(tr("Сделать бэкап сейчас", "Back up now")) }
                            BackupService()
                        }
                        SettingsPage.SUPPORT -> { if (!support) SupportService { support = true } }
                        SettingsPage.ABOUT -> {
                            AboutService()
                            Subtitle(tr("Приватность и данные", "Privacy and data"))
                            Text(
                                tr("Проекты хранятся на телефоне. Копии уходят в «Загрузки/ModForge» и, если вы вошли в GitHub, ", "Projects are stored on your phone. Copies go to “Download/ModForge” and, if you're signed in to GitHub, ") +
                                    tr("в ваш приватный репозиторий modforge-backup. Сборка на GitHub тоже отправляет туда проект. ", "to your private modforge-backup repository. Building on GitHub also sends the project there. ") +
                                    tr("Уведомления приходят через Firebase, обновления проверяются на GitHub.", "Notifications are delivered via Firebase; updates are checked on GitHub."),
                                Modifier.padding(16.dp),
                            )
                        }
                        }
                    }
                }
            }
        }
    }

    if (support) SupportScreen(onBack = { support = false })
}

@Composable
private fun NotificationRows() {
    val ctx = LocalContext.current
    val repo = (ctx.applicationContext as ModForgeApp).repo
    val prefs = remember { NotifyPrefs(ctx) }
    val loaders = repo.matrix.loaders
    var watched by remember { mutableStateOf(loaders.filter { prefs.watches(it.id) }.map { it.id }.toSet()) }
    var mdk by remember { mutableStateOf(prefs.mdk) }
    var allowed by remember { mutableStateOf(NotificationManagerCompat.from(ctx).areNotificationsEnabled()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    fun askIfNeeded() {
        if (!allowed && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    if (!allowed) {
        Text(
            tr("Уведомления для ModForge выключены в системе — включите их, иначе ничего не придёт.", "ModForge notifications are turned off in system settings. Turn them on or nothing will arrive."),
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        if (Build.VERSION.SDK_INT >= 33) TextButton(onClick = { askIfNeeded() }) { Text(tr("Разрешить", "Allow")) }
    }
    loaders.forEach { l ->
        SwitchRow(
            tr("Новые версии: ${l.name}", "New versions: ${l.name}"), tr("Пуш, когда выйдет новая Minecraft для ${l.name}", "Push when a new Minecraft is out for ${l.name}"),
            checked = l.id in watched,
        ) { on ->
            prefs.setWatch(l.id, on)
            watched = if (on) watched + l.id else watched - l.id
            VersionCheckJob.sync(ctx, loaders.map { it.id })
            Push.sync(ctx, loaders.map { it.id })
            if (on) askIfNeeded()
        }
    }
    TextButton(onClick = { askIfNeeded(); Notifications.sample(ctx) }, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(tr("Показать пример уведомления", "Show a sample notification"))
    }
    var test by remember { mutableStateOf(prefs.testPush) }
    SwitchRow(tr("Пробные пуши", "Test pushes"), tr("Только для проверки сервера уведомлений", "Only for testing the notification server"), checked = test) {
        test = it
        prefs.testPush = it
        Push.sync(ctx, loaders.map { l -> l.id })
        if (it) askIfNeeded()
    }
    SwitchRow(tr("Загрузка MDK", "MDK download"), tr("Ход и результат скачивания", "Download progress and result"), checked = mdk) {
        mdk = it
        prefs.mdk = it
        if (it) askIfNeeded()
    }
}

@Composable
private fun FontSizeRow(settings: AppSettings) {
    val size = settings.fontSize
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(tr("Размер шрифта: $size", "Font size: $size"))
        Slider(
            value = size.toFloat(),
            onValueChange = { settings.fontSize = it.roundToInt() },
            valueRange = AppSettings.FONT_SIZES.first.toFloat()..AppSettings.FONT_SIZES.last.toFloat(),
            steps = AppSettings.FONT_SIZES.last - AppSettings.FONT_SIZES.first - 1,
        )
        Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = MaterialTheme.shapes.small) {
            Text(
                "public class ExampleMod {\n    int damage = 7;\n}",
                Modifier.fillMaxWidth().padding(12.dp),
                fontFamily = FontFamily.Monospace, fontSize = size.sp, lineHeight = (size * 10 / 7).sp,
            )
        }
    }
}

@Composable
private fun SymbolsRow(settings: AppSettings) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = settings.symbols,
            onValueChange = { settings.symbols = it },
            label = { Text(tr("Кнопки над клавиатурой", "Keys above the keyboard")) },
            supportingText = { Text(tr("Через пробел; ⇥ или tab — отступ. Пустое поле убирает панель", "Space-separated; ⇥ or tab inserts an indent. Leave empty to hide the bar")) },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            onClick = { settings.symbols = SymbolBar.DEFAULT },
            enabled = settings.symbols != SymbolBar.DEFAULT,
        ) { Text(tr("Вернуть стандартные", "Restore defaults")) }
    }
}

@Composable
private fun Group(title: String, pages: List<SettingsPage>, onOpen: (SettingsPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    MfSection(
        items = pages, onClick = onOpen, headline = { it.title }, title = title, supporting = { it.sub },
        leading = { page ->
            Surface(shape = CircleShape, color = colors.primaryContainer) {
                Icon(page.icon, null, Modifier.padding(10.dp).size(24.dp), tint = colors.onPrimaryContainer)
            }
        },
        trailing = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
    )
}

private fun keywords(page: SettingsPage): String = when (page) {
    SettingsPage.APPEARANCE -> tr("язык тема тёмная светлая цвет обои анимации", "language theme dark light color wallpaper animations")
    SettingsPage.NOTIFICATIONS -> tr("пуш обновления проверить", "push updates check")
    SettingsPage.EDITOR -> tr("шрифт размер перенос строк символы подсказки индекс", "font size wrap symbols suggestions index")
    SettingsPage.FILES -> tr("служебные удаление корзина кэш хранилище версии mdk", "system deletion trash cache storage versions mdk")
    SettingsPage.GITHUB -> tr("токен репозиторий бэкап копия вход", "token repository backup sign in")
    SettingsPage.SUPPORT -> tr("подписка ключ донат", "subscription key donate")
    SettingsPage.ABOUT -> tr("версия приватность данные журнал ошибок", "version privacy data error log")
}

@Composable
private fun ThemePreview() {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Пример", "Preview"), style = MaterialTheme.typography.titleMediumEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(colors.primary, colors.secondary, colors.tertiary, colors.primaryContainer, colors.error).forEach {
                    Surface(shape = CircleShape, color = it, modifier = Modifier.size(32.dp)) {}
                }
            }
            Surface(shape = CircleShape, color = colors.primary, contentColor = colors.onPrimary) {
                Text(tr("Собрать", "Build"), Modifier.padding(horizontal = 24.dp, vertical = 10.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Subtitle(text: String) {
    Text(
        text, Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked, onCheckedChange = null, enabled = enabled,
            thumbContent = { Icon(if (checked) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(SwitchDefaults.IconSize)) },
        )
    }
}

@Composable
private fun LanguageRows(settings: AppSettings) {
    val context = LocalContext.current
    var askRestart by rememberSaveable { mutableStateOf(false) }
    val device = android.content.res.Resources.getSystem().configuration.locales[0].language
    Text("Язык / Language", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmallEmphasized)
    Column(Modifier.selectableGroup()) {
        AppLanguage.values().forEach { language ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(settings.language == language, role = Role.RadioButton) {
                        settings.language = language
                        askRestart = L10n.resolve(language.name, device) != L10n.en
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = settings.language == language, onClick = null)
                Text(language.title)
            }
        }
    }
    if (askRestart) {
        val english = L10n.resolve(settings.language.name, device)
        AlertDialog(
            onDismissRequest = { askRestart = false },
            title = { Text(if (english) "Restart ModForge?" else "Перезапустить ModForge?") },
            text = { Text(if (english) "The language changes after a restart." else "Язык сменится после перезапуска.") },
            confirmButton = { TextButton(onClick = { restartApp(context) }) { Text(if (english) "Restart" else "Перезапустить") } },
            dismissButton = { TextButton(onClick = { askRestart = false }) { Text(if (english) "Later" else "Позже") } },
        )
    }
}

internal fun restartApp(context: android.content.Context) {
    val component = context.packageManager.getLaunchIntentForPackage(context.packageName)?.component ?: return
    context.startActivity(android.content.Intent.makeRestartActivityTask(component))
    Runtime.getRuntime().exit(0)
}
