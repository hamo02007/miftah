package com.miftah.files.data

import java.nio.charset.Charset
import kotlin.math.min

/** اكتشاف الترميز — أهم حاجة عشان العربي يظهر صح ومش "طلاسم" */
object TextCodec {

    val choices: List<Pair<String, String>> by lazy {
        listOf(
            "UTF-8" to "UTF-8",
            "windows-1256" to "عربي ويندوز 1256",
            "ISO-8859-6" to "عربي ISO",
            "IBM864" to "عربي DOS 864",
            "UTF-16LE" to "UTF-16 LE",
            "UTF-16BE" to "UTF-16 BE",
            "windows-1252" to "لاتيني 1252"
        ).filter { runCatching { Charset.isSupported(it.first) }.getOrDefault(false) }
    }

    fun detect(b: ByteArray): String {
        val n = b.size
        if (n >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) return "UTF-8"
        if (n >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) return "UTF-16LE"
        if (n >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()) return "UTF-16BE"
        val sample = min(n, 8192)
        var zEven = 0
        var zOdd = 0
        for (i in 0 until sample) if (b[i].toInt() == 0) { if (i % 2 == 0) zEven++ else zOdd++ }
        if (sample >= 4) {
            if (zOdd > sample / 5 && zEven < sample / 50) return "UTF-16LE"
            if (zEven > sample / 5 && zOdd < sample / 50) return "UTF-16BE"
        }
        if (isUtf8(b, min(n, 512 * 1024))) return "UTF-8"
        return if (Charset.isSupported("windows-1256")) "windows-1256" else "ISO-8859-1"
    }

    private fun isUtf8(b: ByteArray, len: Int): Boolean {
        var i = 0
        while (i < len) {
            val c = b[i].toInt() and 0xFF
            if (c < 0x80) { i++; continue }
            val need = when (c) {
                in 0xC2..0xDF -> 1
                in 0xE0..0xEF -> 2
                in 0xF0..0xF4 -> 3
                else -> return false
            }
            if (i + need >= len) return true
            for (k in 1..need) if ((b[i + k].toInt() and 0xC0) != 0x80) return false
            i += need + 1
        }
        return true
    }

    fun decode(b: ByteArray, cs: String): String {
        var off = 0
        if (cs == "UTF-8" && b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte()) off = 3
        if (cs.startsWith("UTF-16") && b.size >= 2 &&
            ((b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte()) || (b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte()))) off = 2
        val charset = runCatching { Charset.forName(cs) }.getOrDefault(Charsets.UTF_8)
        return String(b, off, b.size - off, charset)
    }

    fun decodeAuto(b: ByteArray): String = decode(b, detect(b))
}
