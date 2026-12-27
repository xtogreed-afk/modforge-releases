package dev.modforge.ui.home

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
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
        BuildPhase.Running -> tr("Идёт сборка: ", "Building: ") + ui.currentStep.ifBlank { tr("подготовка", "preparing") }
        BuildPhase.Failed -> tr("Последняя сборка упала", "Last build failed")
        BuildPhase.Cancelled -> tr("Сборку остановили", "Build stopped")
        BuildPhase.Success -> tr("Сборка готова", "Build ready")
        BuildPhase.Form -> when {
            status == null -> tr("Проверяю сборки…", "Checking builds…")
            builtAt == null -> tr("Готового jar на телефоне пока нет", "No built jar on this phone yet")
            else -> tr("Собран ", "Built ") + DateUtils.getRelativeTimeSpanString(
                builtAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
            )
        }
    }
    val changed = status?.changed ?: 0

    Surface(
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            Text(tr("Продолжить", "Continue"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModBadge(p, size = 72.dp, modifier = if (BadgeSource.fromContinue) Modifier.sharedBadge(id) else Modifier)
                Spacer(Modifier.width(Spacing.l))
                Column(Modifier.weight(1f)) {
                    Text(
                        p.config.modName, style = MaterialTheme.typography.headlineSmallEmphasized,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${p.loaderName} ${p.config.mcVersion}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                if (changed > 0) tr("$build · изменений с отправки: $changed", "$build · changes since push: $changed") else build,
                style = MaterialTheme.typography.bodyMedium,
                color = if (phase == BuildPhase.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (phase == BuildPhase.Running) WaveProgress(ui.progress)
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                Button(shapes = ButtonDefaults.shapes(), onClick = onOpen, modifier = Modifier.weight(1f)) { Text(tr("Открыть", "Open")) }
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onBuild, modifier = Modifier.weight(1f)) { Text(tr("Собрать", "Build")) }
            }
        }
    }
}
