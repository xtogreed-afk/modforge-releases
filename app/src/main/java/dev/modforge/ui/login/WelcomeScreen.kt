package dev.modforge.ui.login

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import dev.modforge.Stats
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.modforge.L10n
import dev.modforge.ModForgeApp
import dev.modforge.build.BuildSettings
import dev.modforge.tr
import dev.modforge.ui.components.BlockLogo
import dev.modforge.ui.settings.AppLanguage
import dev.modforge.ui.settings.restartApp

object Welcome {
    internal fun prefs(context: Context) = context.getSharedPreferences("welcome", Context.MODE_PRIVATE)

    fun needed(context: Context): Boolean = !prefs(context).getBoolean("done", false)
}

@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    val settings = (context.applicationContext as ModForgeApp).settings
    val prefs = remember { Welcome.prefs(context) }
    val build = remember { BuildSettings(context.applicationContext) }
    var languageChosen by remember { mutableStateOf(prefs.getBoolean("language_chosen", false)) }

    var sendStats by remember { mutableStateOf(true) }

    fun finish() {
        prefs.edit().putBoolean("done", true).apply()
        onDone()
    }

    fun next() {
        prefs.edit().putBoolean("language_chosen", true).commit()
        settings.language = settings.language
        Stats.setEnabled(context.applicationContext, sendStats)
        val device = android.content.res.Resources.getSystem().configuration.locales[0].language
        when {
            L10n.resolve(settings.language.name, device) != L10n.en -> restartApp(context)
            build.signedIn -> finish()
            else -> languageChosen = true
        }
    }

    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BlockLogo(size = 88.dp)
                if (!languageChosen) {
                    Text("Язык / Language", style = MaterialTheme.typography.headlineSmall)
                    Column(Modifier.selectableGroup()) {
                        AppLanguage.values().forEach { language ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .selectable(settings.language == language, role = Role.RadioButton) { settings.language = language }
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = settings.language == language, onClick = null)
                                Text(language.title)
                            }
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().toggleable(sendStats, role = Role.Switch) { sendStats = it },
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            tr("Отправлять анонимную статистику", "Send anonymous statistics") + "\n" +
                                tr("Без кода, названий проектов и логинов.", "No code, project names or logins."),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Switch(sendStats, onCheckedChange = null)
                    }
                    Button(onClick = ::next, modifier = Modifier.fillMaxWidth()) { Text(tr("Продолжить", "Continue")) }
                } else {
                    Text(tr("Вход через GitHub", "Sign in with GitHub"), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        tr("Нужен, чтобы собирать моды в jar и хранить копии проектов.", "Needed to build mods into a jar and back up projects."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    GitHubLoginPanel(build) { finish() }
                    TextButton(onClick = ::finish) { Text(tr("Пропустить", "Skip")) }
                }
            }
        }
    }
}
