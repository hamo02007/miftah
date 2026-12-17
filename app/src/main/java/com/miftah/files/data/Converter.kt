package com.miftah.files.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.text.HtmlCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * تحويل حقيقي للمحتوى (مش مجرد تغيير امتداد).
 * كل التحويلات بتشتغل على الجهاز نفسه من غير إنترنت.
 */
object Converter {

    enum class Target(val label: String, val ext: String) {
        JPG("صورة JPG", "jpg"),
        PNG("صورة PNG", "png"),
        WEBP("صورة WEBP", "webp"),
        PDF("مستند PDF", "pdf"),
        TXT("نص TXT (UTF-8)", "txt"),
        CSV("جدول CSV", "csv"),
        PAGES_PNG("صفحات PNG", "png"),
        PAGES_JPG("صفحات JPG", "jpg")
    }

    fun targetsFor(k: ViewerKind): List<Target> = when (k) {
        ViewerKind.IMAGE -> listOf(Target.JPG, Target.PNG, Target.WEBP, Target.PDF)
        ViewerKind.PDF -> listOf(Target.PAGES_PNG, Target.PAGES_JPG)
        ViewerKind.XLSX -> listOf(Target.CSV, Target.TXT, Target.PDF)
        ViewerKind.CSV -> listOf(Target.TXT, Target.PDF)
        ViewerKind.TEXT, ViewerKind.JSON, ViewerKind.HTML, ViewerKind.DOCX, ViewerKind.PPTX,
        ViewerKind.ODF, ViewerKind.EPUB, ViewerKind.RTF, ViewerKind.LEGACY_OFFICE -> listOf(Target.TXT, Target.PDF)
        else -> emptyList()
    }

    /** الناتج بيتحط جنب الملف الأصلي، ولو مش متاح: Download/Miftah */
    fun outDir(s: DocSource): File {
        val parent = s.path?.let { File(it).parentFile }
        if (parent != null && parent.canWrite()) return parent
        @Suppress("DEPRECATION")
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Miftah")
        d.mkdirs()
        return d
    }

    fun convert(
        ctx: Context, s: DocSource, kind: ViewerKind, t: Target,
        progress: (Float) -> Unit, cancelled: () -> Boolean
    ): List<File> {
        val dir = outDir(s)
        val base = baseOf(s.name).ifBlank { "file" }
        return when (t) {
            Target.JPG, Target.PNG, Target.WEBP -> {
                val bmp = decodeBitmap(ctx, s, 6000)
                val out = FileOps.unique(dir, "$base.${t.ext}")
                writeBitmap(bmp, t, out)
                bmp.recycle()
                listOf(out)
            }
            Target.PDF -> {
                val out = FileOps.unique(dir, "$base.pdf")
                if (kind == ViewerKind.IMAGE) {
                    imageToPdf(ctx, s, out)
                } else {
                    textToPdf(ctx, textOf(ctx, s, kind), out, progress, cancelled)
                }
                listOf(out)
            }
            Target.TXT -> {
                val out = FileOps.unique(dir, "$base.txt")
                writeText(out, textOf(ctx, s, kind), bom = false)
                listOf(out)
            }
            Target.CSV -> xlsxToCsv(ctx, s, dir, base)
            Target.PAGES_PNG, Target.PAGES_JPG -> pdfToImages(ctx, s, dir, base, t, progress, cancelled)
        }
    }

    /* -------------------- استخراج النص -------------------- */

    fun textOf(ctx: Context, s: DocSource, k: ViewerKind): String = when (k) {
        ViewerKind.TEXT, ViewerKind.JSON, ViewerKind.CSV -> TextCodec.decodeAuto(ctx.readHead(s, 40 * 1024 * 1024))
        ViewerKind.HTML -> {
            val raw = TextCodec.decodeAuto(ctx.readHead(s, 20 * 1024 * 1024))
                .replace(Regex("(?is)<head.*?</head>|<style.*?</style>|<script.*?</script>"), "")
            HtmlCompat.fromHtml(raw, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
        }
        ViewerKind.XLSX -> ctx.openStream(s).use { Office.xlsx(it) }.joinToString("\n\n") { sh ->
            "■ " + sh.name + "\n" + sh.rows.joinToString("\n") { it.joinToString("\t") }
        }
        else -> Office.load(ctx, s, k).joinToString("\n") { it.text }
    }

    private fun writeText(f: File, text: String, bom: Boolean) {
        FileOutputStream(f).use { o ->
            if (bom) o.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            o.write(text.toByteArray(Charsets.UTF_8))
        }
    }

    private fun csvCell(v: String): String =
        if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    /** CSV ببصمة UTF-8 عشان Excel يقرأ العربي صح */
    private fun xlsxToCsv(ctx: Context, s: DocSource, dir: File, base: String): List<File> {
        val sheets = ctx.openStream(s).use { Office.xlsx(it) }
        if (sheets.isEmpty()) throw IOException("مفيش أوراق في الملف")
        return sheets.map { sh ->
            val name = if (sheets.size == 1) "$base.csv" else "$base - ${safeName(sh.name)}.csv"
            val out = FileOps.unique(dir, name)
            writeText(out, sh.rows.joinToString("\r\n") { r -> r.joinToString(",") { csvCell(it) } }, bom = true)
            out
        }
    }

    /* -------------------- الصور -------------------- */

    private fun decodeBitmap(ctx: Context, s: DocSource, max: Int): Bitmap {
        if (Build.VERSION.SDK_INT >= 28) {
            val src = ImageDecoder.createSource(ctx.contentResolver, s.uri)
            return ImageDecoder.decodeBitmap(src) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                var k = 1
                while (info.size.width / k > max || info.size.height / k > max) k *= 2
                if (k > 1) d.setTargetSampleSize(k)
            }
        }
        val o = BitmapFactory.Options()
        o.inJustDecodeBounds = true
        ctx.openStream(s).use { BitmapFactory.decodeStream(it, null, o) }
        var k = 1
        while (o.outWidth / k > max || o.outHeight / k > max) k *= 2
        val o2 = BitmapFactory.Options()
        o2.inSampleSize = k
        return ctx.openStream(s).use { BitmapFactory.decodeStream(it, null, o2) } ?: throw IOException("صيغة الصورة غير مدعومة")
    }

