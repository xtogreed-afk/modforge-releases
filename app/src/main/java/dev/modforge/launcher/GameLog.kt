package dev.modforge.launcher

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object GameLog {
    suspend fun read(ctx: Context, loaderId: String, mc: String): String {
        val found = when (val r = GameTester.locate(ctx, loaderId, mc)) {
            is Located.Problem -> return r.text
            is Located.Found -> r
        }
        return withContext(Dispatchers.IO) {
            val files = ShizukuBridge.files()
            found.matches.joinToString("\n\n") { v ->
                val dir = ZalithLayout.versionDir(found.pkg, v.dirName)
                val crash = files.list("$dir/crash-reports").filter { it.endsWith(".txt") }.maxOrNull()
                buildString {
                    appendLine("== ${v.dirName}")
                    if (crash != null) appendLine("-- $crash (может быть старым, смотри дату)\n" + files.readText("$dir/crash-reports/$crash", 8_000).orEmpty())
                    appendLine("-- конец latest.log\n" + (files.readTail("$dir/logs/latest.log", 8_000) ?: "лога нет"))
                }
            }.take(24_000)
        }
    }
}
