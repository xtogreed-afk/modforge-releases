package dev.modforge.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.modforge.R
import dev.modforge.build.BuildNotifier
import dev.modforge.net.Http
import dev.modforge.support.SupportStore
import dev.modforge.tr
import dev.modforge.ui.components.Badges
import dev.modforge.ui.components.ShapeBadge

object PaymentWatch {
    var version by mutableIntStateOf(0)
    var celebrate by mutableStateOf<String?>(null)
    var checking by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)

    fun start(context: Context) {
        runCatching { context.startForegroundService(Intent(context, PaymentService::class.java)) }
            .onFailure { status = tr("Не удалось запустить проверку", "Couldn't start the check") }
    }
}

class PaymentService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private var working = false

    @Volatile
    private var attemptsLeft = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CH_WAIT, tr("Ожидание оплаты", "Waiting for payment"), NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(this, CH_WAIT)
            .setSmallIcon(R.drawable.ic_stat_build)
            .setContentTitle(tr("Жду оплату", "Waiting for your payment"))
            .setContentText(tr("Подписка включится сама", "The subscription will turn on by itself"))
            .setProgress(0, 0, true)
            .setContentIntent(BuildNotifier.openApp(this))
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID_WAIT, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(ID_WAIT, notification)
        attemptsLeft = ATTEMPTS
        if (!working) {
            working = true
            kotlin.concurrent.thread { watch() }
        }
        return START_NOT_STICKY
    }

    private fun watch() {
        val store = SupportStore(applicationContext)
        while (attemptsLeft > 0) {
            attemptsLeft--
            main.post { PaymentWatch.checking = true }
            val result = runCatching { store.syncPayments({ Http.get(it, timeoutMs = 15_000) }) }
            val found = result.getOrDefault(false)
            val until = if (found) store.activeUntilSec() else null
            main.post {
                PaymentWatch.checking = false
                PaymentWatch.status = when {
                    found -> null
                    result.isFailure -> tr("Не удалось проверить: нет связи с сетью TON", "Couldn't check: the TON network is unreachable")
                    else -> tr("Оплата пока не найдена", "Payment not found yet")
                }
            }
            if (until != null) {
                activated(until)
                break
            }
            if (!store.awaitingPayment || attemptsLeft <= 0) break
            Thread.sleep(PAUSE_MS)
        }
        main.post {
            working = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun activated(untilSec: Long) {
        SubscriptionReminder.schedule(applicationContext, justActivated = true)
        val date = java.text.DateFormat.getDateInstance().format(java.util.Date(untilSec * 1000))
        val text = tr("Подписка активна до $date", "Subscription active until $date")
        main.post {
            PaymentWatch.celebrate = text
            PaymentWatch.version++
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(CH_DONE, tr("Оплата получена", "Payment received"), NotificationManager.IMPORTANCE_HIGH).apply { enableVibration(true) },
            )
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        try {
            manager.notify(
                ID_DONE,
                NotificationCompat.Builder(this, CH_DONE)
                    .setSmallIcon(R.drawable.ic_stat_build)
                    .setContentTitle(tr("Оплата получена", "Payment received"))
                    .setContentText(text)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setContentIntent(BuildNotifier.openApp(this))
                    .build(),
            )
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val CH_WAIT = "payment_wait"
        const val CH_DONE = "payment_done"
        const val ID_WAIT = 4506
        const val ID_DONE = 4507
        const val ATTEMPTS = 60
        const val PAUSE_MS = 10_000L
    }
}

@Composable
fun PaymentDialog() {
    val text = PaymentWatch.celebrate ?: return
    AlertDialog(
        onDismissRequest = { PaymentWatch.celebrate = null },
        icon = {
            ShapeBadge(
                Icons.Rounded.Check,
                container = MaterialTheme.colorScheme.primaryContainer,
                content = MaterialTheme.colorScheme.onPrimaryContainer,
                size = 72.dp,
                shape = Badges.cookie(),
            )
        },
        title = { Text(tr("Оплата получена", "Payment received")) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { PaymentWatch.celebrate = null }) { Text(tr("Отлично", "Great")) } },
    )
}
