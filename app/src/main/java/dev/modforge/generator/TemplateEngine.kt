package dev.modforge.generator

import dev.modforge.tr

class MissingVariableException(val name: String) : IllegalStateException(tr("Не задана переменная {{$name}}", "Variable {{$name}} is not set"))

object TemplateEngine {
    private val PLACEHOLDER = Regex("""\{\{\s*([A-Za-z0-9_]+)\s*\}\}""")

    fun placeholders(template: String): Set<String> =
        PLACEHOLDER.findAll(template).map { it.groupValues[1] }.toSet()

    fun render(template: String, vars: Map<String, String>): String =
        PLACEHOLDER.replace(template) { m ->
            vars[m.groupValues[1]] ?: throw MissingVariableException(m.groupValues[1])
        }
}
