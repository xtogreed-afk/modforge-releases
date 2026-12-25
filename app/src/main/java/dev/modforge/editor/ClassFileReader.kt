package dev.modforge.editor

import java.io.ByteArrayInputStream
import java.io.DataInputStream

class RawMember(val name: String, val desc: String, val access: Int)

class RawClass(
    val name: String,
    val access: Int,
    val superName: String?,
    val interfaces: List<String>,
    val fields: List<RawMember>,
    val methods: List<RawMember>,
)

object ClassFileReader {

    fun read(bytes: ByteArray): RawClass? = try {
        parse(DataInputStream(ByteArrayInputStream(bytes)))
    } catch (e: Exception) {
        null
    }

    private fun skipFully(d: DataInputStream, n: Int) {
        var left = n
        while (left > 0) {
            val s = d.skipBytes(left)
            if (s <= 0) { d.readByte(); left-- } else left -= s
        }
    }

    private fun parse(d: DataInputStream): RawClass? {
        if (d.readInt() != 0xCAFEBABE.toInt()) return null
        d.readUnsignedShort(); d.readUnsignedShort()
        val count = d.readUnsignedShort()
        val utf = arrayOfNulls<String>(count)
        val classRef = IntArray(count)
        var i = 1
        while (i < count) {
            when (val tag = d.readUnsignedByte()) {
                1 -> utf[i] = d.readUTF()
                3, 4 -> skipFully(d, 4)
                5, 6 -> { skipFully(d, 8); i++ }
                7 -> classRef[i] = d.readUnsignedShort()
                8, 16, 19, 20 -> skipFully(d, 2)
                9, 10, 11, 12, 17, 18 -> skipFully(d, 4)
                15 -> skipFully(d, 3)
                else -> throw IllegalStateException("tag $tag")
            }
            i++
        }
        fun cls(idx: Int): String? = if (idx == 0) null else utf[classRef[idx]]
        val access = d.readUnsignedShort()
        val name = cls(d.readUnsignedShort()) ?: return null
        val sup = cls(d.readUnsignedShort())
        val ifaces = List(d.readUnsignedShort()) { cls(d.readUnsignedShort()) ?: "" }.filter { it.isNotEmpty() }

        fun members(): List<RawMember> {
            val n = d.readUnsignedShort()
            val out = ArrayList<RawMember>(n)
            repeat(n) {
                val acc = d.readUnsignedShort()
                val nm = utf[d.readUnsignedShort()] ?: ""
                val ds = utf[d.readUnsignedShort()] ?: ""
                repeat(d.readUnsignedShort()) {
                    d.readUnsignedShort()
                    skipFully(d, d.readInt())
                }
                out += RawMember(nm, ds, acc)
            }
            return out
        }
        val fields = members()
        val methods = members()
        return RawClass(name, access, sup, ifaces, fields, methods)
    }
}

object Descriptors {
    class Parsed(val params: List<String>, val ret: String)

    fun parse(desc: String, mapCls: (String) -> String): Parsed {
        val params = ArrayList<String>()
        var i = 1
        while (i < desc.length && desc[i] != ')') {
            val (t, next) = one(desc, i, mapCls)
            params += t
            i = next
        }
        val ret = if (i < desc.length) one(desc, i + 1, mapCls).first else "void"
        return Parsed(params, ret)
    }

    fun field(desc: String, mapCls: (String) -> String): String = one(desc, 0, mapCls).first

    private fun one(d: String, start: Int, mapCls: (String) -> String): Pair<String, Int> {
        var i = start
        var dims = 0
        while (d[i] == '[') { dims++; i++ }
        val base: String
        when (d[i]) {
            'L' -> {
                val e = d.indexOf(';', i)
                base = mapCls(d.substring(i + 1, e)).replace('/', '.')
                i = e + 1
            }
            'B' -> { base = "byte"; i++ }
            'C' -> { base = "char"; i++ }
            'D' -> { base = "double"; i++ }
            'F' -> { base = "float"; i++ }
            'I' -> { base = "int"; i++ }
            'J' -> { base = "long"; i++ }
            'S' -> { base = "short"; i++ }
            'Z' -> { base = "boolean"; i++ }
            'V' -> { base = "void"; i++ }
            else -> throw IllegalArgumentException("bad descriptor $d")
        }
        return base + "[]".repeat(dims) to i
    }
}
