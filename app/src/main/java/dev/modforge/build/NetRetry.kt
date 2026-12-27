package dev.modforge.build

import dev.modforge.tr
import kotlinx.coroutines.delay

class NetworkException(message: String) : BuildException(message)

object NetRetry {
    val DELAYS = listOf(2_000L, 5_000L, 10_000L, 20_000L, 30_000L, 60_000L)

    internal var pause: suspend (Long) -> Unit = { delay(it) }
    internal var clock: () -> Long = { System.currentTimeMillis() }

    fun temporary(code: Int) = code == 429 || code in 500..599

    suspend fun <T> run(onRetry: (NetworkException) -> Unit = {}, block: () -> T): T {
        for (wait in DELAYS) {
            try {
                return block()
            } catch (e: NetworkException) {
                onRetry(e)
                pause(wait)
            }
        }
        return block()
    }

    suspend fun response(onRetry: (NetworkException) -> Unit = {}, block: () -> GitHubApi.Response): GitHubApi.Response =
        run(onRetry) {
            val r = block()
            if (temporary(r.code)) throw NetworkException(tr("GitHub временно недоступен (${r.code})", "GitHub is temporarily unavailable (${r.code})"))
            r
        }
}
