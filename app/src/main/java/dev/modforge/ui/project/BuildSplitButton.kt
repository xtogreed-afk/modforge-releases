package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

internal class SplitAction(val title: String, val icon: ImageVector, val enabled: Boolean = true, val run: () -> Unit)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BuildSplitButton(main: SplitAction, more: List<SplitAction>, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.LeadingButton(onClick = main.run, enabled = main.enabled) {
                    Icon(main.icon, null, Modifier.size(SplitButtonDefaults.LeadingIconSize))
                    Spacer(Modifier.width(8.dp))
                    Text(main.title)
                }
            },
            trailingButton = {
                SplitButtonDefaults.TrailingButton(checked = open, onCheckedChange = { open = it }) {
                    Icon(Icons.Rounded.KeyboardArrowDown, tr("Другие действия", "More actions"), Modifier.size(SplitButtonDefaults.TrailingIconSize))
                }
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            more.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.title) },
                    leadingIcon = { Icon(a.icon, null) },
                    enabled = a.enabled,
                    onClick = { open = false; a.run() },
                )
            }
        }
    }
}
