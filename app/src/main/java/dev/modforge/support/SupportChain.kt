package dev.modforge.support

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.security.MessageDigest

class Tariff(val days: Int, val nano: Long)

class PriceList(val sinceSec: Long, val tariffs: List<Tariff>)

class Payment(val timeSec: Long, val nano: Long)

object SupportChain {
    private const val API = "https://toncenter.com/api/v2/getTransactions"
    private const val PAGE = 100
    private const val MAX_PAGES = 30
    private const val DAY_SEC = 86_400L

    class Page(val payments: Map<String, Payment>, val size: Int, val oldestSec: Long, val lastLt: String, val lastHash: String)

    fun tag(code: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest("modforge-pay:$code".toByteArray(Charsets.UTF_8))
        return "MF-PAY-" + h.take(8).joinToString("") { "%02X".format(it) }
    }

    fun parse(body: String, tags: Set<String>): Page {
        val root = Json.parseToJsonElement(body).jsonObject
        check(root["ok"]?.jsonPrimitive?.booleanOrNull == true) { "toncenter error" }
        val list = root.getValue("result").jsonArray.map { it.jsonObject }
        val payments = LinkedHashMap<String, Payment>()
        var oldest = Long.MAX_VALUE
        var lt = ""
        var hash = ""
        for (tx in list) {
            val time = tx.getValue("utime").jsonPrimitive.content.toLong()
            val id = tx.getValue("transaction_id").jsonObject
            lt = id.getValue("lt").jsonPrimitive.content
            hash = id.getValue("hash").jsonPrimitive.content
            oldest = minOf(oldest, time)
            val msg = tx["in_msg"] as? JsonObject ?: continue
            val source = msg["source"]?.jsonPrimitive?.content.orEmpty()
            val comment = msg["message"]?.jsonPrimitive?.content.orEmpty().trim().uppercase()
            val value = msg["value"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            if (source.isNotEmpty() && value > 0 && comment in tags) payments[hash] = Payment(time, value)
        }
        return Page(payments, list.size, oldest, lt, hash)
    }

    fun days(payment: Payment, prices: List<PriceList> = SupportConfig.PRICES): Int {
        val tariffs = prices.lastOrNull { payment.timeSec >= it.sinceSec }?.tariffs ?: return 0
        val best = tariffs.sortedByDescending { it.nano }
        val tariff = best.firstOrNull { payment.nano >= it.nano } ?: return 0
        return if (tariff === best.first()) (tariff.days * (payment.nano / tariff.nano)).toInt() else tariff.days
    }

    fun until(payments: Collection<Payment>, baseSec: Long, prices: List<PriceList> = SupportConfig.PRICES): Long {
        var end = baseSec
        var paid = false
        for (p in payments.sortedBy { it.timeSec }) {
            val days = days(p, prices)
            if (days <= 0) continue
            end = maxOf(end, p.timeSec) + days * DAY_SEC
            paid = true
        }
        return if (paid) end else 0L
    }

    fun fetch(wallet: String, tags: Set<String>, get: (String) -> String, pause: () -> Unit = { Thread.sleep(1200) }): List<Payment> {
        val since = SupportConfig.PRICES.first().sinceSec
        val found = LinkedHashMap<String, Payment>()
        var url = "$API?address=$wallet&limit=$PAGE&archival=true"
        var previous = ""
        for (i in 0 until MAX_PAGES) {
            if (i > 0) pause()
            val page = parse(get(url), tags)
            found.putAll(page.payments)
            if (page.size < PAGE || page.oldestSec < since || page.lastHash == previous) break
            previous = page.lastHash
            url = "$API?address=$wallet&limit=$PAGE&archival=true&lt=${page.lastLt}&hash=${URLEncoder.encode(page.lastHash, "UTF-8")}"
        }
        return found.values.toList()
    }
}
