package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileCopy
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

class SelectionActions(
    val onClose: () -> Unit,
    val onSelectAll: () -> Unit,
    val onCut: () -> Unit,
    val onCopy: () -> Unit,
    val onDuplicate: () -> Unit,
    val onMoveTo: () -> Unit,
    val onCopyTo: () -> Unit,
    val onExport: () -> Unit,
    val onExportAll: () -> Unit,
    val onDelete: () -> Unit,
)

@Composable
fun TreeSelectionBar(count: Int, a: SelectionActions) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = a.onClose) { Icon(Icons.Rounded.Close, tr("Выйти из режима выбора", "Exit selection mode")) }
                Spacer(Modifier.width(4.dp))
                Text(
                    tr("$count выбрано", "$count selected"), maxLines = 1, modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
                IconButton(onClick = a.onExport) { Icon(Icons.Rounded.FileUpload, tr("Экспорт в папку", "Export to folder")) }
                IconButton(onClick = a.onSelectAll) { Icon(Icons.Rounded.SelectAll, tr("Выбрать всё", "Select all")) }
            }
            Row(Modifier.fillMaxWidth()) {
                BarAction(tr("Вырезать", "Cut"), Icons.Rounded.ContentCut, a.onCut, Modifier.weight(1f))
                BarAction(tr("Копировать", "Copy"), Icons.Rounded.ContentCopy, a.onCopy, Modifier.weight(1f))
                BarAction(tr("Дублировать", "Duplicate"), Icons.Rounded.FileCopy, a.onDuplicate, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth()) {
                BarAction(tr("Переместить в…", "Move to…"), Icons.AutoMirrored.Rounded.DriveFileMove, a.onMoveTo, Modifier.weight(1f))
                BarAction(tr("Копировать в…", "Copy to…"), Icons.Rounded.FolderCopy, a.onCopyTo, Modifier.weight(1f))
                BarAction(tr("Удалить", "Delete"), Icons.Rounded.Delete, a.onDelete, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun BarAction(text: String, icon: ImageVector, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier.clip(MaterialTheme.shapes.medium).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null)
        Text(text, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
