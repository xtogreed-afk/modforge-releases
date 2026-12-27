package dev.modforge

object L10n {
    @Volatile
    var en: Boolean = false

    private val RUSSIAN_DEVICE = setOf("ru", "uk", "be", "kk")

    fun resolve(choice: String?, deviceLanguage: String): Boolean = when (choice) {
        "RU" -> false
        "EN" -> true
        else -> deviceLanguage !in RUSSIAN_DEVICE
    }
}

fun tr(ru: String, en: String): String = if (L10n.en) en else ru
