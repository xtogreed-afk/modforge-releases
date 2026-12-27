package dev.modforge.ui.project

import androidx.lifecycle.viewModelScope
import dev.modforge.editor.writeBytesSafe
import dev.modforge.editor.writeTextSafe
import dev.modforge.tr
import java.io.File
import kotlinx.coroutines.launch

internal fun IdeViewModel.writeLangEntries(entries: Map<String, Map<String, String>>): String? {
    val cfgModId = meta?.config?.modId ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    return try {
        val prepared = entries.map { (locale, e) ->
            val rel = dev.modforge.generator.LangWriter.path(cfgModId, locale)
            if (rel in tabs) docs[rel]?.let { saveDoc(it) }
            val f = File(root, rel)
            Triple(rel, f, dev.modforge.generator.LangWriter.merge(if (f.isFile) f.readText(Charsets.UTF_8) else null, e))
        }
        prepared.forEach { (rel, f, text) ->
            if (rel in tabs) closeTab(rel)
            f.parentFile?.mkdirs()
            f.writeTextSafe(text)
        }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать lang: ${e.message ?: e.javaClass.simpleName}", "Couldn't write lang: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.writeLang(req: dev.modforge.generator.LangRequest?): String? {
    if (req == null) return null
    val cfgModId = meta?.config?.modId ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    return writeLangEntries(dev.modforge.generator.LangWriter.entriesFor(cfgModId, req))
}

internal fun IdeViewModel.createTag(path: String, content: String): String? = try {
    if (path in tabs) { docs[path]?.let { saveDoc(it) }; closeTab(path) }
    File(root, path).apply { parentFile?.mkdirs(); writeTextSafe(content) }
    dialogs.tag = false
    refresh++
    open(path)
    null
} catch (e: Exception) {
    tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
}

internal fun IdeViewModel.createMixin(d: dev.modforge.generator.MixinDraft): String? {
    val cfg = meta?.config ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    return try {
        val cfgRel = dev.modforge.generator.MixinWriter.configPath(cfg.modId)
        val metaRel = dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile }
        listOf(cfgRel, metaRel).forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
        fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
        val plan = dev.modforge.generator.MixinWriter.build(
            cfg.modId, cfg.packageName, cfg.loaderId, cfg.mcVersion, cfg.mappingId, d, read(cfgRel), read(metaRel),
        )
        val javaFile = File(root, plan.javaPath)
        if (javaFile.exists()) return tr("Файл уже есть: ${plan.javaPath}", "File already exists: ${plan.javaPath}")
        if (cfgRel in tabs) closeTab(cfgRel)
        if (metaRel in tabs) closeTab(metaRel)
        javaFile.parentFile?.mkdirs()
        javaFile.writeTextSafe(plan.javaSource)
        File(root, plan.configPath).apply { parentFile?.mkdirs(); writeTextSafe(plan.configText) }
        if (plan.metaPath != null && plan.metaText != null) {
            File(root, metaRel).writeTextSafe(plan.metaText)
        }
        dialogs.mixin = false
        refresh++
        indexVersion++
        open(plan.javaPath)
        val tip = plan.notes.firstOrNull() ?: tr("Миксин записан в ${plan.configPath.substringAfterLast('/')}", "Mixin added to ${plan.configPath.substringAfterLast('/')}")
        viewModelScope.launch { snackbar.showSnackbar(tip) }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.createAdvancement(d: dev.modforge.generator.AdvDraft, en: dev.modforge.generator.AdvText, ru: dev.modforge.generator.AdvText): String? {
    val cfg = meta?.config ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    return try {
        val rel = dev.modforge.generator.AdvancementWriter.relativePath(cfg.modId, cfg.mcVersion, d.name)
        if (File(root, rel).exists()) return tr("Такой файл уже есть", "This file already exists")
        dev.modforge.generator.AdvancementWriter.checkTexts(en, ru)?.let { return it }
        val json = dev.modforge.generator.AdvancementWriter.build(cfg.modId, cfg.mcVersion, d)
        val langError = writeLangEntries(dev.modforge.generator.AdvancementWriter.langEntries(cfg.modId, d.name, en, ru))
        if (langError != null) return langError
        File(root, rel).apply { parentFile?.mkdirs(); writeTextSafe(json) }
        dialogs.adv = false
        refresh++
        open(rel)
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.saveMetadata(m: dev.modforge.generator.ModMeta, icon: ByteArray?): String? {
    val current = meta ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    val cfg = current.config
    return try {
        val rel = dev.modforge.generator.MetaWriter.locate(cfg.loaderId) { File(root, it).isFile }
        if (rel in tabs) docs[rel]?.let { saveDoc(it) }
        val file = File(root, rel)
        val text = dev.modforge.generator.MetaWriter.apply(cfg.loaderId, cfg.modId, file.readText(Charsets.UTF_8), m)
        if (icon != null) dev.modforge.generator.MetaWriter.checkIcon(icon)?.let { return it }
        if (rel in tabs) closeTab(rel)
        file.writeTextSafe(text)
        if (icon != null) {
            File(root, dev.modforge.generator.MetaWriter.iconFile(cfg.loaderId, cfg.modId)).apply { parentFile?.mkdirs(); writeBytesSafe(icon) }
        }
        val updated = current.copy(
            config = cfg.copy(
                modName = m.name, description = m.description, license = m.license,
                author = m.authors.firstOrNull() ?: cfg.author,
            ),
        )
        runCatching { repo.saveMeta(updated) }
        meta = updated
        dialogs.meta = false
        refresh++
        viewModelScope.launch { snackbar.showSnackbar(tr("Метаданные сохранены", "Metadata saved")) }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.createRegistry(d: dev.modforge.generator.RegDraft, lang: dev.modforge.generator.LangRequest?): String? {
    val cfg = meta?.config ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    val mainRel = findMainFile(root, cfg.packageName) ?: return tr("Не найден главный класс мода", "Mod main class not found")
    return try {
        val mainFile = File(root, mainRel)
        if (mainRel in tabs) docs[mainRel]?.let { saveDoc(it) }
        val kinds = dev.modforge.generator.RegKind.values()
        val rels = kinds.associateWith { dev.modforge.generator.RegistryWriter.path(mainRel, it) }
        rels.values.forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
        fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
        val regRel = rels.getValue(d.kind)
        val otherRel = rels.getValue(kinds.first { it != d.kind })
        val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
        val res = dev.modforge.generator.RegistryWriter.apply(
            ctx, d, mainRel.substringAfterLast('/').removeSuffix(".java"),
            mainFile.readText(Charsets.UTF_8), read(regRel), read(otherRel),
        )
        val langError = writeLang(lang)
        if (langError != null) return langError
        File(root, regRel).apply { parentFile?.mkdirs(); writeTextSafe(res.registrySrc) }
        if (regRel in tabs) closeTab(regRel)
        res.mainSrc?.let {
            if (mainRel in tabs) closeTab(mainRel)
            mainFile.writeTextSafe(it)
        }
        dialogs.registry = false
        refresh++
        indexVersion++
        open(regRel)
        res.notes.firstOrNull()?.let { note -> viewModelScope.launch { snackbar.showSnackbar(note) } }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.createPreset(d: dev.modforge.generator.PresetDraft, lang: dev.modforge.generator.LangRequest?): String? {
    val cfg = meta?.config ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    val mainRel = findMainFile(root, cfg.packageName) ?: return tr("Не найден главный класс мода", "Mod main class not found")
    return try {
        val plan = dev.modforge.generator.PresetWriter.build(cfg.modId, cfg.mcVersion, cfg.loaderId, d)
        plan.files.firstOrNull { File(root, it.path).exists() }?.let { return tr("Файл уже есть: ${it.path}", "File already exists: ${it.path}") }
        val mainFile = File(root, mainRel)
        val mainClass = mainRel.substringAfterLast('/').removeSuffix(".java")
        if (mainRel in tabs) docs[mainRel]?.let { saveDoc(it) }
        val kinds = dev.modforge.generator.RegKind.values()
        val rels = kinds.associateWith { dev.modforge.generator.RegistryWriter.path(mainRel, it) }
        val wgRel = dev.modforge.generator.WorldGenWriter.path(mainRel)
        (rels.values + wgRel).forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
        fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
        val regRel = rels.getValue(plan.reg.kind)
        val otherRel = rels.getValue(kinds.first { it != plan.reg.kind })
        val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
        val mainText = mainFile.readText(Charsets.UTF_8)
        val reg = dev.modforge.generator.RegistryWriter.apply(ctx, plan.reg, mainClass, mainText, read(regRel), read(otherRel))
        var newMain = reg.mainSrc
        var wgSrc: String? = null
        val notes = reg.notes.toMutableList()
        val gen = plan.oreGen
        if (gen != null && dev.modforge.generator.WorldGenWriter.usesJavaHook(cfg.loaderId)) {
            val wg = dev.modforge.generator.WorldGenWriter.apply(ctx, gen, mainClass, newMain ?: mainText, read(wgRel))
            wgSrc = wg.src
            wg.mainSrc?.let { newMain = it }
            notes += wg.notes
        }
        val langError = writeLang(lang)
        if (langError != null) return langError
        plan.files.forEach { gf ->
            val f = File(root, gf.path)
            f.parentFile?.mkdirs()
            f.writeTextSafe(gf.content)
        }
        File(root, regRel).apply { parentFile?.mkdirs(); writeTextSafe(reg.registrySrc) }
        if (regRel in tabs) closeTab(regRel)
        wgSrc?.let { text ->
            File(root, wgRel).apply { parentFile?.mkdirs(); writeTextSafe(text) }
            if (wgRel in tabs) closeTab(wgRel)
        }
        newMain?.let {
            if (mainRel in tabs) closeTab(mainRel)
            mainFile.writeTextSafe(it)
        }
        dialogs.preset = false
        refresh++
        indexVersion++
        open(regRel)
        val tip = if (plan.needsTexture.isNotEmpty()) tr("Нарисуйте текстуру: ${plan.needsTexture.first().removePrefix("src/main/resources/assets/")}", "Draw a texture: ${plan.needsTexture.first().removePrefix("src/main/resources/assets/")}") else null
        (notes + listOfNotNull(tip)).firstOrNull()?.let { note -> viewModelScope.launch { snackbar.showSnackbar(note) } }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}

internal fun IdeViewModel.createMob(d: dev.modforge.generator.MobDraft, model: dev.modforge.generator.BbModel, lang: Pair<String, String>): String? {
    val cfg = meta?.config ?: return tr("Проект ещё не загружен", "Project not loaded yet")
    val mainRel = findMainFile(root, cfg.packageName) ?: return tr("Не найден главный класс мода", "Mod main class not found")
    return try {
        val writer = dev.modforge.generator.MobWriter
        val metaRel = "src/main/resources/${cfg.loaderId}.mod.json"
        listOf(mainRel, writer.centralPath(mainRel), writer.clientPath(mainRel), metaRel)
            .forEach { rel -> if (rel in tabs) docs[rel]?.let { saveDoc(it) } }
        fun read(rel: String): String? = File(root, rel).let { if (it.isFile) it.readText(Charsets.UTF_8) else null }
        val ctx = dev.modforge.generator.RegContext(cfg.loaderId, cfg.mcVersion, cfg.mappingId, cfg.modId)
        val plan = writer.build(
            ctx, d, model, mainRel, read(mainRel) ?: return tr("Не удалось прочитать главный класс", "Couldn't read the main class"),
            read(writer.centralPath(mainRel)), read(metaRel),
        )
        plan.files.firstOrNull { File(root, it.path).exists() }?.let { return tr("Файл уже есть: ${it.path}", "File already exists: ${it.path}") }
        val png = File(root, plan.texturePath)
        if (model.texture != null && png.exists()) return tr("Файл уже есть: ${plan.texturePath}", "File already exists: ${plan.texturePath}")
        val names = listOf("en_us" to lang.first, "ru_ru" to lang.second).filter { it.second.isNotBlank() }.map { (code, title) ->
            val rel = "src/main/resources/assets/${cfg.modId}/lang/$code.json"
            val old = read(rel)
            val json = if (old.isNullOrBlank()) linkedMapOf<String, Any?>() else LinkedHashMap<String, Any?>(
                kotlinx.serialization.json.Json.parseToJsonElement(old).let { it as kotlinx.serialization.json.JsonObject }
                    .mapValues { (_, v) -> (v as kotlinx.serialization.json.JsonPrimitive).content },
            )
            json["entity.${cfg.modId}.${d.name}"] = title.trim()
            rel to dev.modforge.generator.Json.pretty(json) + "\n"
        }
        (plan.files.map { it.path to it.content } + plan.updates.map { it.path to it.content } + names).forEach { (rel, text) ->
            File(root, rel).apply { parentFile?.mkdirs(); writeTextSafe(text) }
            if (rel in tabs) closeTab(rel)
        }
        model.texture?.let { png.parentFile?.mkdirs(); png.writeBytesSafe(it) }
        dialogs.mob = false
        refresh++
        indexVersion++
        open(writer.centralPath(mainRel))
        val tip = plan.notes.firstOrNull() ?: tr("Готово. В игре: /summon ${cfg.modId}:${d.name}", "Done. In game: /summon ${cfg.modId}:${d.name}")
        viewModelScope.launch { snackbar.showSnackbar(tip) }
        null
    } catch (e: IllegalArgumentException) {
        e.message
    } catch (e: Exception) {
        tr("Не удалось записать: ${e.message ?: e.javaClass.simpleName}", "Couldn't write: ${e.message ?: e.javaClass.simpleName}")
    }
}
