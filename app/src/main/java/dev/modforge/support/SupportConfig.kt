package dev.modforge.support

object SupportConfig {
    val WALLET = ""

    val PUBLIC_KEY_HEX = ""

    val PRICES = listOf(
        PriceList(
            sinceSec = 1_798_000_000L,
            tariffs = listOf(Tariff(30, 7_000_000_000L), Tariff(7, 2_000_000_000L), Tariff(1, 300_000_000L)),
        ),
    )

    val tariffs: List<Tariff> get() = PRICES.last().tariffs

    val publicKey: ByteArray? get() = SupportKey.hex(PUBLIC_KEY_HEX)

    val configured: Boolean get() = WALLET.isNotBlank()
}
