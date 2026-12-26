package dev.modforge.ui.project

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.modforge.build.BuildPhase
import dev.modforge.build.BuildStage
import dev.modforge.build.StageState
import dev.modforge.ui.components.Badges
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BuildHero(
    phase: BuildPhase,
    title: String,
    subtitle: String,
    counter: String,
    celebrate: Boolean,
    onCelebrated: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            when (phase) {
                BuildPhase.Running -> ContainedLoadingIndicator(Modifier.size(128.dp))
                BuildPhase.Success -> SuccessBurst(celebrate, onCelebrated)
                else -> Box(
                    Modifier.size(128.dp).clip(Badges.softBurst()).background(cs.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (phase == BuildPhase.Cancelled) Icons.Rounded.Stop else Icons.Rounded.Close,
                        null, Modifier.size(56.dp), tint = cs.onErrorContainer,
                    )
                }
            }
        }
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, maxLines = 3)
        Text(counter, style = MaterialTheme.typography.titleMedium, color = cs.primary)
    }
}

private class Particle(val angle: Float, val distance: Float, val size: Float, val color: Int, val spin: Float)

@Composable
private fun SuccessBurst(play: Boolean, onPlayed: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scale = remember { Animatable(if (play) 0.2f else 1f) }
    val burst = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (play) {
            onPlayed()
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
        }
    }
    LaunchedEffect(Unit) { if (burst.value < 1f) burst.animateTo(1f, tween(1600, easing = LinearOutSlowInEasing)) }

    val particles = remember {
        val r = Random(7)
        List(56) {
            Particle(
                angle = (r.nextFloat() * 2 * PI).toFloat(), distance = 0.55f + r.nextFloat() * 0.75f,
                size = 4f + r.nextFloat() * 6f, color = r.nextInt(3), spin = r.nextFloat() * 720f - 360f,
            )
        }
    }
    val colors = listOf(cs.primary, cs.secondary, cs.tertiary)
    Canvas(Modifier.size(180.dp)) {
        val t = burst.value
        if (t >= 1f) return@Canvas
        particles.forEach { p ->
            val d = p.distance * size.minDimension * t
            val at = Offset(center.x + cos(p.angle) * d, center.y + sin(p.angle) * d + size.minDimension * 0.35f * t * t)
            val side = p.size.dp.toPx()
            rotate(p.spin * t, at) {
                drawRect(
                    colors[p.color].copy(alpha = 1f - t * t), Offset(at.x - side / 2, at.y - side / 4),
                    androidx.compose.ui.geometry.Size(side, side / 2),
                )
            }
        }
    }
    Box(
        Modifier.size(128.dp)
            .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .clip(Badges.cookie()).background(cs.tertiaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.Check, null, Modifier.size(64.dp), tint = cs.onTertiaryContainer)
    }
}

@Composable
internal fun StageList(stages: List<BuildStage>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        stages.forEachIndexed { i, stage -> StageCard(i + 1, stage) }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StageCard(number: Int, stage: BuildStage) {
    val cs = MaterialTheme.colorScheme
    val (container, content) = when (stage.state) {
        StageState.Active -> cs.primaryContainer to cs.onPrimaryContainer
        StageState.Failed -> cs.errorContainer to cs.onErrorContainer
        StageState.Done -> cs.surfaceContainerHigh to cs.onSurface
        StageState.Waiting -> cs.surfaceContainerLow to cs.onSurfaceVariant
    }
    val bg by animateColorAsState(container, label = "stage")
    Surface(shape = MaterialTheme.shapes.large, color = bg, contentColor = content) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (stage.state == StageState.Active) 18.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                when (stage.state) {
                    StageState.Active -> ContainedLoadingIndicator(Modifier.size(36.dp))
                    StageState.Done -> Box(Modifier.size(36.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, "Готово", Modifier.size(20.dp), tint = cs.onPrimary)
                    }
                    StageState.Failed -> Icon(Icons.Rounded.Close, "Ошибка", Modifier.size(28.dp))
                    StageState.Waiting -> Text("$number", style = MaterialTheme.typography.titleMedium)
                }
            }
            Column {
                Text(stage.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                stage.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}
