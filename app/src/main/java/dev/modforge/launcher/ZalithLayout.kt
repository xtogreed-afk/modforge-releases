package dev.modforge.launcher

import dev.modforge.data.Mc
import java.io.File

data class ZalithVersion(val dirName: String, val loaderId: String?, val mc: String?) {

    val label: String get() = dirName
}

object ZalithLayout {
    const val DATA_ROOT = "/storage/emulated/0/Android/data"

    val PACKAGES = listOf("com.movtery.zalithlauncher.v2", "com.movtery.zalithlauncher.v2.debug")

    fun versionsDir(pkg: String) = "$DATA_ROOT/$pkg/files/.minecraft/versions"

    fun versionDir(pkg: String, dirName: String) = "${versionsDir(pkg)}/$dirName"

    fun modsDir(pkg: String, dirName: String) = "${versionDir(pkg, dirName)}/mods"

    private val NAME = Regex("""^(\d+(?:\.\d+)+)[\s_-]+(Fabric|Quilt|NeoForge|Forge)\b""", RegexOption.IGNORE_CASE)

    fun parseName(dirName: String): ZalithVersion {
        val m = NAME.find(dirName) ?: return ZalithVersion(dirName, null, null)
        return ZalithVersion(dirName, m.groupValues[2].lowercase(), m.groupValues[1])
    }

    fun parseJson(dirName: String, json: String): ZalithVersion {
        val loader = when {
            "org.quiltmc:quilt-loader" in json -> "quilt"
            "net.fabricmc:fabric-loader" in json -> "fabric"
            "net.neoforged" in json -> "neoforge"
            "minecraftforge" in json -> "forge"
            else -> null
        }
        val mc = INHERITS.find(json)?.groupValues?.get(1)
            ?: ID.find(json)?.groupValues?.get(1)
        return ZalithVersion(dirName, if (mc == null) null else loader, mc)
    }

    private val INHERITS = Regex(""""inheritsFrom"\s*:\s*"(\d+(?:\.\d+)+)"""")
    private val ID = Regex(""""id"\s*:\s*"(\d+(?:\.\d+)+)"""")

    fun matches(v: ZalithVersion, loaderId: String, mc: String): Boolean =
        v.loaderId == loaderId.lowercase() && v.mc != null && Mc.compare(v.mc, mc) == 0

    fun isOldBuildOf(modId: String, fileName: String): Boolean =
        Regex("^" + Regex.escape(modId) + """-\d[^/]*\.jar$""").matches(fileName) &&
            !fileName.endsWith("-sources.jar") && !fileName.endsWith("-dev.jar")

    fun installName(jar: File): String = jar.name.replace(Regex("^[0-9a-f]{7}-"), "")

    fun mainJar(jars: List<File>): File? =
        jars.firstOrNull { !it.name.endsWith("-sources.jar") && !it.name.endsWith("-dev.jar") } ?: jars.firstOrNull()
}
