package dev.modforge.ui.project

import dev.modforge.ui.components.tourTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.IconButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.foundation.layout.Arrangement
import dev.modforge.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

enum class BarTab(val title: String, val icon: ImageVector) {
    Search(tr("Поиск", "Search"), Icons.Rounded.Search),
    Create(tr("Создать", "Create"), Icons.Rounded.Add),
    Source(tr("Сборка", "Build"), Icons.Rounded.CloudUpload),
    More(tr("Ещё", "More"), Icons.Rounded.MoreHoriz),
}

@Composable
fun IdeBottomBar(onTab: (BarTab) -> Unit) {
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        HorizontalFloatingToolbar(expanded = true) {
            listOf(BarTab.Search, BarTab.Create, BarTab.More).forEach { t ->
                IconButton(onClick = { onTab(t) }, modifier = Modifier.tourTarget("ide_${t.name}")) { Icon(t.icon, t.title) }
            }
        }
    }
}

@Composable
internal fun SheetRow(
    icon: ImageVector, title: String, sub: String? = null,
    enabled: Boolean = true, onClick: (() -> Unit)? = null,
) {
    val a = if (enabled) 1f else 0.38f
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled && onClick != null) { onClick?.invoke() }
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary.copy(alpha = a))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = a))
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = a))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IdeMoreSheet(
    isJava: Boolean, hasMeta: Boolean,
    onFixImports: () -> Unit, onSnippets: () -> Unit, onIndex: () -> Unit, onSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val go: (() -> Unit) -> (() -> Unit) = { f -> { onDismiss(); f() } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            if (isJava) {
                SheetRow(Icons.Rounded.Code, tr("Добавить недостающие import", "Add missing imports"), onClick = go(onFixImports))
                if (hasMeta) SheetRow(Icons.Rounded.Description, tr("Сниппеты", "Snippets"), onClick = go(onSnippets))
            }
            SheetRow(Icons.Rounded.Storage, tr("Индекс Minecraft", "Minecraft index"), onClick = go(onIndex))
            SheetRow(Icons.Rounded.Settings, tr("Настройки", "Settings"), onClick = go(onSettings))
        }
    }
}
