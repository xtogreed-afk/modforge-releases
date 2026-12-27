package dev.modforge.ui.boot

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.modforge.ui.components.BlockLogo
import dev.modforge.ui.components.WaveProgress

@Composable
fun BootScreen(state: BootState, onRetry: () -> Unit) {
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).padding(horizontal = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BlockLogo(size = 112.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                "ModForge",
                style = MaterialTheme.typography.displayMediumEmphasized,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                tr("Мастерская модов для Minecraft", "A Minecraft mod workshop"),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(48.dp))

            if (state.error == null) {
                WaveProgress(progress = state.progress, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(16.dp))
                AnimatedContent(
                    targetState = state.label,
                    transitionSpec = {
                        (slideInVertically(spatial) { it / 2 } + fadeIn(effects)) togetherWith
                            (slideOutVertically(spatial) { -it / 2 } + fadeOut(effects))
                    },
                    label = "bootLabel",
                ) { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    state.error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(16.dp))
                Button(shapes = ButtonDefaults.shapes(), onClick = onRetry) { Text(tr("Повторить", "Retry")) }
            }
        }
    }
}
