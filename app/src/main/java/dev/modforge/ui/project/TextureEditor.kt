package dev.modforge.ui.project

import androidx.compose.material3.ButtonDefaults
import dev.modforge.tr
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.modforge.editor.PixelHistory
import dev.modforge.editor.PixelImage
import dev.modforge.editor.PixelOps
import dev.modforge.editor.PixelTool
import dev.modforge.editor.PngEncoder
import dev.modforge.editor.TexturePaths
import dev.modforge.generator.ModelImport
import dev.modforge.generator.ModelWriter
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Stable
class ToolSettings {
    var tool by mutableStateOf(PixelTool.PENCIL)
    var color by mutableIntStateOf(0xFF000000.toInt())
    var brush by mutableIntStateOf(1)
    var mirrorX by mutableStateOf(false)
    var mirrorY by mutableStateOf(false)
    var grid by mutableStateOf(true)
    var colorMode by mutableIntStateOf(0)
    var paletteSet by mutableIntStateOf(0)
}

@Stable
class TextureDoc(initial: PixelImage) {
    var image by mutableStateOf(initial)
        private set
    var version by mutableIntStateOf(0)
        private set
    var dirty by mutableStateOf(false)
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val history = PixelHistory()
    private var backup: PixelImage? = null
    private var sx = 0
    private var sy = 0
    private var lx = 0
    private var ly = 0

    private fun sync() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    fun strokeBegin(s: ToolSettings, x: Int, y: Int): Int? {
        val img = image
        backup = img.copy()
        sx = x; sy = y; lx = x; ly = y
        var picked: Int? = null
        when (s.tool) {
            PixelTool.PENCIL -> PixelOps.stamp(img, x, y, s.color, s.brush, s.mirrorX, s.mirrorY)
            PixelTool.ERASER -> PixelOps.stamp(img, x, y, PixelImage.TRANSPARENT, s.brush, s.mirrorX, s.mirrorY)
            PixelTool.FILL -> {
                val w = img.width
                val h = img.height
                val seeds = LinkedHashSet<Pair<Int, Int>>()
                seeds.add(x to y)
                if (s.mirrorX) seeds.add((w - 1 - x) to y)
                if (s.mirrorY) seeds.add(x to (h - 1 - y))
                if (s.mirrorX && s.mirrorY) seeds.add((w - 1 - x) to (h - 1 - y))
                seeds.forEach { (fx, fy) -> PixelOps.fill(img, fx, fy, s.color) }
            }
            PixelTool.PICKER -> if (img.inside(x, y)) picked = img[x, y]
            PixelTool.LINE, PixelTool.FRAME, PixelTool.BOX -> shape(s, x, y)
        }
        version++
        return picked
    }

    fun strokeMove(s: ToolSettings, x: Int, y: Int): Int? {
        val b = backup ?: return null
        val img = image
        var picked: Int? = null
        when (s.tool) {
            PixelTool.PENCIL, PixelTool.ERASER -> {
                val c = if (s.tool == PixelTool.PENCIL) s.color else PixelImage.TRANSPARENT
                PixelOps.line(lx, ly, x, y) { px, py -> PixelOps.stamp(img, px, py, c, s.brush, s.mirrorX, s.mirrorY) }
                lx = x; ly = y
            }
            PixelTool.PICKER -> if (img.inside(x, y)) picked = img[x, y]
            PixelTool.LINE, PixelTool.FRAME, PixelTool.BOX -> {
                b.px.copyInto(img.px)
                shape(s, x, y)
            }
            PixelTool.FILL -> Unit
        }
        version++
        return picked
    }

    private fun shape(s: ToolSettings, x: Int, y: Int) {
        val img = image
        val x0 = sx.coerceIn(0, img.width - 1)
        val y0 = sy.coerceIn(0, img.height - 1)
        val x1 = x.coerceIn(0, img.width - 1)
        val y1 = y.coerceIn(0, img.height - 1)
        when (s.tool) {
            PixelTool.LINE -> PixelOps.line(x0, y0, x1, y1) { px, py ->
                PixelOps.stamp(img, px, py, s.color, s.brush, s.mirrorX, s.mirrorY)
            }
            PixelTool.FRAME -> PixelOps.rect(x0, y0, x1, y1, false) { px, py ->
                PixelOps.plot(img, px, py, s.color, s.mirrorX, s.mirrorY)
            }
            PixelTool.BOX -> PixelOps.rect(x0, y0, x1, y1, true) { px, py ->
                PixelOps.plot(img, px, py, s.color, s.mirrorX, s.mirrorY)
            }
            else -> Unit
        }
    }

    fun strokeEnd() {
        val b = backup ?: return
        backup = null
        if (!image.sameAs(b)) {
            history.push(b)
            dirty = true
            sync()
        }
    }

    fun strokeCancel() {
        val b = backup ?: return
        backup = null
        b.px.copyInto(image.px)
        version++
    }

    fun undo() {
        val prev = history.undo(image) ?: return
        image = prev
        dirty = true
        version++
        sync()
    }

    fun redo() {
        val next = history.redo(image) ?: return
        image = next
        dirty = true
        version++
        sync()
    }

