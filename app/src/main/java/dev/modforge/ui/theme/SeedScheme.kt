package dev.modforge.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

fun seedScheme(seed: Int, dark: Boolean): ColorScheme {
    val p = SeedPalette(seed)
    val s = SeedPalette(seed, scale = 0.33)
    val t = SeedPalette(seed, turn = 60.0, scale = 0.5)
    val n = SeedPalette(seed, scale = 0.3, maxChroma = 22.0)
    val v = SeedPalette(seed, scale = 0.4, maxChroma = 28.0)
    fun SeedPalette.c(tone: Int) = Color(tone(tone))
    fun SeedPalette.c(light: Int, night: Int) = c(if (dark) night else light)

    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.c(40, 80), onPrimary = p.c(100, 20),
        primaryContainer = p.c(85, 32), onPrimaryContainer = p.c(10, 90),
        inversePrimary = p.c(80, 40), surfaceTint = p.c(40, 80),
        secondary = s.c(40, 80), onSecondary = s.c(100, 20),
        secondaryContainer = s.c(85, 32), onSecondaryContainer = s.c(10, 90),
        tertiary = t.c(40, 80), onTertiary = t.c(100, 20),
        tertiaryContainer = t.c(85, 32), onTertiaryContainer = t.c(10, 90),
        background = n.c(95, 10), onBackground = n.c(10, 90),
        surface = n.c(95, 10), onSurface = n.c(10, 90),
        surfaceVariant = v.c(88, 30), onSurfaceVariant = v.c(30, 80),
        primaryFixed = p.c(90), primaryFixedDim = p.c(80),
        onPrimaryFixed = p.c(10), onPrimaryFixedVariant = p.c(30),
        secondaryFixed = s.c(90), secondaryFixedDim = s.c(80),
        onSecondaryFixed = s.c(10), onSecondaryFixedVariant = s.c(30),
        tertiaryFixed = t.c(90), tertiaryFixedDim = t.c(80),
        onTertiaryFixed = t.c(10), onTertiaryFixedVariant = t.c(30),
        outline = v.c(48, 62), outlineVariant = v.c(76, 36),
        inverseSurface = n.c(20, 90), inverseOnSurface = n.c(95, 20),
        surfaceBright = n.c(98, 28), surfaceDim = n.c(84, 10),
        surfaceContainerLowest = n.c(99, 6), surfaceContainerLow = n.c(93, 14),
        surfaceContainer = n.c(91, 17), surfaceContainerHigh = n.c(89, 21),
        surfaceContainerHighest = n.c(87, 25),
    )
}
