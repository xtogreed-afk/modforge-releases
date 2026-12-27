package dev.modforge.ui.support

import androidx.compose.material3.ButtonDefaults
import dev.modforge.L10n
import dev.modforge.tr
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.modforge.net.Http
import dev.modforge.support.SupportChain
import dev.modforge.support.SupportConfig
import dev.modforge.support.SupportKey
import dev.modforge.support.SupportPay
import dev.modforge.support.SupportStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DAY_SEC = 86_400L

internal fun daysLeft(untilSec: Long, nowSec: Long): Long = ((untilSec - nowSec + DAY_SEC - 1) / DAY_SEC).coerceAtLeast(0)

internal fun daysWord(n: Long): String {
    if (L10n.en) return if (n == 1L) "day" else "days"
    val m100 = n % 100
    if (m100 in 11L..14L) return tr("дней", "days")
    return when (n % 10) {
        1L -> tr("день", "day")
        2L, 3L, 4L -> tr("дня", "days")
        else -> tr("дней", "days")
    }
}

private fun dateText(sec: Long): String = java.text.DateFormat.getDateInstance().format(java.util.Date(sec * 1000))

private fun copyText(ctx: Context, label: String, text: String) {
    runCatching {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, tr("Скопировано", "Copied"), Toast.LENGTH_SHORT).show()
    }
}

