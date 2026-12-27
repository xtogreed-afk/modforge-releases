package dev.modforge.ui.project

import dev.modforge.tr
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.modforge.build.AuthExpiredException
import dev.modforge.build.BuildException
import dev.modforge.build.BuildListener
import dev.modforge.build.BuildSettings
import dev.modforge.build.LatestJar
import dev.modforge.build.LogLine
import dev.modforge.build.RemoteBuilder
import dev.modforge.build.RemoteConfig
import dev.modforge.build.StepState
import dev.modforge.build.SyncDiff
import dev.modforge.build.SyncSnapshot
import dev.modforge.build.formatSize
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class RepoState(
    val modId: String, val settings: BuildSettings,
    val projectDir: File, val snapshotFile: File, val outDir: File, val safetyDir: File,
) {
    fun repoText(): String =
        settings.repoFor(modId).ifBlank { if (settings.login.isNotBlank()) "${settings.login}/modforge-$modId" else "" }

    fun remoteConfig(): RemoteConfig? {
        val parsed = RemoteConfig.parseRepo(repoText())
        if (settings.token.isBlank() || parsed == null) return null
        return RemoteConfig(
            parsed.first, parsed.second, settings.branch, settings.token,
            createIfMissing = settings.login.isNotBlank() && parsed.first.equals(settings.login, ignoreCase = true),
        )
    }
}

@Composable
internal fun BuildExtras(st: RepoState, onRestored: () -> Unit, onSignedOut: () -> Unit) {
    var syncTick by remember { mutableStateOf(0) }
    val diff by produceState<SyncDiff?>(null, st.projectDir, syncTick) {
        value = withContext(Dispatchers.IO) { SyncSnapshot.diff(st.projectDir, st.snapshotFile) }
    }
    val d = diff
    val (title, sub) = when {
        d == null -> tr("Считаю изменения…", "Counting changes…") to null
        !d.everSent -> tr("Проект ещё не отправлялся", "Project not pushed yet") to tr("Файлов: ${d.total}", "Files: ${d.total}")
        d.changed == 0 -> tr("Всё отправлено", "Everything is pushed") to tr("С прошлой отправки изменений нет", "No changes since last push")
        else -> tr("Изменений с прошлой отправки: ${d.changed}", "Changes since last push: ${d.changed}") to listOfNotNull(
            d.modified.takeIf { it > 0 }?.let { tr("изменено $it", "$it modified") },
            d.added.takeIf { it > 0 }?.let { tr("новых $it", "$it new") },
            d.removed.takeIf { it > 0 }?.let { tr("удалено $it", "$it deleted") },
        ).joinToString(", ")
    }
    Column(Modifier.fillMaxWidth()) {
        SheetRow(Icons.Rounded.Edit, title, sub)
        PushOnlyBlock(st, enabled = true, onPushed = { syncTick++ }, onSignedOut = onSignedOut)
        LatestJarBlock(st, enabled = true, onSignedOut = onSignedOut)
        HistoryBlock(st, enabled = true, onRestored = { onRestored(); syncTick++ })
    }
}

@Composable
private fun PushOnlyBlock(st: RepoState, enabled: Boolean, onPushed: () -> Unit, onSignedOut: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var stage by remember { mutableStateOf("") }

    fun send() {
        if (busy) return
        busy = true
        message = null
        stage = tr("Подключаюсь к GitHub", "Connecting to GitHub")
        scope.launch {
            val s = st.settings
            message = try {
                val parsed = RemoteConfig.parseRepo(st.repoText())
                if (s.token.isBlank() || parsed == null) throw BuildException(tr("Нужен вход в GitHub и репозиторий", "GitHub sign-in and a repository are required"))
                val cfg = RemoteConfig(
                    parsed.first, parsed.second, s.branch, s.token,
                    createIfMissing = s.login.isNotBlank() && parsed.first.equals(s.login, ignoreCase = true),
                )
                val listener = object : BuildListener {
                    override fun log(line: LogLine) { stage = line.text }
                    override fun logAll(lines: List<LogLine>) {}
                    override fun steps(steps: List<StepState>) {}
                }
                val p = RemoteBuilder.pushOnly(st.projectDir, st.modId, cfg, listener, onPushed = { SyncSnapshot.save(st.snapshotFile, it) })
                onPushed()
                when {
                    !p.committed -> tr("Репозиторий уже совпадает с проектом, отправлять нечего", "The repository already matches the project, nothing to push")
                    p.changed >= 0 -> tr("Отправлено: коммит ${p.sha.take(7)} в ${cfg.branch}, изменений: ${p.changed}. Сборка не запускалась", "Pushed: commit ${p.sha.take(7)} to ${cfg.branch}, changes: ${p.changed}. No build started")
                    else -> tr("Отправлено: коммит ${p.sha.take(7)} в ${cfg.branch}. Сборка не запускалась", "Pushed: commit ${p.sha.take(7)} to ${cfg.branch}. No build started")
                }
            } catch (e: AuthExpiredException) {
                s.signOut()
                onSignedOut()
                tr("Сессия GitHub истекла, войдите заново", "GitHub session expired, sign in again")
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                e.message ?: tr("Не вышло отправить", "Push failed")
            }
            busy = false
        }
    }

    val sub = if (busy) stage else message ?: tr("Коммит с меткой [skip ci]: репозиторий обновится, сборка не запустится", "[skip ci] commit: updates the repository without starting a build")
    SheetRow(Icons.Rounded.Upload, tr("Отправить без сборки", "Push without building"), sub, enabled = enabled && !busy, onClick = ::send)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
}

