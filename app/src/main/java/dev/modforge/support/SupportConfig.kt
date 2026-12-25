package dev.modforge.support

object SupportConfig {

    val WALLET = ""

    val BOT_USERNAME = "ModForgeBot"

    val PUBLIC_KEY_HEX = ""

    const val PRICE_USD = 5.0
    const val MARGIN_PERCENT = 3
    const val PERIOD_DAYS = 30

    const val DAY_PRICE_NANO = 100_000_000L

    val publicKey: ByteArray? get() = SupportKey.hex(PUBLIC_KEY_HEX)

    val configured: Boolean get() = WALLET.isNotBlank() && BOT_USERNAME.isNotBlank() && publicKey != null
}