    fun transform(op: (PixelImage) -> PixelImage) {
        history.push(image.copy())
        image = op(image)
        dirty = true
        version++
        sync()
    }
}

private data class Target(val isBlock: Boolean, val name: String)

private class Frame(val bmp: Bitmap, val image: ImageBitmap, val ver: Int)

@Composable
private fun rememberFrame(doc: TextureDoc): Frame {
    val img = doc.image
    val ver = doc.version
    val bmp = remember(img.width, img.height) { Bitmap.createBitmap(img.width, img.height, Bitmap.Config.ARGB_8888) }
    val ib = remember(bmp) { bmp.asImageBitmap() }
    return remember(bmp, ver, img) {
        bmp.setPixels(img.px, 0, img.width, 0, 0, img.width, img.height)
        Frame(bmp, ib, ver)
    }
}

private val DEFAULT_PALETTE: List<Int> = listOf<Long>(
    0xFF000000, 0xFF3B3B3B, 0xFF7F7F7F, 0xFFBFBFBF, 0xFFFFFFFF, 0xFF5A3A1E, 0xFF8B5A2B, 0xFFC08A4F,
    0xFF6B6B6B, 0xFF9A9A9A, 0xFF4B4B4B, 0xFF2D5A27, 0xFF4F9D3A, 0xFF8FD35B, 0xFFB22222, 0xFFE0482F,
    0xFFF28C28, 0xFFF2D13D, 0xFFFFF0A0, 0xFF1F4E9C, 0xFF3F8EEB, 0xFF8FD0FF, 0xFF4EE0D0, 0xFF6B2E9C,
    0xFFB06BDD, 0xFFE86FA8, 0xFFE8D5B5, 0xFFD8D2C4, 0x00000000, 0x80FFFFFF, 0x80000000, 0x80FF0000,
).map { it.toInt() }

private val CANVAS_SIZES_NOTE = tr("Стороны от 1 до 256", "Sides from 1 to 256")

@Composable
fun TextureEditorDialog(
    modId: String,
    existing: List<String>,
    missing: List<String>,
    readFile: (String) -> ByteArray?,
    fileExists: (String) -> Boolean,
    onDismiss: () -> Unit,
    onSave: (path: String, png: ByteArray) -> String?,
    initialPath: String? = null,
) {
    var doc by remember { mutableStateOf<TextureDoc?>(null) }
    var target by remember { mutableStateOf<Target?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirmClose by remember { mutableStateOf(false) }

    fun attemptClose() {
        if (doc?.dirty == true) confirmClose = true else onDismiss()
    }

    LaunchedEffect(initialPath) {
        val p = initialPath ?: return@LaunchedEffect
        val parsed = TexturePaths.parse(p) ?: return@LaunchedEffect
        val bytes = readFile(p)
        if (bytes == null) {
            if (!fileExists(p)) {
                doc = TextureDoc(PixelImage(16, 16))
                target = Target(parsed.first, parsed.second)
            }
            return@LaunchedEffect
        }
        val (img, _) = decodePng(bytes)
        if (img != null) {
            doc = TextureDoc(img)
            target = Target(parsed.first, parsed.second)
        }
    }

    Dialog(
        onDismissRequest = { attemptClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(),
            color = MaterialTheme.colorScheme.surface,
        ) {
            val d = doc
            val t = target
            if (d == null || t == null) {
                TextureStart(
                    modId = modId,
                    existing = existing,
                    missing = missing,
                    readFile = readFile,
                    fileExists = fileExists,
                    onClose = { onDismiss() },
                    onOpen = { newDoc, newTarget -> doc = newDoc; target = newTarget; status = null },
                )
            } else {
                TextureWorkspace(
                    doc = d,
                    title = "${if (t.isBlock) "block" else "item"}/${t.name}.png",
                    status = status,
                    onClose = { attemptClose() },
                    onSave = {
                        val err = onSave(TexturePaths.path(modId, t.isBlock, t.name), PngEncoder.encode(d.image))
                        if (err == null) {
                            d.dirty = false
                            status = tr("Сохранено", "Saved")
                        } else {
                            status = err
                        }
                    },
                )
            }
        }
    }

    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text(tr("Закрыть без сохранения?", "Close without saving?")) },
            text = { Text(tr("В текстуре есть несохранённые изменения.", "The texture has unsaved changes.")) },
            confirmButton = { TextButton(onClick = { confirmClose = false; onDismiss() }) { Text(tr("Закрыть", "Close")) } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text(tr("Остаться", "Stay")) } },
        )
    }
}

private fun decodePng(bytes: ByteArray): Pair<PixelImage?, String?> {
    val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null to tr("Не удалось прочитать PNG", "Couldn't read the PNG")
    try {
        if (bmp.width > PixelImage.MAX_SIDE || bmp.height > PixelImage.MAX_SIDE) {
            return null to tr("Картинка ${bmp.width}×${bmp.height}: редактор открывает не больше ${PixelImage.MAX_SIDE}×${PixelImage.MAX_SIDE}", "Image is ${bmp.width}×${bmp.height}: the editor opens up to ${PixelImage.MAX_SIDE}×${PixelImage.MAX_SIDE}")
        }
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return PixelImage(bmp.width, bmp.height, px) to null
    } finally {
        bmp.recycle()
    }
}

