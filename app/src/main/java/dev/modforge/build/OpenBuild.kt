package dev.modforge.build

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

object OpenBuild {
    const val EXTRA = "dev.modforge.OPEN_BUILD"
    var modId by mutableStateOf<String?>(null)
}
