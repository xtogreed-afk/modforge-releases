package dev.modforge.ui.project

import dev.modforge.tr
import dev.modforge.editor.writeTextSafe
import dev.modforge.editor.writeBytesSafe
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.modforge.editor.BuiltIndex
import dev.modforge.editor.Completer
import java.io.File

@Stable
internal class IdeDialogState {
    var workshop by mutableStateOf(false)
    var palette by mutableStateOf(false)
    var recipe by mutableStateOf(false)
    var recipeResult by mutableStateOf("")
    var lootBlock by mutableStateOf("")
    var loot by mutableStateOf(false)
    var model by mutableStateOf(false)
    var importAsset by mutableStateOf(false)
    var texture by mutableStateOf(false)
    var lang by mutableStateOf(false)
    var registry by mutableStateOf(false)
    var preset by mutableStateOf(false)
    var mob by mutableStateOf(false)
    var mixin by mutableStateOf(false)
    var snippets by mutableStateOf(false)
    var tag by mutableStateOf(false)
    var adv by mutableStateOf(false)
    var meta by mutableStateOf(false)
    var texturePath by mutableStateOf<String?>(null)
    var presetStart by mutableStateOf(dev.modforge.generator.PresetKind.ORE)
}

@Composable
internal fun IdeGeneratorDialogs(
    dialogs: IdeDialogState,
    cfg: dev.modforge.generator.ProjectConfig,
    root: File,
    refresh: Int,
    onFilesChanged: () -> Unit,
    open: (String) -> Unit,
    writeLang: (dev.modforge.generator.LangRequest?) -> String?,
    doc: DocState?,
    completer: Completer,
    built: BuiltIndex?,
    snippetStore: dev.modforge.generator.SnippetStore,
    userSnippets: List<dev.modforge.generator.Snippet>,
    onUserSnippets: (List<dev.modforge.generator.Snippet>) -> Unit,
    createRegistry: (dev.modforge.generator.RegDraft, dev.modforge.generator.LangRequest?) -> String?,
    createPreset: (dev.modforge.generator.PresetDraft, dev.modforge.generator.LangRequest?) -> String?,
    createMob: (dev.modforge.generator.MobDraft, dev.modforge.generator.BbModel, Pair<String, String>) -> String?,
    createMixin: (dev.modforge.generator.MixinDraft) -> String?,
    createTag: (String, String) -> String?,
    createAdvancement: (dev.modforge.generator.AdvDraft, dev.modforge.generator.AdvText, dev.modforge.generator.AdvText) -> String?,
    saveMetadata: (dev.modforge.generator.ModMeta, ByteArray?) -> String?,
    snackbar: SnackbarHostState,
) {
    if (dialogs.recipe) {
        val modItems = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) dev.modforge.generator.CommonItems.fromLang(lang.readText(Charsets.UTF_8), cfg.modId) else emptyList()
        }
        RecipeDialog(
            initialResult = dialogs.recipeResult,
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            recipesDir = dev.modforge.data.Mc.recipesDir(cfg.mcVersion),
            modItems = modItems,
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.recipe = false },
            onCreate = { rel, json ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeTextSafe(json)
                    dialogs.recipe = false
                    onFilesChanged()
                    open(rel)
                    null
                } catch (e: Exception) {
                    tr("Не удалось создать: ${e.message ?: e.javaClass.simpleName}", "Couldn't create: ${e.message ?: e.javaClass.simpleName}")
                }
            },
        )
    }

    if (dialogs.loot) {
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        LootDialog(
            initialBlock = dialogs.lootBlock,
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            lootDir = dev.modforge.data.Mc.lootDir(cfg.mcVersion),
            blockNames = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            modItems = remember(langText) { dev.modforge.generator.CommonItems.fromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.loot = false },
            onCreate = { rel, json ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeTextSafe(json)
                    dialogs.loot = false
                    onFilesChanged()
                    open(rel)
                    null
                } catch (e: Exception) {
                    tr("Не удалось создать: ${e.message ?: e.javaClass.simpleName}", "Couldn't create: ${e.message ?: e.javaClass.simpleName}")
                }
            },
        )
    }

    if (dialogs.model) {
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        ModelDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            blockNames = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            itemNames = remember(langText) { dev.modforge.generator.CommonItems.itemsFromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.model = false },
            onCreate = { files, lang ->
                val langError = writeLang(lang)
                if (langError != null) langError else try {
                    files.forEach { gf ->
                        val f = File(root, gf.path)
                        f.parentFile?.mkdirs()
                        f.writeTextSafe(gf.content)
                    }
                    dialogs.model = false
                    onFilesChanged()
                    open(files.first().path)
                    null
                } catch (e: Exception) {
                    tr("Не удалось создать: ${e.message ?: e.javaClass.simpleName}", "Couldn't create: ${e.message ?: e.javaClass.simpleName}")
                }
            },
        )
    }

    if (dialogs.registry) {
        val mainRel = remember(refresh) { findMainFile(root, cfg.packageName) }
        val registered = remember(refresh, mainRel) {
            if (mainRel == null) emptyList() else dev.modforge.generator.RegKind.values().flatMap { k ->
                val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
            }
        }
        RegistryDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mainClassPath = mainRel,
            registered = registered,
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.registry = false },
            onCreate = { draft, lang -> createRegistry(draft, lang) },
        )
    }

    if (dialogs.preset) {
        val mainRel = remember(refresh) { findMainFile(root, cfg.packageName) }
        val regNames = remember(refresh, mainRel) {
            if (mainRel == null) emptyList<String>() to emptyList<String>() else {
                fun names(k: dev.modforge.generator.RegKind): List<String> {
                    val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                    return dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
                }
                val blocks = names(dev.modforge.generator.RegKind.BLOCK)
                (blocks + names(dev.modforge.generator.RegKind.ITEM)) to blocks
            }
        }
        PresetDialog(
            initial = dialogs.presetStart,
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mainClassPath = mainRel,
            registered = regNames.first,
            blocks = regNames.second,
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.preset = false },
            onCreate = { draft, lang -> createPreset(draft, lang) },
        )
    }

    if (dialogs.mob) {
        MobDialog(
            unsupported = dev.modforge.generator.MobWriter.unsupported(
                dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId),
            ),
            onDismiss = { dialogs.mob = false },
            onCreate = { draft, model, lang -> createMob(draft, model, lang) },
        )
    }

    if (dialogs.mixin) {
        val b = built
        MixinDialog(
            modId = cfg.modId,
            loaderId = cfg.loaderId,
            mcVersion = cfg.mcVersion,
            mappingId = cfg.mappingId,
            basePackage = cfg.packageName,
            index = b?.index,
            indexReal = b != null && b.hasLoaderIndex && !b.index.isSample,
            fileExists = { File(root, it).exists() },
            readFile = { rel -> File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null } },
            onDismiss = { dialogs.mixin = false },
            onCreate = { d -> createMixin(d) },
        )
    }

    if (dialogs.snippets && doc != null && doc.lang == dev.modforge.editor.Lang.JAVA) {
        val sctx = remember(cfg) {
            dev.modforge.generator.SnippetCtx(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId, cfg.packageName)
        }
        val all = remember(sctx, userSnippets) { dev.modforge.generator.SnippetLibrary.builtin(sctx) + userSnippets }
        val cur = doc.tfv
        val selectedText = if (cur.selection.collapsed) "" else cur.text.substring(
            minOf(cur.selection.start, cur.selection.end).coerceIn(0, cur.text.length),
            maxOf(cur.selection.start, cur.selection.end).coerceIn(0, cur.text.length),
        )
        SnippetDialog(
            snippets = all,
            ctx = sctx,
            selection = selectedText,
            onInsert = { sn ->
                val now = doc.tfv
                val e = dev.modforge.generator.SnippetLibrary.insert(
                    now.text, now.selection.start, now.selection.end, sn, sctx,
                ) { text, fqn -> completer.importEdit(text, fqn) }
                doc.edit(
                    androidx.compose.ui.text.input.TextFieldValue(e.text, androidx.compose.ui.text.TextRange(e.cursor)),
                    newStep = true,
                )
                doc.suppressedText = e.text
                doc.reveal(e.cursor)
                dialogs.snippets = false
            },
            onSaveUser = { title, body ->
                val err = snippetStore.add(title, body)
                if (err == null) onUserSnippets(snippetStore.load())
                err
            },
            onDelete = { id -> snippetStore.delete(id); onUserSnippets(snippetStore.load()) },
            onDismiss = { dialogs.snippets = false },
        )
    }

    if (dialogs.tag) {
        val names = remember(refresh) {
            val mainRel = findMainFile(root, cfg.packageName)
            fun reg(k: dev.modforge.generator.RegKind): List<String> {
                if (mainRel == null) return emptyList()
                val f = File(root, dev.modforge.generator.RegistryWriter.path(mainRel, k))
                return dev.modforge.generator.RegistryWriter.registered(if (f.isFile) f.readText(Charsets.UTF_8) else null)
            }
            val b = reg(dev.modforge.generator.RegKind.BLOCK)
            b to (b + reg(dev.modforge.generator.RegKind.ITEM))
        }
        TagDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            blocks = names.first,
            items = names.second,
            readExisting = { rel -> File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null } },
            onDismiss = { dialogs.tag = false },
            onSave = { path, content -> createTag(path, content) },
        )
    }

    if (dialogs.adv) {
        val existingAdv = remember(refresh) {
            File(root, "src/main/resources/data/${cfg.modId}/${dev.modforge.generator.AdvancementWriter.dir(cfg.mcVersion)}")
                .listFiles { f -> f.isFile && f.name.endsWith(".json") }.orEmpty()
                .map { it.name.removeSuffix(".json") }.sorted()
        }
        val langText = remember(refresh) {
            val lang = File(root, "src/main/resources/assets/${cfg.modId}/lang/en_us.json")
            if (lang.isFile) lang.readText(Charsets.UTF_8) else ""
        }
        AdvancementDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            existing = existingAdv,
            modItems = remember(langText) { dev.modforge.generator.CommonItems.fromLang(langText, cfg.modId) },
            modBlocks = remember(langText) { dev.modforge.generator.CommonItems.blocksFromLang(langText, cfg.modId) },
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.adv = false },
            onCreate = { d, en, ru -> createAdvancement(d, en, ru) },
        )
    }

    if (dialogs.meta) {
        val parsed = remember(refresh) {
            runCatching {
                val f = File(root, dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile })
                dev.modforge.generator.MetaWriter.read(cfg.loaderId, f.readText(Charsets.UTF_8))
            }
        }
        val loaded = parsed.getOrNull()
        if (loaded == null) {
            LaunchedEffect(Unit) {
                dialogs.meta = false
                snackbar.showSnackbar(parsed.exceptionOrNull()?.message ?: tr("Не удалось прочитать файл метаданных", "Couldn't read the metadata file"))
            }
        } else {
            val iconBytes = remember(refresh) {
                loaded.icon.takeIf { it.isNotBlank() && !it.contains("..") }
                    ?.let { File(root, "src/main/resources/$it") }?.takeIf { it.isFile && it.length() < 1_000_000 }?.readBytes()
            }
            MetadataDialog(
                loaderId = cfg.loaderId,
                modId = cfg.modId,
                initial = loaded,
                currentIcon = iconBytes,
                onDismiss = { dialogs.meta = false },
                onSave = { m, icon -> saveMetadata(m, icon) },
            )
        }
    }

    if (dialogs.lang) {
        val assetsDir = File(root, "src/main/resources/assets/${cfg.modId}")
        val fromModels = remember(refresh) {
            fun names(dir: String) = File(assetsDir, dir).listFiles { f -> f.isFile && f.name.endsWith(".json") }
                ?.map { it.name.removeSuffix(".json") }.orEmpty().sorted()
            names("models/block") to names("models/item")
        }
        LangDialog(
            modId = cfg.modId,
            blockNames = fromModels.first,
            itemNames = fromModels.second,
            onDismiss = { dialogs.lang = false },
            onCreate = { req ->
                val langError = writeLang(req)
                if (langError == null) { dialogs.lang = false; onFilesChanged() }
                langError
            },
        )
    }

    if (dialogs.importAsset) {
        ImportDialog(
            mcVersion = cfg.mcVersion,
            modId = cfg.modId,
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.importAsset = false },
            onCreate = { files, lang ->
                val langError = writeLang(lang)
                if (langError != null) langError else try {
                    files.forEach { pf ->
                        val f = File(root, pf.path)
                        f.parentFile?.mkdirs()
                        f.writeBytesSafe(pf.bytes)
                    }
                    dialogs.importAsset = false
                    onFilesChanged()
                    files.firstOrNull { it.path.endsWith(".json") }?.let { open(it.path) }
                    null
                } catch (e: Exception) {
                    tr("Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
                }
            },
        )
    }

    if (dialogs.texture) {
        val assetsRel = "src/main/resources/assets/${cfg.modId}"
        val existing = remember(refresh) {
            listOf("block", "item").flatMap { d ->
                File(root, "$assetsRel/textures/$d").listFiles()
                    ?.filter { it.isFile && it.extension == "png" }
                    ?.sortedBy { it.name }
                    ?.map { "$assetsRel/textures/$d/${it.name}" }
                    ?: emptyList()
            }.filter { dev.modforge.editor.TexturePaths.parse(it) != null }
        }
        val missing = remember(refresh) {
            val refs = sortedSetOf<String>()
            listOf("block", "item").forEach { d ->
                File(root, "$assetsRel/models/$d").listFiles()
                    ?.filter { it.isFile && it.extension == "json" }
                    ?.forEach { f ->
                        try {
                            refs.addAll(dev.modforge.generator.ModelImport.textureRefs(f.readText(Charsets.UTF_8), cfg.modId))
                        } catch (e: Exception) {
                        }
                    }
            }
            refs.filter { !File(root, it).exists() && dev.modforge.editor.TexturePaths.parse(it) != null }
        }
        TextureEditorDialog(
            modId = cfg.modId,
            existing = existing,
            missing = missing,
            initialPath = dialogs.texturePath,
            readFile = { rel -> try { File(root, rel).readBytes() } catch (e: Exception) { null } },
            fileExists = { File(root, it).exists() },
            onDismiss = { dialogs.texture = false; dialogs.texturePath = null },
            onSave = { rel, png ->
                try {
                    val f = File(root, rel)
                    f.parentFile?.mkdirs()
                    f.writeBytesSafe(png)
                    onFilesChanged()
                    null
                } catch (e: Exception) {
                    tr("Не удалось сохранить: ${e.message ?: e.javaClass.simpleName}", "Couldn't save: ${e.message ?: e.javaClass.simpleName}")
                }
            },
        )
    }
}
