package dev.modforge.editor

import dev.modforge.tr
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

class PixelImage(val width: Int, val height: Int, val px: IntArray = IntArray(width * height)) {
    init {
        require(width in 1..MAX_SIDE && height in 1..MAX_SIDE) { tr("Размер от 1 до $MAX_SIDE", "Size must be 1 to $MAX_SIDE") }
        require(px.size == width * height) { tr("Размер массива не совпадает с размером картинки", "Array size doesn't match the image size") }
    }

    fun copy() = PixelImage(width, height, px.copyOf())
    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height
    operator fun get(x: Int, y: Int): Int = px[y * width + x]
    fun put(x: Int, y: Int, c: Int) {
        if (inside(x, y)) px[y * width + x] = c
    }

    fun sameAs(o: PixelImage) = width == o.width && height == o.height && px.contentEquals(o.px)

    companion object {
        const val MAX_SIDE = 256
        const val TRANSPARENT = 0
    }
}

enum class PixelTool(val label: String) {
    PENCIL(tr("Кисть", "Brush")),
    ERASER(tr("Ластик", "Eraser")),
    FILL(tr("Заливка", "Fill")),
    PICKER(tr("Пипетка", "Picker")),
    LINE(tr("Линия", "Line")),
    FRAME(tr("Рамка", "Frame")),
    BOX(tr("Квадрат", "Square")),
}

object PixelOps {
    fun stamp(img: PixelImage, x: Int, y: Int, color: Int, size: Int, mirrorX: Boolean, mirrorY: Boolean) {
        val from = -((size - 1) / 2)
        val to = size / 2
        for (dy in from..to) for (dx in from..to) {
            plot(img, x + dx, y + dy, color, mirrorX, mirrorY)
        }
    }

    fun plot(img: PixelImage, x: Int, y: Int, color: Int, mirrorX: Boolean, mirrorY: Boolean) {
        img.put(x, y, color)
        if (mirrorX) img.put(img.width - 1 - x, y, color)
        if (mirrorY) img.put(x, img.height - 1 - y, color)
        if (mirrorX && mirrorY) img.put(img.width - 1 - x, img.height - 1 - y, color)
    }

    fun line(x0: Int, y0: Int, x1: Int, y1: Int, visit: (Int, Int) -> Unit) {
        var x = x0
        var y = y0
        val dx = Math.abs(x1 - x0)
        val dy = -Math.abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1
        val sy = if (y0 < y1) 1 else -1
        var err = dx + dy
        while (true) {
            visit(x, y)
            if (x == x1 && y == y1) break
            val e2 = 2 * err
            if (e2 >= dy) { err += dy; x += sx }
            if (e2 <= dx) { err += dx; y += sy }
        }
    }

    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, filled: Boolean, visit: (Int, Int) -> Unit) {
        val l = minOf(x0, x1)
        val r = maxOf(x0, x1)
        val t = minOf(y0, y1)
        val b = maxOf(y0, y1)
        for (y in t..b) for (x in l..r) {
            if (filled || x == l || x == r || y == t || y == b) visit(x, y)
        }
    }

    fun fill(img: PixelImage, x: Int, y: Int, color: Int): Int {
        if (!img.inside(x, y)) return 0
        val target = img[x, y]
        if (target == color) return 0
        val w = img.width
        val stack = IntArray(img.width * img.height)
        var sp = 0
        val start = y * w + x
        img.px[start] = color
        var n = 1
        stack[sp++] = start
        while (sp > 0) {
            val i = stack[--sp]
            val cx = i % w
            val cy = i / w
            if (cx > 0 && img.px[i - 1] == target) { img.px[i - 1] = color; n++; stack[sp++] = i - 1 }
            if (cx < w - 1 && img.px[i + 1] == target) { img.px[i + 1] = color; n++; stack[sp++] = i + 1 }
            if (cy > 0 && img.px[i - w] == target) { img.px[i - w] = color; n++; stack[sp++] = i - w }
            if (cy < img.height - 1 && img.px[i + w] == target) { img.px[i + w] = color; n++; stack[sp++] = i + w }
        }
        return n
    }

    fun flipH(img: PixelImage): PixelImage {
        val o = PixelImage(img.width, img.height)
        for (y in 0 until img.height) for (x in 0 until img.width) o.px[y * img.width + (img.width - 1 - x)] = img[x, y]
        return o
    }

    fun flipV(img: PixelImage): PixelImage {
        val o = PixelImage(img.width, img.height)
        for (y in 0 until img.height) for (x in 0 until img.width) o.px[(img.height - 1 - y) * img.width + x] = img[x, y]
        return o
    }

    fun rotateCw(img: PixelImage): PixelImage {
        val o = PixelImage(img.height, img.width)
        for (y in 0 until img.height) for (x in 0 until img.width) {
            o.px[x * o.width + (img.height - 1 - y)] = img[x, y]
        }
        return o
    }

    fun shift(img: PixelImage, dx: Int, dy: Int): PixelImage {
        val o = PixelImage(img.width, img.height)
        for (y in 0 until img.height) for (x in 0 until img.width) {
            val nx = Math.floorMod(x + dx, img.width)
            val ny = Math.floorMod(y + dy, img.height)
            o.px[ny * img.width + nx] = img[x, y]
        }
        return o
    }

    fun popularColors(img: PixelImage, limit: Int): List<Int> {
        val count = HashMap<Int, Int>()
        for (c in img.px) if ((c ushr 24) != 0) count[c] = (count[c] ?: 0) + 1
        return count.entries
            .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    fun resizeCanvas(img: PixelImage, w: Int, h: Int): PixelImage {
        val o = PixelImage(w, h)
        for (y in 0 until minOf(h, img.height)) for (x in 0 until minOf(w, img.width)) o.px[y * w + x] = img[x, y]
        return o
    }
}