@Composable
private fun TextureStart(
    modId: String,
    existing: List<String>,
    missing: List<String>,
    readFile: (String) -> ByteArray?,
    fileExists: (String) -> Boolean,
    onClose: () -> Unit,
    onOpen: (TextureDoc, Target) -> Unit,
) {
    val context = LocalContext.current
    var isBlock by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf("") }
    var sizeChoice by remember { mutableIntStateOf(16) }
    var wText by remember { mutableStateOf("16") }
    var hText by remember { mutableStateOf("16") }
    var imported by remember { mutableStateOf<PixelImage?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val label = context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0 && c.moveToFirst()) c.getString(i) else null
            } ?: "texture"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes == null || bytes.size > ModelImport.MAX_BYTES) {
                error = tr("Не удалось прочитать файл", "Couldn't read the file")
                return@rememberLauncherForActivityResult
            }
            val (img, err) = decodePng(bytes)
            if (img == null) {
                error = err
            } else {
                imported = img
                if (name.isEmpty()) name = ModelImport.sanitizeName(label)
                error = null
            }
        } catch (e: Exception) {
            error = tr("Не удалось прочитать файл: ${e.message ?: e.javaClass.simpleName}", "Couldn't read the file: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun newSize(): Pair<Int, Int>? {
        if (sizeChoice != 0) return sizeChoice to sizeChoice
        val w = wText.toIntOrNull()
        val h = hText.toIntOrNull()
        if (w == null || h == null || w !in 1..PixelImage.MAX_SIDE || h !in 1..PixelImage.MAX_SIDE) return null
        return w to h
    }

    fun create(block: Boolean, texName: String) {
        val bad = ModelWriter.checkName(texName)
        if (bad != null) { error = bad; return }
        val path = TexturePaths.path(modId, block, texName)
        if (fileExists(path)) { error = tr("Такая текстура уже есть: откройте её из списка ниже", "This texture already exists: open it from the list below"); return }
        val img = imported ?: run {
            val s = newSize()
            if (s == null) { error = CANVAS_SIZES_NOTE; return }
            PixelImage(s.first, s.second)
        }
        onOpen(TextureDoc(img), Target(block, texName))
    }

    fun openExisting(path: String) {
        val parsed = TexturePaths.parse(path) ?: return
        val bytes = readFile(path)
        if (bytes == null) { error = tr("Не удалось прочитать $path", "Couldn't read $path"); return }
        val (img, err) = decodePng(bytes)
        if (img == null) { error = err; return }
        onOpen(TextureDoc(img), Target(parsed.first, parsed.second))
    }

    val prefix = "src/main/resources/assets/$modId/textures/"

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, tr("Закрыть", "Close")) }
            Text(tr("Редактор текстур", "Texture editor"), style = MaterialTheme.typography.titleLargeEmphasized)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (missing.isNotEmpty()) {
                Text(tr("Не хватает текстур (из моделей)", "Missing textures (from models)"), style = MaterialTheme.typography.labelLarge)
                missing.forEach { path ->
                    val p = TexturePaths.parse(path)
                    if (p != null) {
                        Text(
                            path.removePrefix(prefix),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            modifier = Modifier.fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { isBlock = p.first; name = p.second; create(p.first, p.second) }
                                .padding(12.dp),
                        )
                    }
                }
                Text(tr("Нажмите, чтобы нарисовать. Размер берётся из выбора ниже.", "Tap to draw. The size comes from the choice below."), style = MaterialTheme.typography.bodySmall)
            }

            Text(tr("Новая текстура", "New texture"), style = MaterialTheme.typography.titleMediumEmphasized)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = isBlock, onClick = { isBlock = true; error = null }, label = { Text(tr("Блок", "Block")) })
                FilterChip(selected = !isBlock, onClick = { isBlock = false; error = null }, label = { Text(tr("Предмет", "Item")) })
            }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = null },
                label = { Text(tr("Имя (a-z, 0-9, _)", "Name (a-z, 0-9, _)")) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (imported == null) {
                Text(tr("Размер", "Size"), style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(16, 32, 64, 128).forEach { s ->
                        FilterChip(selected = sizeChoice == s, onClick = { sizeChoice = s; error = null }, label = { Text("$s×$s") })
                    }
                    FilterChip(selected = sizeChoice == 0, onClick = { sizeChoice = 0; error = null }, label = { Text(tr("Свой", "Custom")) })
                }
                if (sizeChoice == 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = wText, onValueChange = { wText = it.filter(Char::isDigit).take(3); error = null },
                            label = { Text(tr("Ширина", "Width")) }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                        Text("×")
                        OutlinedTextField(
                            value = hText, onValueChange = { hText = it.filter(Char::isDigit).take(3); error = null },
                            label = { Text(tr("Высота", "Height")) }, singleLine = true, modifier = Modifier.weight(1f),
                        )
                    }
                    Text(CANVAS_SIZES_NOTE, style = MaterialTheme.typography.bodySmall)
                }
            } else {
                val img = imported
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Из файла: ${img?.width}×${img?.height}", "From file: ${img?.width}×${img?.height}"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { imported = null }) { Text(tr("Убрать", "Remove")) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = { create(isBlock, name) }) { Text(tr("Создать", "Create")) }
                TextButton(onClick = { picker.launch(arrayOf("image/png")) }) { Text(tr("PNG из файла…", "PNG from file…")) }
            }

            if (existing.isNotEmpty()) {
                Text(tr("Текстуры проекта", "Project textures"), style = MaterialTheme.typography.titleMediumEmphasized)
                existing.forEach { path ->
                    Text(
                        path.removePrefix(prefix),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        modifier = Modifier.fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { openExisting(path) }
                            .padding(12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TextureWorkspace(
    doc: TextureDoc,
    title: String,
    status: String?,
    onClose: () -> Unit,
    onSave: () -> Unit,
) {
    val settings = remember { ToolSettings() }
    val recent = remember { mutableStateListOf<Int>() }
    var panel by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var fitTick by remember { mutableIntStateOf(0) }
    var showResize by remember { mutableStateOf(false) }
    val img = doc.image

    fun used(color: Int) {
        recent.remove(color)
        recent.add(0, color)
        while (recent.size > 10) recent.removeAt(recent.size - 1)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, tr("Закрыть", "Close")) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
                Text(
                    "${img.width}×${img.height}" + when {
                        status != null && status != tr("Сохранено", "Saved") -> " · $status"
                        doc.dirty -> tr(" · не сохранено", " · unsaved")
                        status != null -> " · $status"
                        else -> ""
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = { doc.undo() }, enabled = doc.canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, tr("Отменить", "Undo")) }
            IconButton(onClick = { doc.redo() }, enabled = doc.canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, tr("Повторить", "Redo")) }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Rounded.MoreVert, tr("Ещё", "More")) }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    @Composable
                    fun item(text: String, action: () -> Unit) = DropdownMenuItem(
                        text = { Text(text) },
                        onClick = { menuOpen = false; action() },
                    )
                    item(tr("Вписать в экран", "Fit to screen")) { fitTick++ }
                    item(tr("Отразить по горизонтали", "Flip horizontally")) { doc.transform(PixelOps::flipH) }
                    item(tr("Отразить по вертикали", "Flip vertically")) { doc.transform(PixelOps::flipV) }
                    item(tr("Повернуть на 90°", "Rotate 90°")) { doc.transform(PixelOps::rotateCw) }
                    item(tr("Сдвиг влево (с заворотом)", "Shift left (wrap)")) { doc.transform { PixelOps.shift(it, -1, 0) } }
                    item(tr("Сдвиг вправо (с заворотом)", "Shift right (wrap)")) { doc.transform { PixelOps.shift(it, 1, 0) } }
                    item(tr("Сдвиг вверх (с заворотом)", "Shift up (wrap)")) { doc.transform { PixelOps.shift(it, 0, -1) } }
                    item(tr("Сдвиг вниз (с заворотом)", "Shift down (wrap)")) { doc.transform { PixelOps.shift(it, 0, 1) } }
                    item(tr("Размер холста…", "Canvas size…")) { showResize = true }
                    item(tr("Очистить", "Clear")) { doc.transform { PixelImage(it.width, it.height) } }
                }
            }
            FilledTonalButton(shapes = ButtonDefaults.shapes(), onClick = onSave) {
                Icon(Icons.Rounded.Save, null, Modifier.size(18.dp))
                Text(tr("  Сохранить", "  Save"))
            }
        }

        PixelCanvas(
            doc = doc,
            s = settings,
            fitTick = fitTick,
            onUse = ::used,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PixelTool.values().forEach { t ->
                    FilterChip(selected = settings.tool == t, onClick = { settings.tool = t }, label = { Text(t.label) })
                }
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(1, 2, 3).forEach { b ->
                    FilterChip(selected = settings.brush == b, onClick = { settings.brush = b }, label = { Text("${b}px") })
                }
                FilterChip(selected = settings.mirrorX, onClick = { settings.mirrorX = !settings.mirrorX }, label = { Text(tr("Зеркало ↔", "Mirror ↔")) })
                FilterChip(selected = settings.mirrorY, onClick = { settings.mirrorY = !settings.mirrorY }, label = { Text(tr("Зеркало ↕", "Mirror ↕")) })
                FilterChip(selected = settings.grid, onClick = { settings.grid = !settings.grid }, label = { Text(tr("Сетка", "Grid")) })
                FilterChip(selected = panel == 1, onClick = { panel = if (panel == 1) 0 else 1 }, label = { Text(tr("Цвет", "Color")) })
                FilterChip(selected = panel == 2, onClick = { panel = if (panel == 2) 0 else 2 }, label = { Text(tr("Вид", "Preview")) })
            }
            Palette(settings = settings, recent = recent)
            when (panel) {
                1 -> ColorPanel(settings = settings, doc = doc, onColor = { settings.color = it })
                2 -> PreviewPanel(doc)
            }
        }
    }

    if (showResize) {
        var w by remember { mutableStateOf(img.width.toString()) }
        var h by remember { mutableStateOf(img.height.toString()) }
        val nw = w.toIntOrNull()
        val nh = h.toIntOrNull()
        val ok = nw != null && nh != null && nw in 1..PixelImage.MAX_SIDE && nh in 1..PixelImage.MAX_SIDE
        AlertDialog(
            onDismissRequest = { showResize = false },
            title = { Text(tr("Размер холста", "Canvas size")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Содержимое не масштабируется: остаётся в левом верхнем углу, лишнее обрезается.", "Content isn't scaled: it stays in the top-left corner and the excess is cropped."), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(w, { w = it.filter(Char::isDigit).take(3) }, label = { Text(tr("Ширина", "Width")) }, singleLine = true, modifier = Modifier.weight(1f))
                        Text("×")
                        OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, label = { Text(tr("Высота", "Height")) }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Text(CANVAS_SIZES_NOTE, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = ok,
                    onClick = {
                        showResize = false
                        doc.transform { PixelOps.resizeCanvas(it, nw ?: it.width, nh ?: it.height) }
                        fitTick++
                    },
                ) { Text(tr("Применить", "Apply")) }
            },
            dismissButton = { TextButton(onClick = { showResize = false }) { Text(tr("Отмена", "Cancel")) } },
        )
    }
}

