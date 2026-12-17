package com.miftah.files.data

import android.content.Context
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

class ArcEntry(val name: String, val size: Long, val dir: Boolean)
class ArcList(val entries: List<ArcEntry>, val charset: String, val truncated: Boolean)

object Archives {
    private const val MAX = 20000

    /** ترتيب تجربة ترميز الأسماء — عشان الأسماء العربية جوه ZIP القديمة تظهر صح */
    private val zipCharsets: List<String> by lazy {
        listOf("UTF-8", "x-IBM720", "IBM720", "IBM864", "windows-1256", "IBM437", "ISO-8859-1")
            .filter { runCatching { Charset.isSupported(it) }.getOrDefault(false) }
    }

    fun listZip(ctx: Context, s: DocSource): ArcList {
        var last: Throwable? = null
        for (cs in zipCharsets) {
            try {
                val out = ArrayList<ArcEntry>()
                var trunc = false
                ZipInputStream(ctx.openStream(s).buffered(), Charset.forName(cs)).use { z ->
                    while (true) {
                        val e = z.nextEntry ?: break
                        out.add(ArcEntry(e.name, e.size, e.isDirectory))
                        if (out.size >= MAX) { trunc = true; break }
                    }
                }
                return ArcList(out, cs, trunc)
            } catch (e: IllegalArgumentException) {
                last = e
            }
        }
        throw last ?: IllegalStateException("أرشيف غير صالح")
    }

    fun extractZip(ctx: Context, s: DocSource, name: String, charset: String): File {
        val out = outFile(ctx, name)
        ZipInputStream(ctx.openStream(s).buffered(), Charset.forName(charset)).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (e.name == name) {
                    out.outputStream().use { z.copyTo(it, 128 * 1024) }
                    return out
                }
            }
        }
        throw IllegalStateException("العنصر غير موجود")
    }

    private fun outFile(ctx: Context, name: String): File {
        val dir = File(ctx.cacheDir, "extract").apply { mkdirs() }
        return File(dir, safeName(name.substringAfterLast('/')))
    }

    private fun tarStream(ctx: Context, s: DocSource, gz: Boolean): InputStream {
        val raw = ctx.openStream(s).buffered(1 shl 16)
        return if (gz) GZIPInputStream(raw, 1 shl 16) else raw
    }

    private fun headerStr(h: ByteArray, o: Int, l: Int): String {
        var e = o
        while (e < o + l && h[e].toInt() != 0) e++
        return String(h, o, e - o, Charsets.UTF_8)
    }

    private fun walkTar(input: InputStream, onEntry: (String, Long, Boolean, InputStream) -> Boolean) {
        val din = DataInputStream(input)
        val h = ByteArray(512)
        var longName: String? = null
        while (true) {
            try { din.readFully(h) } catch (_: EOFException) { break }
            if (h.all { it.toInt() == 0 }) break
            val size = headerStr(h, 124, 12).trim().ifEmpty { "0" }.toLongOrNull(8) ?: 0L
            val type = h[156].toInt().toChar()
            var name = headerStr(h, 0, 100)
            if (headerStr(h, 257, 5) == "ustar") {
                val pre = headerStr(h, 345, 155)
                if (pre.isNotEmpty()) name = "$pre/$name"
            }
            val padded = (size + 511) / 512 * 512
            if (type == 'L') {
                val b = ByteArray(size.toInt())
                din.readFully(b)
                longName = String(b, Charsets.UTF_8).trimEnd('\u0000')
                skipFully(din, padded - size)
                continue
            }
            val ln = longName
            if (ln != null) { name = ln; longName = null }
            val limited = Limited(din, size)
            val stop = onEntry(name, size, type == '5' || name.endsWith("/"), limited)
            if (stop) return
            skipFully(din, limited.remaining + (padded - size))
        }
    }

    private fun skipFully(i: InputStream, n: Long) {
        var left = n
        while (left > 0) {
            val k = i.skip(left)
            if (k <= 0) {
                if (i.read() < 0) return
                left--
            } else {
                left -= k
            }
        }
    }

    private class Limited(val src: InputStream, var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0) return -1
            val r = src.read()
            if (r >= 0) remaining--
            return r
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val r = src.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (r > 0) remaining -= r
            return r
        }
    }

    fun listTar(ctx: Context, s: DocSource, gz: Boolean): ArcList {
        val out = ArrayList<ArcEntry>()
        var trunc = false
        tarStream(ctx, s, gz).use { input ->
            walkTar(input) { name, size, dir, _ ->
                out.add(ArcEntry(name, size, dir))
                if (out.size >= MAX) { trunc = true; true } else false
            }
        }
        return ArcList(out, "UTF-8", trunc)
    }

    fun extractTar(ctx: Context, s: DocSource, gz: Boolean, entry: String): File {
        val out = outFile(ctx, entry)
        var found = false
        tarStream(ctx, s, gz).use { input ->
            walkTar(input) { name, _, _, data ->
                if (name == entry) {
                    out.outputStream().use { data.copyTo(it, 128 * 1024) }
                    found = true
                    true
                } else {
                    false
                }
            }
        }
        if (!found) throw IllegalStateException("العنصر غير موجود")
        return out
    }

    fun gunzip(ctx: Context, s: DocSource): File {
        val base = s.name.removeSuffix(".gz").removeSuffix(".GZ").ifBlank { "file" }
        val out = outFile(ctx, base)
        GZIPInputStream(ctx.openStream(s).buffered(1 shl 16)).use { g -> out.outputStream().use { g.copyTo(it, 128 * 1024) } }
        return out
    }
}
