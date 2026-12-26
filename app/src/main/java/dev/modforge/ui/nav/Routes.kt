package dev.modforge.ui.nav

import androidx.navigation.NavController

object Routes {
    const val BOOT = "boot"
    const val LOGIN = "login"
    const val HOME = "home"
    const val WIZARD = "wizard"
    const val SETTINGS = "settings"
    const val SUPPORT = "support"

    const val ARG_ID = "id"
    const val ARG_MAIN = "main"
    const val OVERVIEW = "overview/{$ARG_ID}"
    fun overview(id: String) = "overview/$id"

    const val PROJECT = "project/{$ARG_ID}?$ARG_MAIN={$ARG_MAIN}"

    fun project(id: String, openMain: Boolean = false) = "project/$id?$ARG_MAIN=$openMain"
}

fun NavController.go(route: String) = navigate(route) { launchSingleTop = true }

fun NavController.openProject(id: String, openMain: Boolean = false) =
    navigate(Routes.project(id, openMain)) {
        popUpTo(Routes.HOME)
        launchSingleTop = true
    }
