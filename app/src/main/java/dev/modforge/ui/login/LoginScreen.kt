package dev.modforge.ui.login

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
fun LoginScreen(settings: BuildSettings, onDone: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterVertically),
        ) {
            Text("Вход через GitHub", style = MaterialTheme.typography.headlineMedium)
            Text(
                "GitHub нужен, чтобы собирать моды в облаке: на телефоне Gradle и Minecraft не поднять. " +
                    "Приложение создаст приватный репозиторий для вашего мода и скачает готовый jar. " +
                    "Править и создавать проекты можно и без входа.",
                style = MaterialTheme.typography.bodyMedium,
            )
            GitHubLoginPanel(settings, onSignedIn = onDone)
            TextButton(onClick = { settings.loginSkipped = true; onDone() }, modifier = Modifier.fillMaxWidth()) {
                Text("Пропустить, войду позже при сборке")
            }
        }
    }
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
    DisposableEffect(Unit) { onDispose { job?.cancel() } }

    fun run(block: suspend () -> Pair<String, String>) {
        error = null
        busy = true
        job = scope.launch {
            try {
                val (token, login) = block()
                settings.signIn(token, login)
                onSignedIn()
            } catch (e: CancellationException) {
                throw e
            } catch (e: BuildException) {
                error = e.message
            } catch (e: Exception) {
                error = "Сбой: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                busy = false
                code = null
                autoCopied = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        val dc = code
        if (dc != null) {
            Text(
                if (autoCopied) "Код скопирован. Вставьте его на открывшейся странице GitHub, подтвердите доступ и вернитесь сюда"
                else "Введите этот код на GitHub",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(dc.userCode, fontFamily = FontFamily.Monospace, fontSize = 32.sp, style = MaterialTheme.typography.headlineLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { autoCopied = copyCode(ctx, dc.userCode) }) { Text("Копировать") }
                Button(onClick = { openGitHub(ctx, dc.verificationUri) }) { Text("Открыть GitHub") }
            }
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Жду подтверждения…", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { job?.cancel(); busy = false; code = null; autoCopied = false }) { Text("Отмена") }
        } else {
            if (GitHubConfig.CLIENT_ID.isNotBlank()) {
                Button(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        run {
                            val d = GitHubAuth.start()
                            code = d

                            autoCopied = copyCode(ctx, d.userCode)
                            openGitHub(ctx, d.verificationUri)
                            val token = GitHubAuth.awaitToken(d)
                            token to GitHubAuth.login(token)
                        }
                    },
                ) { Text("Войти через GitHub") }
            } else {
                Text(
                    "Вход по коду не настроен: в GitHubConfig.CLIENT_ID не указан client_id OAuth-приложения. Можно войти по токену.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = { manual = !manual }) { Text(if (manual) "Скрыть вход по токену" else "Войти по токену") }
            if (manual) {
                OutlinedTextField(
                    value = tokenText, onValueChange = { tokenText = it; error = null },
                    label = { Text("Токен GitHub") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    enabled = !busy && tokenText.isNotBlank(),
                    onClick = { val t = tokenText.trim(); run { t to GitHubAuth.login(t) } },
                ) { Text("Проверить и войти") }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