private fun openLink(ctx: Context, url: String): Boolean = try {
    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(onBack: () -> Unit, handleBack: Boolean = true) {
    val ctx = LocalContext.current
    val store = remember { SupportStore(ctx) }
    var code by remember { mutableStateOf(store.code) }
    var until by remember { mutableStateOf(store.activeUntilSec()) }
    var nowSec by remember { mutableLongStateOf(store.nowSec()) }
    var tariff by remember { mutableStateOf(SupportConfig.tariffs.first()) }
    var waiting by remember { mutableStateOf(store.awaitingPayment) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var checkNow by remember { mutableIntStateOf(0) }
    var manual by remember { mutableStateOf(false) }
    var oldKey by remember { mutableStateOf(false) }
    var keyText by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    val expiring = until?.let { daysLeft(it, nowSec) <= 5 } ?: false
    var showPay by remember { mutableStateOf(until == null || expiring) }

    BackHandler(enabled = handleBack, onBack = onBack)

    LaunchedEffect(checkNow, code) {
        var attempt = 0
        while (waiting || (checkNow > 0 && attempt == 0)) {
            checking = true
            val result = withContext(Dispatchers.IO) { runCatching { store.syncPayments({ Http.get(it, timeoutMs = 15_000) }) } }
            checking = false
            nowSec = store.nowSec()
            if (result.getOrDefault(false)) {
                until = store.activeUntilSec()
                showPay = false
                waiting = false
                status = null
                dev.modforge.notify.SubscriptionReminder.schedule(ctx, justActivated = true)
                until?.let { Toast.makeText(ctx, tr("Подписка активна до ${dateText(it)}", "Subscription active until ${dateText(it)}"), Toast.LENGTH_LONG).show() }
                break
            }
            status = if (result.isFailure) tr("Не удалось проверить: нет связи с сетью TON. Повторю.", "Couldn't check: the TON network is unreachable. Will retry.")
            else tr("Оплата пока не найдена. Обычно она появляется за пару минут.", "Payment not found yet. It usually shows up within a couple of minutes.")
            attempt++
            if (!waiting || attempt >= 40) break
            kotlinx.coroutines.delay(15_000)
        }
    }

    fun startWaiting() {
        store.paymentStarted()
        waiting = true
        checkNow++
    }

    fun tryActivate(text: String) {
        when (val r = store.activate(text)) {
            is SupportKey.Result.Ok -> {
                until = store.activeUntilSec()
                dev.modforge.notify.SubscriptionReminder.schedule(ctx, justActivated = true)
                nowSec = store.nowSec()
                keyText = ""
                keyError = null
                showPay = false
                until?.let { Toast.makeText(ctx, tr("Подписка активна до ${dateText(it)}", "Subscription active until ${dateText(it)}"), Toast.LENGTH_LONG).show() }
            }
            is SupportKey.Result.Bad -> keyError = r.reason.text
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Поддержать проект", "Support the project")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, tr("Назад", "Back")) } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusCard(until, nowSec, expiring)

            BenefitsCard()

            if (until != null && !showPay) {
                OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { showPay = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("Продлить подписку", "Extend subscription")) }
            }

            if (showPay) {
                if (until != null) {
                    Text(
                        tr("Продление добавляется к остатку: оплаченные дни не сгорают.", "Extensions are added to the time left: paid days aren't lost."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StepCard(null, tr("Оплата в GRAM", "Pay with GRAM")) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SupportConfig.tariffs.reversed().forEach { item ->
                            FilterChip(selected = tariff.days == item.days, onClick = { tariff = item }, label = { Text("${item.days} ${daysWord(item.days.toLong())}") })
                        }
                    }
                    val comment = SupportChain.tag(code)
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            val ok = openLink(ctx, SupportPay.tonLink(SupportConfig.WALLET, tariff.nano, comment)) ||
                                openLink(ctx, SupportPay.webLink(SupportConfig.WALLET, tariff.nano, comment))
                            if (ok) startWaiting() else manual = true
                        },
                    ) { Text(tr("Оплатить ${SupportPay.formatGram(tariff.nano)} GRAM", "Pay ${SupportPay.formatGram(tariff.nano)} GRAM")) }
                    Text(
                        tr("Подписка включится сама, когда платёж появится в сети TON.", "The subscription turns on by itself once the payment appears on the TON network."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { manual = !manual }) { Text(tr("Оплатить вручную", "Pay manually")) }
                    if (manual) {
                        CopyLine(tr("Сумма, GRAM", "Amount, GRAM"), SupportPay.formatGram(tariff.nano), ctx)
                        CopyLine(tr("Адрес", "Address"), SupportConfig.WALLET, ctx)
                        CopyLine(tr("Комментарий (обязательно)", "Comment (required)"), comment, ctx)
                    }
                    if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                    status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    OutlinedButton(shapes = ButtonDefaults.shapes(), enabled = !checking, onClick = { startWaiting() }) { Text(tr("Я оплатил, проверить", "I've paid, check")) }
                }
            }

            TextButton(onClick = { oldKey = !oldKey }) { Text(tr("У меня есть ключ", "I have a key")) }
            if (oldKey) {
                StepCard(null, tr("Ключ", "Key")) {
                    OutlinedTextField(
                        value = keyText, onValueChange = { keyText = it; keyError = null },
                        label = { Text(tr("Ключ MFK1…", "MFK1… key")) }, modifier = Modifier.fillMaxWidth(),
                        minLines = 2, maxLines = 4, isError = keyError != null,
                        supportingText = { keyError?.let { Text(it) } },
                    )
                    Button(enabled = keyText.isNotBlank(), onClick = { tryActivate(keyText) }) { Text(tr("Активировать", "Activate")) }
                }
            }

            RecoveryCard(ctx, code) { entered ->
                val ok = store.restore(entered)
                if (ok) {
                    code = store.code
                    until = store.activeUntilSec()
                    showPay = until == null
                    checkNow++
                    Toast.makeText(ctx, tr("Код восстановлен, проверяю оплату", "Code restored, checking payments"), Toast.LENGTH_LONG).show()
                }
                ok
            }

            FaqBlock()
        }
    }
}

@Composable
private fun PayDetails(ctx: Context, nano: Long, code: String, note: String) {
    CopyLine(tr("Сумма, GRAM", "Amount, GRAM"), SupportPay.formatGram(nano), ctx)
    CopyLine(tr("Адрес", "Address"), SupportConfig.WALLET, ctx)
    CopyLine(tr("Комментарий (обязательно)", "Comment (required)"), code, ctx)
    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(
        shapes = ButtonDefaults.shapes(),
        onClick = {
            val ok = openLink(ctx, SupportPay.tonLink(SupportConfig.WALLET, nano, code)) ||
                openLink(ctx, SupportPay.webLink(SupportConfig.WALLET, nano, code))
            if (!ok) Toast.makeText(ctx, tr("Не нашёл кошелёк. Отправьте вручную по данным выше", "No wallet found. Send manually using the details above"), Toast.LENGTH_LONG).show()
        },
    ) { Text(tr("Открыть в кошельке", "Open in wallet")) }
    Text(
        tr("Бот проверяет оплату раз в минуту и пришлёт ключ в Telegram.", "The bot checks payments once a minute and sends the key in Telegram."),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun StatusCard(untilSec: Long?, nowSec: Long, expiring: Boolean) {
    val active = untilSec != null
    val left = if (untilSec != null) daysLeft(untilSec, nowSec) else 0L
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = when {
                !active -> MaterialTheme.colorScheme.surfaceContainerHigh
                expiring -> MaterialTheme.colorScheme.tertiaryContainer
                else -> MaterialTheme.colorScheme.primaryContainer
            },
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                when {
                    !active -> Icons.Rounded.Favorite
                    expiring -> Icons.Rounded.Warning
                    else -> Icons.Rounded.CheckCircle
                },
                null, Modifier.size(36.dp),
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (untilSec != null) tr("Подписка активна", "Subscription active") else tr("${SupportPay.formatGram(SupportConfig.tariffs.first().nano)} GRAM в месяц", "${SupportPay.formatGram(SupportConfig.tariffs.first().nano)} GRAM per month"),
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
                Text(
                    if (untilSec != null) tr("Осталось $left ${daysWord(left)} · до ${dateText(untilSec)}", "$left ${daysWord(left)} left · until ${dateText(untilSec)}")
                    else tr("Подписки нет: история сборок и копии закрыты", "No subscription: build history and backups are locked"),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (untilSec != null && expiring) {
                    Text(tr("Скоро закончится, можно продлить заранее.", "Ending soon; you can extend early."), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (untilSec != null) {
            val fraction = (left.toFloat() / SupportConfig.tariffs.first().days).coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp))
        }
    }
}

@Composable
private fun BenefitsCard() {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(tr("Что даёт подписка", "What the subscription includes"), style = MaterialTheme.typography.titleSmallEmphasized)
            Benefit(Icons.Rounded.History, tr("История сборок", "Build history"), tr("Вернуть проект к состоянию любой из последних сборок", "Roll the project back to any of the recent builds"))
            Benefit(Icons.Rounded.Backup, tr("Резервные копии", "Backups"), tr("Копия проекта в отдельной ветке GitHub и возврат из неё", "Copy the project to a separate GitHub branch and restore from it"))
            Benefit(Icons.Rounded.Favorite, tr("Развитие приложения", "App development"), tr("Остальное работает бесплатно и без подписки", "Everything else is free, no subscription needed"))
        }
    }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StepCard(number: Int?, title: String, content: @Composable () -> Unit) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (number != null) {
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp)) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("$number", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                }
                Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            }
            content()
        }
    }
}

