package dev.modforge.ui.support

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
import dev.modforge.support.SupportConfig
import dev.modforge.support.SupportKey
import dev.modforge.support.SupportPay
import dev.modforge.support.SupportRate
import dev.modforge.support.SupportStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val DAY_SEC = 86_400L

internal fun daysLeft(untilSec: Long, nowSec: Long): Long = ((untilSec - nowSec + DAY_SEC - 1) / DAY_SEC).coerceAtLeast(0)

internal fun daysWord(n: Long): String {
    val m100 = n % 100
    if (m100 in 11L..14L) return "дней"
    return when (n % 10) {
        1L -> "день"
        2L, 3L, 4L -> "дня"
        else -> "дней"
    }
}

private fun dateText(sec: Long): String = java.text.DateFormat.getDateInstance().format(java.util.Date(sec * 1000))

private fun copyText(ctx: Context, label: String, text: String) {
    runCatching {
        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, "Скопировано", Toast.LENGTH_SHORT).show()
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

private sealed class RateState {
    object Loading : RateState()
    class Ready(val usdPerGram: Double, val fresh: Boolean) : RateState()
    object Failed : RateState()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupportScreen(onBack: () -> Unit, handleBack: Boolean = true) {
    val ctx = LocalContext.current
    val store = remember { SupportStore(ctx) }
    var code by remember { mutableStateOf(store.code) }
    var until by remember { mutableStateOf(store.activeUntilSec()) }
    var nowSec by remember { mutableLongStateOf(store.nowSec()) }
    var reloadRate by remember { mutableIntStateOf(0) }
    var rate by remember { mutableStateOf<RateState>(RateState.Loading) }
    var dayPlan by remember { mutableStateOf(false) }
    var keyText by remember { mutableStateOf("") }
    var keyError by remember { mutableStateOf<String?>(null) }
    val expiring = until?.let { daysLeft(it, nowSec) <= 5 } ?: false
    var showPay by remember { mutableStateOf(until == null || expiring) }

    BackHandler(enabled = handleBack, onBack = onBack)

    val payNano = (rate as? RateState.Ready)?.let { SupportPay.amountNano(SupportConfig.PRICE_USD, SupportConfig.MARGIN_PERCENT, it.usdPerGram) }
    val topAmount: String? = if (until == null || expiring) {
        when {
            payNano != null -> "≈ ${SupportPay.formatGram(payNano)} GRAM"
            rate is RateState.Failed -> "курс GRAM недоступен"
            else -> "считаю сумму…"
        }
    } else null

    LaunchedEffect(reloadRate) {
        rate = RateState.Loading
        val live = withContext(Dispatchers.IO) { SupportRate.fetch { Http.get(it, timeoutMs = 8_000) } }
        rate = when {
            live != null -> { store.saveRate(live); RateState.Ready(live, fresh = true) }
            else -> store.cachedRate()?.let { RateState.Ready(it, fresh = false) } ?: RateState.Failed
        }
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
                until?.let { Toast.makeText(ctx, "Подписка активна до ${dateText(it)}", Toast.LENGTH_LONG).show() }
            }
            is SupportKey.Result.Bad -> keyError = r.reason.text
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Поддержать проект", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StatusCard(until, nowSec, expiring, topAmount)

            BenefitsCard()

            if (until != null && !showPay) {
                OutlinedButton(onClick = { showPay = true }, modifier = Modifier.fillMaxWidth()) { Text("Продлить подписку") }
            }

            if (showPay) {
                if (until != null) {
                    Text(
                        "Продление добавляется к остатку: оплаченные дни не сгорают.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!SupportConfig.configured) {
                    StepCard(null, "Оплата ещё не настроена") {
                        Text(
                            "В приложении не указан кошелёк, бот или публичный ключ (файл SupportConfig.kt). " +
                                "Если у вас уже есть ключ, его можно вставить ниже.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (rate is RateState.Failed) OutlinedButton(onClick = { reloadRate++ }) { Text("Обновить курс") }
                    }
                } else {
                    StepCard(1, "Откройте бота") {
                        Text(
                            "Сначала бот, потом оплата: он должен запомнить ваш код. Комментарии в блокчейне видны всем, " +
                                "и без этого шага чужой человек мог бы забрать ключ раньше вас.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = {
                                if (!openLink(ctx, SupportPay.botLink(SupportConfig.BOT_USERNAME, code))) {
                                    Toast.makeText(ctx, "Не нашёл Telegram. Откройте бота @${SupportConfig.BOT_USERNAME} и отправьте ему /start $code", Toast.LENGTH_LONG).show()
                                }
                            },
                        ) { Text("Открыть бота") }
                    }

                    StepCard(2, "Отправьте GRAM") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !dayPlan, onClick = { dayPlan = false }, label = { Text("${SupportConfig.PERIOD_DAYS} дней") })
                            FilterChip(selected = dayPlan, onClick = { dayPlan = true }, label = { Text("1 день · ${SupportPay.formatGram(SupportConfig.DAY_PRICE_NANO)} GRAM") })
                        }
                        val r = rate
                        when {

                            dayPlan -> PayDetails(ctx, SupportConfig.DAY_PRICE_NANO, code, "Фиксированная цена за 1 день, от курса не зависит.")
                            r is RateState.Ready -> PayDetails(
                                ctx, SupportPay.amountNano(SupportConfig.PRICE_USD, SupportConfig.MARGIN_PERCENT, r.usdPerGram), code,
                                "Курс: 1 GRAM ≈ ${"%.2f".format(r.usdPerGram)} \$" + (if (r.fresh) "" else " (сохранённый, интернет недоступен)") +
                                    ". Чуть больше суммы тоже подойдёт, меньше нельзя.",
                            )
                            r is RateState.Failed -> {
                                Text(
                                    "Не удалось узнать курс GRAM: нет связи с источниками. Проверьте интернет и повторите.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                                )
                                OutlinedButton(onClick = { reloadRate++ }) { Text("Повторить") }
                            }
                            else -> {
                                Text("Считаю сумму по текущему курсу…", style = MaterialTheme.typography.bodySmall)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                StepCard(3, "Вставьте ключ") {
                    OutlinedTextField(
                        value = keyText, onValueChange = { keyText = it; keyError = null },
                        label = { Text("Ключ из сообщения бота") }, modifier = Modifier.fillMaxWidth(),
                        minLines = 2, maxLines = 4, isError = keyError != null,
                        supportingText = { keyError?.let { Text(it) } },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {

                        OutlinedButton(onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                            keyText = text
                            if (SupportKey.extract(text) != null) tryActivate(text) else keyError = SupportKey.Reason.Format.text
                        }) { Text("Вставить и активировать") }
                        Button(enabled = keyText.isNotBlank(), onClick = { tryActivate(keyText) }) { Text("Активировать") }
                    }
                }
            }

            RecoveryCard(ctx, code) { entered ->
                val ok = store.restore(entered)
                if (ok) {
                    code = store.code
                    until = store.activeUntilSec()
                    showPay = until == null
                    Toast.makeText(ctx, if (until != null) "Код восстановлен" else "Код восстановлен. Вставьте ключ из чата с ботом", Toast.LENGTH_LONG).show()
                }
                ok
            }

            FaqBlock(code)
        }
    }
}

@Composable
private fun PayDetails(ctx: Context, nano: Long, code: String, note: String) {
    CopyLine("Сумма, GRAM", SupportPay.formatGram(nano), ctx)
    CopyLine("Адрес", SupportConfig.WALLET, ctx)
    CopyLine("Комментарий (обязательно)", code, ctx)
    Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(
        onClick = {
            val ok = openLink(ctx, SupportPay.tonLink(SupportConfig.WALLET, nano, code)) ||
                openLink(ctx, SupportPay.webLink(SupportConfig.WALLET, nano, code))
            if (!ok) Toast.makeText(ctx, "Не нашёл кошелёк. Отправьте вручную по данным выше", Toast.LENGTH_LONG).show()
        },
    ) { Text("Открыть в кошельке") }
    Text(
        "Бот проверяет оплату раз в минуту и пришлёт ключ в Telegram.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun StatusCard(untilSec: Long?, nowSec: Long, expiring: Boolean, amount: String?) {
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
                    if (untilSec != null) "Подписка активна" else "${SupportConfig.PRICE_USD.toInt()} \$ в месяц в GRAM",
                    style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (untilSec != null) "Осталось $left ${daysWord(left)} · до ${dateText(untilSec)}"
                    else "Подписки нет: история сборок и копии закрыты",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (untilSec != null && expiring) {
                    Text("Скоро закончится, можно продлить заранее.", style = MaterialTheme.typography.bodySmall)
                }
                if (amount != null) {
                    Text(
                        amount, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text("за ${SupportConfig.PERIOD_DAYS} дней, с запасом ${SupportConfig.MARGIN_PERCENT}% на курс", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (untilSec != null) {
            val fraction = (left.toFloat() / SupportConfig.PERIOD_DAYS).coerceIn(0f, 1f)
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
            Text("Что даёт подписка", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Benefit(Icons.Rounded.History, "История сборок", "Вернуть проект к состоянию любой из последних сборок")
            Benefit(Icons.Rounded.Backup, "Резервные копии", "Копия проекта в отдельной ветке GitHub и возврат из неё")
            Benefit(Icons.Rounded.Favorite, "Развитие приложения", "Остальное работает бесплатно и без подписки")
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
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
        IconButton(onClick = { copyText(ctx, label, value) }) { Icon(Icons.Rounded.ContentCopy, "Копировать: $label") }
    }
}

@Composable
private fun RecoveryCard(ctx: Context, code: String, onRestore: (String) -> Boolean) {
    var open by remember { mutableStateOf(false) }
    var entered by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    StepCard(null, "Код восстановления") {
        CopyLine("Ваш код", code, ctx)
        Text(
            "Сохраните его: с ним подписка переносится на другой телефон.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!open) {
            OutlinedButton(onClick = { open = true }) { Text("У меня уже есть код") }
        } else {
            OutlinedTextField(
                value = entered, onValueChange = { entered = it; wrong = false },
                label = { Text("Старый код, MF-…") }, singleLine = true, isError = wrong,
                supportingText = { if (wrong) Text("Код — это MF- и 8 букв или цифр") },
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                enabled = entered.isNotBlank(),
                onClick = { if (onRestore(entered)) { open = false; entered = "" } else wrong = true },
            ) { Text("Восстановить") }
        }
    }
}

@Composable
private fun FaqBlock(code: String) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Вопросы", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 8.dp))
            Faq(
                "Ключ не приходит",
                "Бот проверяет оплату раз в минуту. Если ключа долго нет, проверьте, что в комментарии платежа ровно $code, " +
                    "что сумма не меньше указанной и что бот был открыт до оплаты. Если всё так, напишите боту.",
            )
            Faq("Нужен ли интернет для подписки?", "Ключ проверяется на телефоне по подписи, интернет нужен только для оплаты и подсказки суммы.")
            Faq(
                "Переустановил приложение или новый телефон",
                "Введите свой код восстановления, потом вставьте ключ из чата с ботом. Сохраните код заранее: после удаления приложения узнать его будет негде, кроме чата с ботом и комментария к платежу.",
            )
            Faq("Один ключ на два телефона?", "Да, если на обоих введён один код восстановления. Никому не передавайте код вместе с ключом.")
            Faq("Что будет, когда подписка закончится?", "Проекты и сборки остаются как были. Закрываются только история сборок и резервные копии, продлить можно в любой момент.")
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