class PixelHistory {
    private val undoStack = ArrayList<PixelImage>()
    private val redoStack = ArrayList<PixelImage>()

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    private fun limit(img: PixelImage) = (3_000_000 / (img.width * img.height)).coerceIn(8, 100)

    fun push(before: PixelImage) {
        undoStack.add(before)
        while (undoStack.size > limit(before)) undoStack.removeAt(0)
        redoStack.clear()
    }

    fun undo(current: PixelImage): PixelImage? {
        if (undoStack.isEmpty()) return null
        redoStack.add(current.copy())
        return undoStack.removeAt(undoStack.size - 1)
    }

    fun redo(current: PixelImage): PixelImage? {
        if (redoStack.isEmpty()) return null
        undoStack.add(current.copy())
        return redoStack.removeAt(redoStack.size - 1)
    }
}

object PngEncoder {
    private val SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun encode(img: PixelImage): ByteArray {
        val w = img.width
        val h = img.height
        val raw = ByteArray((w * 4 + 1) * h)
        var p = 0
        for (y in 0 until h) {
            raw[p++] = 0
            for (x in 0 until w) {
                val c = img.px[y * w + x]
                raw[p++] = (c shr 16).toByte()
                raw[p++] = (c shr 8).toByte()
                raw[p++] = c.toByte()
                raw[p++] = (c ushr 24).toByte()
            }
        }
        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)
        val ihdr = ByteArray(13)
        putInt(ihdr, 0, w)
        putInt(ihdr, 4, h)
        ihdr[8] = 8
        ihdr[9] = 6
        ihdr[10] = 0
        ihdr[11] = 0
        ihdr[12] = 0
        chunk(out, "IHDR", ihdr)
        chunk(out, "IDAT", deflate(raw))
        chunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun deflate(data: ByteArray): ByteArray {
        val d = Deflater(9)
        try {
            d.setInput(data)
            d.finish()
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!d.finished()) {
                val n = d.deflate(buf)
                out.write(buf, 0, n)
            }
            return out.toByteArray()
        } finally {
            d.end()
        }
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val len = ByteArray(4)
        putInt(len, 0, data.size)
        out.write(len)
        val t = type.toByteArray(Charsets.US_ASCII)
        out.write(t)
        out.write(data)
        val crc = CRC32()
        crc.update(t)
        crc.update(data)
        val c = ByteArray(4)
        putInt(c, 0, crc.value.toInt())
        out.write(c)
    }

    private fun putInt(b: ByteArray, at: Int, v: Int) {
        b[at] = (v ushr 24).toByte()
        b[at + 1] = (v ushr 16).toByte()
        b[at + 2] = (v ushr 8).toByte()
        b[at + 3] = v.toByte()
    }
}

object TexturePaths {
    private val RE = Regex("""^src/main/resources/assets/([^/]+)/textures/(block|item)/([a-z0-9_]+)\.png$""")

    fun path(modId: String, isBlock: Boolean, name: String) =
        "src/main/resources/assets/$modId/textures/${if (isBlock) "block" else "item"}/$name.png"

    fun parse(path: String): Pair<Boolean, String>? {
        val m = RE.find(path) ?: return null
        return (m.groupValues[2] == "block") to m.groupValues[3]
    }
}
