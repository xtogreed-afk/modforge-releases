package dev.modforge.generator

import dev.modforge.tr
import dev.modforge.data.Mc

enum class AdvTrigger(val label: String, val targetLabel: String?, val allowTag: Boolean) {
    INVENTORY(tr("Получить предмет", "Obtain item"), tr("Предмет или #тег", "Item or #tag"), true),
    CONSUME(tr("Съесть или выпить", "Eat or drink"), tr("Предмет или #тег", "Item or #tag"), true),
    PLACED(tr("Поставить блок", "Place block"), tr("Блок", "Block"), false),
    KILLED(tr("Убить существо", "Kill entity"), tr("Существо", "Entity"), false),
    TICK(tr("Выдаётся сразу", "Granted immediately"), null, false),
    IMPOSSIBLE(tr("Только командой или функцией", "Only by command or function"), null, false),
}

enum class AdvFrame(val label: String, val id: String) {
    TASK(tr("Задача", "Task"), "task"),
    GOAL(tr("Цель", "Goal"), "goal"),
    CHALLENGE(tr("Испытание", "Challenge"), "challenge"),
}

data class AdvDraft(
    val name: String,
    val parent: String = "",
    val trigger: AdvTrigger = AdvTrigger.INVENTORY,
    val target: String = "",
    val icon: String = "minecraft:diamond",
    val frame: AdvFrame = AdvFrame.TASK,
    val toast: Boolean = true,
    val announce: Boolean = true,
    val hidden: Boolean = false,
    val experience: Int = 0,
    val background: String = "",
)

data class AdvText(val title: String, val description: String)

object AdvancementWriter {
    private val NAME = Regex("^[a-z0-9_]{1,64}$")
    private val BG = Regex("^[a-z0-9_.-]+:textures/[a-z0-9_./-]+\\.png$")
    const val DEFAULT_BACKGROUND = "minecraft:textures/gui/advancements/backgrounds/stone.png"

    fun checkName(name: String): String? =
        if (NAME.matches(name)) null else tr("Имя: a-z, 0-9, _ (до 64 символов)", "Name: a-z, 0-9, _ (up to 64 characters)")

    fun dir(mc: String) = if (Mc.compare(mc, "1.21") >= 0) "advancement" else "advancements"

    fun relativePath(modId: String, mc: String, name: String) = "src/main/resources/data/$modId/${dir(mc)}/$name.json"

    fun titleKey(modId: String, name: String) = "advancement.$modId.$name.title"
    fun descriptionKey(modId: String, name: String) = "advancement.$modId.$name.description"

    fun validate(d: AdvDraft): String? {
        checkName(d.name)?.let { return it }
        RecipeWriter.checkId(d.icon, allowTag = false)?.let { return tr("Значок: $it", "Icon: $it") }
        if (d.parent.isNotBlank()) RecipeWriter.checkId(d.parent, allowTag = false)?.let { return tr("Родитель: $it", "Parent: $it") }
        if (d.trigger.targetLabel != null) {
            RecipeWriter.checkId(d.target, allowTag = d.trigger.allowTag)?.let { return "${d.trigger.targetLabel}: $it" }
        }
        if (d.experience !in 0..100000) return tr("Опыт от 0 до 100000", "XP from 0 to 100000")
        if (d.parent.isBlank() && d.background.isNotBlank() && !BG.matches(d.background.trim())) {
            return tr("Фон: путь вида minecraft:textures/gui/advancements/backgrounds/stone.png", "Background: a path like minecraft:textures/gui/advancements/backgrounds/stone.png")
        }
        return null
    }

    private fun itemPredicate(id: String, mc: String): Map<String, Any?> {
        val tag = id.startsWith("#")
        return if (Mc.compare(mc, "1.20.5") >= 0) {
            linkedMapOf("items" to id)
        } else if (tag) {
            linkedMapOf("tag" to id.removePrefix("#"))
        } else {
            linkedMapOf("items" to listOf(id))
        }
    }

