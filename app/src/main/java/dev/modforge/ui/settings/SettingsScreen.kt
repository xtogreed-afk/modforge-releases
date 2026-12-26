package dev.modforge.ui.settings

import android.Manifest
import dev.modforge.build.GitHubBackup
import dev.modforge.notify.AppUpdate
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Lock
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.rounded.Layers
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.ModForgeApp
import dev.modforge.editor.SymbolBar
import dev.modforge.ui.support.SupportScreen
import kotlin.math.roundToInt

private enum class SettingsPage(val title: String, val sub: String, val icon: ImageVector) {
    APPEARANCE("Внешний вид", "Тема, цвета и анимации", Icons.Rounded.DarkMode),
    EDITOR("Редактор", "Шрифт и перенос строк", Icons.Rounded.Code),
    SYMBOLS("Символы", "Кнопки над клавиатурой", Icons.Rounded.Keyboard),
    FILES("Файлы", "Служебные файлы и удаление", Icons.Rounded.Folder),
    COMPLETION("Подсказки кода", "Автодополнение и индекс", Icons.Rounded.AutoAwesome),
    GITHUB("Контроль версий", "Вход в GitHub и ветка", Icons.Rounded.AccountCircle),
    BACKUP("Бэкап", "Копии на GitHub и в загрузках", Icons.Rounded.Save),
    NOTIFICATIONS("Уведомления", "Новые версии и MDK", Icons.Rounded.Notifications),
    UPDATES("Обновления", "Новые версии ModForge", Icons.Rounded.SystemUpdate),
    SUPPORT("Поддержка", "Подписка и ключ", Icons.Rounded.Star),
    STORAGE("Хранилище", "Корзина и кэш", Icons.Rounded.Layers),
    PRIVACY("Приватность и данные", "Что и куда отправляется", Icons.Rounded.Lock),
    ABOUT("О приложении", "Версия и журнал ошибок", Icons.Rounded.Info),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    modId: String? = null,
    index: IndexControls? = null,
    filesRestored: () -> Unit = {},

