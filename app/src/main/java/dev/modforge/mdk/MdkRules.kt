package dev.modforge.mdk

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class MdkRuleSet(
    val schema: Int = 1,
    val comment: String = "",
    val loaders: Map<String, LoaderRules>,
)

@Serializable
data class SubRule(val find: String, val replace: String, val regex: Boolean = false)

@Serializable
data class RegexEdit(val file: String, val find: String, val replace: String)

@Serializable
data class JsonEdit(
    val file: String,
    val set: Map<String, JsonElement> = emptyMap(),
    val remove: List<String> = emptyList(),
)

@Serializable
data class LoaderRules(

    val sources: List<String>,

    val required: List<String> = emptyList(),

    val drop: List<String> = emptyList(),
    val pathRules: List<SubRule> = emptyList(),
    val textRules: List<SubRule> = emptyList(),
    val regexEdits: List<RegexEdit> = emptyList(),

    val props: Map<String, String> = emptyMap(),
    val json: List<JsonEdit> = emptyList(),

    val leftover: List<String> = emptyList(),
)
