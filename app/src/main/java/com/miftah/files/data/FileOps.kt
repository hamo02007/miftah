package com.miftah.files.data

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

class OpCancelled : Exception()

/** محرك عمليات الملفات: نسخ، نقل، حذف، إعادة تسمية — بأقل استهلاك ممكن */
object FileOps {
    private val illegal = Regex("[\\\\/:*?\"<>|\\u0000]")
    private const val BUF = 512 * 1024

    fun nameError(n: String): String? {
        val t = n.trim()
        return when {
            t.isEmpty() -> "الاسم فاضي"
            t == "." || t == ".." -> "اسم غير صالح"
            illegal.containsMatchIn(t) -> "الاسم فيه رموز ممنوعة:  \\ / : * ? \" < > |"
            t.toByteArray(Charsets.UTF_8).size > 250 -> "الاسم طويل جدًا"
            else -> null
        }
    }

    /** لو فيه ملف بنفس الاسم: «اسم (1).ext» ، «اسم (2).ext» … */
    fun unique(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = baseOf(name)
        val ext = extOf(name).let { if (it.isEmpty()) "" else ".$it" }
        var i = 1
        while (true) {
            f = File(dir, "$base ($i)$ext")
            if (!f.exists()) return f
            i++
        }
    }

    /** نسخ بيانات بمخزن مؤقت كبير + تقدم + إلغاء. لو حصل إلغاء أو خطأ، الملف الناقص بيتمسح */
    fun copyData(input: InputStream, dst: File, total: Long, progress: (Float) -> Unit, cancelled: () -> Boolean) {
        val buf = ByteArray(BUF)
        var done = 0L
        var last = 0L
        try {
            FileOutputStream(dst).use { out ->
                while (true) {
                    if (cancelled()) throw OpCancelled()
                    val r = input.read(buf)
                    if (r < 0) break
                    out.write(buf, 0, r)
                    done += r
                    if (total > 0 && done - last >= 2L * 1024 * 1024) {
                        last = done
                        progress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
                try { out.fd.sync() } catch (_: Throwable) { }
            }
        } catch (t: Throwable) {
            dst.delete()
            throw t
        }
    }

    fun copyFile(src: File, dir: File, progress: (Float) -> Unit, cancelled: () -> Boolean): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("المجلد مش موجود")
        val dst = unique(dir, src.name)
        FileInputStream(src).use { copyData(it, dst, src.length(), progress, cancelled) }
        dst.setLastModified(src.lastModified())
        return dst
    }

    /** النقل على نفس الذاكرة لحظي (renameTo)، ولو لذاكرة تانية: نسخ ثم حذف الأصل */
    fun moveFile(src: File, dir: File, progress: (Float) -> Unit, cancelled: () -> Boolean): File {
        if (src.parentFile?.absolutePath == dir.absolutePath) return src
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("المجلد مش موجود")
        val dst = unique(dir, src.name)
        if (src.renameTo(dst)) return dst
        FileInputStream(src).use { copyData(it, dst, src.length(), progress, cancelled) }
        dst.setLastModified(src.lastModified())
        if (!src.delete()) throw IOException("اتنسخ بنجاح بس معرفتش أمسح الأصل")
        return dst
    }

    fun rename(src: File, newName: String): File {
        val name = newName.trim()
        nameError(name)?.let { throw IOException(it) }
        if (name == src.name) return src
        val parent = src.parentFile ?: throw IOException("مسار غير صالح")
        val dst = File(parent, name)
        val caseOnly = name.equals(src.name, ignoreCase = true)
        if (!caseOnly && dst.exists()) throw IOException("فيه ملف بنفس الاسم")
        if (caseOnly) {
            // بعض أنظمة الملفات مش بتفرق بين الحروف الكبيرة والصغيرة — نعدي على اسم مؤقت
            val tmp = unique(parent, ".miftah_tmp_" + System.nanoTime())
            if (!src.renameTo(tmp)) throw IOException("تعذّرت إعادة التسمية")
            if (!tmp.renameTo(dst)) {
                tmp.renameTo(src)
                throw IOException("تعذّرت إعادة التسمية")
            }
            return dst
        }
        if (!src.renameTo(dst)) throw IOException("تعذّرت إعادة التسمية — ممكن الملف محمي أو الإذن ناقص")
        return dst
    }

    fun delete(f: File): Boolean = f.delete() || !f.exists()
}
