package dev.modforge.ui.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.ModForgeApp
import dev.modforge.build.BuildController
import dev.modforge.build.BuildPhase
import dev.modforge.build.LatestJar
import dev.modforge.build.SyncSnapshot
import dev.modforge.data.ProjectMeta
import dev.modforge.ui.components.BadgeSource
import dev.modforge.ui.components.sharedBadge
import dev.modforge.ui.components.WaveProgress
import dev.modforge.ui.components.cardBorder
import dev.modforge.ui.theme.Spacing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private class Status(val builtAt: Long?, val changed: Int)

@Composable
fun ContinueCard(p: ProjectMeta, onOpen: () -> Unit, onBuild: () -> Unit) {
    val context = LocalContext.current.applicationContext as ModForgeApp
    val id = p.config.modId
    val status by produceState<Status?>(null, id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val builds = File(context.getExternalFilesDir(null) ?: context.filesDir, "builds/$id")
                val diff = SyncSnapshot.diff(context.repo.projectDir(id), SyncSnapshot.file(context.filesDir, id))
                Status(LatestJar.local(builds)?.lastModified(), if (diff.everSent) diff.changed else 0)
            }.getOrNull()
        }
    }

    val ui = BuildController.ui
    val phase = if (BuildController.modId == id) ui.phase else BuildPhase.Form
    val builtAt = status?.builtAt
    val build = when (phase) {
        BuildPhase.Running -> "Идёт сборка: " + ui.currentStep.ifBlank { "подготовка" }
        BuildPhase.Failed -> "Последняя сборка упала"
        BuildPhase.Cancelled -> "Сборку остановили"
        BuildPhase.Success -> "Сборка готова"
        BuildPhase.Form -> when {
            status == null -> "Проверяю сборки…"
            builtAt == null -> "Готового jar на телефоне пока нет"
            else -> "Собран " + DateUtils.getRelativeTimeSpanString(
                builtAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            )
        }
    }
    val changed = status?.changed ?: 0

    Surface(
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = cardBorder(), modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text("Продолжить", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModBadge(p, size = 72.dp, modifier = if (BadgeSource.fromContinue) Modifier.sharedBadge(id) else Modifier)
                Spacer(Modifier.width(Spacing.l))
                Column(Modifier.weight(1f)) {
                    Text(
                        p.config.modName, style = MaterialTheme.typography.headlineSmall,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${p.loaderName} ${p.config.mcVersion}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                if (changed > 0) "$build · изменений с отправки: $changed" else build,
                style = MaterialTheme.typography.bodyMedium,
                color = if (phase == BuildPhase.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (phase == BuildPhase.Running) WaveProgress(ui.progress)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(onClick = onOpen, modifier = Modifier.weight(1f)) { Text("Открыть") }
                FilledTonalButton(onClick = onBuild, modifier = Modifier.weight(1f)) { Text("Сборка") }
            }
        }
    }
}
