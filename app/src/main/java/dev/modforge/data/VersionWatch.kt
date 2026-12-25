package dev.modforge.data

object VersionWatch {

    class Found(

        val seen: Map<String, Set<String>>,

        val fresh: Map<String, List<String>>,
    )

    class Accepted(val seen: Set<String>?, val fresh: List<String>)

    fun accept(seen: Set<String>?, versions: List<String>) =
        Accepted(seen?.plus(versions), versions.filter { seen == null || it !in seen })

    fun check(seen: Map<String, Set<String>>, matrix: VersionMatrix): Found {
        val all = HashMap(seen)
        val fresh = LinkedHashMap<String, List<String>>()
        for (l in matrix.loaders) {
            val now = l.entries.map { it.mc }
            val old = seen[l.id]
            if (old != null) {
                val new = now.filter { it !in old }
                if (new.isNotEmpty()) fresh[l.id] = new.sortedWith { a, b -> Mc.compare(b, a) }
            }
            all[l.id] = old.orEmpty() + now
        }
        return Found(all, fresh)
    }
}