@Composable
private fun PixelCanvas(
    doc: TextureDoc,
    s: ToolSettings,
    fitTick: Int,
    onUse: (Int) -> Unit,
    modifier: Modifier,
) {
    val frame = rememberFrame(doc)
    val img = doc.image
    val density = LocalDensity.current.density
    val checker = remember(img.width, img.height) { checkerBitmap(img.width, img.height).asImageBitmap() }

    var cell by remember { mutableFloatStateOf(0f) }
    var fitCell by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(viewSize, img.width, img.height, fitTick) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            val c = min(viewSize.width.toFloat() / img.width, viewSize.height.toFloat() / img.height) * 0.96f
            fitCell = c
            cell = c
            offset = Offset((viewSize.width - img.width * c) / 2f, (viewSize.height - img.height * c) / 2f)
        }
    }

    Canvas(
        modifier
            .clipToBounds()
            .background(Color(0xFF1E1E1E))
            .onSizeChanged { viewSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    fun px(p: Offset): IntOffset {
                        val c = if (cell > 0f) cell else 1f
                        return IntOffset(floor((p.x - offset.x) / c).toInt(), floor((p.y - offset.y) / c).toInt())
                    }
                    var multi = false
                    val first = px(down.position)
                    doc.strokeBegin(s, first.x, first.y)?.let { s.color = it }
                    if (s.tool != PixelTool.PICKER && s.tool != PixelTool.ERASER) onUse(s.color)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.count { it.pressed }
                        if (pressed >= 2) {
                            if (!multi) { multi = true; doc.strokeCancel() }
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid()
                            if (cell > 0f) {
                                val newCell = (cell * zoom).coerceIn(fitCell * 0.5f, 64f * density)
                                val k = newCell / cell
                                offset = centroid - (centroid - offset) * k + pan
                                cell = newCell
                            }
                            event.changes.forEach { it.consume() }
                        } else if (!multi) {
                            val ch = event.changes.firstOrNull { it.pressed }
                            if (ch != null) {
                                val p = px(ch.position)
                                doc.strokeMove(s, p.x, p.y)?.let { s.color = it }
                                ch.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    if (!multi) doc.strokeEnd()
                }
            },
    ) {
        val f = frame
        val c = cell
        if (c > 0f) {
            val dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt())
            val dstSize = IntSize((f.bmp.width * c).roundToInt(), (f.bmp.height * c).roundToInt())
            drawImage(checker, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.None)
            drawImage(f.image, dstOffset = dstOffset, dstSize = dstSize, filterQuality = FilterQuality.None)
            if (s.grid && c >= 8f) {
                val line = Color(0x40000000)
                for (x in 0..f.bmp.width) {
                    val px = offset.x + x * c
                    drawLine(line, Offset(px, offset.y), Offset(px, offset.y + f.bmp.height * c), strokeWidth = 1f)
                }
                for (y in 0..f.bmp.height) {
                    val py = offset.y + y * c
                    drawLine(line, Offset(offset.x, py), Offset(offset.x + f.bmp.width * c, py), strokeWidth = 1f)
                }
            }
        }
    }
}

