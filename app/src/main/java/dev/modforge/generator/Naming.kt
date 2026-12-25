package dev.modforge.generator

object Naming {
    private val CYR = mapOf(
        'а' to "a", 'б' to "b", 'в' to "v", 'г' to "g", 'ґ' to "g", 'д' to "d", 'е' to "e", 'ё' to "e",
        'є' to "ye", 'ж' to "zh", 'з' to "z", 'и' to "i", 'і' to "i", 'ї' to "yi", 'й' to "y",
        'к' to "k", 'л' to "l", 'м' to "m", 'н' to "n", 'о' to "o", 'п' to "p", 'р' to "r",
        'с' to "s", 'т' to "t", 'у' to "u", 'ф' to "f", 'х' to "h", 'ц' to "ts", 'ч' to "ch",
        'ш' to "sh", 'щ' to "sch", 'ъ' to "", 'ы' to "y", 'ь' to "", 'э' to "e", 'ю' to "yu", 'я' to "ya",
    )

    fun translit(s: String): String = buildString {
        for (ch in s) append(CYR[ch.lowercaseChar()] ?: ch.toString())
    }

    fun slug(name: String): String {
        var s = translit(name).lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
        if (s.isNotEmpty() && s[0].isDigit()) s = "mod_$s"
        return s.take(64)
    }

    fun className(modName: String, modId: String): String {
        val words = translit(modName).split(Regex("[^A-Za-z0-9]+")).filter { it.isNotEmpty() }
        var cls = words.joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
        if (cls.isEmpty()) {
            cls = modId.split('_').filter { it.isNotEmpty() }
                .joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }
        }
        if (cls.isEmpty() || cls[0].isDigit()) cls = "Mod$cls"
        if (cls == "Mod") cls = "ExampleMod"
        return cls
    }

    fun defaultPackage(author: String, modId: String): String {
        val owner = slug(author).replace("_", "").ifEmpty { "example" }
        val mod = modId.replace("_", "").ifEmpty { "mod" }
        val ownerSeg = if (owner[0].isLetter()) owner else "dev$owner"
        val modSeg = if (mod[0].isLetter()) mod else "mod$mod"
        return "com.$ownerSeg.$modSeg"
    }
}
