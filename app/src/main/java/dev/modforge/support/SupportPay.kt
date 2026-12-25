package dev.modforge.support

import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.security.SecureRandom

object SupportPay {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    fun newCode(rnd: SecureRandom = SecureRandom()): String = "MF-" + String(CharArray(8) { ALPHABET[rnd.nextInt(32)] })

    fun codeFor(deviceId: String): String {
        val h = java.security.MessageDigest.getInstance("SHA-256").digest("modforge:$deviceId".toByteArray(Charsets.UTF_8))
        return "MF-" + String(CharArray(8) { ALPHABET[h[it].toInt() and 31] })
    }

    fun isCode(s: String) = Regex("MF-[A-HJ-NP-Z2-9]{8}").matches(s)

    fun amountNano(priceUsd: Double, marginPercent: Int, rateUsdPerGram: Double): Long {
        require(rateUsdPerGram > 0 && priceUsd > 0)
        val gram = BigDecimal.valueOf(priceUsd)
            .multiply(BigDecimal.valueOf(100L + marginPercent).divide(BigDecimal(100)))
            .divide(BigDecimal.valueOf(rateUsdPerGram), 2, RoundingMode.UP)
        return gram.movePointRight(9).longValueExact()
    }

    fun formatGram(nano: Long): String = BigDecimal.valueOf(nano, 9).stripTrailingZeros().toPlainString()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    fun tonLink(address: String, nano: Long, comment: String) = "ton://transfer/$address?amount=$nano&text=${enc(comment)}"

    fun webLink(address: String, nano: Long, comment: String) = "https://app.tonkeeper.com/transfer/$address?amount=$nano&text=${enc(comment)}"

    fun botLink(botUsername: String, code: String) = "https://t.me/${botUsername.removePrefix("@")}?start=$code"
}
