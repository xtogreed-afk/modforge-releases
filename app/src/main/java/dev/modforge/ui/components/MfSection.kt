package dev.modforge.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.modforge.ui.theme.Spacing

@Composable
fun <T> MfSection(
    items: List<T>,
    onClick: (T) -> Unit,
    headline: (T) -> String,
    modifier: Modifier = Modifier,
    title: String? = null,
    supporting: (T) -> String? = { null },
    leading: (@Composable (T) -> Unit)? = null,
    trailing: (@Composable (T) -> Unit)? = null,
) {
    Column(modifier) {
        if (title != null) Text(
            title, Modifier.padding(start = Spacing.m, top = Spacing.l, bottom = Spacing.s),
            style = MaterialTheme.typography.titleSmallEmphasized, color = MaterialTheme.colorScheme.primary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            items.forEachIndexed { i, item ->
                val sub = supporting(item)
                SegmentedListItem(
                    onClick = { onClick(item) },
                    shapes = ListItemDefaults.segmentedShapes(index = i, count = items.size),
                    leadingContent = leading?.let { { it(item) } },
                    trailingContent = trailing?.let { { it(item) } },
                    supportingContent = sub?.let { { Text(it) } },
                ) { Text(headline(item)) }
            }
        }
    }
}
