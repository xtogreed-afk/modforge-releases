package dev.modforge.ui.login

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.modforge.build.BuildException
import dev.modforge.build.BuildSettings
import dev.modforge.build.DeviceCode
import dev.modforge.build.GitHubAuth
import dev.modforge.build.GitHubConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private fun copyCode(ctx: Context, code: String): Boolean = runCatching {
    (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("GitHub code", code))
}.isSuccess

private fun openGitHub(ctx: Context, uri: String): Boolean {
    if (!uri.startsWith("https://")) return false
    return runCatching {
        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.isSuccess
}

@Composable
fun GitHubLoginPanel(settings: BuildSettings, onSignedIn: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf<DeviceCode?>(null) }
    var busy by remember { mutableStateOf(false) }
    var autoCopied by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf(GitHubConfig.CLIENT_ID.isBlank()) }
    var tokenText by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }

    fun run(checkAccess: Boolean, block: suspend () -> Pair<String, String>) {
        error = null
        busy = true
        job = scope.launch {
            try {
                val (token, login) = block()
                if (checkAccess && GitHubConfig.useApp && !GitHubAuth.installed(token)) {
                    pending = token to login
                } else {
                    pending = null
                    settings.signIn(token, login)
                    onSignedIn()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                error = e.message
            } catch (e: Exception) {
                error = tr("Сбой: ${e.message ?: e.javaClass.simpleName}", "Error: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
                code = null
                autoCopied = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val dc = code
        val wait = pending
        if (wait != null) {
            Text(
                tr("Остался шаг: выберите на GitHub, к каким репозиториям есть доступ у ModForge. Если у вас уже есть репозитории модов или копий, отметьте их. Новые, созданные приложением, добавятся сами.",
                    "One step left: choose on GitHub which repositories ModForge can access. If you already have mod or backup repositories, select them. New ones created by the app are added automatically."),
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(shapes = ButtonDefaults.shapes(), onClick = { openGitHub(ctx, GitHubConfig.installUrl) }, modifier = Modifier.fillMaxWidth()) { Text(tr("Выбрать репозитории", "Choose repositories")) }
            OutlinedButton(enabled = !busy, onClick = { run(true) { wait } }, modifier = Modifier.fillMaxWidth()) { Text(tr("Готово, проверить", "Done, check")) }
            TextButton(onClick = { pending = null; error = null }) { Text(tr("Отмена", "Cancel")) }
        } else if (dc != null) {
            Text(
                if (autoCopied) tr("Код скопирован. Вставьте его на открывшейся странице GitHub, подтвердите доступ и вернитесь сюда", "Code copied. Paste it on the GitHub page that opened, approve access and come back here")
                else tr("Введите этот код на GitHub", "Enter this code on GitHub"),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(dc.userCode, fontFamily = FontFamily.Monospace, fontSize = 32.sp, style = MaterialTheme.typography.headlineLargeEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(shapes = ButtonDefaults.shapes(), onClick = { autoCopied = copyCode(ctx, dc.userCode) }) { Text(tr("Копировать", "Copy")) }
                Button(shapes = ButtonDefaults.shapes(), onClick = { openGitHub(ctx, dc.verificationUri) }) { Text(tr("Открыть GitHub", "Open GitHub")) }
            }
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(tr("Жду подтверждения…", "Waiting for confirmation…"), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { job?.cancel(); busy = false; code = null; autoCopied = false }) { Text(tr("Отмена", "Cancel")) }
        } else {
            if (GitHubConfig.clientId.isNotBlank()) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        run(true) {
                            val d = GitHubAuth.start()
                            code = d
                            autoCopied = copyCode(ctx, d.userCode)
                            openGitHub(ctx, d.verificationUri)
                            val token = GitHubAuth.awaitToken(d)
                            token to GitHubAuth.login(token)
                        }
                    },
                ) { Text(tr("Войти через GitHub", "Sign in with GitHub")) }
            } else {
                Text(
                    tr("Вход по коду не настроен: в GitHubConfig.CLIENT_ID не указан client_id OAuth-приложения. Можно войти по токену.", "Code sign-in isn't set up: the OAuth app client_id is missing from GitHubConfig.CLIENT_ID. You can sign in with a token."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { manual = !manual }) { Text(if (manual) tr("Скрыть вход по токену", "Hide token sign-in") else tr("Войти по токену", "Sign in with token")) }
            if (manual) {
                OutlinedTextField(
                    value = tokenText, onValueChange = { tokenText = it; error = null },
                    label = { Text(tr("Токен GitHub", "GitHub token")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    shapes = ButtonDefaults.shapes(),
                    enabled = !busy && tokenText.isNotBlank(),
                    onClick = { val t = tokenText.trim(); run(false) { t to GitHubAuth.login(t) } },
                ) { Text(tr("Проверить и войти", "Verify and sign in")) }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
