package dev.modforge.support

import java.math.BigDecimal
import java.net.URLEncoder
import java.security.SecureRandom

object SupportPay {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun newCode(rnd: SecureRandom = SecureRandom()): String = "MF-" + String(CharArray(16) { ALPHABET[rnd.nextInt(32)] })

    fun codeFor(deviceId: String): String {
        val h = java.security.MessageDigest.getInstance("SHA-256").digest("modforge:$deviceId".toByteArray(Charsets.UTF_8))
        return "MF-" + String(CharArray(8) { ALPHABET[h[it].toInt() and 31] })
    }

    fun isCode(s: String) = Regex("MF-(?:[A-HJ-NP-Z2-9]{8}){1,2}").matches(s)

    fun isPayCode(s: String) = isCode(s) && s.length == 19

    fun formatGram(nano: Long): String = BigDecimal.valueOf(nano, 9).stripTrailingZeros().toPlainString()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun tonLink(address: String, nano: Long, comment: String) = "ton://transfer/$address?amount=$nano&text=${enc(comment)}"

    fun webLink(address: String, nano: Long, comment: String) = "https://app.tonkeeper.com/transfer/$address?amount=$nano&text=${enc(comment)}"
}