private fun checkerBitmap(w: Int, h: Int): Bitmap {
    val tile = maxOf(1, w / 16)
    val px = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        px[y * w + x] = if (((x / tile) + (y / tile)) % 2 == 0) 0xFFCFCFCF.toInt() else 0xFFA8A8A8.toInt()
    }
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    bmp.setPixels(px, 0, w, 0, 0, w, h)
    return bmp
}

@Composable
private fun Swatch(color: Int, selected: Boolean, size: Int = 30, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp)
            .clip(MaterialTheme.shapes.extraSmall)
            .background(Color(0xFFBDBDBD))
            .background(Color(color))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.extraSmall,
            )
            .clickable(onClick = onClick),
    )
}

@Composable
private fun Palette(settings: ToolSettings, recent: List<Int>) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Swatch(settings.color, selected = true, size = 38) { }
        recent.forEach { c -> Swatch(c, selected = false) { settings.color = c } }
        if (recent.isNotEmpty()) Box(Modifier.width(2.dp).height(24.dp).background(MaterialTheme.colorScheme.outlineVariant))
        DEFAULT_PALETTE.forEach { c -> Swatch(c, selected = false) { settings.color = c } }
    }
}

private fun hsvOf(c: Int) = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }

private fun hex6(c: Int) = "%06X".format(c and 0xFFFFFF)

