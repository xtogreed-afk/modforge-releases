package dev.modforge.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration

@Composable
fun isWideScreen(): Boolean = LocalConfiguration.current.screenWidthDp >= 840
