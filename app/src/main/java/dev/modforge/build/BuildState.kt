package dev.modforge.build

import dev.modforge.tr
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class BuildPhase { Form, Running, Success, Failed, Cancelled }

class BuildUiState : BuildListener {
    val lines = mutableStateListOf<LogLine>()
    var stepList by mutableStateOf<List<StepState>>(emptyList())
        private set
    var phase by mutableStateOf(BuildPhase.Form)
    var outcome by mutableStateOf<BuildOutcome?>(null)
    var error by mutableStateOf<String?>(null)
    var startedAt by mutableLongStateOf(0L)
    var endedAt by mutableLongStateOf(0L)
    var savePrompted by mutableStateOf(false)
    var savedTo by mutableStateOf<String?>(null)
    var celebrated by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
        private set
    private var stage = 0f

    val currentStep: String get() = stepList.firstOrNull { it.running }?.name.orEmpty()

    override fun log(line: LogLine) {
        if (lines.size >= MAX_LINES) lines.removeRange(0, 500)
        lines.add(line)
    }

    override fun logAll(lines: List<LogLine>) {
        this.lines.addAll(lines)
    }

    override fun steps(steps: List<StepState>) {
        stepList = steps
        stage = 0f
        recompute()
    }

    override fun stageProgress(fraction: Float) {
        stage = fraction.coerceIn(0f, 1f)
        recompute()
    }

    private fun recompute() {
        val s = stepList
        if (s.isEmpty()) return
        val total = maxOf(s.size, EXPECTED).toFloat()
        val running = if (s.any { it.running }) (if (stage > 0f) stage else 0.4f) else 0f
        progress = maxOf(progress, ((s.count { it.done } + running) / total).coerceIn(0f, 0.99f))
    }

    fun finish(p: BuildPhase) {
        endedAt = System.currentTimeMillis()
        if (p == BuildPhase.Success) progress = 1f
        phase = p
    }

    fun reset() {
        lines.clear()
        stepList = emptyList()
        outcome = null
        error = null
        progress = 0f
        stage = 0f
        startedAt = 0L
        endedAt = 0L
        savePrompted = false
        savedTo = null
        celebrated = false
    }

    fun asText(): String = lines.joinToString("\n") { it.text }

    private companion object {
        const val MAX_LINES = 6000
        const val EXPECTED = 13
    }
}

fun formatElapsed(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
    else "%d:%02d".format(s / 60, s % 60)
}

fun formatSize(bytes: Long): String =
    if (bytes >= 1_048_576L) tr("%.1f МБ", "%.1f MB").format(bytes / 1_048_576.0)
    else tr("%d КБ", "%d KB").format(maxOf(1L, bytes / 1024))
