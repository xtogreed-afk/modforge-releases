package dev.modforge.ui.settings

import dev.modforge.tr
import android.content.Context
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import dev.modforge.editor.SymbolBar

enum class ThemeMode(val title: String) { SYSTEM(tr("Как в системе", "System default")), LIGHT(tr("Светлая", "Light")), DARK(tr("Тёмная", "Dark")) }

enum class ColorSource(val title: String) { WALLPAPER(tr("Из обоев", "From wallpaper")), GREEN(tr("Фирменные зелёные", "Brand green")), CUSTOM(tr("Свой цвет", "Custom color")) }

enum class AppLanguage(private val own: String?) {
    SYSTEM(null), RU("Русский"), EN("English");

    val title: String get() = own ?: tr("Как на телефоне", "Same as phone")
}

class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    private var themeState by mutableStateOf(
        ThemeMode.values().firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.SYSTEM,
    )
    private var sourceState by mutableStateOf(
        ColorSource.values().firstOrNull { it.name == prefs.getString("color_source", null) }
            ?: if (prefs.getBoolean("dynamic_color", true)) ColorSource.WALLPAPER else ColorSource.GREEN,
    )
    private var seedState by mutableStateOf(prefs.getInt("seed_color", DEFAULT_SEED))
    private var animationsState by mutableStateOf(prefs.getBoolean("animations", true))

    private var fontState by mutableStateOf(prefs.getInt("font_size", DEFAULT_FONT).coerceIn(FONT_SIZES))
    private var wrapState by mutableStateOf(prefs.getBoolean("wrap", false))
    private var completionState by mutableStateOf(prefs.getBoolean("completion", true))
    private var symbolsState by mutableStateOf(prefs.getString("symbols", null) ?: SymbolBar.DEFAULT)

    var fontSize: Int
        get() = fontState
        set(v) { fontState = v.coerceIn(FONT_SIZES); prefs.edit().putInt("font_size", fontState).apply() }

    var wrapLines: Boolean
        get() = wrapState
        set(v) { wrapState = v; prefs.edit().putBoolean("wrap", v).apply() }

    var completion: Boolean
        get() = completionState
        set(v) { completionState = v; prefs.edit().putBoolean("completion", v).apply() }

    var symbols: String
        get() = symbolsState
        set(v) { symbolsState = v; prefs.edit().putString("symbols", v).apply() }

    private var serviceState by mutableStateOf(prefs.getBoolean("show_service", false))

    var showService: Boolean
        get() = serviceState
        set(v) { serviceState = v; prefs.edit().putBoolean("show_service", v).apply() }

    private var languageState by mutableStateOf(
        AppLanguage.values().firstOrNull { it.name == prefs.getString("language", null) } ?: AppLanguage.SYSTEM,
    )

    var language: AppLanguage
        get() = languageState
        set(v) { languageState = v; prefs.edit().putString("language", v.name).commit() }

    var theme: ThemeMode
        get() = themeState
        set(v) { themeState = v; prefs.edit().putString("theme", v.name).apply() }

    var colorSource: ColorSource
        get() = sourceState
        set(v) { sourceState = v; prefs.edit().putString("color_source", v.name).apply() }

    var seedColor: Int
        get() = seedState
        set(v) { seedState = v; prefs.edit().putInt("seed_color", v).apply() }

    var animations: Boolean
        get() = animationsState
        set(v) { animationsState = v; prefs.edit().putBoolean("animations", v).apply() }

    companion object {
        const val DEFAULT_FONT = 14
        const val DEFAULT_SEED = 0xFF1E5AD9.toInt()
        val FONT_SIZES = 5..32
    }
}

class AppMotionScale(context: Context, private val settings: AppSettings) : MotionDurationScale {
    private val resolver = context.applicationContext.contentResolver

    override val scaleFactor: Float
        get() = if (!settings.animations) 0f
        else Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
}
