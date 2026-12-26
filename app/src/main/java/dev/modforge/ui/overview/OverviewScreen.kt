package dev.modforge.ui.overview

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
import dev.modforge.generator.RegKind
import dev.modforge.generator.RegistryWriter
import dev.modforge.ui.components.EmptyState
import dev.modforge.ui.components.cardBorder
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
    ITEMS("Предметы", Icons.Rounded.Inventory2, CreateKind.REGISTRY, "Новый предмет"),
    BLOCKS("Блоки", Icons.Rounded.ViewInAr, CreateKind.REGISTRY, "Новый блок"),
    MOBS("Мобы", Icons.Rounded.Extension, CreateKind.MOB, "Новый моб"),
    RECIPES("Рецепты", Icons.Rounded.Description, CreateKind.RECIPE, "Новый рецепт"),
    TEXTURES("Текстуры", Icons.Rounded.Brush, CreateKind.TEXTURE, "Нарисовать текстуру"),
    ADVANCEMENTS("Достижения", Icons.Rounded.EmojiEvents, CreateKind.ADVANCEMENT, "Новое достижение");

    fun of(c: ModContent): List<ContentEntry> = when (this) {
        ITEMS -> c.items
        BLOCKS -> c.blocks
        MOBS -> c.mobs
        RECIPES -> c.recipes
        TEXTURES -> c.textures
        ADVANCEMENTS -> c.advancements
    }
}

private class Overview(val meta: ProjectMeta?, val content: ModContent?)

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
    return Overview(meta, content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(
    modId: String,
    onBack: () -> Unit,

    onEditor: (file: String?, create: CreateKind?) -> Unit,
) {
    val app = LocalContext.current.applicationContext as ModForgeApp

    val data by produceState<Overview?>(null, modId) { value = withContext(Dispatchers.IO) { load(app, modId) } }
    var opened by rememberSaveable { mutableStateOf<Category?>(null) }
    val meta = data?.meta

    LaunchedEffect(data) { if (data != null && meta == null) onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(meta?.config?.modName ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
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
                    meta, onEditor = { onEditor(null, null) }, onBuild = { onEditor(null, CreateKind.BUILD) },
                    onWorkshop = { onEditor(null, CreateKind.WORKSHOP) },
                )
            }
            if (data != null && meta != null && content == null) item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Не удалось прочитать файлы мода. Откройте редактор.", color = MaterialTheme.colorScheme.error)
            }
            if (content != null) items(Category.values().toList()) { category ->
                Tile(app.repo.projectDir(modId), category, category.of(content)) { opened = category }
            }
        }
    }

    val content = data?.content
    val category = opened
    if (content != null && category != null) {
        val root = app.repo.projectDir(modId)
        val entries = category.of(content)
        ModalBottomSheet(onDismissRequest = { opened = null }) {
            LazyColumn(Modifier.navigationBarsPadding(), contentPadding = PaddingValues(bottom = Spacing.l)) {
                item {
                    Column(Modifier.padding(horizontal = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
                        Text(category.title, style = MaterialTheme.typography.headlineSmall)
                        Button(
                            onClick = { opened = null; onEditor(null, category.create) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.Add, null)
                            Spacer(Modifier.width(Spacing.s))
                            Text(category.createLabel)
                        }
                        if (entries.isEmpty()) EmptyState(category.icon, "Пока пусто", "Здесь появится то, что вы создадите.")
                    }
                }
                items(entries) { e ->
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable { opened = null; onEditor(e.file, null) }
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
                Text(meta.config.modName, style = MaterialTheme.typography.headlineSmall)
                Text(
                    "${meta.loaderName} ${meta.config.mcVersion} · ${meta.config.modId}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (meta.config.description.isNotBlank()) {
            Text(meta.config.description, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            Button(onClick = onEditor, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Code, null)
                Spacer(Modifier.width(Spacing.s))
                Text("Редактор")
            }
            FilledTonalButton(onClick = onBuild, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.CloudUpload, null)
                Spacer(Modifier.width(Spacing.s))
                Text("Сборка")
            }
        }
        FilledTonalButton(onClick = onWorkshop, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Add, null)
            Spacer(Modifier.width(Spacing.s))
            Text("Мастерская")
        }
    }
}

@Composable
private fun Tile(root: File, category: Category, entries: List<ContentEntry>, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.large,
        color = if (entries.isEmpty()) colors.surfaceContainerLow else colors.secondaryContainer,
        border = cardBorder(), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.l)) {
            Row(Modifier.height(32.dp), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                val pictures = entries.mapNotNull { it.texture }.take(3)
                if (pictures.isEmpty()) Icon(category.icon, null, Modifier.size(32.dp), tint = colors.primary)
                else pictures.forEach { Thumb(root, it, category.icon, Modifier.size(32.dp)) }
            }
            Spacer(Modifier.height(Spacing.m))
            Text(entries.size.toString(), style = MaterialTheme.typography.headlineLarge)
            Text(category.title, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun Thumb(root: File, path: String?, fallback: ImageVector, modifier: Modifier) {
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
