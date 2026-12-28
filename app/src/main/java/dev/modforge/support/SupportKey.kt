package dev.modforge.support

import dev.modforge.tr
import java.util.Base64

object SupportKey {
    const val PREFIX = "MFK1"
    const val DOMAIN = "modforge-support-v1\n"

    sealed class Result {
        class Ok(val code: String, val expiresAtSec: Long) : Result()
        class Bad(val reason: Reason) : Result()
    }

    enum class Reason(val text: String) {
        Format(tr("Это не похоже на ключ. Скопируйте сообщение от бота целиком", "That doesn't look like a key. Copy the bot's whole message")),
        Signature(tr("Подпись не сходится: ключ повреждён или выдан не для этого приложения", "Signature mismatch: the key is damaged or wasn't issued for this app")),
        OtherDevice(tr("Ключ выдан на другой код. Введите свой код восстановления", "This key was issued for a different code. Enter your recovery code")),
        Expired(tr("Срок этого ключа уже истёк", "This key has already expired")),
        NotConfigured(tr("Публичный ключ в приложении не задан", "No public key is set in the app")),
    }

    private val TOKEN = Regex("MFK1\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")

    fun extract(pasted: String): String? = TOKEN.find(pasted.filterNot { it.isWhitespace() || it == '`' })?.value

    fun verify(pasted: String, publicKey: ByteArray?, expectedCode: String, nowSec: Long): Result {
        if (publicKey == null || publicKey.size != 32) return Result.Bad(Reason.NotConfigured)
        val token = extract(pasted) ?: return Result.Bad(Reason.Format)
        val parts = token.split('.')
        val payload: ByteArray
        val sig: ByteArray
        try {
            payload = Base64.getUrlDecoder().decode(parts[1])
            sig = Base64.getUrlDecoder().decode(parts[2])
        } catch (e: IllegalArgumentException) {
            return Result.Bad(Reason.Format)
        }
        if (!Ed25519.verify(publicKey, DOMAIN.toByteArray(Charsets.UTF_8) + payload, sig)) return Result.Bad(Reason.Signature)
        val f = String(payload, Charsets.UTF_8).split('|')
        if (f.size != 3 || f[0] != "v1") return Result.Bad(Reason.Format)
        val exp = f[2].toLongOrNull() ?: return Result.Bad(Reason.Format)
        if (f[1] != expectedCode) return Result.Bad(Reason.OtherDevice)
        if (exp <= nowSec) return Result.Bad(Reason.Expired)
        return Result.Ok(f[1], exp)
    }

    fun hex(s: String): ByteArray? {
        val h = s.trim()
        if (h.length != 64 || !h.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(32) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }
}
