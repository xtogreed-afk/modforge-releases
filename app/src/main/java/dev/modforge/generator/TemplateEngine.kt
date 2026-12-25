package dev.modforge.generator

class MissingVariableException(val name: String) : IllegalStateException("Не задана переменная {{$name}}")

object TemplateEngine {
    private val PLACEHOLDER = Regex("""\{\{\s*([A-Za-z0-9_]+)\s*\}\}""")

    fun placeholders(template: String): Set<String> =
        PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toSet()

    fun render(template: String, vars: Map<String, String>): String =
        PLACEHOLDER.replace(template) { m ->
            vars[m.groupValues[1]] ?: throw MissingVariableException(m.groupValues[1])
        }
}
