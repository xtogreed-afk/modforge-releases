package dev.modforge.ui.theme

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

class SeedPalette(seed: Int, turn: Double = 0.0, private val scale: Double = 1.0, private val maxChroma: Double = 200.0) {
    private val hue: Double
    private val chroma: Double

    init {
        val r = linear((seed shr 16) and 255)
        val g = linear((seed shr 8) and 255)
        val b = linear(seed and 255)
        val x = f((0.4124 * r + 0.3576 * g + 0.1805 * b) / XN)
        val y = f(0.2126 * r + 0.7152 * g + 0.0722 * b)
        val z = f((0.0193 * r + 0.1192 * g + 0.9505 * b) / ZN)
        val a = 500 * (x - y)
        val bb = 200 * (y - z)
        hue = atan2(bb, a) + Math.toRadians(turn)
        chroma = minOf(hypot(a, bb) * scale, maxChroma)
    }

    fun tone(t: Int): Int {
        rgb(t.toDouble(), chroma)?.let { return it }
        var lo = 0.0
        var hi = chroma
        repeat(20) {
            val mid = (lo + hi) / 2
            if (rgb(t.toDouble(), mid) != null) lo = mid else hi = mid
        }
        return rgb(t.toDouble(), lo) ?: rgb(t.toDouble(), 0.0)!!
    }

    private fun rgb(l: Double, c: Double): Int? {
        val fy = (l + 16) / 116
        val x = XN * inverse(fy + c * cos(hue) / 500)
        val y = inverse(fy)
        val z = ZN * inverse(fy - c * sin(hue) / 200)
        val channels = doubleArrayOf(
            3.2406 * x - 1.5372 * y - 0.4986 * z,
            -0.9689 * x + 1.8758 * y + 0.0415 * z,
            0.0557 * x - 0.2040 * y + 1.0570 * z,
        )
        if (channels.any { it < -0.002 || it > 1.002 }) return null
        var out = 0xFF shl 24
        channels.forEachIndexed { i, v ->
            val k = v.coerceIn(0.0, 1.0)
            val s = if (k <= 0.0031308) 12.92 * k else 1.055 * k.pow(1 / 2.4) - 0.055
            out = out or ((s * 255).roundToInt() shl (16 - 8 * i))
        }
        return out
    }

    private companion object {
        const val XN = 0.95047
        const val ZN = 1.08883

        fun linear(v: Int): Double = (v / 255.0).let { if (it <= 0.04045) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4) }
        fun f(t: Double): Double = if (t > 0.008856) Math.cbrt(t) else 7.787 * t + 16.0 / 116
        fun inverse(v: Double): Double = if (v > 0.206893) v * v * v else (v - 16.0 / 116) / 7.787
    }
}
