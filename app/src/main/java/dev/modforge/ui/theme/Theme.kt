package dev.modforge.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightFallback: ColorScheme = lightColorScheme(
    primary = Color(0xFF1B6C1F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFA0F598), onPrimaryContainer = Color(0xFF002204),
    secondary = Color(0xFF53634E), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6E8CE), onSecondaryContainer = Color(0xFF111F0F),
    tertiary = Color(0xFF39656B), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFBCEBF2), onTertiaryContainer = Color(0xFF001F23),
    error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF8FBF1), onBackground = Color(0xFF191D17),
    surface = Color(0xFFF8FBF1), onSurface = Color(0xFF191D17),
    surfaceVariant = Color(0xFFDEE5D8), onSurfaceVariant = Color(0xFF424940),
    outline = Color(0xFF72796F), outlineVariant = Color(0xFFC2C9BD),
    surfaceBright = Color(0xFFF8FBF1), surfaceDim = Color(0xFFD8DBD2),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF2F5EB),
    surfaceContainer = Color(0xFFECEFE5), surfaceContainerHigh = Color(0xFFE6E9E0),
    surfaceContainerHighest = Color(0xFFE1E4DA),
    primaryFixed = Color(0xFFA0F598), primaryFixedDim = Color(0xFF85D97E),
    onPrimaryFixed = Color(0xFF002204), onPrimaryFixedVariant = Color(0xFF005313),
    secondaryFixed = Color(0xFFD6E8CE), secondaryFixedDim = Color(0xFFBACCB3),
    onSecondaryFixed = Color(0xFF111F0F), onSecondaryFixedVariant = Color(0xFF3B4B38),
    tertiaryFixed = Color(0xFFBCEBF2), tertiaryFixedDim = Color(0xFFA1CED5),
    onTertiaryFixed = Color(0xFF001F23), onTertiaryFixedVariant = Color(0xFF1F4D53),
)

private val DarkFallback: ColorScheme = darkColorScheme(
    primary = Color(0xFF85D97E), onPrimary = Color(0xFF00390A),
    primaryContainer = Color(0xFF005313), onPrimaryContainer = Color(0xFFA0F598),
    secondary = Color(0xFFBACCB3), onSecondary = Color(0xFF253423),
    secondaryContainer = Color(0xFF3B4B38), onSecondaryContainer = Color(0xFFD6E8CE),
    tertiary = Color(0xFFA1CED5), onTertiary = Color(0xFF00363C),
    tertiaryContainer = Color(0xFF1F4D53), onTertiaryContainer = Color(0xFFBCEBF2),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF10140F), onBackground = Color(0xFFE0E4DA),
    surface = Color(0xFF10140F), onSurface = Color(0xFFE0E4DA),
    surfaceVariant = Color(0xFF424940), onSurfaceVariant = Color(0xFFC2C9BD),
    outline = Color(0xFF8C9388), outlineVariant = Color(0xFF424940),
    surfaceBright = Color(0xFF353A34), surfaceDim = Color(0xFF10140F),
    surfaceContainerLowest = Color(0xFF0B0F0A), surfaceContainerLow = Color(0xFF191D17),
    surfaceContainer = Color(0xFF1D211B), surfaceContainerHigh = Color(0xFF272B25),
    surfaceContainerHighest = Color(0xFF323630),
    primaryFixed = Color(0xFFA0F598), primaryFixedDim = Color(0xFF85D97E),
    onPrimaryFixed = Color(0xFF002204), onPrimaryFixedVariant = Color(0xFF005313),
    secondaryFixed = Color(0xFFD6E8CE), secondaryFixedDim = Color(0xFFBACCB3),
    onSecondaryFixed = Color(0xFF111F0F), onSecondaryFixedVariant = Color(0xFF3B4B38),
    tertiaryFixed = Color(0xFFBCEBF2), tertiaryFixedDim = Color(0xFFA1CED5),
    onTertiaryFixed = Color(0xFF001F23), onTertiaryFixedVariant = Color(0xFF1F4D53),
)

private val ModForgeShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(40.dp),
    largeIncreased = RoundedCornerShape(32.dp),
    extraLargeIncreased = RoundedCornerShape(48.dp),
    extraExtraLarge = RoundedCornerShape(56.dp),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ModForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    animations: Boolean = true,
    seed: Int? = null,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = when {
        seed != null -> remember(seed, darkTheme) { seedScheme(seed, darkTheme) }
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkFallback
        else -> LightFallback
    }

    CompositionLocalProvider(LocalDarkTheme provides darkTheme, LocalAnimations provides animations) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = ModForgeShapes,
            typography = ModForgeTypography,
            content = content,
        )
    }
}

val LocalDarkTheme = staticCompositionLocalOf { false }

val LocalAnimations = staticCompositionLocalOf { true }
