package dev.modforge.ui.wizard

import dev.modforge.tr
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.modforge.ModForgeApp
import dev.modforge.data.Entry
import dev.modforge.data.LoaderDef
import dev.modforge.data.MappingOption
import dev.modforge.data.ProjectMeta
import dev.modforge.generator.FieldErrors
import dev.modforge.generator.Naming
import dev.modforge.generator.ProjectConfig
import dev.modforge.generator.Validators
import dev.modforge.generator.formatTree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.OutputStream

enum class Step { Loader, Version, Details, Build, Done }

data class WizardState(
    val step: Step = Step.Loader,
    val loaderId: String? = null,
    val mcVersion: String? = null,
    val mappingId: String? = null,
    val name: String = "",
    val modId: String = "",
    val pkg: String = "",
    val author: String = "",
    val version: String = "1.0.0",
    val description: String = "",
    val license: String = "MIT",
    val idTouched: Boolean = false,
    val pkgTouched: Boolean = false,
    val showErrors: Boolean = false,
    val errors: FieldErrors = FieldErrors(),
    val overwriteAsked: Boolean = false,
    val progress: Float = 0f,
    val currentFile: String = "",
    val tree: List<String> = emptyList(),
    val fileCount: Int = 0,
    val failure: String? = null,
    val exportMessage: String? = null,
    val useMdk: Boolean = true,
    val sourceLabel: String = "",
    val notes: List<String> = emptyList(),
)

class WizardViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = (app as ModForgeApp).repo
    private val matrix get() = repo.matrix

    private val _state = MutableStateFlow(WizardState())
    val state: StateFlow<WizardState> = _state.asStateFlow()

    val loaders: List<LoaderDef> get() = matrix.loaders
    fun sourceIsLive(): Boolean = matrix.source == "live"

    fun loader(s: WizardState = _state.value): LoaderDef? = matrix.loaders.firstOrNull { it.id == s.loaderId }
    fun entry(s: WizardState = _state.value): Entry? = loader(s)?.entries?.firstOrNull { it.mc == s.mcVersion }
    fun mapping(s: WizardState = _state.value): MappingOption? =
        entry(s)?.mappings?.firstOrNull { it.id == s.mappingId }

    fun pickLoader(id: String) = _state.update {
        if (it.loaderId == id) it else {
            val e = matrix.loaders.first { l -> l.id == id }.entries.first()
            it.copy(loaderId = id, mcVersion = e.mc, mappingId = e.mappings.firstOrNull()?.id)
        }
    }

    fun pickVersion(mc: String) = _state.update { s ->
        val e = loader(s)?.entries?.firstOrNull { it.mc == mc } ?: return@update s
        val keep = e.mappings.firstOrNull { it.id == s.mappingId }?.id ?: e.mappings.firstOrNull()?.id
        s.copy(mcVersion = mc, mappingId = keep)
    }

    fun pickMapping(id: String) = _state.update { it.copy(mappingId = id) }

    fun setUseMdk(v: Boolean) = _state.update { it.copy(useMdk = v) }

    fun setName(v: String) = _state.update { s ->
        val id = if (s.idTouched) s.modId else Naming.slug(v)
        val pkg = if (s.pkgTouched) s.pkg else Naming.defaultPackage(s.author, id)
        revalidate(s.copy(name = v, modId = id, pkg = pkg))
    }

    fun setId(v: String) = _state.update { s ->
        val id = v.lowercase()
        val pkg = if (s.pkgTouched) s.pkg else Naming.defaultPackage(s.author, id)
        revalidate(s.copy(modId = id, idTouched = true, pkg = pkg))
    }

    fun setPkg(v: String) = _state.update { revalidate(it.copy(pkg = v.lowercase(), pkgTouched = true)) }

    fun setAuthor(v: String) = _state.update { s ->
        val pkg = if (s.pkgTouched) s.pkg else Naming.defaultPackage(v, s.modId)
        revalidate(s.copy(author = v, pkg = pkg))
    }

    fun setVersion(v: String) = _state.update { revalidate(it.copy(version = v)) }
    fun setDescription(v: String) = _state.update { revalidate(it.copy(description = v)) }
    fun setLicense(v: String) = _state.update { revalidate(it.copy(license = v)) }

    private fun revalidate(s: WizardState): WizardState =
        s.copy(errors = Validators.validate(s.name, s.modId, s.pkg, s.author, s.version, s.description, s.license))

    fun canContinue(s: WizardState): Boolean = when (s.step) {
        Step.Loader -> s.loaderId != null
        Step.Version -> s.mcVersion != null
        else -> true
    }

    fun next() {
        val s = _state.value
        when (s.step) {
            Step.Loader -> if (s.loaderId != null) _state.update { it.copy(step = Step.Version) }
            Step.Version -> if (s.mcVersion != null) _state.update { revalidate(it.copy(step = Step.Details)) }
            Step.Details -> {
                val v = revalidate(s)
                if (v.errors.any) _state.value = v.copy(showErrors = true) else startBuild()
            }
            else -> Unit
        }
    }

    fun back() = _state.update {
        when (it.step) {
            Step.Version -> it.copy(step = Step.Loader)
            Step.Details -> it.copy(step = Step.Version)
            Step.Done -> it.copy(step = Step.Details, overwriteAsked = false)
            else -> it
        }
    }

    fun canGoBack(): Boolean = _state.value.step.let { it != Step.Loader && it != Step.Build }

    fun confirmOverwrite() {
        _state.update { it.copy(overwriteAsked = false) }
        runGeneration()
    }

    fun dismissOverwrite() = _state.update { it.copy(overwriteAsked = false) }

    private fun startBuild() {
        if (repo.projectExists(_state.value.modId)) {
            _state.update { it.copy(overwriteAsked = true) }
        } else runGeneration()
    }

    private fun runGeneration() {
        val s = _state.value
        val loader = loader(s) ?: return
        val entry = entry(s) ?: return
        val cfg = ProjectConfig(
            loaderId = loader.id, mcVersion = entry.mc, mappingId = s.mappingId,
            modId = s.modId, modName = s.name.trim(), packageName = s.pkg, version = s.version,
            author = s.author.trim(), description = s.description.trim(), license = s.license.trim(),
        )
        _state.update { it.copy(step = Step.Build, progress = 0f, currentFile = "", failure = null) }
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    repo.generateProject(cfg, loader, entry, mapping(s), s.useMdk) { p, f ->
                        _state.update { it.copy(progress = p, currentFile = f) }
                    }
                }
                withContext(Dispatchers.IO) {
                    repo.saveMeta(
                        ProjectMeta(
                            cfg, loader.name, System.currentTimeMillis(), result.files.size,
                            source = result.source.id, notes = result.notes,
                        ),
                    )
                }
                _state.update {
                    it.copy(
                        step = Step.Done, progress = 1f, tree = formatTree(result.files),
                        fileCount = result.files.size, sourceLabel = result.source.label, notes = result.notes,
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(step = Step.Details, failure = e.message ?: e.toString())
                }
            }
        }
    }

    fun dismissFailure() = _state.update { it.copy(failure = null) }

    fun export(out: OutputStream) {
        val id = _state.value.modId
        viewModelScope.launch {
            val msg = try {
                val n = withContext(Dispatchers.IO) { out.use { repo.exportZip(id, it) } }
                tr("Сохранено: $n файлов", "Saved: $n files")
            } catch (e: Exception) {
                tr("Не удалось сохранить: ${e.message}", "Couldn't save: ${e.message}")
            }
            _state.update { it.copy(exportMessage = msg) }
        }
    }

    fun openOutput(uri: android.net.Uri): OutputStream? =
        getApplication<Application>().contentResolver.openOutputStream(uri)

    fun exportCancelled() = _state.update { it.copy(exportMessage = tr("Сохранение отменено", "Save canceled")) }
    fun messageShown() = _state.update { it.copy(exportMessage = null) }

    fun reset() {
        _state.value = WizardState()
    }
}
