package dev.modforge.support

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object SupportRate {
    class Source(val url: String, val parse: (String) -> Double?)

    private val json = Json { ignoreUnknownKeys = true }

    private fun num(s: String?) = s?.toDoubleOrNull()

    val sources: List<Source> = listOf(
        Source("https://api.binance.com/api/v3/ticker/price?symbol=GRAMUSDT") { parseBinance(it) },
        Source("https://www.okx.com/api/v5/market/ticker?instId=GRAM-USDT") { parseOkx(it) },
        Source("https://api.coingecko.com/api/v3/simple/price?ids=the-open-network&vs_currencies=usd") { parseCoinGecko(it) },
        Source("https://www.okx.com/api/v5/market/ticker?instId=TON-USDT") { parseOkx(it) },
    )

    private fun sane(v: Double?): Double? = v?.takeIf { it.isFinite() && it in 0.01..10_000.0 }

    fun parseCoinGecko(body: String): Double? = runCatching {
        sane(json.parseToJsonElement(body).jsonObject.values.firstOrNull()?.jsonObject?.get("usd")?.jsonPrimitive?.doubleOrNull)
    }.getOrNull()

    fun parseBinance(body: String): Double? = runCatching {
        sane(num(json.parseToJsonElement(body).jsonObject["price"]?.jsonPrimitive?.content))
    }.getOrNull()

    fun parseOkx(body: String): Double? = runCatching {
        val data = json.parseToJsonElement(body).jsonObject["data"] as? JsonArray
        sane(num((data?.firstOrNull() as? JsonObject)?.get("last")?.jsonPrimitive?.content))
    }.getOrNull()

    fun fetch(get: (String) -> String): Double? {
        for (s in sources) {
            val r = runCatching { s.parse(get(s.url)) }.getOrNull()
            if (r != null) return r
        }
        return null
    }
}
