package dev.modforge.ui.project

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import dev.modforge.ui.components.appear
import dev.modforge.ui.components.pressScale
import dev.modforge.ui.components.pulse
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.modforge.ModForgeApp
import dev.modforge.ui.settings.IndexControls
import dev.modforge.ui.settings.SettingsScreen
import dev.modforge.data.ProjectMeta
import dev.modforge.editor.BuiltIndex
import dev.modforge.editor.ClassIndex
import dev.modforge.editor.Completer
import dev.modforge.editor.Hit
import dev.modforge.editor.IndexBuilder
import dev.modforge.editor.ProjectSearch
import dev.modforge.editor.ReplaceReport
import dev.modforge.editor.SearchFile
import dev.modforge.editor.SearchOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilledTonalButton
import dev.modforge.editor.ProjectIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal class Node(val rel: String, val name: String, val depth: Int, val isDir: Boolean, val file: File)

internal val HIDDEN = setOf(".git", ".gradle", "build", ".idea", ".modforge.json")

internal val TEXT_NAMES = setOf("LICENSE", "README", "NOTICE", "CREDITS")
internal val TEXT_EXT = setOf(
    "java", "kt", "kts", "gradle", "json", "mcmeta", "toml", "properties", "yml", "yaml", "cfg", "md", "txt",
    "xml", "tpl", "gitignore", "gitkeep",

    "pro", "gitattributes", "editorconfig", "conf", "ini", "sh", "bat", "lang", "accesswidener",
    "mcfunction", "snbt", "vsh", "fsh", "glsl", "csv", "svg",
)
internal const val MAX_EDIT_BYTES = 1_500_000L

internal fun isEditable(f: File): Boolean {
    if (!f.isFile || f.length() > MAX_EDIT_BYTES) return false
    val ext = f.name.substringAfterLast('.', "").lowercase()
    return ext in TEXT_EXT || f.name == "gradlew" || f.name in TEXT_NAMES
}

internal fun flatten(root: File, expanded: Set<String>, hidden: Set<String>): List<Node> {
    val out = ArrayList<Node>()
    fun walk(dir: File, rel: String, depth: Int) {
        val kids = dir.listFiles().orEmpty()
            .filter { it.name !in hidden }
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
        for (k in kids) {
            val r = if (rel.isEmpty()) k.name else "$rel/${k.name}"
            out += Node(r, k.name, depth, k.isDirectory, k)
            if (k.isDirectory && r in expanded) walk(k, r, depth + 1)
        }
    }
    walk(root, "", 0)
    return out
}

@Composable
internal fun shownHidden(): Set<String> {
    val settings = (LocalContext.current.applicationContext as ModForgeApp).settings
    return if (settings.showService) emptySet() else HIDDEN
}

internal fun topLevelItems(root: File): List<String> =
    root.list().orEmpty().filter { it !in HIDDEN }

internal fun allFiles(root: File): List<Node> {
    val rootPath = root.canonicalPath
    return root.walkTopDown()
        .onEnter { it.name !in HIDDEN }
        .filter { it.isFile && isEditable(it) }
        .map { f ->
            val rel = f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/')
            Node(rel, f.name, 0, false, f)
        }
        .sortedBy { it.rel.lowercase() }
        .toList()
}

internal fun editableFiles(root: File): List<SearchFile> {
    val rootPath = root.canonicalPath
    return root.walkTopDown()
        .onEnter { it.name !in HIDDEN }
        .filter { it.isFile && isEditable(it) }
        .map { f ->
            SearchFile(f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/'), f)
        }
        .sortedBy { it.rel.lowercase() }
        .toList()
}

internal fun parentDirs(rel: String): List<String> {
    val parts = rel.split('/').dropLast(1)
    return parts.indices.map { parts.take(it + 1).joinToString("/") }
}

internal val MAIN_ENTRY = Regex("""\bModInitializer\b""")

internal fun findMainFile(root: File, pkg: String?): String? {
    val src = File(root, "src")
    if (!src.isDirectory) return null
    val rootPath = root.canonicalPath
    val pkgPath = pkg?.replace('.', '/')
    var best: Pair<Int, String>? = null
    for (f in src.walkTopDown().onEnter { it.name != "build" }.filter { it.isFile && it.extension == "java" }) {
        val rel = f.canonicalPath.removePrefix(rootPath).trimStart(File.separatorChar).replace(File.separatorChar, '/')
        var score = 1
        if (pkgPath != null && "/$pkgPath/" in "/$rel") score += 2
        if ("/mixin/" in rel) score -= 1
        val head = runCatching { f.useLines { it.take(80).joinToString("\n") } }.getOrDefault("")

        if ("@Mod(" in head || MAIN_ENTRY.containsMatchIn(head) || "@Mod\n" in head) score += 4
        if (best == null || score > best.first) best = score to rel
    }
    return best?.second
}

internal fun badgeLetter(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "java" -> "J"
    "kt", "kts" -> "K"
    "json", "mcmeta" -> "{}"
    "toml" -> "T"
    "xml" -> "<>"
    "gradle" -> "G"
    "md" -> "M"
    "properties" -> "P"
    "yml", "yaml" -> "Y"
    else -> "•"
}

internal fun hintLabel(b: BuiltIndex?, key: String): String = when {
    b == null -> "Индексация…"
    !b.hasLoaderIndex -> "Java + проект"
    b.index.isSample -> "Тестовый индекс"
    else -> key
}

