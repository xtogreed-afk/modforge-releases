package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import dev.modforge.ui.components.MfSheet
import dev.modforge.tr
import dev.modforge.editor.writeTextSafe
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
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

@Composable
internal fun NewFileDialog(
    root: File,
    suggestedDir: String,
    packageName: String?,
    onDismiss: () -> Unit,
    onCreated: (String) -> Unit,
) {
    var path by remember { mutableStateOf(suggestedDir) }
    var error by remember { mutableStateOf<String?>(null) }
    MfSheet(tr("Новый файл", "New file"), onDismiss, subtitle = tr("Внутри проекта", "Inside the project")) {
            MfDraft(path)
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            OutlinedTextField(
                value = path, onValueChange = { path = it; error = null },
                label = { Text(tr("Путь от корня проекта", "Path from project root")) },
                singleLine = true, isError = error != null,
                supportingText = { Text(error ?: tr("Например: …/item/ModItems.java", "E.g. …/item/ModItems.java")) },
                modifier = Modifier.fillMaxWidth(),
            )
            MfBottomAction(tr("Создать", "Create")) {
                val rel = path.trim().trimStart('/')
                val err = validateNewPath(root, rel)
                if (err != null) { error = err; return@MfBottomAction }
                val f = File(root, rel)
                try {
                    f.parentFile?.mkdirs()
                    f.writeTextSafe(initialContent(rel, packageName))
                    onCreated(rel)
                } catch (e: Exception) {
                    error = tr("Не удалось создать: ${e.message ?: e.javaClass.simpleName}", "Couldn't create: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }
}

internal fun validateNewPath(root: File, rel: String): String? {
    if (rel.isEmpty() || rel.endsWith("/")) return tr("Укажите имя файла", "Enter a file name")
    if (rel.split('/').any { it == ".." || it == "." || it.isEmpty() }) return tr("Недопустимый путь", "Invalid path")
    if (rel.any { it == '\\' || it == ':' || it == '*' || it == '?' || it == '"' || it == '<' || it == '>' || it == '|' })
        return tr("В имени есть недопустимые символы", "Name contains invalid characters")
    val f = File(root, rel)
    val canonRoot = root.canonicalPath
    if (!f.canonicalPath.startsWith(canonRoot + File.separator)) return tr("Путь выходит за пределы проекта", "Path is outside the project")
    if (f.exists()) return tr("Такой файл уже есть", "This file already exists")
    if (!rel.substringAfterLast('/').contains('.')) return tr("Нужно расширение, например .java", "Add an extension, e.g. .java")
    return null
}

internal fun initialContent(rel: String, packageName: String?): String {
    if (!rel.endsWith(".java")) return ""
    val name = rel.substringAfterLast('/').removeSuffix(".java")
    val pkg = if (rel.startsWith("src/main/java/")) {
        rel.removePrefix("src/main/java/").substringBeforeLast('/', "").replace('/', '.')
    } else packageName.orEmpty()
    val head = if (pkg.isNotEmpty()) "package $pkg;\n\n" else ""
    return head + "public class $name {\n    \n}\n"
}
