package dev.modforge.ui.home

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.modforge.ModForgeApp
import dev.modforge.data.ProjectMeta
import dev.modforge.generator.MetaWriter
import dev.modforge.ui.components.Badges
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ModBadge(p: ProjectMeta, size: Dp = 56.dp, modifier: Modifier = Modifier) {
    val repo = (LocalContext.current.applicationContext as ModForgeApp).repo
    val id = p.config.modId
    val picture by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(repo.projectDir(id), MetaWriter.iconFile(p.config.loaderId, id))
                if (f.isFile && f.length() < 1_000_000) BitmapFactory.decodeFile(f.path)?.asImageBitmap() else null
            }.getOrNull()
        }
    }

    val colors = MaterialTheme.colorScheme
    val hash = id.hashCode()
    val (container, content) = when (Math.floorMod(hash, 6)) {
        0 -> colors.primaryContainer to colors.onPrimaryContainer
        1 -> colors.secondaryContainer to colors.onSecondaryContainer
        2 -> colors.tertiaryContainer to colors.onTertiaryContainer
        3 -> colors.primary to colors.onPrimary
        4 -> colors.secondary to colors.onSecondary
        else -> colors.tertiary to colors.onTertiary
    }
    val shape = when (Math.floorMod(Math.floorDiv(hash, 6), 5)) {
        0 -> Badges.cookie()
        1 -> Badges.clover()
        2 -> Badges.sunny()
        3 -> Badges.flower()
        else -> Badges.softBurst()
    }

    Box(modifier.size(size).clip(shape).background(container), contentAlignment = Alignment.Center) {
        val image = picture
        if (image != null) {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.None)
        } else {
            Text(
                p.config.modName.trim().take(1).uppercase(), color = content,
                style = if (size >= 64.dp) MaterialTheme.typography.headlineMediumEmphasized else MaterialTheme.typography.titleLargeEmphasized,
            )
        }
    }
}
