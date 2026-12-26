package dev.modforge.ui.project

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Publish
import androidx.compose.material.icons.rounded.Share
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import dev.modforge.build.BuildController
import dev.modforge.build.LatestJar
import dev.modforge.build.ModPublisher
import dev.modforge.editor.BuildErrorLinks
import dev.modforge.editor.FileProblems
import dev.modforge.editor.ProjectLint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.modforge.build.BuildPhase
import dev.modforge.build.BuildSettings
import dev.modforge.build.RemoteConfig
import dev.modforge.ui.login.GitHubLoginPanel
import java.io.File

@Composable
fun BuildDialog(
    modId: String,
    loaderId: String,
    mcVersion: String,
    projectDir: File,
    outDir: File,
    settings: BuildSettings,
    beforeBuild: () -> Unit,
    onDismiss: () -> Unit,

    onOpenProblem: (String, Int) -> Unit = { _, _ -> },
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var lintResult by remember { mutableStateOf<List<FileProblems>?>(null) }
    var checking by remember { mutableStateOf(false) }
    val ui = BuildController.ui
    var login by remember { mutableStateOf(settings.login) }
    var repoText by remember {
        mutableStateOf(settings.repoFor(modId).ifBlank { if (settings.login.isNotBlank()) "${settings.login}/modforge-$modId" else "" })
    }
    var branch by remember { mutableStateOf(settings.branch) }
    var token by remember { mutableStateOf(settings.token) }

    val gameTest = rememberGameTest(modId, loaderId, mcVersion)
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var pendingJar by remember { mutableStateOf<File?>(null) }
    var publishJar by remember { mutableStateOf<File?>(null) }
    val running = ui.phase == BuildPhase.Running
    val mine = BuildController.modId == modId
    val showProgress = ui.phase != BuildPhase.Form && mine

    val parsed = RemoteConfig.parseRepo(repoText)
    val problem = when {
        running && !mine -> "Уже идёт сборка другого проекта"
        parsed == null -> "Репозиторий: владелец/имя"
        token.isBlank() -> "Войдите через GitHub или вставьте токен"
        branch.isBlank() -> "Укажите ветку"
        else -> null
    }

    fun go() {
        val (owner, repo) = parsed ?: return
        settings.setRepoFor(modId, repoText)
        settings.branch = branch
        settings.token = token
        saveMessage = null
        beforeBuild()
        BuildController.start(
            ctx, modId, projectDir, outDir,
            RemoteConfig(owner, repo, branch.trim(), token.trim(), createIfMissing = login.isNotBlank() && owner.equals(login, ignoreCase = true)),
            onAuthExpired = { settings.signOut() },
        )
    }

    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { go() }

    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/java-archive")) { uri ->
        val f = pendingJar
        if (uri != null && f != null) {
            saveMessage = try {
                ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                "Сохранено: ${f.name.replace(Regex("^[0-9a-f]{7}-"), "")}"
            } catch (e: Exception) {
                "Не сохранилось: ${e.message ?: e.javaClass.simpleName}"
            }
        }
    }

    fun saveJar(f: File) {
        pendingJar = f
        saveAs.launch(f.name.replace(Regex("^[0-9a-f]{7}-"), ""))
    }

    LaunchedEffect(ui.phase, showProgress) {
        if (showProgress && ui.phase == BuildPhase.Success && !ui.savePrompted) {
            ui.savePrompted = true
            val jars = ui.outcome?.jars.orEmpty()
            (jars.firstOrNull { !it.name.endsWith("-sources.jar") && !it.name.endsWith("-dev.jar") } ?: jars.firstOrNull())?.let { saveJar(it) }
        }
    }

    fun start() {
        val needAsk = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needAsk) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) else go()
    }

    fun check() {
        if (checking) return
        checking = true
        scope.launch {
            beforeBuild()
            val r = try {
                withContext(Dispatchers.IO) { ProjectLint.scan(projectDir) }
            } catch (e: Exception) {
                emptyList()
            }
            checking = false
            if (r.isEmpty()) start() else lintResult = r
        }
    }

    val lastJar = remember(ui.phase, outDir) { LatestJar.local(outDir) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ToolSurface(onDismiss) {
            if (showProgress) {
                BuildProgressView(
                    ui = ui,
                    modId = modId,
                    onStop = { BuildController.stop() },
                    onCopy = { text ->
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("ModForge build log", text))
                    },
                    saveMessage = saveMessage,
                    onSaveAs = { saveJar(it) },
                    onPublish = { ModPublisher.clear(); publishJar = it },
                    onShare = { shareJar(ctx, it) },
                    onBack = {

                        login = settings.login
                        token = settings.token
                        ui.phase = BuildPhase.Form
                    },
                    onClose = onDismiss,
                    gameTest = gameTest,
                    onOpenSource = { ref ->

                        val hit = BuildErrorLinks.locate(projectDir, ref)
                        if (hit != null) { onDismiss(); onOpenProblem(hit.first, hit.second) }
                        hit != null
                    },
                )
            } else Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Сборка на GitHub", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Проект уходит одним коммитом в ваш репозиторий (если его нет, приложение создаст приватный), " +
                        "GitHub Actions собирает мод, приложение скачивает jar. " +
                        "Сборка идёт в фоне, прогресс виден в уведомлении.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = repoText, onValueChange = { repoText = it },
                    label = { Text("Репозиторий (владелец/имя)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (login.isNotBlank()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("GitHub: $login", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { settings.signOut(); login = ""; token = "" }) { Text("Выйти") }
                    }
                } else {
                    GitHubLoginPanel(settings) { login = settings.login; token = settings.token }
                }
                OutlinedTextField(
                    value = branch, onValueChange = { branch = it },
                    label = { Text("Ветка") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (problem != null && (repoText.isNotEmpty() || token.isNotEmpty() || running)) {
                    Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    BuildSplitButton(
                        main = SplitAction(
                            if (checking) "Проверка…" else "Собрать", Icons.Rounded.Build,
                            enabled = problem == null && !checking, run = ::check,
                        ),
                        more = listOf(
                            SplitAction("Отправить последний jar", Icons.Rounded.Share, lastJar != null) {
                                lastJar?.let { shareJar(ctx, it) }
                            },
                            SplitAction("Опубликовать последний jar", Icons.Rounded.Publish, lastJar != null) {
                                ModPublisher.clear(); publishJar = lastJar
                            },
                        ),
                    )
                }
            }
        }
    }

    publishJar?.let { jar ->
        PublishDialog(jar, modId, loaderId, mcVersion, projectDir, onDismiss = { publishJar = null })
    }

    lintResult?.let { found ->
        PreBuildProblemsDialog(
            files = found,
            onOpen = { rel, off -> lintResult = null; onDismiss(); onOpenProblem(rel, off) },
            onBuildAnyway = { lintResult = null; start() },
            onDismiss = { lintResult = null },
        )
    }

    GameTestChoiceDialog(gameTest)
}
