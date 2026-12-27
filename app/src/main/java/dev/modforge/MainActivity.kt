package dev.modforge

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import dev.modforge.ui.home.MdkCacheCard
import dev.modforge.ui.home.VersionsCard
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.CompositionLocalProvider
import dev.modforge.ui.components.LocalScreenVisibility
import dev.modforge.ui.components.LocalSharedTransition
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.modforge.ui.nav.Routes
import dev.modforge.ui.nav.go
import dev.modforge.ui.nav.openProject
import dev.modforge.ui.overview.OverviewScreen
import dev.modforge.ui.project.ProjectRequest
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
import dev.modforge.ui.project.IdeScreen
import dev.modforge.ui.settings.AppMotionScale
import dev.modforge.ui.settings.ColorSource
import dev.modforge.ui.settings.SettingsScreen
import dev.modforge.ui.settings.ThemeMode
import dev.modforge.ui.support.SupportScreen
import dev.modforge.ui.theme.ModForgeTheme
import dev.modforge.ui.wizard.WizardScreen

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
        AppUpdate.check(this)
        checkPayment()
        dev.modforge.build.GitHubBackup.onVisible(this, true)
        val app = applicationContext
        runCatching { dev.modforge.build.ReleasePublisher.start(app) }
        runCatching { dev.modforge.build.BuildController.resume(app) }
    }

    override fun onStop() {
        super.onStop()
        dev.modforge.build.GitHubBackup.onVisible(this, false)
        val app = applicationContext
        kotlin.concurrent.thread { runCatching { dev.modforge.editor.AutoBackup.daily(app) } }
    }

    private fun checkPayment() {
        val app = applicationContext
        val store = SupportStore(app)
        if (store.paymentJustStarted) dev.modforge.notify.PaymentWatch.start(app)
        else if (store.awaitingPayment) kotlin.concurrent.thread {
            runCatching {
                if (store.syncPayments({ dev.modforge.net.Http.get(it) })) {
                    SubscriptionReminder.schedule(app, justActivated = true)
                    runOnUiThread { dev.modforge.notify.PaymentWatch.version++ }
                }
            }
        }
    }

    private fun openBuildFrom(intent: Intent?) {
        intent?.getStringExtra(dev.modforge.build.OpenBuild.EXTRA)?.let { dev.modforge.build.OpenBuild.modId = it }
    }

    private fun activateFrom(intent: Intent?) {
        val uri = intent?.data?.takeIf { it.scheme == "modforge" && it.host == "key" } ?: return
        val text = when (val r = SupportStore(this).activate(uri.getQueryParameter("k").orEmpty())) {
            is SupportKey.Result.Ok -> { activations++; SubscriptionReminder.schedule(this, justActivated = true); tr("Подписка активирована", "Subscription activated") }
            is SupportKey.Result.Bad -> r.reason.text
        }
        Toast.makeText(this, text, Toast.LENGTH_LONG).show()
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            activateFrom(intent)
            openBuildFrom(intent)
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
                var refresh by rememberSaveable { mutableIntStateOf(0) }
                val nav = rememberNavController()
                val route = nav.currentBackStackEntryAsState().value?.destination?.route

                val buildSettings = remember { BuildSettings(applicationContext) }
                LaunchedEffect(route, boot.done) {
                    if (route == Routes.BOOT && boot.done) {
                        val start = if (dev.modforge.ui.login.Welcome.needed(applicationContext)) "welcome" else Routes.HOME
                        nav.navigate(start) { popUpTo(Routes.BOOT) { inclusive = true } }
                    }
                }

                dev.modforge.ui.project.DeleteConfirmDialog()
                UpdateDialog()
                dev.modforge.notify.PaymentDialog()

                val wanted = dev.modforge.build.OpenBuild.modId
                LaunchedEffect(wanted, route) {
                    if (wanted == null || route == null || route == Routes.BOOT || route == "welcome") return@LaunchedEffect
                    if (route != Routes.PROJECT) {
                        nav.openProject(wanted)
                    } else if (nav.currentBackStackEntry?.arguments?.getString(Routes.ARG_ID) != wanted) {
                        dev.modforge.build.OpenBuild.modId = null
                    }
                }

                if (route == Routes.HOME) dev.modforge.ui.home.RestoreDialog(onRestored = { refresh++ })

                fun goHome() {
                    refresh++
                    nav.popBackStack(Routes.HOME, inclusive = false)
                }

                Box(Modifier.fillMaxSize()) {
                SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedTransition provides this) {
                val motion = MaterialTheme.motionScheme
                NavHost(
                    navController = nav,
                    startDestination = Routes.BOOT,
                    enterTransition = { slideInHorizontally(motion.defaultSpatialSpec()) { it / 3 } + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.9f) + fadeIn(motion.defaultEffectsSpec()) },
                    exitTransition = { slideOutHorizontally(motion.defaultSpatialSpec()) { -it / 3 } + scaleOut(motion.defaultSpatialSpec(), targetScale = 0.9f) + fadeOut(motion.defaultEffectsSpec()) },
                    popEnterTransition = { slideInHorizontally(motion.defaultSpatialSpec()) { -it / 3 } + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.9f) + fadeIn(motion.defaultEffectsSpec()) },
                    popExitTransition = { slideOutHorizontally(motion.defaultSpatialSpec()) { it / 3 } + scaleOut(motion.defaultSpatialSpec(), targetScale = 0.9f) + fadeOut(motion.defaultEffectsSpec()) },
                ) {
                    composable(Routes.BOOT) { BootScreen(boot, onRetry = appVm::retry) }
                    composable("welcome") {
                        dev.modforge.ui.login.WelcomeScreen(
                            onDone = { nav.navigate(Routes.HOME) { popUpTo("welcome") { inclusive = true } } },
                        )
                    }
                    composable(Routes.HOME) {
                        CompositionLocalProvider(LocalScreenVisibility provides this) {
                        HomeScreen(
                            onNewProject = { nav.go(Routes.WIZARD) },
                            onOpenProject = { nav.openProject(it) },
                            onOverview = { nav.go(Routes.overview(it)) },
                            refreshKey = refresh,
                            onSupport = { nav.go(Routes.SUPPORT) },
                            onSettings = { nav.go(Routes.SETTINGS) },
                        )
                        }
                    }
                    composable(
                        Routes.OVERVIEW,
                        arguments = listOf(navArgument(Routes.ARG_ID) { type = NavType.StringType }),
                    ) { entry ->
                        val id = entry.arguments?.getString(Routes.ARG_ID).orEmpty()
                        CompositionLocalProvider(LocalScreenVisibility provides this) {
                        OverviewScreen(
                            modId = id,
                            onBack = ::goHome,
                            onEditor = { file, create, arg ->
                                ProjectRequest.send(id, file, create, arg)
                                nav.go(Routes.project(id))
                            },
                        )
                        }
                    }
                    composable(Routes.SETTINGS) {
                        SettingsScreen(onBack = ::goHome, handleRootBack = false, downloads = {
                            VersionsCard(versions, appVm::refreshVersions)
                            MdkCacheCard(mdk, appVm::prefetchMdks)
                        })
                    }
                    composable(Routes.SUPPORT) {
                        key(activations) { SupportScreen(onBack = ::goHome, handleBack = false) }
                    }
                    composable(Routes.WIZARD) {
                        WizardScreen(
                            onClose = ::goHome,
                            onOpenProject = { id ->
                                refresh++
                                nav.navigate(Routes.overview(id)) { popUpTo(Routes.HOME); launchSingleTop = true }
                            },
                        )
                    }
                    composable(
                        Routes.PROJECT,
                        arguments = listOf(
                            navArgument(Routes.ARG_ID) { type = NavType.StringType },
                            navArgument(Routes.ARG_MAIN) { type = NavType.BoolType; defaultValue = false },
                        ),
                    ) { entry ->
                        val id = entry.arguments?.getString(Routes.ARG_ID).orEmpty()
                        IdeScreen(
                            modId = id,
                            openMain = entry.arguments?.getBoolean(Routes.ARG_MAIN) == true,
                            onBack = {
                                refresh++
                                if (nav.currentBackStackEntry?.id == entry.id) nav.popBackStack()
                            },
                        )
                    }
                }
                }
                }
                dev.modforge.ui.components.TourOverlay()
                }
            }
        }
    }
}
