package dev.modforge.build

import dev.modforge.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.snapshotFlow
import androidx.core.app.NotificationCompat
import dev.modforge.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

class BuildService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var watcher: Job? = null

    private data class Snap(val phase: BuildPhase, val pct: Int, val step: String)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            BuildController.stop()
            if (!BuildController.running) stopSelf()
            return START_NOT_STICKY
        }
        BuildNotifier.ensureChannels(this)
        val nm = getSystemService(NotificationManager::class.java)
        val first = BuildNotifier.progress(this, BuildController.ui, BuildController.modId, alert = watcher == null)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(BuildNotifier.ID_PROGRESS, first, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(BuildNotifier.ID_PROGRESS, first)
        }
        if (watcher == null) {
            var shownStep = BuildController.ui.currentStep
            val ui = BuildController.ui
            watcher = scope.launch {
                snapshotFlow { Snap(ui.phase, (ui.progress * 100).toInt(), ui.currentStep) }
                    .distinctUntilChanged()
                    .collect { s ->
                        if (s.phase == BuildPhase.Running) {
                            val newStep = s.step.isNotBlank() && s.step != shownStep
                            if (newStep) shownStep = s.step
                            nm.notify(BuildNotifier.ID_PROGRESS, BuildNotifier.progress(this@BuildService, ui, BuildController.modId, alert = newStep))
                        } else {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        }
                    }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "dev.modforge.build.STOP"
    }
}

object BuildNotifier {
    const val CH_PROGRESS = "build_progress_push"
    const val CH_RESULT = "build_result_push"
    const val ID_PROGRESS = 4101
    const val ID_RESULT = 4102

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, tr("Ход сборки", "Build progress"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Прогресс сборки мода на GitHub", "Progress of the mod build on GitHub")
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, tr("Итог сборки", "Build result"), NotificationManager.IMPORTANCE_HIGH).apply {
                description = tr("Мод собран или сборка не удалась", "Mod built or build failed")
                enableVibration(true)
            },
        )
    }

    internal fun openApp(ctx: Context, modId: String? = null): PendingIntent {
        val i = Intent(ctx, dev.modforge.MainActivity::class.java)
            .apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP }
        if (modId != null) i.putExtra(OpenBuild.EXTRA, modId)
        return PendingIntent.getActivity(ctx, if (modId == null) 0 else 2, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun progress(ctx: Context, ui: BuildUiState, modId: String, alert: Boolean): Notification {
        val pct = (ui.progress * 100).toInt().coerceIn(0, 100)
        val stop = PendingIntent.getService(
            ctx, 1,
            Intent(ctx, BuildService::class.java).setAction(BuildService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(ctx, CH_PROGRESS).setPriority(NotificationCompat.PRIORITY_HIGH).setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setSmallIcon(R.drawable.ic_stat_build)
            .setContentTitle(tr("Сборка мода $modId", "Building mod $modId"))
            .setContentText(ui.currentStep.ifBlank { tr("Подготовка", "Preparing") })
            .setSubText("$pct%")
            .setProgress(100, pct, ui.stepList.isEmpty())
            .setWhen(ui.startedAt.takeIf { it > 0 } ?: System.currentTimeMillis())
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(!alert)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(ctx))
            .addAction(0, tr("Остановить", "Stop"), stop)
            .build()
    }

    fun result(ctx: Context, ui: BuildUiState, modId: String): Notification {
        val ok = ui.phase == BuildPhase.Success
        val text = if (ok) ui.savedTo?.let { tr("Сохранено: $it", "Saved: $it") }
            ?: tr("Jar не сохранён в «Загрузки»: откройте окно сборки и сохраните вручную", "Jar wasn't saved to Downloads: open the build window and save it manually")
        else ui.outcome?.failure ?: ui.error ?: tr("Сборка не удалась", "Build failed")
        val took = formatElapsed(ui.endedAt - ui.startedAt)
        return NotificationCompat.Builder(ctx, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_build)
            .setContentTitle(if (ok) tr("Мод собран", "Mod built") else tr("Сборка не удалась", "Build failed"))
            .setContentText(text)
            .setSubText(tr("за $took", "in $took"))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setWhen(ui.endedAt)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(openApp(ctx, modId))
            .build()
    }
}
