package dev.modforge.ui.project

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.modforge.launcher.GameTester
import dev.modforge.launcher.Help
import dev.modforge.launcher.Located
import dev.modforge.launcher.ZalithVersion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

class GameTestState(
    private val app: Context,
    private val scope: CoroutineScope,
    private val modId: String,
    val loaderId: String,
    val mcVersion: String,
) {
    class Choice(val jar: File, val found: Located.Found)

    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    var help by mutableStateOf<Help?>(null)
        private set

    var choice by mutableStateOf<Choice?>(null)
        private set

    val title: String get() = "${GameTester.loaderTitle(loaderId)} $mcVersion"

    fun start(jar: File) {
        if (busy) return
        launchWork {
            when (val r = GameTester.locate(app, loaderId, mcVersion)) {
                is Located.Problem -> fail(r.text, r.help)
                is Located.Found -> {
                    if (r.matches.size == 1) put(jar, r.pkg, r.matches[0]) else choice = Choice(jar, r)
                }
            }
        }
    }

    fun pick(v: ZalithVersion) {
        val c = choice ?: return
        choice = null
        launchWork { put(c.jar, c.found.pkg, v) }
    }

    fun cancelChoice() { choice = null }

    fun openHelp(h: Help) = GameTester.openHelp(app, h)

    private suspend fun put(jar: File, pkg: String, v: ZalithVersion) {
        val where = GameTester.install(app, pkg, v, jar, modId)
        val opened = GameTester.openLauncher(app, pkg)
        message = "Положено: $where. " +
            (if (opened) "Zalith открыт: " else "Откройте Zalith: ") +
            "выберите «${v.dirName}» и нажмите «Играть»."
    }

    private fun fail(text: String, h: Help? = null) {
        failed = true
        message = text
        help = h
    }

    private fun launchWork(block: suspend () -> Unit) {
        busy = true
        message = null
        failed = false
        help = null
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail("Не получилось: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun rememberGameTest(modId: String, loaderId: String, mcVersion: String): GameTestState {
    val app = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    return remember(modId, loaderId, mcVersion) { GameTestState(app, scope, modId, loaderId, mcVersion) }
}

@Composable
fun GameTestCard(state: GameTestState, jar: File) {
    val cs = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(16.dp), color = cs.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Тест в игре", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        "Положить в Zalith (${state.title}) и открыть лаунчер",
                        style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant,
                    )
                }
                Button(onClick = { state.start(jar) }, enabled = !state.busy) {
                    if (state.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                    else Icon(Icons.Rounded.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("В Zalith")
                }
            }
            state.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = if (state.failed) cs.error else cs.primary)
            }
            state.help?.let { h ->
                TextButton(onClick = { state.openHelp(h) }) {
                    Text(if (h == Help.OpenShizuku) "Открыть Shizuku" else "Скачать Shizuku")
                }
            }
        }
    }
}

@Composable
fun GameTestChoiceDialog(state: GameTestState) {
    val c = state.choice ?: return
    AlertDialog(
        onDismissRequest = { state.cancelChoice() },
        title = { Text("В какую версию положить?") },
        text = {
            Column {
                c.found.matches.forEach { v ->
                    TextButton(onClick = { state.pick(v) }, modifier = Modifier.fillMaxWidth()) {
                        Text(v.dirName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { state.cancelChoice() }) { Text("Отмена") } },
    )
}