private fun argb(a: Int, r: Int, g: Int, b: Int) =
    (a.coerceIn(0, 255) shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

private class PaletteSet(val name: String, val colors: List<Int>)

private fun rgb(vararg hex: Long) = hex.map { (0xFF000000L or it).toInt() }

private val PALETTE_SETS: List<PaletteSet> = listOf(
    PaletteSet(
        tr("Красители", "Dyes"),
        rgb(0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52,
            0x9D9D97, 0x169C9C, 0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21),
    ),
    PaletteSet(
        tr("Камень и земля", "Stone & dirt"),
        rgb(0x8F8F8F, 0x7F7F7F, 0x6B6B6B, 0x555555, 0x4A4A52, 0x3A3A3F, 0x866043, 0x6E4B33,
            0x59402B, 0xDBCF9F, 0xC9B97B, 0xA89968, 0x8C7B5A, 0x6C6C5A, 0x5B6B4C, 0x3E4A33),
    ),
    PaletteSet(
        tr("Дерево", "Wood"),
        rgb(0xB8945F, 0xA07F4F, 0x8B6B3F, 0x7B5A33, 0x6B4A2A, 0x4B3219, 0xC8B77A, 0xB5A268,
            0xB88764, 0x9C6F4E, 0xA95D32, 0x8A4B28, 0x5C4426, 0x3F2D17, 0x2C1F10, 0xD9C7A0),
    ),
    PaletteSet(
        tr("Пастель", "Pastel"),
        rgb(0xFFB3BA, 0xFFDFBA, 0xFFFFBA, 0xBAFFC9, 0xBAE1FF, 0xD5BAFF, 0xFFC8DD, 0xCDB4DB,
            0xA2D2FF, 0xB5EAD7, 0xE2F0CB, 0xFFDAC1, 0xF1E3D3, 0xD9E4DD, 0xE6CCB2, 0xCAD2C5),
    ),
    PaletteSet(tr("Серые", "Grays"), (0..15).map { i -> val g = i * 17; argb(255, g, g, g) }),
)

private const val SET_FROM_IMAGE = -1
private const val SET_SAVED = -2

@Stable
private class SavedColors(private val prefs: android.content.SharedPreferences) {
    val list = mutableStateListOf<Int>().also { l ->
        prefs.getString("saved", "")?.split(',')?.mapNotNull { it.toLongOrNull(16)?.toInt() }?.let { l.addAll(it) }
    }

    private fun persist() {
        prefs.edit().putString("saved", list.joinToString(",") { (it.toLong() and 0xFFFFFFFFL).toString(16) }).apply()
    }

    fun add(c: Int) {
        if (c in list) return
        list.add(0, c)
        while (list.size > 48) list.removeAt(list.size - 1)
        persist()
    }

    fun remove(c: Int) {
        list.remove(c)
        persist()
    }
}

@Composable
private fun Modifier.dragPick(onPick: (Offset, IntSize) -> Unit): Modifier {
    val current by rememberUpdatedState(onPick)
    return this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            current(down.position, size)
            down.consume()
            do {
                val event = awaitPointerEvent()
                val ch = event.changes.firstOrNull { it.pressed }
                if (ch != null) {
                    current(ch.position, size)
                    ch.consume()
                }
            } while (event.changes.any { it.pressed })
        }
    }
}

private val COLOR_MODES = listOf(tr("Квадрат", "Square"), tr("Круг", "Wheel"), "RGB", "HSV", tr("Палитры", "Palettes"))

