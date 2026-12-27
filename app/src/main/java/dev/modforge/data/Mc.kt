package dev.modforge.data

import dev.modforge.tr

object Mc {
    private val RELEASE = Regex("""^(1\.\d+(\.\d+)?|\d{2}\.\d+(\.\d+)?)$""")

    const val TESTED_UP_TO = "1.21.4"

    fun isRelease(v: String) = RELEASE.matches(v)

    fun parts(v: String): List<Int> = v.split('.').map { it.toIntOrNull() ?: 0 }

    fun compare(a: String, b: String): Int {
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun compareLoose(a: String, b: String): Int {
        val num = Regex("\\d+")
        val pa = num.findAll(a).map { it.value.toLongOrNull() ?: 0L }.toList()
        val pb = num.findAll(b).map { it.value.toLongOrNull() ?: 0L }.toList()
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = pa.getOrElse(i) { 0L }.compareTo(pb.getOrElse(i) { 0L })
            if (c != 0) return c
        }
        return 0
    }

    fun isYearBased(v: String) = parts(v).firstOrNull()?.let { it >= 26 } ?: false

    fun java(v: String): Int = when {
        isYearBased(v) -> 25
        compare(v, "1.20.5") >= 0 -> 21
        compare(v, "1.18") >= 0 -> 17
        else -> 16
    }

    fun nextMinor(v: String): String {
        val p = parts(v)
        val minor = p.getOrElse(1) { 0 } + 1
        return if (isYearBased(v)) "${p[0]}.$minor" else "1.$minor"
    }

    fun idClass(v: String) = if (compare(v, "1.21.11") >= 0) "Identifier" else "ResourceLocation"

    fun recipesDir(v: String) = if (compare(v, "1.21") >= 0) "recipe" else "recipes"
    fun lootDir(v: String) = if (compare(v, "1.21") >= 0) "loot_table" else "loot_tables"

    private val PACK_FORMAT = mapOf(
        "1.20.1" to 15, "1.20.2" to 18, "1.20.3" to 22, "1.20.4" to 22, "1.20.5" to 32, "1.20.6" to 32,
        "1.21" to 34, "1.21.1" to 34, "1.21.2" to 42, "1.21.3" to 42, "1.21.4" to 46,
        "1.21.5" to 55, "1.21.6" to 63, "1.21.7" to 64, "1.21.8" to 64,
    )

    fun packFormat(v: String): Pair<Int, Boolean> {
        PACK_FORMAT[v]?.let { return it to true }
        val last = PACK_FORMAT.entries.maxWith { a, b -> compare(a.key, b.key) }
        return last.value to false
    }

    fun beyondTested(v: String) = compare(v, TESTED_UP_TO) > 0

    fun newVersionNote(v: String): String? {
        if (!beyondTested(v)) return null
        val java = if (isYearBased(v)) tr(" Для этой версии нужна Java ${java(v)}.", " This version requires Java ${java(v)}.") else ""
        return tr("Версия новее $TESTED_UP_TO: шаблоны рассчитаны на более старые версии, build-файлы могут потребовать правок.$java", "Version is newer than $TESTED_UP_TO: templates are designed for older versions, build files may need edits.$java")
    }
}
