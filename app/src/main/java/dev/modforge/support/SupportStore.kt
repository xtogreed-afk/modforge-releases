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
            val current = prefs.getString("code", null)
            if (current != null && SupportPay.isPayCode(current)) return current
            val fresh = SupportPay.newCode()
            val e = prefs.edit().putString("code", fresh)
            if (current != null && SupportPay.isCode(current)) e.putStringSet("old_codes", oldCodes + current)
            e.apply()
            return fresh
        }

    private val oldCodes: Set<String> get() = prefs.getStringSet("old_codes", null)?.toSet().orEmpty()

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
        if (!SupportPay.isPayCode(v)) {
            prefs.edit().putStringSet("old_codes", oldCodes + v).apply()
        } else if (v != previous) {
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

    private fun keyUntilSec(): Long? {
        val k = key.ifBlank { return null }
        return (check(k) as? SupportKey.Result.Ok)?.expiresAtSec
    }

    fun activeUntilSec(): Long? {
        val chain = prefs.getLong("chain_until", 0L).takeIf { it > nowSec() }
        return listOfNotNull(keyUntilSec(), chain).maxOrNull()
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

    val awaitingPayment: Boolean get() = nowSec() - prefs.getLong("pay_started", 0L) < 3 * 86_400

    val paymentJustStarted: Boolean get() = nowSec() - prefs.getLong("pay_started", 0L) < 1800

    fun paymentStarted() { prefs.edit().putLong("pay_started", nowSec()).apply() }

    fun syncPayments(get: (String) -> String, pause: () -> Unit = { Thread.sleep(1200) }): Boolean {
        val tags = (listOf(code) + oldCodes).filter(SupportPay::isPayCode).map(SupportChain::tag).toSet()
        val payments = SupportChain.fetch(SupportConfig.WALLET, tags, get, pause)
        val until = SupportChain.until(payments, keyUntilSec() ?: 0L)
        val previous = prefs.getLong("chain_until", 0L)
        if (until <= previous || until <= nowSec()) return false
        prefs.edit().putLong("chain_until", until).remove("pay_started").apply()
        return true
    }

    companion object {
        fun isActive(context: Context): Boolean = SupportStore(context).isActive
    }
}
