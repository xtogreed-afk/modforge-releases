package dev.modforge.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.modforge.ui.theme.LocalAnimations
import kotlinx.coroutines.delay

fun Modifier.appear(index: Int = 0): Modifier = composed {
    if (!LocalAnimations.current) return@composed Modifier
    val spec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    var done by rememberSaveable { mutableStateOf(false) }
    val a = remember { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!done) {
            delay(index * 60L)
            done = true
        }
        a.animateTo(1f, spec)
    }
    graphicsLayer {
        alpha = a.value.coerceIn(0f, 1f)
        val shift = 1f - a.value
        translationY = shift * 40.dp.toPx()
    }
}

fun Modifier.pulse(): Modifier = composed {
    val scale by rememberInfiniteTransition(label = "pulse")
        .animateFloat(1f, 1.1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

@Composable
fun TypingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { i ->
            val y by t.animateFloat(
                0f, -5f,
                infiniteRepeatable(tween(350), RepeatMode.Reverse, StartOffset(i * 120)), label = "dot",
            )
            Box(Modifier.offset(y = y.dp).size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        }
    }
}
