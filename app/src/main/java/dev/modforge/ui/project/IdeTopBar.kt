package dev.modforge.ui.project

import dev.modforge.ui.components.tourTarget
import androidx.compose.foundation.layout.fillMaxWidth
import dev.modforge.ui.components.WaveProgress
import dev.modforge.tr
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuOpen
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IdeTopBar(
    title: String,
    subtitle: String?,
    buildState: Pair<String, Float>?,
    indexProgress: Float?,
    onBack: () -> Unit,
    onFiles: () -> Unit,
    onPalette: () -> Unit,
    buildRunning: Boolean,
    buildProgress: () -> Float,
    onRun: () -> Unit,
    onRunSettings: () -> Unit,
) {
    Column {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onFiles, modifier = Modifier.tourTarget("ide_files")) {
                    Icon(Icons.AutoMirrored.Rounded.MenuOpen, tr("Файлы проекта", "Project files"))
                }
                Column(Modifier.weight(1f, fill = false)) {
                    Text(
                        title,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                    val bs = buildState
                    val p = indexProgress
                    if (bs != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${bs.first} ${(bs.second * 100).toInt()}%",
                                style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else if (p != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                tr("Индексация ${(p * 100).toInt()}%", "Indexing ${(p * 100).toInt()}%"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    } else {
                        subtitle?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        actions = {
            Box(
                Modifier.tourTarget("ide_run").size(48.dp).clip(CircleShape).combinedClickable(
                    role = Role.Button,
                    onClickLabel = if (buildRunning) tr("Показать сборку", "Show build") else tr("Собрать мод", "Build mod"),
                    onLongClickLabel = tr("Настройки сборки", "Build settings"),
                    onLongClick = onRunSettings,
                    onClick = onRun,
                ),
                contentAlignment = Alignment.Center,
            ) {
                if (buildRunning) {
                    CircularProgressIndicator(progress = buildProgress, modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                }
                Icon(
                    Icons.Rounded.PlayArrow,
                    if (buildRunning) tr("Идёт сборка", "Build in progress") else tr("Собрать мод", "Build mod"),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            IconButton(onClick = onPalette, modifier = Modifier.tourTarget("ide_palette")) {
                Icon(Icons.Rounded.Bolt, tr("Командная палитра: файлы и действия", "Command palette: files and actions"))
            }
        },
    )
    val line = buildState?.second ?: if (buildRunning) buildProgress() else indexProgress
    if (line != null) WaveProgress(line, Modifier.fillMaxWidth())
    }
}
