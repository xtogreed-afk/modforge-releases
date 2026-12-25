package dev.modforge.support

import android.content.Context

class SupportStore(
    context: Context,
    private val publicKey: () -> ByteArray? = { SupportConfig.publicKey },
    private val clockMs: () -> Long = System::currentTimeMillis,
) {
    private val prefs = context.applicationContext.getSharedPreferences("support", Context.MODE_PRIVATE)

    val code: String
        get() {
            migrate()
            return prefs.getString("code", null)?.takeIf(SupportPay::isCode) ?: SupportPay.newCode().also { saveCode(it) }
        }

    private val oldCodes: Set<String> get() = prefs.getStringSet("old_codes", null)?.toSet().orEmpty()

    private fun saveCode(code: String) { prefs.edit().putString("code", code).apply() }

    private fun migrate() {
        if (prefs.getBoolean("migrated", false)) return
        val device = prefs.getString("code", null)?.takeIf(SupportPay::isCode)
        val account = prefs.getString("gh_id", null)?.let { SupportPay.codeFor("github:$it") }
        val deviceKeyWorks = device != null && key.isNotBlank() &&
            SupportKey.verify(key, publicKey(), device, nowSec()) is SupportKey.Result.Ok
        val current = if (deviceKeyWorks) device else account ?: device
        val e = prefs.edit().putBoolean("migrated", true)
            .putStringSet("old_codes", listOfNotNull(device, account).toSet())
            .remove("gh_id").remove("gh_login")
        if (current != null) e.putString("code", current)
        e.apply()
    }

    fun restore(entered: String): Boolean {
        var v = entered.filterNot { it.isWhitespace() }.uppercase()
        if (!v.startsWith("MF-")) v = "MF-$v"
        if (!SupportPay.isCode(v)) return false
        val previous = code
        if (v != previous) {
            prefs.edit().putStringSet("old_codes", oldCodes + previous).putString("code", v).apply()
        }
        return true
    }

    private fun check(text: String): SupportKey.Result {
        val results = (listOf(code) + oldCodes).map { SupportKey.verify(text, publicKey(), it, nowSec()) }
        return results.firstOrNull { it is SupportKey.Result.Ok }
            ?: results.firstOrNull { (it as SupportKey.Result.Bad).reason != SupportKey.Reason.OtherDevice }
            ?: results.first()
    }

    private var key: String
        get() = prefs.getString("key", "").orEmpty()
        set(v) { prefs.edit().putString("key", v).apply() }

    fun nowSec(): Long {
        val real = clockMs() / 1000
        val seen = prefs.getLong("seen", 0L)
        if (real > seen + 3600) prefs.edit().putLong("seen", real).apply()
        return maxOf(real, seen)
    }

    fun activeUntilSec(): Long? {
        val k = key.ifBlank { return null }
        return (check(k) as? SupportKey.Result.Ok)?.expiresAtSec
    }

    val isActive: Boolean get() = activeUntilSec() != null

    fun activate(pasted: String): SupportKey.Result {
        val r = check(pasted)
        if (r is SupportKey.Result.Ok) {
            val old = activeUntilSec() ?: 0L
            if (r.expiresAtSec >= old) key = SupportKey.extract(pasted).orEmpty()
        }
        return r
    }

    fun cachedRate(maxAgeSec: Long = 24 * 3600): Double? {
        val at = prefs.getLong("rate_at", 0L)
        val v = prefs.getFloat("rate", 0f).toDouble()
        return if (v > 0 && clockMs() / 1000 - at <= maxAgeSec) v else null
    }

    fun saveRate(v: Double) { prefs.edit().putFloat("rate", v.toFloat()).putLong("rate_at", clockMs() / 1000).apply() }

    companion object {

        fun isActive(context: Context): Boolean = SupportStore(context).isActive
    }
}