@Composable
private fun ColorPanel(settings: ToolSettings, doc: TextureDoc, onColor: (Int) -> Unit) {
    val color = settings.color
    val context = LocalContext.current
    val saved = remember { SavedColors(context.getSharedPreferences("modforge_texture", android.content.Context.MODE_PRIVATE)) }

    val start = remember { hsvOf(color) }
    var h by remember { mutableFloatStateOf(start[0]) }
    var sat by remember { mutableFloatStateOf(start[1]) }
    var v by remember { mutableFloatStateOf(start[2]) }
    var a by remember { mutableFloatStateOf((color ushr 24).toFloat()) }
    var emitted by remember { mutableIntStateOf(color) }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(color) {
        if (color != emitted) {
            val n = hsvOf(color)
            if (n[1] > 0f && n[2] > 0f) h = n[0]
            sat = n[1]; v = n[2]; a = (color ushr 24).toFloat()
            emitted = color
        }
    }

    fun emit() {
        val c = android.graphics.Color.HSVToColor(a.roundToInt().coerceIn(0, 255), floatArrayOf(h, sat, v))
        emitted = c
        onColor(c)
    }

    fun applyColor(c: Int) {
        val n = hsvOf(c)
        if (n[1] > 0f && n[2] > 0f) h = n[0]
        sat = n[1]; v = n[2]; a = (c ushr 24).toFloat()
        emitted = c
        onColor(c)
    }

    val alpha = a.roundToInt().coerceIn(0, 255)
    val r = (color shr 16) and 0xFF
    val g = (color shr 8) and 0xFF
    val b = color and 0xFF
    var hex by remember(color) { mutableStateOf(hex6(color)) }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(250.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            COLOR_MODES.forEachIndexed { i, name ->
                FilterChip(selected = settings.colorMode == i, onClick = { settings.colorMode = i }, label = { Text(name) })
            }
        }

        when (settings.colorMode) {
            0 -> {
                Canvas(
                    Modifier.fillMaxWidth().height(150.dp).clip(MaterialTheme.shapes.extraSmall).dragPick { p, sz ->
                        sat = (p.x / sz.width).coerceIn(0f, 1f)
                        v = 1f - (p.y / sz.height).coerceIn(0f, 1f)
                        emit()
                    },
                ) {
                    drawRect(Color.hsv(h.coerceIn(0f, 360f), 1f, 1f))
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.Transparent)))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val c = Offset(sat * size.width, (1f - v) * size.height)
                    drawCircle(Color.Black, 11.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
                    drawCircle(Color.White, 9.dp.toPx(), c, style = Stroke(2.5.dp.toPx()))
                }
                HueBar(h) { h = it; emit() }
            }
            1 -> {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    Canvas(
                        Modifier.size(176.dp).dragPick { p, sz ->
                            val rad = sz.width / 2f
                            val dx = p.x - rad
                            val dy = p.y - rad
                            h = ((Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() + 360f) % 360f)
                            sat = (sqrt(dx * dx + dy * dy) / rad).coerceIn(0f, 1f)
                            emit()
                        },
                    ) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val rad = size.width / 2f
                        drawCircle(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }, center), rad, center)
                        drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, rad), rad, center)
                        drawCircle(Color.Black.copy(alpha = 1f - v), rad, center)
                        val ang = Math.toRadians(h.toDouble())
                        val m = Offset(center.x + (cos(ang) * sat * rad).toFloat(), center.y + (sin(ang) * sat * rad).toFloat())
                        drawCircle(Color.Black, 11.dp.toPx(), m, style = Stroke(1.5.dp.toPx()))
                        drawCircle(Color.White, 9.dp.toPx(), m, style = Stroke(2.5.dp.toPx()))
                    }
                }
                LabeledSlider(tr("Яркость", "Brightness"), v, 0f..1f) { v = it; emit() }
            }
            2 -> {
                LabeledSlider(tr("Красный  $r", "Red  $r"), r.toFloat(), 0f..255f) { applyColor(argb(alpha, it.roundToInt(), g, b)) }
                LabeledSlider(tr("Зелёный  $g", "Green  $g"), g.toFloat(), 0f..255f) { applyColor(argb(alpha, r, it.roundToInt(), b)) }
                LabeledSlider(tr("Синий  $b", "Blue  $b"), b.toFloat(), 0f..255f) { applyColor(argb(alpha, r, g, it.roundToInt())) }
            }
            3 -> {
                LabeledSlider(tr("Оттенок", "Hue"), h, 0f..360f) { h = it; emit() }
                LabeledSlider(tr("Насыщ-ть", "Saturation"), sat, 0f..1f) { sat = it; emit() }
                LabeledSlider(tr("Яркость", "Brightness"), v, 0f..1f) { v = it; emit() }
            }
            else -> {
                val sets = PALETTE_SETS.indices.toList() + listOf(SET_FROM_IMAGE, SET_SAVED)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    sets.forEach { id ->
                        val label = when (id) {
                            SET_FROM_IMAGE -> tr("Из текстуры", "From texture")
                            SET_SAVED -> tr("Мои цвета", "My colors")
                            else -> PALETTE_SETS[id].name
                        }
                        FilterChip(selected = settings.paletteSet == id, onClick = { settings.paletteSet = id; deleting = false }, label = { Text(label) })
                    }
                }
                val shown: List<Int> = when (settings.paletteSet) {
                    SET_FROM_IMAGE -> remember(doc.version, doc.image) { PixelOps.popularColors(doc.image, 48) }
                    SET_SAVED -> saved.list
                    else -> PALETTE_SETS.getOrNull(settings.paletteSet)?.colors ?: emptyList()
                }
                if (settings.paletteSet == SET_SAVED) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { saved.add(color) }) { Text(tr("+ Добавить текущий", "+ Add current")) }
                        FilterChip(selected = deleting, onClick = { deleting = !deleting }, label = { Text(tr("Удалять", "Delete mode")) })
                    }
                }
                if (shown.isEmpty()) {
                    Text(
                        if (settings.paletteSet == SET_SAVED) tr("Пока пусто: выберите цвет и нажмите «Добавить текущий»", "Nothing yet: pick a color and tap “Add current”") else tr("В текстуре пока нет цветов", "The texture has no colors yet"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                shown.chunked(8).forEach { rowColors ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowColors.forEach { c ->
                            Swatch(c, selected = c == color) {
                                if (settings.paletteSet == SET_SAVED && deleting) saved.remove(c) else applyColor(c)
                            }
                        }
                    }
                }
            }
        }

        LabeledSlider(tr("Прозрачн.  $alpha", "Opacity  $alpha"), a, 0f..255f) { a = it; emit() }

        OutlinedTextField(
            value = hex,
            onValueChange = { t ->
                val clean = t.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.take(6).uppercase()
                hex = clean
                if (clean.length == 6) applyColor((clean.toInt(16)) or (alpha shl 24))
            },
            label = { Text("HEX (RRGGBB)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(tr("Оттенки", "Shades"), style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (-4..4).forEach { i ->
                val sh = ((h - i * 4f) % 360f + 360f) % 360f
                val ss = (sat - i * 0.04f).coerceIn(0f, 1f)
                val sv = (v + i * 0.1f).coerceIn(0f, 1f)
                val c = android.graphics.Color.HSVToColor(alpha, floatArrayOf(sh, ss, sv))
                Swatch(c, selected = i == 0) { applyColor(c) }
            }
        }
    }
}

