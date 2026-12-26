package dev.modforge.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransition = compositionLocalOf<SharedTransitionScope?> { null }
val LocalScreenVisibility = compositionLocalOf<AnimatedVisibilityScope?> { null }

object BadgeSource {
    var fromContinue by mutableStateOf(false)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedBadge(modId: String): Modifier {
    val shared = LocalSharedTransition.current ?: return this
    val visibility = LocalScreenVisibility.current ?: return this
    return with(shared) {
        this@sharedBadge.sharedElement(rememberSharedContentState("badge-$modId"), visibility)
    }
}
