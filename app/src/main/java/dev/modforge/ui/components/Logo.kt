package dev.modforge.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun BlockLogo(size: Dp = 96.dp, bobbing: Boolean = true, modifier: Modifier = Modifier) {
    val top = MaterialTheme.colorScheme.primaryContainer
    val left = MaterialTheme.colorScheme.primary
    val right = MaterialTheme.colorScheme.tertiary

    val transition = rememberInfiniteTransition(label = "logo")
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (bobbing) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob",
    )

    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val dy = -h * 0.05f * bob

        fun p(x: Float, y: Float) = Offset(x * w, y * h + dy)

        fun face(a: Offset, b: Offset, c: Offset, d: Offset) = Path().apply {
            moveTo(a.x, a.y)
            lineTo(b.x, b.y)
            lineTo(c.x, c.y)
            lineTo(d.x, d.y)
            close()
        }

        val t = p(0.50f, 0.08f)
        val ur = p(0.92f, 0.30f)
        val lr = p(0.92f, 0.72f)
        val b = p(0.50f, 0.94f)
        val ll = p(0.08f, 0.72f)
        val ul = p(0.08f, 0.30f)
        val c = p(0.50f, 0.52f)

        drawPath(face(t, ur, c, ul), top)
        drawPath(face(ul, c, b, ll), left)
        drawPath(face(c, ur, lr, b), right)
    }
}
