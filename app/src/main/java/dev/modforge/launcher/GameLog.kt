package dev.modforge.launcher

import dev.modforge.tr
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
                    if (crash != null) appendLine(tr("-- $crash (может быть старым, смотрите дату)\n", "-- $crash (may be old, check the date)\n") + files.readText("$dir/crash-reports/$crash", 8_000).orEmpty())
                    appendLine(tr("-- конец latest.log\n", "-- end of latest.log\n") + (files.readTail("$dir/logs/latest.log", 8_000) ?: tr("лога нет", "no log")))
                }
            }.take(24_000)
        }
    }
}
