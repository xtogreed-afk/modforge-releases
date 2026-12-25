package dev.modforge.build

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CompletableDeferred

object DeleteConfirm {
    class Request(val repo: String, val paths: List<String>) { val answer = CompletableDeferred<Boolean>() }

    var pending by mutableStateOf<Request?>(null)
        private set

    suspend fun ask(repo: String, paths: List<String>): Boolean {
        val r = Request(repo, paths)
        pending = r
        try { return r.answer.await() } finally { if (pending === r) pending = null }
    }
}
