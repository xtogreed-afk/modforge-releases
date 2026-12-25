package dev.modforge.build

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
        this.modId = modId
        ui.reset()
        ui.startedAt = System.currentTimeMillis()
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

        job = scope.launch {
            try {
                val o = RemoteBuilder.build(
                    project, modId, cfg, outDir, ui,
                    onPushed = { SyncSnapshot.save(SyncSnapshot.file(app.filesDir, modId), it) },
                )
                ui.outcome = o
                ui.finish(if (o.success) BuildPhase.Success else BuildPhase.Failed)
                announce()
            } catch (e: CancellationException) {
                ui.log(LogLine("Остановлено", Level.WARN, now()))
                ui.finish(BuildPhase.Cancelled)
                throw e
            } catch (e: AuthExpiredException) {
                onAuthExpired()
                fail(e.message)
            } catch (e: BuildException) {
                fail(e.message)
            } catch (e: Exception) {
                fail("Сбой: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun stop() { job?.cancel() }
}