    private fun criterion(d: AdvDraft, mc: String): Pair<String, Map<String, Any?>> {
        val target = RecipeWriter.normalize(d.target)
        val lootConditions = Mc.compare(mc, "1.20.2") >= 0
        return when (d.trigger) {
            AdvTrigger.INVENTORY -> "has_item" to linkedMapOf(
                "trigger" to "minecraft:inventory_changed",
                "conditions" to linkedMapOf("items" to listOf(itemPredicate(target, mc))),
            )
            AdvTrigger.CONSUME -> "consumed" to linkedMapOf(
                "trigger" to "minecraft:consume_item",
                "conditions" to linkedMapOf("item" to itemPredicate(target, mc)),
            )
            AdvTrigger.PLACED -> "placed" to linkedMapOf(
                "trigger" to "minecraft:placed_block",
                "conditions" to if (lootConditions) {
                    linkedMapOf("location" to listOf(linkedMapOf("condition" to "minecraft:block_state_property", "block" to target)))
                } else {
                    linkedMapOf("block" to target)
                },
            )
            AdvTrigger.KILLED -> "killed" to linkedMapOf(
                "trigger" to "minecraft:player_killed_entity",
                "conditions" to if (lootConditions) {
                    linkedMapOf(
                        "entity" to listOf(
                            linkedMapOf(
                                "condition" to "minecraft:entity_properties",
                                "entity" to "this",
                                "predicate" to linkedMapOf("type" to target),
                            ),
                        ),
                    )
                } else {
                    linkedMapOf("entity" to linkedMapOf("type" to target))
                },
            )
            AdvTrigger.TICK -> "auto" to linkedMapOf("trigger" to "minecraft:tick")
            AdvTrigger.IMPOSSIBLE -> "manual" to linkedMapOf("trigger" to "minecraft:impossible")
        }
    }

    fun build(modId: String, mc: String, d: AdvDraft): String {
        validate(d)?.let { throw IllegalArgumentException(it) }
        val icon = RecipeWriter.normalize(d.icon)
        val display = LinkedHashMap<String, Any?>()
        display["icon"] = if (Mc.compare(mc, "1.20.5") >= 0) linkedMapOf("id" to icon) else linkedMapOf("item" to icon)
        display["title"] = linkedMapOf("translate" to titleKey(modId, d.name))
        display["description"] = linkedMapOf("translate" to descriptionKey(modId, d.name))
        if (d.parent.isBlank()) {
            display["background"] = d.background.trim().ifEmpty { DEFAULT_BACKGROUND }
        }
        display["frame"] = d.frame.id
        display["show_toast"] = d.toast
        display["announce_to_chat"] = d.announce
        display["hidden"] = d.hidden

        val (cname, cbody) = criterion(d, mc)
        val root = LinkedHashMap<String, Any?>()
        root["display"] = display
        if (d.parent.isNotBlank()) root["parent"] = RecipeWriter.normalize(d.parent)
        root["criteria"] = linkedMapOf(cname to cbody)
        if (d.experience > 0) root["rewards"] = linkedMapOf("experience" to d.experience)
        return Json.pretty(root) + "\n"
    }

    fun langEntries(modId: String, name: String, en: AdvText, ru: AdvText): Map<String, Map<String, String>> {
        val out = LinkedHashMap<String, Map<String, String>>()
        fun put(locale: String, t: AdvText) {
            val m = LinkedHashMap<String, String>()
            if (t.title.isNotBlank()) m[titleKey(modId, name)] = t.title.trim()
            if (t.description.isNotBlank()) m[descriptionKey(modId, name)] = t.description.trim()
            if (m.isNotEmpty()) out[locale] = m
        }
        put("en_us", en)
        put("ru_ru", ru)
        return out
    }

    fun checkText(t: AdvText, label: String): String? {
        LangWriter.checkText(t.title)?.let { return tr("$label, название: $it", "$label, title: $it") }
        LangWriter.checkText(t.description)?.let { return tr("$label, описание: $it", "$label, description: $it") }
        return null
    }

    fun checkTexts(en: AdvText, ru: AdvText): String? {
        checkText(en, "en")?.let { return it }
        checkText(ru, "ru")?.let { return it }
        val ok = listOf(en, ru).any { it.title.isNotBlank() && it.description.isNotBlank() }
        return if (ok) null else tr("Заполните название и описание хотя бы на одном языке", "Fill in the title and description in at least one language")
    }
}
