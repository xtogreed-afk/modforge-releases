package dev.modforge.ui.project

import androidx.compose.foundation.shape.CircleShape
import dev.modforge.tr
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

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ProjectDrawer(
    root: File,
    refreshKey: Int,
    expanded: List<String>,
    activeRel: String?,
    onToggleDir: (String) -> Unit,
    onOpen: (String) -> Unit,
    onNewFile: () -> Unit,
    onTextSearch: () -> Unit,
    tree: TreeActions,
    selection: dev.modforge.editor.TreeSelection,
    selectionActions: SelectionActions,
    onManager: () -> Unit,
) {
    var menuRel by remember { mutableStateOf<String?>(null) }
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        if (selection.active) TreeSelectionBar(selection.count, selectionActions)
        else Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (!searching) FilledTonalIconButton(onClick = {}) { Icon(Icons.Rounded.Description, tr("Файлы", "Files")) }
            else IconButton(onClick = { searching = false }) { Icon(Icons.Rounded.Description, tr("Файлы", "Files")) }
            if (searching) FilledTonalIconButton(onClick = {}) { Icon(Icons.Rounded.Search, tr("Поиск", "Search")) }
            else IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, tr("Поиск файла по имени", "Find file by name")) }
            IconButton(onClick = onTextSearch) { Icon(Icons.Rounded.FindInPage, tr("Поиск по тексту в проекте", "Search text in project")) }
            IconButton(onClick = onManager) { Icon(Icons.Rounded.FolderOpen, tr("Файловый менеджер", "File manager")) }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNewFile) { Icon(Icons.Rounded.Add, tr("Новый файл", "New file")) }
        }
        HorizontalDivider()
        if (searching && !selection.active) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text(tr("Имя файла", "File name")) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(12.dp),
            )
            val all = remember(refreshKey, searching) { allFiles(root) }
            val found = remember(query, all) {
                if (query.isBlank()) emptyList() else all.filter { it.rel.contains(query.trim(), ignoreCase = true) }.take(100)
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(found, key = { it.rel }) { n ->
                    Column(
                        Modifier.fillMaxWidth().clickable { onOpen(n.rel) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(n.name, fontFamily = FontFamily.Monospace, maxLines = 1)
                        Text(
                            n.rel.substringBeforeLast('/', ""),
                            style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            val hidden = shownHidden()
            val nodes = remember(refreshKey, expanded, root, hidden) { flatten(root, expanded.toSet(), hidden) }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 8.dp)) {
                items(nodes, key = { it.rel }) { n ->
                    val editable = n.isDir || isEditable(n.file)
                    val sel = n.rel == activeRel
                    val open = n.rel in expanded
                    val selecting = selection.active
                    val covered = selecting && selection.covered(n.rel)
                    val checked = covered || n.rel in selection.paths
                    Row(
                        Modifier
                            .animateItem(
                                fadeInSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                                fadeOutSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
                                placementSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                            )
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    checked -> MaterialTheme.colorScheme.secondaryContainer
                                    sel -> MaterialTheme.colorScheme.primaryContainer
                                    menuRel == n.rel -> MaterialTheme.colorScheme.surfaceVariant
                                    else -> androidx.compose.ui.graphics.Color.Transparent
                                },
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selecting) selection.toggle(n.rel)
                                    else if (editable) { if (n.isDir) onToggleDir(n.rel) else onOpen(n.rel) }
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                    if (selecting) selection.toggle(n.rel) else menuRel = n.rel
                                },
                            )
                            .semantics { if (selecting) selected = checked }
                            .padding(start = 8.dp, end = 12.dp, top = 9.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting && dev.modforge.editor.FileOps.isService(n.rel)) Spacer(Modifier.width(28.dp))
                        else if (selecting) {
                            Icon(
                                if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                                Modifier.size(20.dp),
                                tint = when {
                                    covered -> MaterialTheme.colorScheme.outline
                                    checked -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Spacer(Modifier.width((n.depth * 16).dp))
                        if (n.isDir) {
                            FolderChevron(
                                open,
                                (if (selecting) Modifier.clip(CircleShape).clickable { onToggleDir(n.rel) } else Modifier)
                                    .size(if (selecting) 28.dp else 18.dp),
                                description = if (selecting) (if (open) tr("Свернуть", "Collapse") else tr("Развернуть", "Expand")) else null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(4.dp))
                            FolderIcon(n.rel, Modifier.size(20.dp), open = open)
                        } else {
                            Spacer(Modifier.width(22.dp))
                            Surface(shape = MaterialTheme.shapes.extraSmall, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(22.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        badgeLetter(n.name), fontSize = 10.sp, fontWeight = FontWeight.Black,
                                        fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            n.name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontFamily = if (n.isDir) FontFamily.Default else FontFamily.Monospace,
                            color = when {
                                checked -> MaterialTheme.colorScheme.onSecondaryContainer
                                sel -> MaterialTheme.colorScheme.onPrimaryContainer
                                dev.modforge.editor.FileOps.isService(n.rel) -> MaterialTheme.colorScheme.onSurfaceVariant
                                editable -> MaterialTheme.colorScheme.onSurface
                                else -> MaterialTheme.colorScheme.outline
                            },
                        )
                        if (menuRel == n.rel) TreeMenu(n.rel, n.isDir, tree) { menuRel = null }
                    }
                }
            }
        }
    }
}
