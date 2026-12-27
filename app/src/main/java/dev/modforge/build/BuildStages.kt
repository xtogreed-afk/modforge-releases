package dev.modforge.build

import dev.modforge.tr

class StageStep(val name: String, val done: Boolean, val running: Boolean, val failed: Boolean)

enum class StageState { Waiting, Active, Done, Failed }

data class BuildStage(val title: String, val state: StageState, val detail: String? = null)

object BuildStages {
    private val SEND = setOf(tr("Проверка репозитория", "Checking repository"), tr("Отправка файлов", "Uploading files"), tr("Коммит", "Commit"), tr("Запуск сборки", "Starting build"))
    private val DOWNLOAD = tr("Скачивание jar", "Downloading jar")
    private val TITLES = listOf(tr("Отправка проекта", "Uploading project"), tr("Подготовка сервера", "Setting up server"), tr("Компиляция мода", "Compiling mod"), tr("Готовый jar", "Finished jar"))

    fun of(steps: List<StageStep>, finished: Boolean, success: Boolean): List<BuildStage> {
        if (success) return TITLES.map { BuildStage(it, StageState.Done) }

        val groups = List(TITLES.size) { ArrayList<StageStep>() }
        var compiling = false
        for (s in steps) {
            val group = when {
                s.name in SEND -> 0
                s.name == DOWNLOAD -> 3
                else -> {
                    if (s.name.equals("build", ignoreCase = true) || s.name.equals("datagen", ignoreCase = true)) compiling = true
                    if (compiling) 2 else 1
                }
            }
            groups[group] += s
        }

        val states = groups.map { g ->
            when {
                g.any { it.failed } -> StageState.Failed
                g.isNotEmpty() && g.all { it.done } -> StageState.Done
                g.any { it.running || it.done } -> StageState.Active
                else -> StageState.Waiting
            }
        }.toMutableList()

        val broken = states.indexOf(StageState.Failed)
        if (broken >= 0) {
            for (i in broken + 1 until states.size) states[i] = StageState.Waiting
        } else {
            if (StageState.Active !in states) {
                val next = states.indexOfFirst { it != StageState.Done }
                if (next >= 0) states[next] = StageState.Active
            }
            if (finished) states.indexOf(StageState.Active).let { if (it >= 0) states[it] = StageState.Failed }
        }

        return TITLES.mapIndexed { i, title ->
            val detail = when (states[i]) {
                StageState.Active -> groups[i].firstOrNull { it.running }?.name
                StageState.Failed -> groups[i].firstOrNull { it.failed }?.name
                else -> null
            }
            BuildStage(title, states[i], detail)
        }
    }
}