@Composable
private fun LatestJarBlock(st: RepoState, enabled: Boolean, onSignedOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var forSaveAs by remember { mutableStateOf<File?>(null) }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/java-archive")) { uri ->
        val f = forSaveAs
        if (uri != null && f != null) {
            message = try {
                ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                tr("Сохранено: ${JarExport.cleanName(f)}", "Saved: ${JarExport.cleanName(f)}")
            } catch (e: java.io.IOException) {
                tr("Не сохранилось: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }
    val local = remember(busy, message) { LatestJar.local(st.outDir) }

    fun grab() {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            var note = ""
            var jar: File? = null
            var fromGitHub = false
            val s = st.settings
            val parsed = RemoteConfig.parseRepo(st.repoText())
            if (s.token.isNotBlank() && parsed != null) {
                try {
                    val r = LatestJar.fetch(RemoteConfig(parsed.first, parsed.second, s.branch, s.token), st.modId, st.outDir)
                    jar = r.jar
                    fromGitHub = !r.fromCache
                } catch (e: AuthExpiredException) {
                    s.signOut()
                    onSignedOut()
                    note = tr("Сессия GitHub истекла, войдите заново", "GitHub session expired, sign in again")
                } catch (e: BuildException) {
                    note = e.message ?: tr("Не вышло связаться с GitHub", "Couldn't reach GitHub")
                }
            } else {
                note = tr("Нет входа в GitHub или не указан репозиторий", "Not signed in to GitHub or no repository set")
            }
            if (jar == null) jar = LatestJar.local(st.outDir)?.also { note = tr("$note. Взял последний скачанный", "$note. Using the last downloaded one") }
            val j = jar
            if (j == null) {
                message = tr("$note. Готовых jar на телефоне нет", "$note. No built jar on this phone")
            } else {
                message = try {
                    val shown = withContext(Dispatchers.IO) { JarExport.toDownloads(ctx, j) }
                    val how = if (fromGitHub) tr("скачан с GitHub", "downloaded from GitHub") else tr("уже был на телефоне", "was already on the phone")
                    if (shown == null) {
                        forSaveAs = j
                        saveAs.launch(JarExport.cleanName(j))
                        tr("Выберите, куда сохранить ${JarExport.cleanName(j)}", "Choose where to save ${JarExport.cleanName(j)}")
                    } else {
                        (if (note.isBlank()) "" else "$note. ") + tr("Готово: $shown ($how)", "Done: $shown ($how)")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    tr("Не сохранилось: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
                }
            }
            busy = false
        }
    }

    val sub = message ?: local?.let {
        val ago = android.text.format.DateUtils.getRelativeTimeSpanString(
            it.lastModified(), System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS,
        )
        tr("На телефоне: ${JarExport.cleanName(it)} · ${formatSize(it.length())} · $ago", "On phone: ${JarExport.cleanName(it)} · ${formatSize(it.length())} · $ago")
    } ?: tr("Скачается из последней успешной сборки на GitHub", "Will be downloaded from the last successful GitHub build")
    SheetRow(Icons.Rounded.Download, tr("Забрать последний jar в Загрузки", "Get last jar into Downloads"), sub, enabled = enabled && !busy, onClick = ::grab)
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp))
}
