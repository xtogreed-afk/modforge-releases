package dev.modforge

import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.modforge.notify.AppUpdate
import dev.modforge.notify.SubscriptionReminder
import dev.modforge.notify.UpdateDialog
import dev.modforge.support.SupportKey
import dev.modforge.support.SupportStore
import dev.modforge.ui.boot.AppViewModel
import dev.modforge.ui.boot.BootScreen
import dev.modforge.build.BuildSettings
import dev.modforge.ui.home.HomeScreen
import dev.modforge.ui.login.LoginScreen
import dev.modforge.ui.project.IdeScreen
import dev.modforge.ui.settings.AppMotionScale
import dev.modforge.ui.settings.ColorSource
import dev.modforge.ui.settings.SettingsScreen
import dev.modforge.ui.settings.ThemeMode
import dev.modforge.ui.support.SupportScreen
import dev.modforge.ui.theme.ModForgeTheme
import dev.modforge.ui.wizard.WizardScreen

private enum class Screen { Boot, Login, Home, Wizard, Project, Support, Settings }

class MainActivity : ComponentActivity() {
    private val appVm: AppViewModel by viewModels()

    private var activations by mutableIntStateOf(0)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        activateFrom(intent)
        openBuildFrom(intent)
        if (intent.getBooleanExtra(AppUpdate.EXTRA, false)) AppUpdate.check(this)
    }

    override fun onStart() {
        super.onStart()
        dev.modforge.build.GitHubBackup.onVisible(this, true)
        val app = applicationContext
        runCatching { dev.modforge.build.ReleasePublisher.start(app) }
    }

    override fun onStop() {
        super.onStop()
        dev.modforge.build.GitHubBackup.onVisible(this, false)
        val app = applicationContext
        kotlin.concurrent.thread { runCatching { dev.modforge.editor.AutoBackup.daily(app) } }
    }

    private fun openBuildFrom(intent: Intent?) {
        intent?.getStringExtra(dev.modforge.build.OpenBuild.EXTRA)?.let { dev.modforge.build.OpenBuild.modId = it }
    }

    private fun activateFrom(intent: Intent?) {
        val uri = intent?.data?.takeIf { it.scheme == "modforge" && it.host == "key" } ?: return
        val text = when (val r = SupportStore(this).activate(uri.getQueryParameter("k").orEmpty())) {
            is SupportKey.Result.Ok -> { activations++; SubscriptionReminder.schedule(this, justActivated = true); "Подписка активирована" }
            is SupportKey.Result.Bad -> r.reason.text
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            activateFrom(intent)
            openBuildFrom(intent)
            AppUpdate.check(this)
        }
        val settings = (application as ModForgeApp).settings

        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(AppMotionScale(this, settings), lifecycle)
        setContent(recomposer) {
            val dark = when (settings.theme) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }

            LaunchedEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(
                        Color.argb(0xe6, 0xff, 0xff, 0xff), Color.argb(0x80, 0x1b, 0x1b, 0x1b),
                    ) { dark },
                )
            }
            ModForgeTheme(
                darkTheme = dark,
                dynamicColor = settings.colorSource == ColorSource.WALLPAPER,
                animations = settings.animations,
                seed = settings.seedColor.takeIf { settings.colorSource == ColorSource.CUSTOM },
            ) {
                val boot by appVm.boot.collectAsStateWithLifecycle()
                val versions by appVm.versions.collectAsStateWithLifecycle()
                val mdk by appVm.mdk.collectAsStateWithLifecycle()
                var screen by rememberSaveable { mutableStateOf(Screen.Boot) }
                var refresh by rememberSaveable { mutableIntStateOf(0) }
                var openModId by rememberSaveable { mutableStateOf<String?>(null) }

                var openMain by rememberSaveable { mutableStateOf(false) }

                val buildSettings = remember { BuildSettings(applicationContext) }
                if (screen == Screen.Boot && boot.done) {
                    screen = if (buildSettings.signedIn || buildSettings.loginSkipped) Screen.Home else Screen.Login
                }

                dev.modforge.ui.project.DeleteConfirmDialog()
                UpdateDialog()

                val wanted = dev.modforge.build.OpenBuild.modId
                LaunchedEffect(wanted, screen) {
                    if (wanted == null || screen == Screen.Boot || screen == Screen.Login) return@LaunchedEffect
                    if (screen != Screen.Project) {
                        openModId = wanted; openMain = false; screen = Screen.Project
                    } else if (openModId != wanted) {

                        dev.modforge.build.OpenBuild.modId = null
                    }
                }

                if (screen == Screen.Home) dev.modforge.ui.home.RestoreDialog(onRestored = { refresh++ })

                AnimatedContent(
                    targetState = screen,
                    transitionSpec = {
                        (slideInHorizontally { it / 3 } + scaleIn(initialScale = 0.9f) + fadeIn()) togetherWith
                            (slideOutHorizontally { -it / 3 } + scaleOut(targetScale = 0.9f) + fadeOut())
                    },
                    label = "root",
                ) { s ->
                    when (s) {
                        Screen.Boot -> BootScreen(boot, onRetry = appVm::retry)
                        Screen.Login -> LoginScreen(buildSettings, onDone = { screen = Screen.Home })
                        Screen.Home -> HomeScreen(
                            onNewProject = { screen = Screen.Wizard },
                            onOpenProject = { openModId = it; openMain = false; screen = Screen.Project },
                            refreshKey = refresh,
                            versions = versions,
                            onRefreshVersions = appVm::refreshVersions,
                            mdk = mdk,
                            onPrefetchMdk = appVm::prefetchMdks,
                            onSupport = { screen = Screen.Support },
                            onSettings = { screen = Screen.Settings },
                        )
                        Screen.Settings -> SettingsScreen(onBack = { screen = Screen.Home })
                        Screen.Support -> key(activations) { SupportScreen(onBack = { screen = Screen.Home }) }
                        Screen.Wizard -> WizardScreen(
                            onClose = { refresh++; screen = Screen.Home },
                            onOpenProject = { id -> refresh++; openModId = id; openMain = true; screen = Screen.Project },
                        )
                        Screen.Project -> {
                            val id = openModId
                            if (id != null) {
                                IdeScreen(modId = id, openMain = openMain, onBack = { refresh++; screen = Screen.Home })
                            } else {
                                LaunchedEffect(Unit) { screen = Screen.Home }
                            }
                        }
                    }
                }
            }
        }
    }
}
