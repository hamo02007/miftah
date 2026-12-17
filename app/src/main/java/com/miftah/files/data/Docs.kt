package com.miftah.files.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.min

/** أي ملف نعرضه: من الذاكرة أو جاي من تطبيق تاني بالمشاركة */
@Immutable
class DocSource(val uri: Uri, val name: String, val size: Long, val mime: String?, val path: String?) {
    val ext: String get() = extOf(name)
    val key: String get() = path ?: uri.toString()

    companion object {
        fun of(item: FileItem): DocSource = DocSource(Uri.fromFile(File(item.path)), item.name, item.size, null, item.path)
        fun of(file: File): DocSource = DocSource(Uri.fromFile(file), file.name, file.length(), null, file.absolutePath)

        fun of(ctx: Context, uri: Uri, mime: String?): DocSource {
            if (uri.scheme == "file") {
                val f = File(uri.path ?: "")
                return DocSource(uri, f.name, f.length(), mime, f.absolutePath)
            }
            var name: String? = null
            var size = -1L
            try {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val si = c.getColumnIndex(OpenableColumns.SIZE)
                        if (ni >= 0) name = c.getString(ni)
                        if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                    }
                }
            } catch (_: Throwable) {
            }
            val type: String? = mime?.takeIf { it != "*/*" } ?: try { ctx.contentResolver.getType(uri) } catch (_: Throwable) { null }
            var n: String = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "ملف"
            if (extOf(n).isEmpty() && type != null) {
                MimeTypeMap.getSingleton().getExtensionFromMimeType(type)?.let { n = "$n.$it" }
            }
            return DocSource(uri, n, size, type, null)
        }
    }
}

fun extOf(name: String): String {
    val i = name.lastIndexOf('.')
    return if (i > 0 && i < name.length - 1 && name.length - i <= 12) name.substring(i + 1).lowercase() else ""
}

/** الاسم من غير الامتداد */
fun baseOf(name: String): String {
    val e = extOf(name)
    return if (e.isEmpty()) name else name.substring(0, name.length - e.length - 1)
}

fun Context.openStream(s: DocSource): InputStream =
    contentResolver.openInputStream(s.uri) ?: throw IOException("تعذّر فتح الملف")

fun Context.readHead(s: DocSource, limit: Int): ByteArray = openStream(s).use { readUpTo(it, limit) }

fun readUpTo(input: InputStream, limit: Int): ByteArray {
    val buf = ByteArrayOutputStream(min(limit, 1 shl 16))
    val tmp = ByteArray(64 * 1024)
    var total = 0
    while (total < limit) {
        val r = input.read(tmp, 0, min(tmp.size, limit - total))
        if (r <= 0) break
        buf.write(tmp, 0, r)
        total += r
    }
    return buf.toByteArray()
}

fun safeName(n: String): String = n.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }.take(120)

/** نسخة محلية من الملف (لو جاي من مشاركة) لأن بعض العارضات محتاجة مسار حقيقي */
fun Context.localFile(s: DocSource): File {
    s.path?.let { val f = File(it); if (f.canRead()) return f }
    val dir = File(cacheDir, "open").apply { mkdirs() }
    val out = File(dir, safeName(s.name))
    openStream(s).use { i -> out.outputStream().use { o -> i.copyTo(o, 256 * 1024) } }
    return out
}