@Composable
private fun CopyLine(label: String, value: String, ctx: Context) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
        }
        IconButton(onClick = { copyText(ctx, label, value) }) { Icon(Icons.Rounded.ContentCopy, tr("Копировать: $label", "Copy: $label")) }
    }
}

@Composable
private fun RecoveryCard(ctx: Context, code: String, onRestore: (String) -> Boolean) {
    var open by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    StepCard(null, tr("Код восстановления", "Recovery code")) {
        CopyLine(tr("Ваш код", "Your code"), code, ctx)
        Text(
            tr("Сохраните его и никому не показывайте: с ним подписка переносится на другой телефон.", "Save it and keep it private: it moves your subscription to another phone."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!open) {
            OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { open = true }) { Text(tr("У меня уже есть код", "I already have a code")) }
        } else {
            OutlinedTextField(
                value = entered, onValueChange = { entered = it; wrong = false },
                label = { Text(tr("Старый код, MF-…", "Old code, MF-…")) }, singleLine = true, isError = wrong,
                supportingText = { if (wrong) Text(tr("Код — это MF- и 8 или 16 букв и цифр", "A code is MF- plus 8 or 16 letters and digits")) },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                shapes = ButtonDefaults.shapes(),
                enabled = entered.isNotBlank(),
                onClick = { if (onRestore(entered)) { open = false; entered = "" } else wrong = true },
            ) { Text(tr("Восстановить", "Restore")) }
        }
    }
}

@Composable
private fun FaqBlock() {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(tr("Вопросы", "FAQ"), style = MaterialTheme.typography.titleSmallEmphasized, modifier = Modifier.padding(vertical = 8.dp))
            Faq(
                tr("Оплатил, а подписка не включилась", "I paid but the subscription didn't turn on"),
                tr("Подождите несколько минут и нажмите «Я оплатил, проверить». Комментарий должен быть точно таким, как в приложении, а сумма не меньше указанной.", "Wait a few minutes and tap “I've paid, check”. The comment must match the app exactly and the amount must be no less than shown."),
            )
            Faq(tr("Нужен ли интернет для подписки?", "Does the subscription need internet?"), tr("Только чтобы увидеть новую оплату. Включённая подписка работает без интернета.", "Only to see a new payment. An active subscription works offline."))
            Faq(
                tr("Переустановил приложение или новый телефон", "Reinstalled the app or got a new phone"),
                tr("Введите свой код восстановления, приложение само найдёт оплату. Сохраните код заранее: после удаления приложения узнать его будет негде.", "Enter your recovery code and the app will find your payments. Save the code in advance: after uninstalling there is nowhere to look it up."),
            )
            Faq(tr("Что будет, когда подписка закончится?", "What happens when the subscription ends?"), tr("Проекты и сборки остаются как были. Закрываются только история сборок и резервные копии, продлить можно в любой момент.", "Projects and builds stay as they were. Only build history and backups are locked; you can extend any time."))
        }
    }
}

@Composable
private fun Faq(question: String, answer: String) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(question, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null)
        }
        if (open) {
            Text(answer, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
