package dev.modforge.ui.boot

import dev.modforge.tr
import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.modforge.ModForgeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class BootState(
    val progress: Float = 0f,
    val label: String = tr("Запуск…", "Starting…"),
    val done: Boolean = false,
    val error: String? = null,
)

data class VersionsState(
    val refreshing: Boolean = false,
    val source: String = "snapshot",
    val updatedAt: Long = 0L,
    val message: String? = null,
)

data class MdkCacheState(
    val running: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val label: String = "",
    val cached: Int = 0,
    val message: String? = null,
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as ModForgeApp).repo

    private val _boot = MutableStateFlow(BootState())
    val boot: StateFlow<BootState> = _boot.asStateFlow()

    private val _versions = MutableStateFlow(
        VersionsState(source = repo.matrix.source, updatedAt = repo.matrix.updatedAt),
    )
    val versions: StateFlow<VersionsState> = _versions.asStateFlow()

    private val _mdk = MutableStateFlow(MdkCacheState())
    val mdk: StateFlow<MdkCacheState> = _mdk.asStateFlow()

    init {
        start()
        viewModelScope.launch { _mdk.update { it.copy(cached = withContext(Dispatchers.IO) { repo.cachedMdkCount() }) } }
    }

    fun prefetchMdks() {
        if (_mdk.value.running) return
        _mdk.update { it.copy(running = true, done = 0, total = 0, label = "", message = null) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                repo.prefetchMdks { done, total, label ->
                    _mdk.update { it.copy(done = done, total = total, label = label) }
                }
            }
            val cached = withContext(Dispatchers.IO) { repo.cachedMdkCount() }
            _mdk.value = MdkCacheState(
                cached = cached,
                message = when {
                    r.ok == 0 && r.failed == 0 -> tr("Нечего скачивать", "Nothing to download")
                    r.failed == 0 -> tr("Готово: скачано ${r.ok}", "Done: ${r.ok} downloaded")
                    r.ok == 0 -> tr("Нет связи с источниками — проверьте интернет", "Can't reach the sources. Check your internet")
                    else -> tr("Скачано ${r.ok}, не удалось ${r.failed}", "${r.ok} downloaded, ${r.failed} failed")
                },
            )
        }
    }

    fun retry() {
        _boot.value = BootState()
        start()
    }

    fun refreshVersions() {
        if (_versions.value.refreshing) return
        _versions.update { it.copy(refreshing = true, message = null) }
        viewModelScope.launch {
            val r = repo.refreshVersions()
            val m = repo.matrix
            _versions.value = VersionsState(
                refreshing = false,
                source = m.source,
                updatedAt = m.updatedAt,
                message = when {
                    r.warnings.isEmpty() -> null
                    m.source == "live" -> tr("Часть источников недоступна: ", "Some sources are unavailable: ") + r.warnings.joinToString("; ")
                    else -> tr("Нет связи с источниками — используются сохранённые версии", "Can't reach the sources. Using saved versions")
                },
            )
        }
    }

    private fun start() {
        viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            try {
                step(0.05f, tr("Читаю матрицу версий", "Reading version matrix"))
                val loaders = withContext(Dispatchers.IO) { repo.matrix.loaders.size }
                step(0.35f, tr("Загрузчиков: $loaders", "Loaders: $loaders"))

                step(0.40f, tr("Проверяю шаблоны", "Checking templates"))
                val problems = withContext(Dispatchers.IO) { repo.selfCheck() }
                if (problems.isNotEmpty()) {
                    _boot.update {
                        it.copy(error = tr("Шаблоны повреждены:\n", "Templates are damaged:\n") + problems.take(5).joinToString("\n"))
                    }
                    return@launch
                }
                step(0.80f, tr("Готовлю рабочую папку", "Preparing workspace"))
                withContext(Dispatchers.IO) { repo.projectsRoot }

                step(1f, tr("Готово", "Done"))
                val rest = 1100 - (SystemClock.elapsedRealtime() - started)
                if (rest > 0) delay(rest)
                _boot.update { it.copy(done = true) }

                val m = repo.matrix
                if (m.source != "live" || System.currentTimeMillis() - m.updatedAt > 6 * 3600_000L) refreshVersions()
            } catch (e: Exception) {
                _boot.update { it.copy(error = e.message ?: e.toString()) }
            }
        }
    }

    private suspend fun step(progress: Float, label: String) {
        _boot.update { it.copy(progress = progress, label = label) }
        delay(120)
    }
}