@Composable
private fun HueBar(h: Float, onHue: (Float) -> Unit) {
    Canvas(
        Modifier.fillMaxWidth().height(26.dp).clip(MaterialTheme.shapes.extraSmall).dragPick { p, sz ->
            onHue((p.x / sz.width).coerceIn(0f, 1f) * 360f)
        },
    ) {
        drawRect(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f, 1f, 1f) }))
        val x = h / 360f * size.width
        drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), strokeWidth = 5.dp.toPx())
        drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx())
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(104.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PreviewPanel(doc: TextureDoc) {
    val frame = rememberFrame(doc)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        PreviewBox(tr("Предмет", "Item")) { ItemPreview(frame, Modifier.size(110.dp)) }
        PreviewBox(tr("Блок", "Block")) { CubePreview(frame, Modifier.size(110.dp)) }
        PreviewBox(tr("Плитка 3×3", "3×3 tile")) { TilePreview(frame, Modifier.size(110.dp)) }
    }
}

@Composable
private fun PreviewBox(label: String, content: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        content()
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ItemPreview(frame: Frame, modifier: Modifier) {
    Canvas(modifier.clip(MaterialTheme.shapes.extraSmall).background(Color(0xFF8B8B8B))) {
        val f = frame
        val scale = size.minDimension * 0.8f / maxOf(f.bmp.width, f.bmp.height)
        val w = (f.bmp.width * scale).roundToInt()
        val h = (f.bmp.height * scale).roundToInt()
        drawImage(
            f.image,
            dstOffset = IntOffset(((size.width - w) / 2f).roundToInt(), ((size.height - h) / 2f).roundToInt()),
            dstSize = IntSize(w, h),
            filterQuality = FilterQuality.None,
        )
    }
}

@Composable
private fun TilePreview(frame: Frame, modifier: Modifier) {
    Canvas(modifier.clip(MaterialTheme.shapes.extraSmall).background(Color(0xFF444444))) {
        val f = frame
        val n = 3
        val tile = (size.minDimension / n).toInt()
        for (ty in 0 until n) for (tx in 0 until n) {
            drawImage(f.image, dstOffset = IntOffset(tx * tile, ty * tile), dstSize = IntSize(tile, tile), filterQuality = FilterQuality.None)
        }
    }
}

@Composable
private fun CubePreview(frame: Frame, modifier: Modifier) {
    Canvas(modifier.clip(MaterialTheme.shapes.extraSmall).background(Color(0xFF6E8FB5))) {
        val f = frame
        val bmp = f.bmp
        val s = size.minDimension * 0.86f
        val ox = (size.width - s) / 2f
        val oy = (size.height - s) / 2f
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        val src = floatArrayOf(0f, 0f, w, 0f, 0f, h)
        drawIntoCanvas { c ->
            val n = c.nativeCanvas
            fun face(dst: FloatArray, shade: Float) {
                val m = Matrix()
                m.setPolyToPoly(src, 0, dst, 0, 3)
                val p = Paint()
                p.isFilterBitmap = false
                p.colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(floatArrayOf(shade, 0f, 0f, 0f, 0f, 0f, shade, 0f, 0f, 0f, 0f, 0f, shade, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
                )
                n.drawBitmap(bmp, m, p)
            }
            n.save()
            n.translate(ox, oy)
            face(floatArrayOf(s / 2, 0f, s, s / 4, 0f, s / 4), 1.0f)
            face(floatArrayOf(0f, s / 4, s / 2, s / 2, 0f, s * 3 / 4), 0.8f)
            face(floatArrayOf(s / 2, s / 2, s, s / 4, s / 2, s), 0.6f)
            n.restore()
        }
    }
}
