package dev.modforge.ui.project

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.ui.components.Badges
import dev.modforge.ui.components.ShapeBadge
import dev.modforge.ui.components.cardBorder
import dev.modforge.ui.theme.Spacing

private class Tool(val kind: CreateKind, val title: String, val text: String, val icon: ImageVector)

private val SECTIONS = listOf(
    "Игровые вещи" to listOf(
        Tool(CreateKind.REGISTRY, "Блок или предмет", "Регистрация в коде", Icons.Rounded.Add),
        Tool(CreateKind.PRESET, "Заготовки", "Руда, еда, плиты, ступени", Icons.Rounded.AutoAwesome),
        Tool(CreateKind.MOB, "Моб", "Из модели Blockbench", Icons.Rounded.Extension),
    ),
    "Правила игры" to listOf(
        Tool(CreateKind.RECIPE, "Рецепт", "Верстак, печь, кузница", Icons.Rounded.Description),
        Tool(CreateKind.LOOT, "Лут-таблица", "Что выпадает из блока", Icons.Rounded.Inventory2),
        Tool(CreateKind.TAG, "Теги", "Группы блоков и предметов", Icons.Rounded.Tag),
        Tool(CreateKind.ADVANCEMENT, "Достижение", "Цели для игрока", Icons.Rounded.EmojiEvents),
    ),
    "Внешний вид" to listOf(
        Tool(CreateKind.TEXTURE, "Текстуры", "Пиксельный редактор", Icons.Rounded.Brush),
        Tool(CreateKind.MODEL, "Модель", "Блока или предмета", Icons.Rounded.ViewInAr),
        Tool(CreateKind.IMPORT, "Импорт", "Готовые модели и картинки", Icons.Rounded.Download),
    ),
    "Код" to listOf(
        Tool(CreateKind.MIXIN, "Mixin", "Изменить поведение игры", Icons.Rounded.Code),
    ),
)

@Composable
internal fun Workshop(onClose: () -> Unit, onPick: (CreateKind) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ToolSurface(onClose) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text("Мастерская", style = MaterialTheme.typography.headlineLarge)
                }
                SECTIONS.forEachIndexed { section, (title, tools) ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(title, Modifier.padding(top = Spacing.s), style = MaterialTheme.typography.titleLarge)
                    }
                    items(tools) { tool -> ToolCard(tool, section) { onPick(tool.kind) } }
                }
            }
        }
    }
}

@Composable
private fun ToolCard(tool: Tool, section: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val (container, content) = when (section % 3) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        else -> colors.tertiaryContainer to colors.onTertiaryContainer
    }
    val shape = when (section) {
        0 -> Badges.cookie()
        1 -> Badges.clover()
        2 -> Badges.flower()
        else -> Badges.sunny()
    }
    Surface(
        onClick = onClick, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow,
        border = cardBorder(), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.heightIn(min = 150.dp).padding(Spacing.l)) {
            ShapeBadge(tool.icon, container, content, shape = shape, size = 56.dp)
            Spacer(Modifier.height(Spacing.m))
            Text(tool.title, style = MaterialTheme.typography.titleMedium)
            Text(tool.text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
