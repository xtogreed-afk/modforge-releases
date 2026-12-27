package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import dev.modforge.editor.FileOps

class TreeActions(
    val clipSummary: () -> String?,
    val onNew: (dir: String, isDir: Boolean) -> Unit,
    val onCut: (rel: String) -> Unit,
    val onCopy: (rel: String) -> Unit,
    val onPaste: (dir: String) -> Unit,
    val onDuplicate: (rel: String) -> Unit,
    val onCopyPath: (text: String) -> Unit,
    val onRename: (rel: String) -> Unit,
    val onMoveTo: (rel: String) -> Unit,
    val onCopyTo: (rel: String) -> Unit,
    val onImport: (dir: String) -> Unit,
    val onExport: (rel: String) -> Unit,
    val onDelete: (rel: String) -> Unit,
    val onSelect: (rel: String) -> Unit,
)

private enum class Page { Main, New, Edit, Organize, CopyPath }

@Composable
fun TreeMenu(rel: String, isDir: Boolean, a: TreeActions, onDismiss: () -> Unit) {
    var page by remember { mutableStateOf(Page.Main) }
    val dir = if (isDir) rel else FileOps.parentOf(rel)
    val name = rel.substringAfterLast('/')
    val clip = a.clipSummary()
    fun act(f: () -> Unit) { onDismiss(); f() }

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        if (page != Page.Main) {
            MenuRow(tr("Назад", "Back"), Icons.AutoMirrored.Rounded.ArrowBack) { page = Page.Main }
            HorizontalDivider()
        }
        if (FileOps.isService(rel)) {
            MenuRow(tr("Относительный путь", "Relative path"), Icons.Rounded.Link, sub = rel) { act { a.onCopyPath(rel) } }
            MenuRow(if (isDir) tr("Имя папки", "Folder name") else tr("Имя файла", "File name"), Icons.Rounded.Link, sub = name) { act { a.onCopyPath(name) } }
        } else when (page) {
            Page.Main -> {
                MenuRow(tr("Выбрать", "Select"), Icons.Rounded.CheckCircle) { act { a.onSelect(rel) } }
                MenuRow(tr("Создать", "New"), Icons.Rounded.Add, more = true) { page = Page.New }
                MenuRow(tr("Правка", "Edit"), Icons.Rounded.Edit, more = true) { page = Page.Edit }
                MenuRow(tr("Организовать", "Organize"), Icons.Rounded.Folder, more = true) { page = Page.Organize }
                HorizontalDivider()
                MenuRow(tr("Удалить", "Delete"), Icons.Rounded.Delete, danger = true) { act { a.onDelete(rel) } }
            }
            Page.New -> {
                MenuRow(tr("Файл", "File"), Icons.AutoMirrored.Rounded.NoteAdd) { act { a.onNew(dir, false) } }
                MenuRow(tr("Папка", "Folder"), Icons.Rounded.CreateNewFolder) { act { a.onNew(dir, true) } }
            }
            Page.Edit -> {
                MenuRow(tr("Вырезать", "Cut"), Icons.Rounded.ContentCut) { act { a.onCut(rel) } }
                MenuRow(tr("Копировать", "Copy"), Icons.Rounded.ContentCopy) { act { a.onCopy(rel) } }
                if (clip != null) MenuRow(tr("Вставить", "Paste"), Icons.Rounded.ContentPaste, sub = clip) { act { a.onPaste(dir) } }
                MenuRow(tr("Дублировать", "Duplicate"), Icons.Rounded.FileCopy) { act { a.onDuplicate(rel) } }
                MenuRow(tr("Копировать путь", "Copy path"), Icons.Rounded.Link, more = true) { page = Page.CopyPath }
            }
            Page.CopyPath -> {
                MenuRow(tr("Относительный путь", "Relative path"), Icons.Rounded.Link, sub = rel) { act { a.onCopyPath(rel) } }
                MenuRow(if (isDir) tr("Имя папки", "Folder name") else tr("Имя файла", "File name"), Icons.Rounded.Link, sub = name) { act { a.onCopyPath(name) } }
            }
            Page.Organize -> {
                MenuRow(tr("Переименовать", "Rename"), Icons.Rounded.DriveFileRenameOutline) { act { a.onRename(rel) } }
                MenuRow(tr("Переместить в…", "Move to…"), Icons.AutoMirrored.Rounded.DriveFileMove) { act { a.onMoveTo(rel) } }
                MenuRow(tr("Копировать в…", "Copy to…"), Icons.Rounded.FolderCopy) { act { a.onCopyTo(rel) } }
                HorizontalDivider()
                MenuRow(tr("Импортировать сюда", "Import here"), Icons.Rounded.FileDownload) { act { a.onImport(dir) } }
                MenuRow(tr("Экспорт в папку", "Export to folder"), Icons.Rounded.FileUpload) { act { a.onExport(rel) } }
            }
        }
    }
}

@Composable
private fun MenuRow(
    text: String, icon: ImageVector,
    more: Boolean = false, danger: Boolean = false, sub: String? = null,
    onClick: () -> Unit,
) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = {
            Column {
                Text(text, color = tint)
                if (sub != null) {
                    Text(
                        sub, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        leadingIcon = { Icon(icon, null, tint = if (danger) tint else MaterialTheme.colorScheme.primary) },
        trailingIcon = if (more) ({ Icon(Icons.Rounded.ChevronRight, null) }) else null,
        onClick = onClick,
    )
}