    private fun writeBitmap(bmp: Bitmap, t: Target, out: File) {
        val ok: Boolean
        if (t == Target.JPG || t == Target.PAGES_JPG) {
            // JPG مفيهوش شفافية — نحط خلفية بيضا بدل ما الشفاف يبقى أسود
            val flat = if (bmp.hasAlpha()) {
                val b = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(b)
                c.drawColor(Color.WHITE)
                c.drawBitmap(bmp, 0f, 0f, null)
                b
            } else {
                bmp
            }
            ok = FileOutputStream(out).use { flat.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            if (flat !== bmp) flat.recycle()
        } else if (t == Target.WEBP) {
            val fmt = if (Build.VERSION.SDK_INT >= 30) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            ok = FileOutputStream(out).use { bmp.compress(fmt, 90, it) }
        } else {
            ok = FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        if (!ok) {
            out.delete()
            throw IOException("تعذّر حفظ الصورة")
        }
    }

    private fun imageToPdf(ctx: Context, s: DocSource, out: File) {
        val bmp = decodeBitmap(ctx, s, 3000)
        val scale = 0.5f
        val w = (bmp.width * scale).toInt().coerceAtLeast(1)
        val h = (bmp.height * scale).toInt().coerceAtLeast(1)
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
            page.canvas.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
            bmp.recycle()
        }
    }

    /* -------------------- PDF -------------------- */

    private fun pdfToImages(
        ctx: Context, s: DocSource, dir: File, base: String, t: Target,
        progress: (Float) -> Unit, cancelled: () -> Boolean
    ): List<File> {
        val pfd = ctx.contentResolver.openFileDescriptor(s.uri, "r") ?: throw IOException("تعذّر فتح الملف")
        val outDir = FileOps.unique(dir, "$base - صفحات")
        if (!outDir.mkdirs()) throw IOException("تعذّر إنشاء مجلد الصفحات")
        val files = ArrayList<File>()
        pfd.use { fd ->
            PdfRenderer(fd).use { r ->
                val n = r.pageCount
                for (i in 0 until n) {
                    if (cancelled()) throw OpCancelled()
                    val page = r.openPage(i)
                    val bmp: Bitmap
                    try {
                        val w = 1400
                        val h = (w.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    } finally {
                        page.close()
                    }
                    val f = File(outDir, String.format(java.util.Locale.US, "صفحة %03d.%s", i + 1, t.ext))
                    writeBitmap(bmp, t, f)
                    bmp.recycle()
                    files.add(f)
                    progress((i + 1).toFloat() / n)
                }
            }
        }
        return files
    }

    /** نص ← PDF مع دعم كامل للعربي (تشكيل الحروف واتجاه كل فقرة) عن طريق StaticLayout */
    private fun textToPdf(ctx: Context, text: String, out: File, progress: (Float) -> Unit, cancelled: () -> Boolean) {
        val body = if (text.length > 3_000_000) text.substring(0, 3_000_000) else text
        val tf: Typeface? = try { Typeface.createFromAsset(ctx.assets, "fonts/Tajawal-Regular.ttf") } catch (_: Throwable) { null }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        paint.textSize = 12f
        paint.color = Color.BLACK
        if (tf != null) paint.typeface = tf
        val pw = 595
        val ph = 842
        val m = 42f
        val width = (pw - 2 * m).toInt()
        val usable = ph - 2 * m
        val doc = PdfDocument()
        try {
            var pageNo = 0
            var page: PdfDocument.Page? = null
            var y = 0f
            fun newPage() {
                page?.let { doc.finishPage(it) }
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, pageNo).create())
                y = 0f
            }
            newPage()
            val chunks = chunks(body, 3000)
            chunks.forEachIndexed { ci, chunk ->
                if (cancelled()) throw OpCancelled()
                val layout = StaticLayout.Builder.obtain(chunk, 0, chunk.length, paint, width)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setLineSpacing(0f, 1.3f)
                    .setIncludePad(false)
                    .build()
                for (i in 0 until layout.lineCount) {
                    val top = layout.getLineTop(i)
                    val bottom = layout.getLineBottom(i)
                    val h = (bottom - top).toFloat()
                    if (y + h > usable) newPage()
                    val c = page!!.canvas
                    c.save()
                    c.translate(m, m + y - top)
                    c.clipRect(0f, top.toFloat(), width.toFloat(), bottom.toFloat())
                    layout.draw(c)
                    c.restore()
                    y += h
                }
                progress((ci + 1).toFloat() / chunks.size)
            }
            page?.let { doc.finishPage(it) }
            FileOutputStream(out).use { doc.writeTo(it) }
        } catch (t: Throwable) {
            out.delete()
            throw t
        } finally {
            doc.close()
        }
    }

    private fun chunks(t: String, size: Int): List<String> {
        if (t.isEmpty()) return listOf(" ")
        val out = ArrayList<String>()
        var start = 0
        while (start < t.length) {
            var end = (start + size).coerceAtMost(t.length)
            if (end < t.length) {
                val nl = t.lastIndexOf('\n', end)
                if (nl > start) end = nl + 1
            }
            out.add(t.substring(start, end).trimEnd('\n').ifEmpty { " " })
            start = end
        }
        return out
    }
}
