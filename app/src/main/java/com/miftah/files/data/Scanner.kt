package com.miftah.files.data

import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.attribute.BasicFileAttributes

object Scanner {

    fun roots(ctx: Context): List<File> {
        val out = LinkedHashSet<String>()
        out.add(Environment.getExternalStorageDirectory().absolutePath)
        try {
            ctx.getExternalFilesDirs(null).filterNotNull().forEach { f ->
                val p = f.absolutePath
                val i = p.indexOf("/Android/data/")
                if (i > 0) out.add(p.substring(0, i))
            }
        } catch (_: Throwable) {
        }
        return out.map { File(it) }.filter { it.canRead() }
    }

    /** عنصر واحد من ملف حقيقي (بيستخدم بعد النسخ/النقل/التسمية) */
    fun itemOf(f: File, created: Long = 0L): FileItem? = try {
        val a = Files.readAttributes(f.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (!a.isRegularFile) {
            null
        } else {
            val ext = extOf(f.name)
            val mod = a.lastModifiedTime().toMillis()
            FileItem(
                f.path, f.name, ext, a.size(), mod,
                if (created > 0) created else System.currentTimeMillis(),
                f.parentFile?.absolutePath ?: "", FileTypes.categoryOf(ext)
            )
        }
    } catch (_: Throwable) {
        null
    }

    /** تاريخ الإضافة الحقيقي من فهرس النظام (لو متاح) */
    private fun addedDates(ctx: Context): HashMap<String, Long> {
        val map = HashMap<String, Long>(8192)
        try {
            @Suppress("DEPRECATION")
            val proj = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.DATE_ADDED)
            ctx.contentResolver.query(MediaStore.Files.getContentUri("external"), proj, null, null, null)?.use { c ->
                val di = c.getColumnIndex(proj[0])
                val ai = c.getColumnIndex(proj[1])
                if (di >= 0 && ai >= 0) while (c.moveToNext()) {
                    val p = c.getString(di) ?: continue
                    val a = c.getLong(ai)
                    if (a > 0) map[p] = a * 1000
                }
            }
        } catch (_: Throwable) {
        }
        return map
    }

    /** فحص كامل للذاكرة — بيشتغل على خيط خلفي ومش بيلمس الواجهة */
    fun scan(ctx: Context, progress: MutableStateFlow<Int>, showHidden: Boolean = false): List<FileItem> {
        val roots = roots(ctx)
        val skip = HashSet<String>()
        roots.forEach { r -> skip.add(r.absolutePath + "/Android/data"); skip.add(r.absolutePath + "/Android/obb") }
        val added = addedDates(ctx)
        val out = ArrayList<FileItem>(32768)
        val seen = HashSet<String>()
        val stack = ArrayDeque<File>()
        roots.forEach { stack.addLast(it) }
        while (stack.isNotEmpty()) {
            val dir = stack.removeLast()
            val dirPath = dir.absolutePath
            if (dirPath in skip || !seen.add(dirPath)) continue
            val names: Array<String> = try { dir.list() } catch (_: Throwable) { null } ?: continue
            for (n in names) {
                if (!showHidden && n.startsWith('.')) continue
                val f = File(dir, n)
                val a: BasicFileAttributes = try {
                    Files.readAttributes(f.toPath(), BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
                } catch (_: Throwable) { null } ?: continue
                if (a.isDirectory) { stack.addLast(f); continue }
                if (!a.isRegularFile) continue
                val path = f.path
                val mod = a.lastModifiedTime().toMillis()
                val ct = try { a.creationTime().toMillis() } catch (_: Throwable) { 0L }
                val created = added[path] ?: if (ct > 0) ct else mod
                val ext = extOf(n)
                out.add(FileItem(path, n, ext, a.size(), mod, created, dirPath, FileTypes.categoryOf(ext)))
                if ((out.size and 511) == 0) progress.value = out.size
            }
        }
        progress.value = out.size
        return out
    }
}

/** فهرس محفوظ عشان التطبيق يفتح فورًا من غير ما يستنى الفحص */
object IndexCache {
    private const val VER = 3

    fun save(ctx: Context, list: List<FileItem>) {
        try {
            val f = File(ctx.filesDir, "index.bin")
            val tmp = File(ctx.filesDir, "index.tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmp), 1 shl 16)).use { o ->
                val parents = HashMap<String, Int>()
                val plist = ArrayList<String>()
                for (it in list) parents.getOrPut(it.parent) { plist.add(it.parent); plist.size - 1 }
                o.writeInt(VER)
                o.writeInt(plist.size)
                plist.forEach { o.writeUTF(it) }
                o.writeInt(list.size)
                for (it in list) {
                    o.writeInt(parents[it.parent]!!)
                    o.writeUTF(it.name)
                    o.writeLong(it.size)
                    o.writeLong(it.modified)
                    o.writeLong(it.created)
                }
            }
            tmp.renameTo(f)
        } catch (_: Throwable) {
        }
    }

    fun load(ctx: Context): List<FileItem>? {
        val f = File(ctx.filesDir, "index.bin")
        if (!f.exists()) return null
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(f), 1 shl 16)).use { i ->
                if (i.readInt() != VER) return null
                val pc = i.readInt()
                val parents = Array(pc) { i.readUTF() }
                val n = i.readInt()
                val out = ArrayList<FileItem>(n)
                repeat(n) {
                    val p = parents[i.readInt()]
                    val name = i.readUTF()
                    val size = i.readLong()
                    val mod = i.readLong()
                    val cr = i.readLong()
                    val ext = extOf(name)
                    out.add(FileItem("$p/$name", name, ext, size, mod, cr, p, FileTypes.categoryOf(ext)))
                }
                out
            }
        } catch (_: Throwable) {
            null
        }
    }
}
