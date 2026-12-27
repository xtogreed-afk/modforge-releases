package dev.modforge.editor

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest

object AutoSave {
    const val SAVE_AFTER = 1_500L

    const val SETTLE_AFTER = 4_000L

    suspend fun watch(texts: Flow<String>, save: () -> Unit, settled: () -> Unit) {
        texts.collectLatest {
            delay(SAVE_AFTER)
            save()
            delay(SETTLE_AFTER)
            settled()
        }
    }
}
