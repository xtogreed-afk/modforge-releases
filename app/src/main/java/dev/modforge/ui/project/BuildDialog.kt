package dev.modforge.ui.project

import dev.modforge.ui.components.tourTarget
import dev.modforge.ui.components.TourOverlay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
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
import dev.modforge.editor.BuildDoctor
import dev.modforge.editor.BuildErrorLinks
import dev.modforge.editor.Completer
import dev.modforge.editor.FileProblems
import dev.modforge.editor.ProjectLint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.modforge.build.BuildPhase
import dev.modforge.build.BuildSettings
import dev.modforge.build.RemoteConfig
import dev.modforge.build.SyncSnapshot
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
    autoStart: Boolean = false,
    onAutoStarted: () -> Unit = {},
    onProjectRestored: () -> Unit = {},
    completer: Completer? = null,
    expectedVars: Map<String, String> = emptyMap(),
    onFilesFixed: (Collection<String>, Pair<String, String>?) -> Unit = { _, _ -> },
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
    var editRepo by remember { mutableStateOf(false) }

    val gameTest = rememberGameTest(modId, loaderId, mcVersion)
    var saveMessage by remember { mutableStateOf<String?>(null) }
    var pendingJar by remember { mutableStateOf<File?>(null) }
    var publishJar by remember { mutableStateOf<File?>(null) }
    val running = ui.phase == BuildPhase.Running
    val mine = BuildController.modId == modId
    val showProgress = ui.phase != BuildPhase.Form && mine

    val parsed = RemoteConfig.parseRepo(repoText)
    val problem = when {
        running && !mine -> tr("Уже идёт сборка другого проекта", "Another project is already building")
        parsed == null -> tr("Репозиторий: владелец/имя", "Repository: owner/name")
        token.isBlank() -> tr("Войдите через GitHub или вставьте токен", "Sign in with GitHub or paste a token")
        branch.isBlank() -> tr("Укажите ветку", "Enter a branch")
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
                tr("Сохранено: ${f.name.replace(Regex("^[0-9a-f]{7}-"), "")}", "Saved: ${f.name.replace(Regex("^[0-9a-f]{7}-"), "")}")
            } catch (e: Exception) {
                tr("Не сохранилось: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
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
            if (ui.savedTo != null) return@LaunchedEffect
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

    LaunchedEffect(autoStart) {
        if (!autoStart) return@LaunchedEffect
        onAutoStarted()
        if (!running && problem == null) check() else if (!running) ui.phase = BuildPhase.Form
    }

    val lastJar = remember(ui.phase, outDir) { LatestJar.local(outDir) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize()) {
        MfScreen(tr("Сборка на GitHub", "Build on GitHub"), onDismiss, subtitle = tr("Jar собирается в GitHub Actions", "GitHub Actions builds the jar")) { insets ->
            Box(Modifier.fillMaxSize().padding(insets)) {
            if (showProgress) {
                BuildProgressView(
                    ui = ui,
                    modId = modId,
                    onStop = { BuildController.stop() },
                    onCopy = { text ->
                        (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("ModForge build log", text))
                    },
                    saveMessage = saveMessage ?: ui.savedTo?.let { tr("Сохранено: $it", "Saved: $it") },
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
                    doctor = BuildDoctorActions(
                        diagnose = { BuildDoctor.diagnose(it, projectDir, completer, expectedVars) },
                        apply = { fix ->
                            beforeBuild()
                            BuildDoctor.apply(projectDir, fix, completer).also { r ->
                                if (r.applied) onFilesFixed(r.touched, r.renamed)
                            }
                        },
                        undo = { done ->
                            beforeBuild()
                            BuildDoctor.undo(projectDir, done).also { ok ->
                                if (ok) onFilesFixed(done.touched, done.renamed?.let { it.second to it.first })
                            }
                        },
                        rebuild = {
                            login = settings.login
                            token = settings.token
                            ui.phase = BuildPhase.Form
                            check()
                        },
                    ),
                    onOpenSource = { ref ->
                        val hit = BuildErrorLinks.locate(projectDir, ref)
                        if (hit != null) { onDismiss(); onOpenProblem(hit.first, hit.second) }
                        hit != null
                    },
                )
            } else Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val needSetup = parsed == null || token.isBlank() || branch.isBlank()
                    LaunchedEffect(Unit) { if (needSetup) editRepo = true }
                    if (editRepo || needSetup) {
                        var how by remember { mutableStateOf(false) }
                        TextButton(onClick = { how = !how }) { Text(tr("Как это работает", "How it works")) }
                        if (how) Text(
                            tr("Проект уходит одним коммитом в ваш репозиторий (если его нет, приложение создаст приватный), ", "The project is pushed to your repository in one commit (if there's none, the app creates a private one), ") +
                                tr("GitHub Actions собирает мод, приложение скачивает jar. ", "GitHub Actions builds the mod, and the app downloads the jar. ") +
                                tr("Сборка идёт в фоне, прогресс виден в уведомлении.", "The build runs in the background, with progress shown in the notification."),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = repoText,
                            onValueChange = {
                                repoText = it
                                if (it.isBlank() || RemoteConfig.parseRepo(it) != null) settings.setRepoFor(modId, it)
                            },
                            label = { Text(tr("Репозиторий (владелец/имя)", "Repository (owner/name)")) }, singleLine = true, modifier = Modifier.fillMaxWidth().tourTarget("build_repo"),
                        )
                        if (login.isNotBlank()) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("GitHub: $login", style = MaterialTheme.typography.bodyMedium)
                                TextButton(onClick = { settings.signOut(); login = ""; token = "" }) { Text(tr("Выйти", "Sign out")) }
                            }
                        } else {
                            Box(Modifier.tourTarget("build_login")) {
                                GitHubLoginPanel(settings) {
                                    login = settings.login
                                    token = settings.token
                                    if (repoText.isBlank()) repoText = "$login/modforge-$modId"
                                }
                            }
                        }
                        OutlinedTextField(
                            value = branch,
                            onValueChange = { branch = it; if (it.isNotBlank()) settings.branch = it },
                            label = { Text(tr("Ветка", "Branch")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(Modifier.fillMaxWidth().tourTarget("build_repo"), verticalAlignment = Alignment.CenterVertically) {
                            Text("$repoText · $branch", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            TextButton(onClick = { editRepo = true }) { Text(tr("Изменить", "Change")) }
                        }
                    }
                    if (problem != null && (repoText.isNotEmpty() || token.isNotEmpty() || running)) {
                        Text(problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        BuildSplitButton(
                            modifier = Modifier.tourTarget("build_start"),
                            main = SplitAction(
                                if (checking) tr("Проверка…", "Checking…") else tr("Собрать", "Build"), Icons.Rounded.Build,
                                enabled = problem == null && !checking, run = ::check,
                            ),
                            more = listOf(
                                SplitAction(tr("Отправить последний jar", "Share last jar"), Icons.Rounded.Share, lastJar != null) {
                                    lastJar?.let { shareJar(ctx, it) }
                                },
                                SplitAction(tr("Опубликовать последний jar", "Publish last jar"), Icons.Rounded.Publish, lastJar != null) {
                                    ModPublisher.clear(); publishJar = lastJar
                                },
                            ),
                        )
                    }
                }
                BuildExtras(
                    st = RepoState(
                        modId = modId, settings = settings, projectDir = projectDir,
                        snapshotFile = SyncSnapshot.file(ctx.filesDir, modId), outDir = outDir,
                        safetyDir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "restore-backups"),
                    ),
                    onRestored = onProjectRestored,
                    onSignedOut = { login = settings.login; token = settings.token },
                )
            }
            }
        }
        TourOverlay(dialog = true)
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
