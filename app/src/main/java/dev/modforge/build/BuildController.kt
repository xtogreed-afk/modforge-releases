package dev.modforge.build

import dev.modforge.tr
import dev.modforge.Stats
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import dev.modforge.ui.project.JarExport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

object BuildController {
    val ui = BuildUiState()
    var modId by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    val running: Boolean get() = ui.phase == BuildPhase.Running

    fun start(
        ctx: Context,
        modId: String,
        project: File,
        outDir: File,
        cfg: RemoteConfig,
        onAuthExpired: () -> Unit,
    ) {
        if (running) return
        val app = ctx.applicationContext
        val pending = PendingBuild.file(app.filesDir)
        pending.delete()
        val startedAt = System.currentTimeMillis()
        track(app, modId, startedAt, onAuthExpired) {
            RemoteBuilder.build(
                project, modId, cfg, outDir, ui,
                onPushed = { SyncSnapshot.save(SyncSnapshot.file(app.filesDir, modId), it) },
                onCommit = { sha ->
                    PendingBuild(
                        modId, cfg.owner, cfg.repo, cfg.branch, sha,
                        project.absolutePath, outDir.absolutePath, startedAt,
                    ).save(pending)
                },
            )
        }
    }

    fun resume(ctx: Context) {
        if (running) return
        val app = ctx.applicationContext
        val file = PendingBuild.file(app.filesDir)
        val p = PendingBuild.load(file) ?: return
        if (p.expired(System.currentTimeMillis())) { file.delete(); return }
        val settings = BuildSettings(app)
        val token = settings.token
        if (token.isBlank()) return
        track(app, p.modId, p.startedAt, onAuthExpired = { settings.signOut() }) {
            ui.log(LogLine(tr("Подключаюсь к сборке ${p.sha.take(7)}", "Connecting to build ${p.sha.take(7)}"), Level.STEP, System.currentTimeMillis()))
            RemoteBuilder.follow(
                File(p.projectDir), p.modId, RemoteConfig(p.owner, p.repo, p.branch, token),
                p.sha, File(p.outDir), ui,
            )
        }
    }

    private fun track(
        app: Context,
        modId: String,
        startedAt: Long,
        onAuthExpired: () -> Unit,
        work: suspend () -> BuildOutcome,
    ) {
        val pending = PendingBuild.file(app.filesDir)
        this.modId = modId
        ui.reset()
        ui.startedAt = startedAt
        ui.phase = BuildPhase.Running
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.cancel(BuildNotifier.ID_RESULT)
        runCatching { ContextCompat.startForegroundService(app, Intent(app, BuildService::class.java)) }

        fun now() = System.currentTimeMillis()
        fun announce() {
            BuildNotifier.ensureChannels(app)
            nm.notify(BuildNotifier.ID_RESULT, BuildNotifier.result(app, ui, modId))
        }
        fun fail(text: String?) {
            ui.error = text
            ui.log(LogLine(text.orEmpty(), Level.ERROR, now()))
            ui.finish(BuildPhase.Failed)
            announce()
        }

        Stats.event(app, "build_started")
        job = scope.launch {
            try {
                val o = work()
                pending.delete()
                mainJar(o.jars)?.let { jar ->
                    runCatching { withContext(Dispatchers.IO) { JarExport.toDownloads(app, jar) } }
                        .onSuccess { path ->
                            ui.savedTo = path
                            if (path != null) ui.log(LogLine(tr("Jar сохранён: $path", "Jar saved: $path"), Level.STEP, now()))
                        }
                        .onFailure { ui.log(LogLine(tr("Не удалось сохранить jar в Загрузки: ${it.message}", "Couldn't save the jar to Downloads: ${it.message}"), Level.WARN, now())) }
                }
                ui.outcome = o
                Stats.event(app, "build_finished", "result" to if (o.success) "success" else "failed")
                ui.finish(if (o.success) BuildPhase.Success else BuildPhase.Failed)
                announce()
            } catch (e: CancellationException) {
                pending.delete()
                ui.log(LogLine(tr("Остановлено", "Stopped"), Level.WARN, now()))
                ui.finish(BuildPhase.Cancelled)
                throw e
            } catch (e: AuthExpiredException) {
                onAuthExpired()
                fail(e.message)
            } catch (e: NetworkException) {
                fail(e.message)
            } catch (e: BuildException) {
                pending.delete()
                fail(e.message)
            } catch (e: Exception) {
                pending.delete()
                fail(tr("Сбой: ${e.message ?: e.javaClass.simpleName}", "Failure: ${e.message ?: e.javaClass.simpleName}"))
            }
        }
    }

    fun stop() { job?.cancel() }

    private fun mainJar(jars: List<File>) =
        jars.firstOrNull { !it.name.endsWith("-sources.jar") && !it.name.endsWith("-dev.jar") } ?: jars.firstOrNull()
}