    handleRootBack: Boolean = true,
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
            LargeTopAppBar(
                title = { Text(page?.title ?: "Настройки", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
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
                    Group("Внешний вид и редактор", listOf(SettingsPage.APPEARANCE, SettingsPage.EDITOR, SettingsPage.SYMBOLS, SettingsPage.FILES)) { page = it }
                    Group("Код и GitHub", listOf(SettingsPage.COMPLETION, SettingsPage.GITHUB, SettingsPage.BACKUP)) { page = it }
                    Group("Система", listOf(SettingsPage.NOTIFICATIONS, SettingsPage.UPDATES, SettingsPage.SUPPORT, SettingsPage.STORAGE, SettingsPage.PRIVACY, SettingsPage.ABOUT)) { page = it }
                } else Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        when (current) {
                        SettingsPage.APPEARANCE -> {
                            Text("Тема", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmall)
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
                            Text("Цвета", Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.titleSmall)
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
                            SwitchRow("Анимации", "Выключите, если телефон притормаживает", checked = settings.animations) {
                                settings.animations = it
                            }
                        }
                        SettingsPage.NOTIFICATIONS -> {
                            NotificationRows()
                            dev.modforge.owner.OwnerTestPush()
                        }
                        SettingsPage.EDITOR -> {
                            FontSizeRow(settings)
                            SwitchRow("Переносить длинные строки", "Без горизонтальной прокрутки", checked = settings.wrapLines) {
                                settings.wrapLines = it
                            }
                        }
                        SettingsPage.FILES -> {
                            SwitchRow(
                                "Показывать служебные файлы", ".git, .gradle, build, .idea, .modforge.json — только для просмотра",
                                checked = settings.showService,
                            ) { settings.showService = it }
                            SwitchRow("Подтверждать удаление", "Всегда включено", checked = true, enabled = false) {}
                        }
                        SettingsPage.SYMBOLS -> SymbolsRow(settings)
                        SettingsPage.COMPLETION -> {
                            SwitchRow("Подсказки кода", "Классы, методы и поля над клавиатурой", checked = settings.completion) {
                                settings.completion = it
                            }
                            IndexService(index)
                        }
                        SettingsPage.GITHUB -> GitHubService(modId)
                        SettingsPage.BACKUP -> {
                            val context = LocalContext.current
                            var auto by remember { mutableStateOf(GitHubBackup.enabled(context)) }
                            SwitchRow("Автобэкап на GitHub", "Каждые 20 минут, нужен вход в GitHub", checked = auto) {
                                auto = it
                                GitHubBackup.setEnabled(context, it)
                            }
                            val last = GitHubBackup.lastTime(context)
                            Text(
                                if (last == 0L) "Копий на GitHub ещё не было"
                                else "Последняя копия: " + java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(last)),
                                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            TextButton(onClick = {
                                val app = context.applicationContext
                                kotlin.concurrent.thread { GitHubBackup.run(app, manual = true) }
                            }) { Text("Сделать бэкап сейчас") }
                            BackupService()
                        }
                        SettingsPage.UPDATES -> {
                            val context = LocalContext.current
                            TextButton(onClick = { AppUpdate.check(context, report = true) }) { Text("Проверить обновления") }
                        }

                        SettingsPage.SUPPORT -> { if (!support) SupportService { support = true } }
                        SettingsPage.STORAGE -> {
                            TrashService(modId, filesRestored)
                            CacheService(busy = index?.status != null)
                        }
                        SettingsPage.PRIVACY -> Text(
                            "Проекты хранятся на телефоне. Копии уходят в «Загрузки/ModForge» и, если вы вошли в GitHub, " +
                                "в ваш приватный репозиторий modforge-backup. Сборка на GitHub тоже отправляет туда проект. " +
                                "Уведомления приходят через Firebase, обновления проверяются на GitHub.",
                            Modifier.padding(16.dp),
                        )
                        SettingsPage.ABOUT -> {
                            AboutService()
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
            "Уведомления для ModForge выключены в системе — включите их, иначе ничего не придёт.",
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
        if (Build.VERSION.SDK_INT >= 33) TextButton(onClick = { askIfNeeded() }) { Text("Разрешить") }
    }
    loaders.forEach { l ->
        SwitchRow(
            "Новые версии: ${l.name}", "Пуш, когда выйдет новая Minecraft для ${l.name}",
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
        Text("Показать пример уведомления")
    }
    var test by remember { mutableStateOf(prefs.testPush) }
    SwitchRow("Пробные пуши", "Только для проверки сервера уведомлений", checked = test) {
        test = it
        prefs.testPush = it
        Push.sync(ctx, loaders.map { l -> l.id })
        if (it) askIfNeeded()
    }
    SwitchRow("Загрузка MDK", "Ход и результат скачивания", checked = mdk) {
        mdk = it
        prefs.mdk = it
        if (it) askIfNeeded()
    }
}

@Composable
private fun FontSizeRow(settings: AppSettings) {
    val size = settings.fontSize
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("Размер шрифта: $size")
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
            label = { Text("Кнопки над клавиатурой") },
            supportingText = { Text("Через пробел; ⇥ или tab — отступ. Пустое поле убирает панель") },
            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            onClick = { settings.symbols = SymbolBar.DEFAULT },
            enabled = settings.symbols != SymbolBar.DEFAULT,
        ) { Text("Вернуть стандартные") }
    }
}

@Composable
private fun Group(title: String, pages: List<SettingsPage>, onOpen: (SettingsPage) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Text(
        title, Modifier.padding(start = 12.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = colors.primary,
    )
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        pages.forEachIndexed { i, page ->
            val top = if (i == 0) 24.dp else 6.dp
            val bottom = if (i == pages.lastIndex) 24.dp else 6.dp
            Surface(
                onClick = { onOpen(page) },
                shape = RoundedCornerShape(top, top, bottom, bottom),
                color = colors.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = colors.primaryContainer) {
                        Icon(page.icon, null, Modifier.padding(10.dp).size(24.dp), tint = colors.onPrimaryContainer)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text(page.title, style = MaterialTheme.typography.titleMedium)
                        Text(page.sub, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
                }
            }
        }
    }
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
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}
