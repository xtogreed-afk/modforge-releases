package dev.modforge.ui.project

import dev.modforge.ui.components.MfDraft
import dev.modforge.ui.components.MfBottomAction
import androidx.compose.foundation.layout.fillMaxSize
import dev.modforge.ui.components.MfScreen
import dev.modforge.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.editor.ClassIndex
import dev.modforge.editor.ClassInfo
import dev.modforge.generator.MetaWriter
import dev.modforge.generator.MixinDraft
import dev.modforge.generator.MixinKind
import dev.modforge.generator.MixinWriter

@Composable
private fun MixinCheck(checked: Boolean, label: String, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MixinCode(text: String) {
    Text(
        text,
        fontFamily = FontFamily.Monospace,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        softWrap = false,
        modifier = Modifier.fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .horizontalScroll(rememberScrollState())
            .padding(10.dp),
    )
}

private fun methodLabel(name: String, params: List<String>): String =
    name + params.joinToString(", ", "(", ")") { it.substringBeforeLast(' ').substringAfterLast('.') }

@Composable
fun MixinDialog(
    modId: String,
    loaderId: String,
    mcVersion: String,
    mappingId: String?,
    basePackage: String,
    index: ClassIndex?,
    indexReal: Boolean,
    fileExists: (String) -> Boolean,
    readFile: (String) -> String?,
    onDismiss: () -> Unit,
    onCreate: (MixinDraft) -> String?,
) {
    var kind by remember { mutableStateOf(MixinKind.INJECT_HEAD) }
    var client by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf("") }
    var customName by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("") }
    var paramsText by remember { mutableStateOf("") }
    var returns by remember { mutableStateOf("void") }
    var isStatic by remember { mutableStateOf(false) }
    var argIndex by remember { mutableIntStateOf(0) }
    var field by remember { mutableStateOf("") }
    var fieldType by remember { mutableStateOf("int") }
    var fieldFinal by remember { mutableStateOf(false) }
    var withSetter by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    val targetName = target.trim()
    val info = index?.get(targetName)
    val defaultName = MixinWriter.defaultClassName(kind, targetName)
    val className = customName.trim().ifEmpty { defaultName }

    val methods = remember(index, info) { if (index != null && info != null) index.allMethods(info) else emptyList() }
    val fields = remember(index, info) { if (index != null && info != null) index.allFields(info) else emptyList() }

    val params = MixinWriter.parseParams(paramsText)
    val retType = returns.trim().ifEmpty { "void" }
    val overloaded = kind.needsMethod && methods.count { it.name == method.trim() } > 1

    fun binary(fqn: String): String {
        val parts = fqn.split('.')
        if (index != null) {
            for (i in 1..parts.size) {
                if (index.get(parts.take(i).joinToString(".")) != null) {
                    return parts.take(i).joinToString("/") + parts.drop(i).joinToString("") { "\$" + it }
                }
            }
        }
        return fqn.replace('.', '/')
    }

    val draft = MixinDraft(
        kind = kind,
        target = targetName,
        className = className,
        client = client,
        method = method.trim(),
        params = params,
        returns = retType,
        isStatic = isStatic,
        argIndex = argIndex,
        descriptor = if (overloaded) MixinWriter.descriptor(params, retType, ::binary) else null,
        field = field.trim(),
        fieldType = fieldType.trim(),
        fieldFinal = fieldFinal,
        withSetter = withSetter,
    )

    val existingConfig = remember { readFile(MixinWriter.configPath(modId)) }
    val existingMeta = remember { runCatching { readFile(MetaWriter.locate(loaderId) { rel -> runCatching { readFile(rel) }.getOrNull() != null }) }.getOrNull() }
    val unsupported = MixinWriter.unsupportedReason(loaderId)

    val validation = if (targetName.isEmpty()) null else MixinWriter.validate(draft)
    val planResult = if (unsupported == null && targetName.isNotEmpty() && validation == null) {
        runCatching {
            MixinWriter.build(modId, basePackage, loaderId, mcVersion, mappingId, draft, existingConfig, existingMeta)
        }
    } else null
    val plan = planResult?.getOrNull()
    val planError = planResult?.exceptionOrNull()?.message
    val existsPath = plan?.javaPath?.takeIf { fileExists(it) }

    val problem: String? = when {
        unsupported != null -> unsupported
        targetName.isEmpty() -> tr("Укажите целевой класс", "Enter the target class")
        validation != null -> validation
        planError != null -> planError
        existsPath != null -> tr("Файл уже есть: $existsPath", "File already exists: $existsPath")
        else -> null
    }

    val classHints: List<ClassInfo> = remember(index, info, targetName) {
        val idx = index
        if (idx == null || info != null || targetName.length < 2) emptyList()
        else if ('.' in targetName) idx.searchFqn(targetName, 6)
        else idx.searchSimple(targetName, 6)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        MfScreen(tr("Шаблоны Mixin", "Mixin templates"), onDismiss, subtitle = tr("Изменение кода игры", "Change the game code")) { insets ->
            MfDraft(kind, client, target, customName, method, paramsText, returns, isStatic, argIndex, field, fieldType, fieldFinal, withSetter)
            Column(
                Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {

                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MixinKind.values().forEach { k ->
                        FilterChip(selected = k == kind, onClick = { kind = k; error = null }, label = { Text(k.label) })
                    }
                }
                Text(kind.hint, style = MaterialTheme.typography.bodySmall)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !client, onClick = { client = false; error = null }, label = { Text(tr("Везде", "Both sides")) })
                    FilterChip(selected = client, onClick = { client = true; error = null }, label = { Text(tr("Только клиент", "Client only")) })
                }

                OutlinedTextField(
                    value = target,
                    onValueChange = { target = it; error = null },
                    label = { Text(tr("Целевой класс (полное имя)", "Target class (full name)")) },
                    supportingText = {
                        Text(
                            when {
                                info != null -> tr("Найден в индексе Minecraft", "Found in the Minecraft index")
                                indexReal && targetName.isNotEmpty() && MixinWriter.checkTarget(targetName) == null ->
                                    tr("Нет в индексе: имена зависят от маппингов (${mappingId ?: "Mojang"})", "Not in index: names depend on mappings (${mappingId ?: "Mojang"})")
                                else -> tr("Например net.minecraft.world.entity.player.Player", "E.g. net.minecraft.world.entity.player.Player")
                            },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (classHints.isNotEmpty()) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        classHints.forEach { c ->
                            FilterChip(
                                selected = false,
                                onClick = { target = c.name; method = ""; paramsText = ""; field = ""; error = null },
                                label = { Text(c.simple) },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it; error = null },
                    label = { Text(tr("Имя класса миксина", "Mixin class name")) },
                    placeholder = { Text(defaultName) },
                    supportingText = { Text(MixinWriter.packageOf(basePackage, client) + "." + className) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (kind == MixinKind.ACCESSOR) {
                    OutlinedTextField(
                        value = field, onValueChange = { field = it; error = null },
                        label = { Text(tr("Поле", "Field")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    val fieldHints = fields.filter { field.isBlank() || it.name.contains(field.trim(), ignoreCase = true) }.take(12)
                    if (fieldHints.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            fieldHints.forEach { f ->
                                FilterChip(
                                    selected = f.name == field.trim(),
                                    onClick = { field = f.name; fieldType = f.type; isStatic = f.static; error = null },
                                    label = { Text(f.name + ": " + f.type.substringAfterLast('.')) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = fieldType, onValueChange = { fieldType = it; error = null },
                        label = { Text(tr("Тип поля", "Field type")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    MixinCheck(withSetter, tr("Ещё и запись (setter)", "Also write access (setter)")) { withSetter = it; error = null }
                    MixinCheck(fieldFinal, tr("Поле final (добавить @Mutable к setter)", "Field is final (add @Mutable to setter)")) { fieldFinal = it; error = null }
                } else {
                    OutlinedTextField(
                        value = method, onValueChange = { method = it; error = null },
                        label = { Text(tr("Метод", "Method")) },
                        supportingText = { Text(tr("Имя в маппингах проекта; <init> — конструктор", "Name in project mappings; <init> is the constructor")) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    val methodHints = methods.filter { method.isBlank() || it.name.contains(method.trim(), ignoreCase = true) }.take(12)
                    if (methodHints.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            methodHints.forEach { m ->
                                FilterChip(
                                    selected = m.name == method.trim() && m.params.joinToString(", ") == paramsText.trim(),
                                    onClick = {
                                        method = m.name
                                        paramsText = m.params.joinToString(", ")
                                        returns = m.returns
                                        isStatic = m.static
                                        argIndex = 0
                                        error = null
                                    },
                                    label = { Text(methodLabel(m.name, m.params)) },
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = paramsText, onValueChange = { paramsText = it; argIndex = 0; error = null },
                        label = { Text(tr("Параметры метода", "Method parameters")) },
                        supportingText = { Text(tr("Тип имя, Тип имя — как в методе; пусто, если параметров нет", "Type name, Type name, as in the method; empty if none")) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = returns, onValueChange = { returns = it; error = null },
                        label = { Text(tr("Тип результата", "Return type")) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    if (kind == MixinKind.MODIFY_ARG && params.isNotEmpty()) {
                        Text(tr("Какой аргумент менять", "Argument to modify"), style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            params.forEachIndexed { i, p ->
                                FilterChip(selected = i == argIndex, onClick = { argIndex = i; error = null }, label = { Text(p.name) })
                            }
                        }
                    }
                }
                MixinCheck(isStatic, tr("Статический", "Static")) { isStatic = it; error = null }

                if (plan != null) {
                    Text(tr("Будет создано", "Will be created"), style = MaterialTheme.typography.labelLarge)
                    MixinCode(
                        buildString {
                            append(tr("код      ", "code     ")).append(plan.javaPath.removePrefix("src/main/java/")).append('\n')
                            append(tr("конфиг   ", "config   ")).append(plan.configPath.removePrefix("src/main/resources/"))
                            append(if (plan.configExisted) " (+ ${plan.configEntry})" else tr(" (новый)", " (new)")).append('\n')
                            if (plan.metaPath != null) append(tr("мета     ", "meta     ")).append(plan.metaPath.removePrefix("src/main/resources/")).append(tr(" (подключение конфига)\n", " (registers config)\n"))
                        }.trimEnd(),
                    )
                    MixinCode(plan.javaSource.trimEnd())
                    plan.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }

                val shown = error ?: problem
                if (shown != null && targetName.isNotEmpty()) {
                    Text(shown, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                } else if (unsupported != null) {
                    Text(unsupported, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }

                MfBottomAction(tr("Создать", "Create"), enabled = problem == null) { error = onCreate(draft) }
            }
        }
    }
}
