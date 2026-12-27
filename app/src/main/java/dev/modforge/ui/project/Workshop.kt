package dev.modforge.ui.project

import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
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
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tune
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
import dev.modforge.ui.theme.Spacing

private class Tool(val kind: CreateKind, val title: String, val text: String, val icon: ImageVector)

private val SECTIONS = listOf(
    tr("Игровые вещи", "Game content") to listOf(
        Tool(CreateKind.REGISTRY, tr("Блок или предмет", "Block or item"), tr("Регистрация в коде", "Registration in code"), Icons.Rounded.Add),
        Tool(CreateKind.PRESET, tr("Заготовки", "Presets"), tr("Руда, еда, плиты, ступени", "Ore, food, slabs, stairs"), Icons.Rounded.AutoAwesome),
        Tool(CreateKind.MOB, tr("Моб", "Mob"), tr("Из модели Blockbench", "From a Blockbench model"), Icons.Rounded.Extension),
    ),
    tr("Правила игры", "Game rules") to listOf(
        Tool(CreateKind.RECIPE, tr("Рецепт", "Recipe"), tr("Верстак, печь, кузница", "Crafting, furnace, smithing"), Icons.Rounded.Description),
        Tool(CreateKind.LOOT, tr("Лут-таблица", "Loot table"), tr("Что выпадает из блока", "What a block drops"), Icons.Rounded.Inventory2),
        Tool(CreateKind.TAG, tr("Теги", "Tags"), tr("Группы блоков и предметов", "Block and item groups"), Icons.Rounded.Tag),
        Tool(CreateKind.ADVANCEMENT, tr("Достижение", "Advancement"), tr("Цели для игрока", "Goals for the player"), Icons.Rounded.EmojiEvents),
    ),
    tr("Внешний вид", "Appearance") to listOf(
        Tool(CreateKind.TEXTURE, tr("Текстуры", "Textures"), tr("Пиксельный редактор", "Pixel editor"), Icons.Rounded.Brush),
        Tool(CreateKind.MODEL, tr("Модель", "Model"), tr("Блока или предмета", "For a block or item"), Icons.Rounded.ViewInAr),
        Tool(CreateKind.IMPORT, tr("Импорт", "Import"), tr("Готовые модели и картинки", "Ready-made models and images"), Icons.Rounded.Download),
    ),
    tr("Код", "Code") to listOf(
        Tool(CreateKind.MIXIN, "Mixin", tr("Изменить поведение игры", "Change game behavior"), Icons.Rounded.Code),
    ),
    tr("О моде", "About the mod") to listOf(
        Tool(CreateKind.META, tr("Метаданные", "Metadata"), tr("Версия, автор, значок", "Version, author, icon"), Icons.Rounded.Tune),
        Tool(CreateKind.LANG, tr("Название в игре", "In-game name"), tr("Переводы (lang)", "Translations (lang)"), Icons.Rounded.Language),
    ),
)

@Composable
internal fun Workshop(onClose: () -> Unit, onPick: (CreateKind) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Мастерская", "Workshop"), onClose) { insets ->
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                modifier = Modifier.fillMaxSize().padding(insets),
                contentPadding = PaddingValues(Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.m),
                verticalArrangement = Arrangement.spacedBy(Spacing.m),
            ) {
                SECTIONS.forEachIndexed { section, (title, tools) ->
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(title, Modifier.padding(top = Spacing.s), style = MaterialTheme.typography.titleLargeEmphasized)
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
        onClick = onClick, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.heightIn(min = 150.dp).padding(Spacing.l)) {
            ShapeBadge(tool.icon, container, content, shape = shape, size = 56.dp)
            Spacer(Modifier.height(Spacing.m))
            Text(tool.title, style = MaterialTheme.typography.titleMedium)
            Text(tool.text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}
