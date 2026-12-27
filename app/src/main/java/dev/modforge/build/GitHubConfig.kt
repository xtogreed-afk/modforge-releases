package dev.modforge.build

import dev.modforge.tr

object GitHubConfig {
    const val CLIENT_ID = "Ov23liLEUIHKad5npJue"
    const val SCOPE = "repo workflow"

    const val APP_CLIENT_ID = "Iv23liyz4K3Y3v7UV4mP"
    const val APP_SLUG = "modforgeapp"

    val useApp: Boolean get() = APP_CLIENT_ID.isNotBlank() && APP_SLUG.isNotBlank()
    val clientId: String get() = if (useApp) APP_CLIENT_ID else CLIENT_ID
    val installUrl: String get() = "https://github.com/apps/$APP_SLUG/installations/new"

    fun accessHint(): String =
        if (!useApp) "" else tr(". Проверьте, что ModForge разрешён этот репозиторий: $installUrl", ". Check that ModForge is allowed to access this repository: $installUrl")
}
