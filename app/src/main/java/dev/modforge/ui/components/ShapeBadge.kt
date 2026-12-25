package dev.modforge.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object Badges {
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun cookie(): Shape = MaterialShapes.Cookie9Sided.toShape()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun clover(): Shape = MaterialShapes.Clover4Leaf.toShape()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun sunny(): Shape = MaterialShapes.Sunny.toShape()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun flower(): Shape = MaterialShapes.Flower.toShape()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun softBurst(): Shape = MaterialShapes.SoftBurst.toShape()
}

@Composable
fun ShapeBadge(
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    shape: Shape = CircleShape,
) {
    Box(
        modifier.size(size).clip(shape).background(container),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(size * 0.5f))
    }
}
