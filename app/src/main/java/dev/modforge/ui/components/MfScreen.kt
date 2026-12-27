package dev.modforge.ui.components

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.AlertDialog
import androidx.activity.compose.BackHandler
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import dev.modforge.tr
import dev.modforge.ui.theme.Spacing

class MfAction(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

private class MfActionSlot {
    var action by mutableStateOf<MfAction?>(null)
    var dirty by mutableStateOf(false)
}

private val LocalMfActionSlot = compositionLocalOf<MfActionSlot?> { null }

@Composable
fun MfBottomAction(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val slot = LocalMfActionSlot.current ?: return
    SideEffect { slot.action = MfAction(label, enabled, onClick) }
    DisposableEffect(slot) { onDispose { slot.action = null } }
}

@Composable
fun MfDraft(vararg values: Any?) {
    val slot = LocalMfActionSlot.current ?: return
    val initial = remember(slot) { values.toList() }
    val dirty = values.toList() != initial
    SideEffect { slot.dirty = dirty }
}

@Composable
private fun DiscardDialog(onKeep: () -> Unit, onDiscard: () -> Unit) {
    AlertDialog(
        onDismissRequest = onKeep,
        title = { Text(tr("Выйти без сохранения?", "Discard changes?")) },
        text = { Text(tr("Введённое пропадёт.", "What you entered will be lost.")) },
        confirmButton = { TextButton(onClick = onDiscard) { Text(tr("Выйти", "Discard")) } },
        dismissButton = { TextButton(onClick = onKeep) { Text(tr("Остаться", "Keep editing")) } },
    )
}

@Composable
fun MfScreen(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: MfAction? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val slot = remember { MfActionSlot() }
    var ask by remember { mutableStateOf(false) }
    val close = { if (slot.dirty) ask = true else onClose() }
    BackHandler(enabled = slot.dirty) { ask = true }
    if (ask) DiscardDialog(onKeep = { ask = false }, onDiscard = onClose)
    Scaffold(
        modifier = modifier.imePadding().nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(title) },
                subtitle = subtitle?.let { { Text(it) } },
                navigationIcon = {
                    IconButton(onClick = close) { Icon(Icons.Rounded.Close, tr("Закрыть", "Close")) }
                },
                actions = actions,
                scrollBehavior = scroll,
            )
        },
        bottomBar = {
            val main = slot.action ?: action
            if (main != null) Surface {
                Box(Modifier.navigationBarsPadding().padding(horizontal = Spacing.l, vertical = Spacing.m)) {
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = main.onClick,
                        enabled = main.enabled,
                        modifier = Modifier.fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                    ) { Text(main.label) }
                }
            }
        },
        content = { insets -> CompositionLocalProvider(LocalMfActionSlot provides slot) { content(insets) } },
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun MfSheet(title: String, onClose: () -> Unit, subtitle: String? = null, content: @Composable () -> Unit) {
    val slot = remember { MfActionSlot() }
    var ask by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    if (ask) DiscardDialog(
        onKeep = { ask = false; scope.launch { sheet.show() } },
        onDiscard = onClose,
    )
    ModalBottomSheet(onDismissRequest = { if (slot.dirty) ask = true else onClose() }, sheetState = sheet) {
        Column(Modifier.imePadding()) {
            Text(title, Modifier.padding(horizontal = Spacing.l), style = MaterialTheme.typography.titleLargeEmphasized)
            if (subtitle != null) Text(subtitle, Modifier.padding(horizontal = Spacing.l), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f, fill = false)) {
                CompositionLocalProvider(LocalMfActionSlot provides slot) { content() }
            }
            slot.action?.let { main ->
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = main.onClick,
                    enabled = main.enabled,
                    modifier = Modifier.padding(horizontal = Spacing.l, vertical = Spacing.m)
                        .fillMaxWidth().heightIn(min = ButtonDefaults.MediumContainerHeight),
                ) { Text(main.label) }
            }
        }
    }
}
