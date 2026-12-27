package dev.modforge.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

object Spacing {
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 20.dp
    val xxl = 32.dp
}

private val base = Typography()

internal val ModForgeTypography = base.copy(
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.Bold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    displayLargeEmphasized = base.displayLarge.copy(fontWeight = FontWeight.ExtraBold),
    displayMediumEmphasized = base.displayMedium.copy(fontWeight = FontWeight.ExtraBold),
    displaySmallEmphasized = base.displaySmall.copy(fontWeight = FontWeight.ExtraBold),
    headlineLargeEmphasized = base.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
    headlineMediumEmphasized = base.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
    headlineSmallEmphasized = base.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
    titleLargeEmphasized = base.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
    titleMediumEmphasized = base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmallEmphasized = base.titleSmall.copy(fontWeight = FontWeight.Bold),
    labelLargeEmphasized = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMediumEmphasized = base.labelMedium.copy(fontWeight = FontWeight.Bold),
    labelSmallEmphasized = base.labelSmall.copy(fontWeight = FontWeight.Bold),
    bodyLargeEmphasized = base.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
    bodyMediumEmphasized = base.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
    bodySmallEmphasized = base.bodySmall.copy(fontWeight = FontWeight.SemiBold),
)
