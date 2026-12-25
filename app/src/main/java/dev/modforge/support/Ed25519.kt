package dev.modforge.support

import java.math.BigInteger
import java.security.MessageDigest

object Ed25519 {
    private val P = BigInteger.ONE.shiftLeft(255) - BigInteger.valueOf(19)
    private val L = BigInteger.ONE.shiftLeft(252) + BigInteger("27742317777372353535851937790883648493")
    private val D = BigInteger.valueOf(-121665).mod(P) * BigInteger.valueOf(121666).modInverse(P) % P
    private val SQRT_M1 = BigInteger.valueOf(2).modPow((P - BigInteger.ONE).shiftRight(2), P)

    private class Pt(val x: BigInteger, val y: BigInteger)

    private val IDENTITY = Pt(BigInteger.ZERO, BigInteger.ONE)

    private val BASE: Pt = run {
        val y = BigInteger.valueOf(4) * BigInteger.valueOf(5).modInverse(P) % P
        Pt(recoverX(y, 0)!!, y)
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger? {
        if (y >= P) return null
        val y2 = y * y % P
        val x2 = (y2 - BigInteger.ONE).mod(P) * (D * y2 + BigInteger.ONE).modInverse(P) % P
        if (x2.signum() == 0) return if (sign == 1) null else BigInteger.ZERO
        var x = x2.modPow((P + BigInteger.valueOf(3)).shiftRight(3), P)
        if ((x * x - x2).mod(P).signum() != 0) x = x * SQRT_M1 % P
        if ((x * x - x2).mod(P).signum() != 0) return null
        if (x.testBit(0) != (sign == 1)) x = P - x
        return x
    }

    private fun add(a: Pt, b: Pt): Pt {
        val t = D * a.x % P * b.x % P * a.y % P * b.y % P
        val x = (a.x * b.y + b.x * a.y) % P * (BigInteger.ONE + t).modInverse(P) % P
        val y = (a.y * b.y + a.x * b.x) % P * (BigInteger.ONE - t).mod(P).modInverse(P) % P
        return Pt(x, y)
    }

    private fun mul(k: BigInteger, p: Pt): Pt {
        var r = IDENTITY
        var q = p
        for (i in 0 until k.bitLength()) {
            if (k.testBit(i)) r = add(r, q)
            q = add(q, q)
        }
        return r
    }

    private fun decode(b: ByteArray, off: Int): Pt? {
        val le = ByteArray(32) { b[off + 31 - it] }
        val v = BigInteger(1, le)
        val sign = if (v.testBit(255)) 1 else 0
        val y = v.clearBit(255)
        val x = recoverX(y, sign) ?: return null
        return Pt(x, y)
    }

    private fun leInt(b: ByteArray, off: Int, len: Int): BigInteger =
        BigInteger(1, ByteArray(len) { b[off + len - 1 - it] })

    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean = try {
        if (publicKey.size != 32 || signature.size != 64) false else {
            val a = decode(publicKey, 0)
            val r = decode(signature, 0)
            val s = leInt(signature, 32, 32)
            if (a == null || r == null || s >= L) false else {
                val md = MessageDigest.getInstance("SHA-512")
                md.update(signature, 0, 32)
                md.update(publicKey)
                md.update(message)
                val k = leInt(md.digest(), 0, 64).mod(L)
                val left = mul(s, BASE)
                val right = add(r, mul(k, a))
                left.x == right.x && left.y == right.y
            }
        }
    } catch (e: Exception) {
        false
    }
}
