package dev.modforge.data

import dev.modforge.tr

object DocsVersions {

    data class Place(val ref: String, val root: String, val shown: String, val exact: Boolean)

    private fun <T> nearest(items: List<Pair<String, T>>, v: String): Pair<String, T>? =
        items.filter { Mc.compare(it.first, v) <= 0 }.maxWithOrNull { a, b -> Mc.compare(a.first, b.first) }
            ?: items.minWithOrNull { a, b -> Mc.compare(a.first, b.first) }

    fun fabric(paths: List<String>, latest: String, v: String): Place {
        val old = paths.mapNotNull { Regex("""^versions/([0-9.]+)/develop/""").find(it)?.groupValues?.get(1) }.distinct()
        val main = Place("HEAD", "develop/", latest.ifBlank { tr("самой новой", "latest") }, v == latest)
        if (latest.isNotBlank() && Mc.compare(v, latest) >= 0) return main
        if (v in old) return Place("HEAD", "versions/$v/develop/", v, true)
        val best = nearest(old.map { it to it }, v)?.first ?: return main
        return Place("HEAD", "versions/$best/develop/", best, false)
    }

    fun neoForge(labels: Map<String, String>, v: String): Place {
        class Range(val from: String, val to: String, val root: String, val label: String)
        val ranges = labels.mapNotNull { (key, label) ->
            val found = Regex("""\d+\.\d+(\.\d+)?""").findAll(label).map { it.value }.toList()
            if (found.isEmpty()) return@mapNotNull null
            val root = if (key == "current") "docs/" else "versioned_docs/version-$key/"
            Range(found.first(), found.last(), root, label)
        }
        ranges.firstOrNull { r ->
            (Mc.compare(v, r.from) >= 0 && Mc.compare(v, r.to) <= 0) ||
                (Mc.isYearBased(r.to) && v.startsWith(r.to + "."))
        }?.let { return Place("HEAD", it.root, it.label, true) }
        val best = nearest(ranges.map { it.from to it }, v)?.second ?: return Place("HEAD", "docs/", tr("самой новой", "latest"), false)
        return Place("HEAD", best.root, best.label, false)
    }

    fun forge(branches: List<String>, v: String): Place {
        fun place(b: String, exact: Boolean) = Place(b, "docs/", b, exact)
        if (v in branches) return place(v, true)
        val p = v.split('.')
        val families = if (Mc.isYearBased(v)) listOf("$v.x", "${p[0]}.${p.getOrElse(1) { "0" }}.x", "${p[0]}.x")
        else listOf("${p[0]}.${p.getOrElse(1) { "0" }}.x")
        families.firstOrNull { it in branches }?.let { return place(it, true) }
        val versioned = branches.filter { Regex("""\d+\.\d+(\.\d+|\.x)?""").matches(it) }
        val best = nearest(versioned.map { it.removeSuffix(".x") to it }, v)?.second
            ?: return Place("HEAD", "docs/", tr("самой новой", "latest"), false)
        return place(best, false)
    }
}
