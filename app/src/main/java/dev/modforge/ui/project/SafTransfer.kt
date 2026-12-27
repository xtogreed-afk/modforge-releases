package dev.modforge.ui.project

import dev.modforge.tr
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import dev.modforge.editor.FileOps
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, null, null, null, null)?.use { c ->
        val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (i >= 0 && c.moveToFirst()) c.getString(i) else null
    } ?: "file"

object SafTransfer {
    class Imported(val done: Int, val error: String?)

    suspend fun importInto(
        context: Context, root: File, dir: String, uris: List<Uri>, progress: (Int) -> Unit,
    ): Imported {
        val job = currentCoroutineContext()
        var done = 0
        var error: String? = null
        uris.forEachIndexed { i, uri ->
            job.ensureActive()
            progress(i + 1)
            try {
                val name = displayName(context, uri)
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException(tr("Не удалось открыть «$name»", "Couldn't open “$name”"))
                input.use { FileOps.importFile(root, dir, name, it) { job.ensureActive() } }
                done++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (error == null) error = e.message ?: e.javaClass.simpleName
            }
        }
        return Imported(done, error)
    }

    suspend fun export(
        context: Context, root: File, rels: List<String>, tree: Uri, wrapper: String?,
        progress: (Int, Int) -> Unit,
    ): Int {
        val job = currentCoroutineContext()
        val resolver = context.contentResolver
        val plan = FileOps.exportPlan(root, rels)
        val total = plan.count { it.file.isFile }
        if (plan.isEmpty()) throw IOException(tr("Выгружать нечего", "Nothing to export"))

        var top = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        if (wrapper != null) top = create(resolver, top, wrapper, isDir = true)
        val dirs = HashMap<String, Uri>()
        dirs[""] = top
        var done = 0
        for (item in plan) {
            job.ensureActive()
            val parent = dirs.getValue(item.path.substringBeforeLast('/', ""))
            val name = item.path.substringAfterLast('/')
            if (item.file.isDirectory) {
                dirs[item.path] = create(resolver, parent, name, isDir = true)
                continue
            }
            val doc = create(resolver, parent, name, isDir = false)
            try {
                val out = resolver.openOutputStream(doc) ?: throw IOException(tr("Не удалось записать «$name»", "Couldn't write “$name”"))
                out.use { o -> item.file.inputStream().use { FileOps.copyChecked(it, o) { job.ensureActive() } } }
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, doc) }
                throw e
            }
            progress(++done, total)
        }
        return done
    }

    private fun create(resolver: ContentResolver, parent: Uri, name: String, isDir: Boolean): Uri {
        val mime = if (isDir) DocumentsContract.Document.MIME_TYPE_DIR else "application/octet-stream"
        return DocumentsContract.createDocument(resolver, parent, mime, name)
            ?: throw IOException(tr("Не удалось создать «$name» в выбранной папке", "Couldn't create “$name” in the chosen folder"))
    }
}
