package dev.modforge.generator

import dev.modforge.tr
import kotlinx.serialization.Serializable

@Serializable
data class ProjectConfig(
    val loaderId: String,
    val mcVersion: String,
    val mappingId: String? = null,
    val modId: String,
    val modName: String,
    val packageName: String,
    val version: String = "1.0.0",
    val author: String,
    val description: String = "",
    val license: String = "MIT",
)

data class FieldErrors(
    val name: String? = null,
    val id: String? = null,
    val pkg: String? = null,
    val author: String? = null,
    val version: String? = null,
    val description: String? = null,
    val license: String? = null,
) {
    val any: Boolean
        get() = listOf(name, id, pkg, author, version, description, license).any { it != null }
}

object Validators {
    private val MOD_ID = Regex("^[a-z][a-z0-9_]{1,63}$")
    private val PACKAGE = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")
    private val VERSION = Regex("^\\d+\\.\\d+\\.\\d+(?:[-+][0-9A-Za-z.\\-]+)?$")
    private val FORBIDDEN = Regex("""["\\$\u0000-\u001F]""")

    private val RESERVED_IDS = setOf(
        "minecraft", "forge", "neoforge", "fabric", "fabricloader", "fabric_api", "quilt_loader",
        "quilted_fabric_api", "java", "mixin", "mods", "mod",
    )

    private val JAVA_KEYWORDS = setOf(
        "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class", "const",
        "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float",
        "for", "goto", "if", "implements", "import", "instanceof", "int", "interface", "long", "native",
        "new", "package", "private", "protected", "public", "return", "short", "static", "strictfp",
        "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try", "void",
        "volatile", "while", "true", "false", "null",
    )

    private val TEXT_RULE = tr("нельзя использовать символы \" \\ \$", "characters \" \\ \$ are not allowed")

    private fun freeText(s: String, required: Boolean, max: Int): String? = when {
        required && s.isBlank() -> tr("Обязательное поле", "Required field")
        s.length > max -> tr("Не длиннее $max символов", "No longer than $max characters")
        FORBIDDEN.containsMatchIn(s) -> tr("В тексте $TEXT_RULE", "In this text, $TEXT_RULE")
        else -> null
    }

    fun modName(s: String) = freeText(s.trim(), required = true, max = 64)

    fun author(s: String) = freeText(s.trim(), required = true, max = 64)

    fun description(s: String) = freeText(s.trim(), required = false, max = 200)

    fun license(s: String) = freeText(s.trim(), required = true, max = 32)

    fun modId(s: String): String? = when {
        !MOD_ID.matches(s) -> tr("2–64 символа: a–z, 0–9, _; начинается с буквы", "2–64 characters: a–z, 0–9, _; starts with a letter")
        s in RESERVED_IDS -> tr("Этот ID зарезервирован", "This ID is reserved")
        else -> null
    }

    fun packageName(s: String): String? = when {
        !PACKAGE.matches(s) -> tr("Например com.example.mymod (a–z, 0–9, _)", "E.g. com.example.mymod (a–z, 0–9, _)")
        s.split('.').any { it in JAVA_KEYWORDS } -> tr("Часть пакета — ключевое слово Java", "A package segment is a Java keyword")
        else -> null
    }

    fun version(s: String): String? =
        if (VERSION.matches(s)) null else tr("Формат 1.0.0 (можно 1.0.0-beta.1)", "Format 1.0.0 (1.0.0-beta.1 allowed)")

    fun validate(
        name: String, id: String, pkg: String, author: String,
        version: String, description: String, license: String,
    ) = FieldErrors(
        name = modName(name),
        id = modId(id),
        pkg = packageName(pkg),
        author = author(author),
        version = version(version),
        description = description(description),
        license = license(license),
    )
}
