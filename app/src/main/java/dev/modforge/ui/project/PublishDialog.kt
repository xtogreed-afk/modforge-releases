package dev.modforge.ui.project

import dev.modforge.tr
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import dev.modforge.build.ModPublisher
import dev.modforge.ModForgeApp
import dev.modforge.build.ModRelease
import dev.modforge.build.NewProject
import dev.modforge.build.PublishSettings
import dev.modforge.build.PublishTarget
import java.io.File
import java.util.Properties

@Composable
fun PublishDialog(jar: File, modId: String, loaderId: String, mcVersion: String, projectDir: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val settings = remember { PublishSettings(context) }
    val props = remember {
        Properties().also { p ->
            runCatching { File(projectDir, "gradle.properties").reader().use { p.load(it) } }
        }
    }
    var version by remember { mutableStateOf(props.getProperty("mod_version") ?: "1.0.0") }
    var changelog by remember { mutableStateOf("") }
    var channel by remember { mutableStateOf("release") }
    var modrinth by remember { mutableStateOf(settings.project("modrinth", modId).isNotBlank()) }
    var curse by remember { mutableStateOf(settings.project("curseforge", modId).isNotBlank()) }
    var mrProject by remember { mutableStateOf(settings.project("modrinth", modId)) }
    var mrToken by remember { mutableStateOf(settings.token("modrinth")) }
    var cfProject by remember { mutableStateOf(settings.project("curseforge", modId)) }
    var cfToken by remember { mutableStateOf(settings.token("curseforge")) }
    val meta = remember { (context.applicationContext as ModForgeApp).repo.loadMeta(modId)?.config }
    var createNew by remember { mutableStateOf(mrProject.isBlank()) }
    var slug by remember { mutableStateOf(modId.replace('_', '-')) }
    var title by remember { mutableStateOf(meta?.modName ?: modId) }
    var summary by remember { mutableStateOf(meta?.description.orEmpty()) }
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    var confirm by remember { mutableStateOf(false) }
    val busy = ModPublisher.busy

    val ready = !busy && version.isNotBlank() && (modrinth || curse) &&
        (!modrinth || (mrToken.isNotBlank() &&
            if (createNew) slug.length >= 3 && title.length >= 3 && summary.length >= 3 else mrProject.isNotBlank())) &&
        (!curse || (cfProject.isNotBlank() && cfToken.isNotBlank()))

    fun send() {
        confirm = false
        val targets = ArrayList<PublishTarget>()
        if (modrinth) {
            settings.save("modrinth", modId, mrToken, if (createNew) "" else mrProject)
            val token = mrToken.trim()
            targets += if (createNew) {
                val license = meta?.license?.takeUnless { it.equals("All Rights Reserved", true) || it == "ARR" }
                    ?: "LicenseRef-All-Rights-Reserved"
                PublishTarget("modrinth", token, slug.trim(), NewProject(title.trim(), summary.trim(), license)) { id ->
                    settings.save("modrinth", modId, token, id)
                    mrProject = id
                    createNew = false
                }
            } else PublishTarget("modrinth", token, mrProject.trim())
        }
        if (curse) {
            settings.save("curseforge", modId, cfToken, cfProject)
            targets += PublishTarget("curseforge", cfToken.trim(), cfProject.trim())
        }
        modrinth = false
        curse = false
        val fabricApi = loaderId == "fabric" && runCatching {
            File(projectDir, "src/main/resources/fabric.mod.json").readText().contains("\"fabric-api\"")
        }.getOrDefault(false)
        ModPublisher.publish(
            ModRelease(
                jar, jar.name.replace(Regex("^[0-9a-f]{7}-"), ""), props.getProperty("mod_name") ?: modId,
                version.trim(), changelog.trim(), channel, loaderId, mcVersion, fabricApi,
            ),
            targets,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Публикация мода", "Publish mod")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("$loaderId · Minecraft $mcVersion", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(version, { version = it }, label = { Text(tr("Версия мода", "Mod version")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("release", "beta", "alpha").forEach { c ->
                        FilterChip(selected = channel == c, onClick = { channel = c }, label = { Text(c) })
                    }
                }
                OutlinedTextField(changelog, { changelog = it }, label = { Text(tr("Что нового", "What's new")) }, minLines = 3, modifier = Modifier.fillMaxWidth())
                if (modrinth) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = createNew, onClick = { createNew = true }, label = { Text(tr("Новый проект", "New project")) })
                    FilterChip(selected = !createNew, onClick = { createNew = false }, label = { Text(tr("Уже есть", "Existing")) })
                }
                Site(
                    "Modrinth", modrinth, { modrinth = it },
                    if (createNew) slug else mrProject,
                    { if (createNew) slug = it else mrProject = it },
                    if (createNew) tr("Адрес проекта (латиница)", "Project slug (Latin letters)") else tr("Имя проекта из адреса или ID", "Project slug from URL, or ID"),
                    mrToken, { mrToken = it },
                )
                if (modrinth && createNew) {
                    OutlinedTextField(title, { title = it }, label = { Text(tr("Название", "Title")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(summary, { summary = it }, label = { Text(tr("Краткое описание (по-английски)", "Short description (in English)")) }, modifier = Modifier.fillMaxWidth())
                }
                Site("CurseForge", curse, { curse = it }, cfProject, { cfProject = it }, tr("Числовой Project ID", "Numeric Project ID"), cfToken, { cfToken = it })
                if (curse && cfProject.isBlank()) {
                    TextButton(onClick = { runCatching { uri.openUri("https://authors.curseforge.com/") } }) {
                        Text(tr("Создать проект на CurseForge", "Create project on CurseForge"))
                    }
                    Row {
                        TextButton(onClick = { clipboard.setText(AnnotatedString(title)) }) { Text(tr("Копировать название", "Copy title")) }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(summary)) }) { Text(tr("Копировать описание", "Copy description")) }
                    }
                    Text(tr("Создайте проект на сайте, вернитесь и впишите его Project ID.", "Create the project on the site, then come back and enter its Project ID."), style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    tr("Modrinth: токен с правами «Create projects», «Read projects» и «Create versions» ", "Modrinth: a token with “Create projects”, “Read projects” and “Create versions” scopes ") +
                        tr("(modrinth.com/settings/pats). CurseForge не даёт создавать проекты из приложений: ", "(modrinth.com/settings/pats). CurseForge doesn't let apps create projects: ") +
                        tr("создайте на authors.curseforge.com и впишите ID. Токен: curseforge.com/account/api-tokens.", "create it at authors.curseforge.com and enter the ID. Token: curseforge.com/account/api-tokens."),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (ModPublisher.report.isNotBlank()) Text(ModPublisher.report.trim())
            }
        },
        confirmButton = { TextButton(enabled = ready, onClick = { confirm = true }) { Text(tr("Опубликовать", "Publish")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Закрыть", "Close")) } },
    )

    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text(tr("Выложить версию $version?", "Release version $version?")) },
        text = {
            val sites = listOfNotNull("Modrinth".takeIf { modrinth }, "CurseForge".takeIf { curse }).joinToString(tr(" и ", " and "))
            Text(tr("Файл ${jar.name.replace(Regex("^[0-9a-f]{7}-"), "")} уйдёт на $sites. Отменить отправку отсюда будет нельзя.", "File ${jar.name.replace(Regex("^[0-9a-f]{7}-"), "")} will be uploaded to $sites. You can't cancel the upload from here."))
        },
        confirmButton = { TextButton(onClick = ::send) { Text(tr("Выложить", "Release")) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(tr("Отмена", "Cancel")) } },
    )
}

@Composable
private fun Site(
    name: String, on: Boolean, onToggle: (Boolean) -> Unit,
    project: String, onProject: (String) -> Unit, hint: String,
    token: String, onToken: (String) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, onToggle)
        Text(name)
    }
    if (on) {
        OutlinedTextField(project, onProject, label = { Text(hint) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            token, onToken, label = { Text(tr("Токен", "Token")) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
        )
    }
}
