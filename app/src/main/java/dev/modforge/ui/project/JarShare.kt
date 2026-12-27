package dev.modforge.ui.project

import dev.modforge.tr
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

internal fun shareJar(ctx: Context, jar: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", jar)
        val send = Intent(Intent.ACTION_SEND)
            .setType("application/java-archive")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(jar.name, uri)
        ctx.startActivity(Intent.createChooser(send, tr("Отправить ${jar.name}", "Send ${jar.name}")))
    }.onFailure {
        Toast.makeText(ctx, tr("Не удалось отправить: ${it.message ?: it.javaClass.simpleName}", "Couldn't send: ${it.message ?: it.javaClass.simpleName}"), Toast.LENGTH_LONG).show()
    }
}
