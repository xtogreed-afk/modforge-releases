package dev.modforge.ui.overview

import dev.modforge.ui.components.tourTarget
import dev.modforge.ui.project.SplitAction
import dev.modforge.ui.project.BuildSplitButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.ModForgeApp
import dev.modforge.data.ProjectMeta
import dev.modforge.editor.ContentEntry
import dev.modforge.editor.ModContent
import dev.modforge.editor.FirstMod
import dev.modforge.editor.FirstStep
import dev.modforge.editor.FirstModState
import dev.modforge.editor.ThingInfo
import dev.modforge.build.LatestJar
import dev.modforge.ui.project.FirstModCard
import dev.modforge.ui.project.FirstModPrefs
import dev.modforge.generator.RegKind
import dev.modforge.generator.RegistryWriter
import dev.modforge.ui.components.EmptyState
import dev.modforge.ui.components.sharedBadge
import dev.modforge.ui.home.ModBadge
import dev.modforge.ui.project.CreateKind
import dev.modforge.ui.project.findMainFile
import dev.modforge.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private enum class Category(
    val title: String, val icon: ImageVector, val create: CreateKind, val createLabel: String,
) {
    ITEMS(tr("Предметы", "Items"), Icons.Rounded.Inventory2, CreateKind.REGISTRY, tr("Новый предмет", "New item")),
    BLOCKS(tr("Блоки", "Blocks"), Icons.Rounded.ViewInAr, CreateKind.REGISTRY, tr("Новый блок", "New block")),
    MOBS(tr("Мобы", "Mobs"), Icons.Rounded.Extension, CreateKind.MOB, tr("Новый моб", "New mob")),
    RECIPES(tr("Рецепты", "Recipes"), Icons.Rounded.Description, CreateKind.RECIPE, tr("Новый рецепт", "New recipe")),
    TEXTURES(tr("Текстуры", "Textures"), Icons.Rounded.Brush, CreateKind.TEXTURE, tr("Нарисовать текстуру", "Draw texture")),
    ADVANCEMENTS(tr("Достижения", "Advancements"), Icons.Rounded.EmojiEvents, CreateKind.ADVANCEMENT, tr("Новое достижение", "New advancement"));

    fun of(c: ModContent): List<ContentEntry> = when (this) {
        ITEMS -> c.items
        BLOCKS -> c.blocks
        MOBS -> c.mobs
        RECIPES -> c.recipes
        TEXTURES -> c.textures
        ADVANCEMENTS -> c.advancements
    }
}

private class Overview(
    val meta: ProjectMeta?, val content: ModContent?,
    val things: List<Pair<ContentEntry, ThingInfo>> = emptyList(), val first: FirstModState? = null,
)

