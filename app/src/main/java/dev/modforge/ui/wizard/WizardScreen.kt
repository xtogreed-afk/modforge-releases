package dev.modforge.ui.wizard

import dev.modforge.ui.components.tourTarget
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.material3.ButtonDefaults
import dev.modforge.assetText
import dev.modforge.tr
import androidx.compose.foundation.layout.Box
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.modforge.data.LoaderDef
import dev.modforge.ui.components.Badges
import dev.modforge.ui.components.ShapeBadge
import dev.modforge.ui.components.WaveProgress
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Hardware
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.ui.graphics.vector.ImageVector

private fun loaderIcon(id: String): ImageVector = when (id) {
    "fabric" -> Icons.Rounded.Layers
    "forge" -> Icons.Rounded.Hardware
    "neoforge" -> Icons.Rounded.Bolt
    else -> Icons.Rounded.Extension
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WizardScreen(onClose: () -> Unit, onOpenProject: (String) -> Unit, vm: WizardViewModel = viewModel()) {
    val s by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri == null) vm.exportCancelled()
        else {
            val out = vm.openOutput(uri)
            if (out != null) vm.export(out) else vm.exportCancelled()
        }
    }

    LaunchedEffect(s.exportMessage) {
        s.exportMessage?.let { snackbar.showSnackbar(it); vm.messageShown() }
    }
    LaunchedEffect(s.failure) {
        s.failure?.let { snackbar.showSnackbar(tr("Ошибка: $it", "Error: $it")); vm.dismissFailure() }
    }

    BackHandler(enabled = s.step == Step.Build) {   }
    BackHandler(enabled = vm.canGoBack()) { vm.back() }

    val title = when (s.step) {
        Step.Loader -> tr("Загрузчик", "Loader")
        Step.Version -> tr("Версия", "Version")
        Step.Details -> tr("Данные мода", "Mod details")
        Step.Build -> tr("Создание", "Creating")
        Step.Done -> tr("Готово", "Done")
    }

    Scaffold(
        topBar = {
            Column {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(
                        enabled = s.step != Step.Build,
                        onClick = { if (vm.canGoBack()) vm.back() else onClose() },
                    ) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
                },
            )
            if (s.step != Step.Build && s.step != Step.Done) {
                WaveProgress((s.step.ordinal + 1) / 3f, Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (s.step != Step.Build && s.step != Step.Done) {
                Surface(tonalElevation = 2.dp) {
                    key(s.step) {
                        Button(
                            shapes = ButtonDefaults.shapes(), onClick = vm::next, enabled = vm.canContinue(s),
                            modifier = Modifier.navigationBarsPadding().imePadding().padding(16.dp)
                                .fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight)
                                .tourTarget("wiz_${s.step.name}"),
                        ) {
                            Text(if (s.step == Step.Details) tr("Создать проект", "Create project") else tr("Далее", "Next"))
                        }
                    }
                }
            }
        },
    ) { pad ->
        AnimatedContent(
            targetState = s.step,
            modifier = Modifier.fillMaxSize().padding(pad),
            transitionSpec = {
                val fwd = targetState.ordinal > initialState.ordinal
                val dir = if (fwd) 1 else -1
                (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith
                    (slideOutHorizontally { -it / 4 * dir } + fadeOut())
            },
            label = "wizardStep",
        ) { step ->
            when (step) {
                Step.Loader -> LoaderStep(vm, s)
                Step.Version -> VersionStep(vm, s)
                Step.Details -> DetailsStep(vm, s)
                Step.Build -> BuildStep(s.progress, s.currentFile)
                Step.Done -> DoneStep(
                    s = s,
                    onSave = { saver.launch("${s.modId}-${s.mcVersion}.zip") },
                    onFinish = { val id = s.modId; vm.reset(); onOpenProject(id) },
                )
            }
        }
    }

    if (s.overwriteAsked) {
        AlertDialog(
            onDismissRequest = vm::dismissOverwrite,
            title = { Text(tr("Проект уже существует", "Project already exists")) },
            text = { Text(tr("Проект «${s.modId}» уже создан. Перезаписать его? Все изменения в нём будут потеряны.", "Project “${s.modId}” already exists. Overwrite it? All changes in it will be lost.")) },
            confirmButton = { TextButton(onClick = vm::confirmOverwrite) { Text(tr("Перезаписать", "Overwrite")) } },
            dismissButton = { TextButton(onClick = vm::dismissOverwrite) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
private fun choiceShape(selected: Boolean): RoundedCornerShape {
    val corner by animateDpAsState(
        if (selected) 40.dp else 16.dp, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "choiceShape",
    )
    return RoundedCornerShape(corner.coerceAtLeast(0.dp))
}

@Composable
private fun LoaderStep(vm: WizardViewModel, s: WizardState) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                tr("Для какого загрузчика пишем мод?", "Which loader is the mod for?"),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Spacer(Modifier.height(4.dp))
        }
        items(vm.loaders, key = { it.id }) { l ->
            Box(Modifier.animateItem()) { LoaderCard(l, selected = s.loaderId == l.id) { vm.pickLoader(l.id) } }
        }
    }
}

@Composable
private fun LoaderCard(l: LoaderDef, selected: Boolean, onClick: () -> Unit) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val onContainer = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    val shape = if (selected) Badges.cookie() else Badges.clover()
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = container, contentColor = onContainer),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        shape = choiceShape(selected),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(24.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(
                icon = loaderIcon(l.id),
                container = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                content = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                shape = shape,
                size = 64.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(l.name, style = MaterialTheme.typography.titleLargeEmphasized)
                Text(assetText(l.tagline), style = MaterialTheme.typography.bodyMedium)
                Text(
                    "MC: " + l.entries.take(4).joinToString(" · ") { it.mc } +
                        if (l.entries.size > 4) tr(" · ещё ${l.entries.size - 4}", " · ${l.entries.size - 4} more") else "",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (selected) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun VersionStep(vm: WizardViewModel, s: WizardState) {
    val loader = vm.loader(s) ?: return
    val entry = vm.entry(s)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text(tr("Версия Minecraft", "Minecraft version"), style = MaterialTheme.typography.headlineSmallEmphasized)
        Spacer(Modifier.height(12.dp))
        var showAll by remember { mutableStateOf(false) }
        val shown = if (showAll) loader.entries else loader.entries.take(8).let { top ->
            val sel = loader.entries.firstOrNull { it.mc == s.mcVersion }
            if (sel != null && sel !in top) top + sel else top
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { e ->
                val selected = e.mc == s.mcVersion
                Surface(
                    selected = selected, onClick = { vm.pickVersion(e.mc) }, shape = choiceShape(selected),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.width(104.dp).height(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(e.mc, style = if (selected) MaterialTheme.typography.titleMediumEmphasized else MaterialTheme.typography.titleMedium)
                    }
                }
            }
            if (loader.entries.size > 8) {
                TextButton(onClick = { showAll = !showAll }) {
                    Text(if (showAll) tr("Свернуть", "Show less") else tr("Ещё ${loader.entries.size - shown.size}", "${loader.entries.size - shown.size} more"))
                }
            }
        }
        if (entry != null) {
            entry.note?.let {
                Spacer(Modifier.height(16.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(Modifier.padding(16.dp)) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onErrorContainer)
                        Spacer(Modifier.width(12.dp))
                        Text(assetText(it), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            var advanced by rememberSaveable { mutableStateOf(false) }
            AdvancedToggle(advanced) { advanced = !advanced }
            if (advanced) {
                Spacer(Modifier.height(24.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Download, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(tr("Официальный MDK", "Official MDK"), style = MaterialTheme.typography.titleSmallEmphasized)
                            Text(
                                if (s.useMdk) tr("Берём шаблон авторов загрузчика: версии зависимостей всегда актуальны. ", "Uses the loader authors' template, so dependency versions are always current. ") +
                                    tr("Нужен интернет; без него — сохранённая копия или встроенный шаблон.", "Needs internet; without it, a saved copy or the built-in template is used.")
                                else tr("Только встроенный шаблон: работает без интернета, но версии могут отставать.", "Built-in template only: works offline, but versions may be outdated."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(checked = s.useMdk, onCheckedChange = vm::setUseMdk)
                    }
                }

                if (entry.mappings.size > 1) {
                    Spacer(Modifier.height(24.dp))
                    Text(tr("Маппинги", "Mappings"), style = MaterialTheme.typography.titleMediumEmphasized)
                    if (s.useMdk) {
                        Text(
                            tr("С официальным MDK маппинги задаёт сам MDK; выбор действует для встроенного шаблона.", "With the official MDK, mappings are set by the MDK; this choice applies to the built-in template."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        entry.mappings.forEach { m ->
                            FilterChip(selected = m.id == s.mappingId, onClick = { vm.pickMapping(m.id) }, label = { Text(m.name) })
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text(tr("Подставится автоматически", "Filled in automatically"), style = MaterialTheme.typography.titleMediumEmphasized)
                Spacer(Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SpecRow("Java", entry.java.toString())
                        val shown = listOf(
                            "loader_version" to tr("Загрузчик", "Loader"),
                            "fabric_version" to "Fabric API",
                            "qfapi_version" to "QFAPI",
                            "forge_version" to "Forge",
                            "neo_version" to "NeoForge",
                            "yarn_mappings" to "Yarn",
                            "quilt_mappings" to "Quilt Mappings",
                            "gradle_version" to "Gradle",
                        )
                        shown.forEach { (k, label) -> entry.vars[k]?.let { SpecRow(label, it) } }
                        SpecRow(tr("Метаданные", "Metadata"), loader.metadataFile)
                    }
                }
                Text(
                    if (vm.sourceIsLive()) tr("Список загружен из интернета", "List loaded from the internet") else tr("Список из встроенного снимка — обновите на главном экране", "List from the built-in snapshot — refresh on the home screen"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun AdvancedToggle(open: Boolean, onToggle: () -> Unit) {
    TextButton(onClick = onToggle) {
        Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
        Spacer(Modifier.width(8.dp))
        Text(tr("Дополнительно", "Advanced"))
    }
}

@Composable
private fun SpecRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun DetailsStep(vm: WizardViewModel, s: WizardState) {
    val e = s.errors
    val show = s.showErrors
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(tr("Расскажите о моде", "Tell us about your mod"), style = MaterialTheme.typography.headlineSmallEmphasized)

        Field(tr("Название", "Name"), s.name, vm::setName, e.name.takeIf { show || s.name.isNotEmpty() },
            caps = KeyboardCapitalization.Words)
        Field(tr("Автор", "Author"), s.author, vm::setAuthor, e.author.takeIf { show || s.author.isNotEmpty() },
            caps = KeyboardCapitalization.Words)

        var advanced by rememberSaveable { mutableStateOf(false) }
        val hiddenError = show && listOf(e.id, e.pkg, e.version, e.license, e.description).any { it != null }
        LaunchedEffect(hiddenError) { if (hiddenError) advanced = true }
        AdvancedToggle(advanced) { advanced = !advanced }
        if (advanced) {
            Field(tr("ID мода", "Mod ID"), s.modId, vm::setId, e.id.takeIf { show || s.idTouched }, hint = tr("Только a–z, 0–9, _", "Only a–z, 0–9, _"))
            Field(tr("Пакет Java", "Java package"), s.pkg, vm::setPkg, e.pkg.takeIf { show || s.pkgTouched }, hint = "com.example.mymod")
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(tr("Версия", "Version"), s.version, vm::setVersion, e.version, Modifier.weight(1f))
                Field(tr("Лицензия", "License"), s.license, vm::setLicense, e.license, Modifier.weight(1f))
            }
            Field(tr("Описание", "Description"), s.description, vm::setDescription, e.description, singleLine = false)
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    error: String?,
    modifier: Modifier = Modifier,
    hint: String? = null,
    singleLine: Boolean = true,
    caps: KeyboardCapitalization = KeyboardCapitalization.None,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        isError = error != null,
        supportingText = { (error ?: hint)?.let { Text(it) } },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(capitalization = caps),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun BuildStep(progress: Float, file: String) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tr("Собираю скелет проекта", "Building the project skeleton"), style = MaterialTheme.typography.headlineSmallEmphasized)
        Spacer(Modifier.height(24.dp))
        WaveProgress(progress)
        Spacer(Modifier.height(16.dp))
        Text(
            file,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun DoneStep(s: WizardState, onSave: () -> Unit, onFinish: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(
                Icons.Rounded.Check, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary,
                shape = Badges.softBurst(), size = 56.dp,
            )
            Spacer(Modifier.width(16.dp))
            Column {
                Text(s.name.trim(), style = MaterialTheme.typography.titleLargeEmphasized)
                Text(
                    tr("${s.fileCount} файлов · ${s.loaderId} ${s.mcVersion}", "${s.fileCount} files · ${s.loaderId} ${s.mcVersion}"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    s.sourceLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (s.notes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(12.dp)) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        s.notes.forEach {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(Modifier.padding(16.dp)) {
                items(s.tree) { line ->
                    Text(
                        line,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = if (line.trimEnd().endsWith("/")) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.navigationBarsPadding()) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onSave, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Сохранить .zip", "Save .zip"))
            }
            Button(shapes = ButtonDefaults.shapes(), onClick = onFinish, modifier = Modifier.weight(1f).tourTarget("wiz_finish")) { Text(tr("Открыть мод", "Open mod")) }
        }
    }
}
