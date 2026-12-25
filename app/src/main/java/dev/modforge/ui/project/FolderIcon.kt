package dev.modforge.ui.project

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Coffee
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import dev.modforge.editor.FolderKind

@Composable
fun FolderIcon(rel: String, modifier: Modifier = Modifier, open: Boolean = false, description: String? = null) {
    val kind = FolderKind.of(rel)
    val tint = if (kind == FolderKind.PLAIN) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary

    Crossfade(open && kind == FolderKind.PLAIN, modifier, animationSpec = tween(FOLDER_ANIM_MS), label = "folder") { opened ->
        Icon(
            when (kind) {
                FolderKind.JAVA -> Icons.Rounded.Coffee
                FolderKind.RESOURCES -> Icons.Rounded.Inventory2
                FolderKind.ASSETS -> Icons.Rounded.Palette
                FolderKind.DATA -> Icons.Rounded.Storage
                FolderKind.PLAIN -> if (opened) Icons.Rounded.FolderOpen else Icons.Rounded.Folder
            },
            description, Modifier.fillMaxSize(), tint = tint,
        )
    }
}

const val FOLDER_ANIM_MS = 220

@Composable
fun FolderChevron(open: Boolean, modifier: Modifier = Modifier, description: String? = null, tint: Color = LocalContentColor.current) {
    val angle by animateFloatAsState(if (open) 90f else 0f, tween(FOLDER_ANIM_MS), label = "chevron")
    Icon(Icons.Rounded.ChevronRight, description, modifier.rotate(angle), tint = tint)
}