private fun load(app: ModForgeApp, modId: String): Overview {
    val meta = app.repo.loadMeta(modId) ?: return Overview(null, null)
    val root = app.repo.projectDir(modId)
    val content = runCatching {
        val main = findMainFile(root, meta.config.packageName)
        fun registered(kind: RegKind): List<String> {
            if (main == null) return emptyList()
            val f = File(root, RegistryWriter.path(main, kind))
            return RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
        }
        ModContent.scan(root, meta.config.modId, registered(RegKind.ITEM), registered(RegKind.BLOCK))
    }.getOrNull()
    val id = meta.config.modId
    val things = content?.let { c ->
        (c.items.map { it to false } + c.blocks.map { it to true }).mapNotNull { (e, block) ->
            runCatching { e to ThingInfo.scan(root, id, e.id, block) }.getOrNull()
        }
    }.orEmpty()
    val first = runCatching {
        val jar = LatestJar.local(File(app.getExternalFilesDir(null) ?: app.filesDir, "builds/$id"))
        FirstMod.state(root, id, jar?.lastModified(), FirstModPrefs(app).played(modId))
    }.getOrNull()
    return Overview(meta, content, things, first)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(
    modId: String,
    onBack: () -> Unit,
    onEditor: (file: String?, create: CreateKind?, arg: String?) -> Unit,
) {
    val app = LocalContext.current.applicationContext as ModForgeApp
    var version by remember { mutableIntStateOf(0) }
    val data by produceState<Overview?>(null, modId, version) { value = withContext(Dispatchers.IO) { load(app, modId) } }
    val firstPrefs = remember { FirstModPrefs(app) }
    var thingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var opened by rememberSaveable { mutableStateOf<Category?>(null) }
    val meta = data?.meta

    LaunchedEffect(data) { if (data != null && meta == null) onBack() }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(meta?.config?.modName ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                subtitle = meta?.let { m -> { Text("${m.loaderName} ${m.config.mcVersion}") } },
                scrollBehavior = scroll,
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
                },
            )
        },
    ) { pad ->
        val content = data?.content
        LazyVerticalGrid(
            columns = GridCells.Adaptive(150.dp),
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(Spacing.xl),
            horizontalArrangement = Arrangement.spacedBy(Spacing.m),
            verticalArrangement = Arrangement.spacedBy(Spacing.m),
        ) {
            if (meta != null) item(span = { GridItemSpan(maxLineSpan) }) {
                Header(
                    meta, onEditor = { onEditor(null, null, null) }, onBuild = { onEditor(null, CreateKind.BUILD, null) },
                    onWorkshop = { onEditor(null, CreateKind.WORKSHOP, null) },
                )
            }
            val first = data?.first
            if (meta != null && first != null && !firstPrefs.hidden) item(span = { GridItemSpan(maxLineSpan) }) {
                FirstModCard(
                    first,
                    onStep = { step ->
                        when (step) {
                            FirstStep.ITEM -> onEditor(null, CreateKind.PRESET, "FOOD")
                            FirstStep.TEXTURE -> {
                                val thing = data?.things?.firstOrNull { it.second.id == first.item }?.second
                                if (first.needsModel || thing == null) onEditor(null, CreateKind.MODEL, null)
                                else onEditor(thing.texturePath, null, null)
                            }
                            FirstStep.RECIPE -> onEditor(null, CreateKind.RECIPE, first.item?.let { "${meta.config.modId}:$it" })
                            FirstStep.BUILD, FirstStep.PLAY -> onEditor(null, CreateKind.BUILD, null)
                        }
                    },
                    onPlayed = { firstPrefs.setPlayed(modId); version++ },
                    onHide = { firstPrefs.hidden = true },
                    large = true,
                )
            }
            if (data != null && meta != null && content == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(tr("Не удалось прочитать файлы мода. Откройте редактор.", "Couldn't read the mod files. Open the editor."), color = MaterialTheme.colorScheme.error)
            }
            if (content != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        Text(tr("Предметы и блоки", "Items and blocks"), style = MaterialTheme.typography.titleLargeEmphasized)
                        BuildSplitButton(
                            main = SplitAction(tr("Добавить предмет", "Add item"), Icons.Rounded.Add) { onEditor(null, CreateKind.PRESET, null) },
                            more = listOf(
                                SplitAction(tr("С нуля", "From scratch"), Icons.Rounded.Code) { onEditor(null, CreateKind.REGISTRY, null) },
                            ),
                        )
                        if (data?.things?.isEmpty() == true) Text(tr("Пока пусто", "Nothing here yet"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(data?.things.orEmpty(), span = { GridItemSpan(maxLineSpan) }) { (e, info) ->
                    ThingRow(app.repo.projectDir(modId), e, info) { thingKey = "${info.isBlock}:${info.id}" }
                }
            }
            if (content != null) items(Category.values().filter { it != Category.ITEMS && it != Category.BLOCKS }) { category ->
                Tile(app.repo.projectDir(modId), category, category.of(content)) { opened = category }
            }
        }
    }

    val shown = data?.things?.firstOrNull { "${it.second.isBlock}:${it.second.id}" == thingKey }?.second
    if (shown != null && meta != null) ThingCard(
        root = app.repo.projectDir(modId), modId = meta.config.modId, mc = meta.config.mcVersion, thing = shown,
        onDismiss = { thingKey = null }, onChanged = { version++ }, onEditor = onEditor,
    )

    val content = data?.content
    val category = opened
    if (content != null && category != null) {
        val root = app.repo.projectDir(modId)
        val entries = category.of(content)
        ModalBottomSheet(onDismissRequest = { opened = null }) {
            LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = Spacing.l)) {
                item {
                    Column(Modifier.padding(horizontal = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Text(category.title, style = MaterialTheme.typography.headlineSmallEmphasized)
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = { opened = null; onEditor(null, category.create, null) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(Spacing.s))
                            Text(category.createLabel)
                        }
                        if (entries.isEmpty()) EmptyState(category.icon, tr("Пока пусто", "Nothing here yet"), tr("Здесь появится то, что вы создадите.", "What you create will appear here."))
                    }
                }
                items(entries) { e ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { opened = null; onEditor(e.file, null, null) }
                            .padding(horizontal = Spacing.xl, vertical = Spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Thumb(root, e.texture, category.icon, Modifier.size(40.dp))
                        Spacer(Modifier.width(Spacing.l))
                        Column(Modifier.weight(1f)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                            if (e.title != e.id) Text(
                                e.id, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(meta: ProjectMeta, onEditor: () -> Unit, onBuild: () -> Unit, onWorkshop: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ModBadge(meta, size = 72.dp, modifier = Modifier.sharedBadge(meta.config.modId))
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(meta.config.modId, style = MaterialTheme.typography.titleSmall)
                if (meta.config.description.isNotBlank()) {
                    Text(
                        meta.config.description, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Button(
            shapes = ButtonDefaults.shapes(), onClick = onBuild,
            modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
        ) {
            Icon(Icons.Rounded.CloudUpload, null)
            Spacer(Modifier.width(Spacing.s))
            Text(tr("Собрать", "Build"), style = MaterialTheme.typography.titleMediumEmphasized)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onEditor, modifier = Modifier.weight(1f).tourTarget("ov_editor")) {
                Icon(Icons.Rounded.Code, null)
                Spacer(Modifier.width(Spacing.s))
                Text(tr("Редактор", "Editor"))
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onWorkshop, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Add, null)
                Spacer(Modifier.width(Spacing.s))
                Text(tr("Мастерская", "Workshop"))
            }
        }
    }
}

@Composable
private fun Tile(root: File, category: Category, entries: List<ContentEntry>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.large,
        color = if (entries.isEmpty()) colors.surfaceContainerHigh else colors.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l)) {
            Row(Modifier.height(32.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                val pictures = entries.mapNotNull { it.texture }.take(3)
                if (pictures.isEmpty()) Icon(category.icon, null, Modifier.size(32.dp), tint = colors.primary)
                else pictures.forEach { Thumb(root, it, category.icon, Modifier.size(32.dp)) }
            }
            Spacer(Modifier.height(Spacing.m))
            Text(entries.size.toString(), style = MaterialTheme.typography.headlineLargeEmphasized)
            Text(category.title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ThingRow(root: File, e: ContentEntry, info: ThingInfo, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(Spacing.l), verticalAlignment = Alignment.CenterVertically) {
            Thumb(root, e.texture, if (info.isBlock) Icons.Rounded.ViewInAr else Icons.Rounded.Inventory2, Modifier.size(40.dp))
            Spacer(Modifier.width(Spacing.l))
            Column(Modifier.weight(1f)) {
                Text(e.title, style = MaterialTheme.typography.titleMedium)
                val missing = info.missing
                Text(
                    if (missing.isEmpty()) (if (info.isBlock) tr("Блок", "Block") else tr("Предмет", "Item")) else tr("Не хватает: ${missing.joinToString()}", "Missing: ${missing.joinToString()}"),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (missing.isEmpty()) colors.onSurfaceVariant else colors.error,
                )
            }
        }
    }
}

@Composable
internal fun Thumb(root: File, path: String?, fallback: ImageVector, modifier: Modifier) {
    val picture by produceState<ImageBitmap?>(null, path) {
        value = path?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    val f = File(root, it)
                    if (f.length() < 1_000_000) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
                }.getOrNull()
            }
        }
    }
    val image = picture
    if (image != null) Image(image, null, modifier, filterQuality = FilterQuality.None)
    else Icon(fallback, null, modifier.padding(4.dp), tint = MaterialTheme.colorScheme.primary)
}
