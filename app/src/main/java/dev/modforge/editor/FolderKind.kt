package dev.modforge.editor

enum class FolderKind {
    PLAIN, JAVA, RESOURCES, ASSETS, DATA;

    companion object {
        fun of(rel: String): FolderKind {
            val parts = rel.split('/')
            val above = parts.dropLast(1)

            if ("java" in above) return PLAIN
            val inResources = "resources" in above || "res" in above
            return when (parts.last()) {
                "java" -> JAVA
                "resources", "res" -> if (inResources) PLAIN else RESOURCES
                "assets" -> ASSETS
                "data" -> if (inResources) DATA else PLAIN
                else -> PLAIN
            }
        }
    }
}
