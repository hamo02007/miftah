package com.miftah.files.data

import android.content.Context
import android.util.Xml
import androidx.core.text.HtmlCompat
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URLDecoder
import java.nio.charset.Charset
import java.util.zip.ZipInputStream
import kotlin.math.min

/** kind: 0 فقرة، 1 عنوان، 2 صف جدول، 3 عنوان شريحة/فصل */
class DocBlock(val text: String, val kind: Int = 0)

class Sheet(val name: String, val rows: List<List<String>>)

object Office {

    fun readZip(input: InputStream, maxTotal: Long = 80L * 1024 * 1024, want: (String) -> Boolean): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(input.buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                if (!e.isDirectory && want(e.name)) {
                    val bytes = z.readBytes()
                    total += bytes.size
                    out[e.name] = bytes
                    if (total > maxTotal) break
                }
            }
        }
        return out
    }

    private fun parser(b: ByteArray): XmlPullParser {
        val p = Xml.newPullParser()
        p.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        p.setInput(ByteArrayInputStream(b), null)
        return p
    }

    fun load(ctx: Context, s: DocSource, kind: ViewerKind): List<DocBlock> = when (kind) {
        ViewerKind.DOCX -> {
            val m = ctx.openStream(s).use { readZip(it) { n -> n == "word/document.xml" } }
            docx(m["word/document.xml"] ?: error("المستند تالف أو غير مدعوم"))
        }
        ViewerKind.PPTX -> pptx(ctx.openStream(s).use { readZip(it) { n -> n.startsWith("ppt/slides/slide") && n.endsWith(".xml") } })
        ViewerKind.ODF -> odf(ctx.openStream(s).use { readZip(it) { n -> n == "content.xml" } }["content.xml"] ?: error("المستند تالف"))
        ViewerKind.EPUB -> epub(ctx.openStream(s).use {
            readZip(it) { n ->
                val l = n.lowercase()
                l.endsWith(".opf") || l.endsWith(".xml") || l.endsWith(".xhtml") || l.endsWith(".html") || l.endsWith(".htm")
            }
        })
        ViewerKind.RTF -> lines(rtf(ctx.readHead(s, 30 * 1024 * 1024)))
        else -> lines(strings(ctx.readHead(s, 24 * 1024 * 1024)))
    }

    private fun lines(t: String): List<DocBlock> = t.split('\n').map { DocBlock(it.trimEnd()) }

    fun docx(xml: ByteArray): List<DocBlock> {
        val p = parser(xml)
        val out = ArrayList<DocBlock>()
        val para = StringBuilder()
        val cell = StringBuilder()
        val row = ArrayList<String>()
        var heading = false
        var tbl = 0
        var inT = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "w:p" -> { para.setLength(0); heading = false }
                    "w:t" -> inT = true
                    "w:tab" -> para.append('\t')
                    "w:br", "w:cr" -> para.append('\n')
                    "w:pStyle" -> {
                        val v = p.getAttributeValue(null, "w:val") ?: ""
                        if (v.contains("heading", true) || v.contains("title", true) || v.contains("عنوان")) heading = true
                    }
                    "w:tbl" -> tbl++
                    "w:tr" -> if (tbl == 1) row.clear()
                    "w:tc" -> if (tbl == 1) cell.setLength(0)
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inT) para.append(p.text)
            } else if (ev == XmlPullParser.END_TAG) {
                when (p.name) {
                    "w:t" -> inT = false
                    "w:p" -> {
                        if (tbl > 0) {
                            if (cell.isNotEmpty()) cell.append(' ')
                            cell.append(para)
                        } else {
                            val t = para.toString()
                            if (t.isNotBlank() || out.lastOrNull()?.text?.isNotBlank() == true) out.add(DocBlock(t, if (heading) 1 else 0))
                        }
                    }
                    "w:tc" -> if (tbl == 1) row.add(cell.toString().trim())
                    "w:tr" -> if (tbl == 1) out.add(DocBlock(row.joinToString("   │   "), 2))
                    "w:tbl" -> tbl--
                }
            }
            ev = p.next()
        }
        return out
    }

    fun pptx(m: Map<String, ByteArray>): List<DocBlock> {
        val num = Regex("slide(\\d+)\\.xml$")
        val slides = m.keys.filter { num.containsMatchIn(it) && !it.contains("/_rels/") }
            .sortedBy { num.find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
        val out = ArrayList<DocBlock>()
        slides.forEachIndexed { idx, key ->
            out.add(DocBlock("الشريحة ${idx + 1}", 3))
            val p = parser(m.getValue(key))
            val para = StringBuilder()
            var inT = false
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (p.name) {
                        "a:p" -> para.setLength(0)
                        "a:t" -> inT = true
                        "a:br" -> para.append('\n')
                    }
                } else if (ev == XmlPullParser.TEXT) {
                    if (inT) para.append(p.text)
                } else if (ev == XmlPullParser.END_TAG) {
                    when (p.name) {
                        "a:t" -> inT = false
                        "a:p" -> if (para.isNotBlank()) out.add(DocBlock(para.toString()))
                    }
                }
                ev = p.next()
            }
        }
        return out
    }

    fun odf(xml: ByteArray): List<DocBlock> {
        val p = parser(xml)
        val out = ArrayList<DocBlock>()
        val para = StringBuilder()
        val row = ArrayList<String>()
        val cell = StringBuilder()
        var depth = 0
        var heading = false
        var inRow = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "text:p", "text:h" -> {
                        if (depth == 0) { para.setLength(0); heading = p.name == "text:h" }
                        depth++
                    }
                    "text:s" -> para.append(' ')
                    "text:tab" -> para.append('\t')
                    "text:line-break" -> para.append('\n')
                    "table:table-row" -> { inRow = true; row.clear() }
                    "table:table-cell" -> cell.setLength(0)
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (depth > 0) para.append(p.text)
            } else if (ev == XmlPullParser.END_TAG) {
                when (p.name) {
                    "text:p", "text:h" -> {
                        depth--
                        if (depth == 0) {
                            if (inRow) {
                                if (cell.isNotEmpty()) cell.append(' ')
                                cell.append(para)
                            } else out.add(DocBlock(para.toString(), if (heading) 1 else 0))
                        }
                    }
                    "table:table-cell" -> row.add(cell.toString())
                    "table:table-row" -> {
                        inRow = false
                        if (row.any { it.isNotBlank() }) out.add(DocBlock(row.dropLastWhile { it.isBlank() }.joinToString("   │   "), 2))
                    }
                }
            }
            ev = p.next()
        }
        return out
    }

    fun xlsx(input: InputStream): List<Sheet> {
        val m = readZip(input) { n -> n == "xl/sharedStrings.xml" || n == "xl/workbook.xml" || (n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml")) }
        val shared = ArrayList<String>()
        m["xl/sharedStrings.xml"]?.let { b -> readShared(b, shared) }
        val names = ArrayList<String>()
        m["xl/workbook.xml"]?.let { b ->
            val p = parser(b)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "sheet") names.add(p.getAttributeValue(null, "name") ?: "ورقة")
                ev = p.next()
            }
        }
        val num = Regex("sheet(\\d+)\\.xml$")
        val files = m.keys.filter { it.startsWith("xl/worksheets/sheet") }.sortedBy { num.find(it)?.groupValues?.get(1)?.toIntOrNull() ?: 0 }
        return files.mapIndexed { idx, key -> Sheet(names.getOrNull(idx) ?: "ورقة ${idx + 1}", sheetRows(m.getValue(key), shared)) }
    }

    private fun readShared(b: ByteArray, shared: ArrayList<String>) {
        val p = parser(b)
        val sb = StringBuilder()
        var inT = false
        var inRph = false
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "si" -> sb.setLength(0)
                    "t" -> inT = true
                    "rPh" -> inRph = true
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inT && !inRph) sb.append(p.text)
            } else if (ev == XmlPullParser.END_TAG) {
                when (p.name) {
                    "t" -> inT = false
                    "rPh" -> inRph = false
                    "si" -> shared.add(sb.toString())
                }
            }
            ev = p.next()
        }
    }

    private fun sheetRows(xml: ByteArray, shared: List<String>): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val p = parser(xml)
        var cur = ArrayList<String>()
        var col = 0
        var type = ""
        var inV = false
        val v = StringBuilder()
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "row" -> cur = ArrayList()
                    "c" -> {
                        val r = p.getAttributeValue(null, "r") ?: ""
                        val ci = colIndex(r)
                        col = if (ci < 0) cur.size else ci
                        type = p.getAttributeValue(null, "t") ?: ""
                        v.setLength(0)
                    }
                    "v", "t" -> inV = true
                }
            } else if (ev == XmlPullParser.TEXT) {
                if (inV) v.append(p.text)
            } else if (ev == XmlPullParser.END_TAG) {
                when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> if (col < 80) {
                        val raw = v.toString()
                        val value = when (type) {
                            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: raw
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            else -> raw
                        }
                        while (cur.size < col) cur.add("")
                        if (cur.size == col) cur.add(value) else cur[col] = value
                    }
                    "row" -> {
                        rows.add(cur)
                        if (rows.size >= 3000) return rows
                    }
                }
            }
            ev = p.next()
        }
        return rows
    }

    private fun colIndex(ref: String): Int {
        var n = 0
        var any = false
        for (ch in ref) {
            if (ch in 'A'..'Z') { n = n * 26 + (ch - 'A' + 1); any = true } else break
        }
        return if (any) n - 1 else -1
    }

    fun epub(m: Map<String, ByteArray>): List<DocBlock> {
        var opfPath: String? = null
        m["META-INF/container.xml"]?.let { container ->
            val p = parser(container)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && p.name == "rootfile") opfPath = p.getAttributeValue(null, "full-path")
                ev = p.next()
            }
        }
        val opfName: String? = opfPath ?: m.keys.firstOrNull { it.lowercase().endsWith(".opf") }
        val order = ArrayList<String>()
        val opf = opfName?.let { m[it] }
        if (opfName != null && opf != null) {
            val base = opfName.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
            val manifest = HashMap<String, String>()
            val spine = ArrayList<String>()
            val p = parser(opf)
            var ev = p.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    val nm = p.name.substringAfter(':')
                    if (nm == "item") manifest[p.getAttributeValue(null, "id") ?: ""] = p.getAttributeValue(null, "href") ?: ""
                    if (nm == "itemref") spine.add(p.getAttributeValue(null, "idref") ?: "")
                }
                ev = p.next()
            }
            for (id in spine) {
                val href = manifest[id] ?: continue
                order.add(base + (runCatching { URLDecoder.decode(href, "UTF-8") }.getOrNull() ?: href))
            }
        }
        if (order.isEmpty()) order.addAll(m.keys.filter { val l = it.lowercase(); l.endsWith("html") || l.endsWith(".htm") }.sorted())
        val out = ArrayList<DocBlock>()
        val strip = Regex("(?is)<head.*?</head>|<style.*?</style>|<script.*?</script>")
        var chapter = 0
        for (key in order) {
            val b = m[key] ?: continue
            chapter++
            val html = String(b, Charsets.UTF_8).replace(strip, "")
            val text = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
            out.add(DocBlock("الفصل $chapter", 3))
            text.split('\n').map { it.trim() }.filter { it.isNotEmpty() && it != "\uFFFC" }.forEach { out.add(DocBlock(it)) }
        }
        return out
    }

    /** محلل RTF بسيط بيدعم الترميز العربي 1256 و \uN */
    fun rtf(b: ByteArray): String {
        val head = String(b, 0, min(b.size, 8192), Charsets.ISO_8859_1)
        var cp = Regex("\\\\ansicpg(\\d+)").find(head)?.groupValues?.get(1)?.let { "windows-$it" } ?: "windows-1252"
        if (head.contains("\\fcharset178")) cp = "windows-1256"
        val cs: Charset = runCatching { Charset.forName(cp) }.getOrNull() ?: Charsets.ISO_8859_1
        val dest = setOf(
            "fonttbl", "colortbl", "stylesheet", "info", "pict", "object", "header", "footer", "headerl", "headerr",
            "footerl", "footerr", "themedata", "colorschememapping", "datastore", "latentstyles", "listtable",
            "listoverridetable", "rsidtbl", "generator", "xmlnstbl", "mmathPr", "fldinst", "filetbl", "revtbl"
        )
        val out = StringBuilder()
        val pending = ByteArrayOutputStream()
        fun flush() {
            if (pending.size() > 0) { out.append(String(pending.toByteArray(), cs)); pending.reset() }
        }
        fun emit(v: Int, skip: Boolean, skipChars: IntArray) {
            if (skip) return
            if (skipChars[0] > 0) skipChars[0]-- else pending.write(v)
        }
        val stack = ArrayList<Boolean>()
        var skip = false
        var uc = 1
        val skipChars = intArrayOf(0)
        var i = 0
        val n = b.size
        fun isAlpha(x: Int) = x in 'a'.code..'z'.code || x in 'A'.code..'Z'.code
        while (i < n && out.length < 4_000_000) {
            val c = b[i].toInt() and 0xFF
            if (c == '{'.code) {
                stack.add(skip); i++
            } else if (c == '}'.code) {
                flush()
                skip = if (stack.isNotEmpty()) stack.removeAt(stack.size - 1) else false
                i++
            } else if (c == '\\'.code) {
                i++
                if (i >= n) break
                val d = b[i].toInt() and 0xFF
                if (d == '\''.code) {
                    if (i + 2 < n) {
                        val v = String(byteArrayOf(b[i + 1], b[i + 2]), Charsets.ISO_8859_1).toIntOrNull(16)
                        if (v != null) emit(v, skip, skipChars)
                    }
                    i += 3
                } else if (d == '*'.code) {
                    skip = true; i++
                } else if (isAlpha(d)) {
                    val ws = i
                    while (i < n && isAlpha(b[i].toInt() and 0xFF)) i++
                    val word = String(b, ws, i - ws, Charsets.ISO_8859_1)
                    val ps = i
                    if (i < n && b[i] == '-'.code.toByte()) i++
                    while (i < n && (b[i].toInt() and 0xFF) in '0'.code..'9'.code) i++
                    val param = if (i > ps) String(b, ps, i - ps, Charsets.ISO_8859_1).toIntOrNull() else null
                    if (i < n && b[i] == ' '.code.toByte()) i++
                    if (word == "par" || word == "line" || word == "sect" || word == "page" || word == "row") {
                        if (!skip) { flush(); out.append('\n') }
                    } else if (word == "tab") {
                        if (!skip) { flush(); out.append('\t') }
                    } else if (word == "cell") {
                        if (!skip) { flush(); out.append("   │   ") }
                    } else if (word == "u") {
                        if (!skip && param != null) {
                            flush()
                            var code = param
                            if (code < 0) code += 65536
                            out.append(Char(code))
                        }
                        skipChars[0] = uc
                    } else if (word == "uc") {
                        uc = param ?: 1
                    } else if (word == "emdash") {
                        if (!skip) { flush(); out.append('—') }
                    } else if (word == "endash") {
                        if (!skip) { flush(); out.append('–') }
                    } else if (word == "bullet") {
                        if (!skip) { flush(); out.append('•') }
                    } else if (word in dest) {
                        skip = true
                    }
                } else {
                    if (!skip) {
                        if (d == '\\'.code || d == '{'.code || d == '}'.code) {
                            emit(d, false, skipChars)
                        } else if (d == '~'.code) {
                            flush(); out.append(' ')
                        } else if (d == '\n'.code || d == '\r'.code) {
                            flush(); out.append('\n')
                        }
                    }
                    i++
                }
            } else if (c == '\r'.code || c == '\n'.code) {
                i++
            } else {
                emit(c, skip, skipChars)
                i++
            }
        }
        flush()
        return out.toString()
    }

    private fun good(ch: Char): Boolean =
        ch in ' '..'~' || ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFDFF' ||
            ch in '\uFE70'..'\uFEFC' || ch == '\t' || ch in '\u00C0'..'\u024F' || ch == '«' || ch == '»'

    /** استخراج النصوص المقروءة من أي ملف ثنائي (ينفع مع doc و xls و ppt القديمة) */
    fun strings(b: ByteArray): String {
        val sb = StringBuilder()
        val run = StringBuilder()
        var i = 0
        val len = b.size
        sb.append("— نصوص Unicode —\n")
        while (i + 1 < len && sb.length < 3_000_000) {
            val ch = Char(((b[i + 1].toInt() and 0xFF) shl 8) or (b[i].toInt() and 0xFF))
            if (good(ch) || (ch == '\r' && run.isNotEmpty())) {
                run.append(if (ch == '\r') '\n' else ch)
            } else {
                if (run.trim().length >= 4) sb.append(run).append('\n')
                run.setLength(0)
            }
            i += 2
        }
        if (run.trim().length >= 4) sb.append(run).append('\n')
        run.setLength(0)
        sb.append("\n— نصوص ASCII —\n")
        i = 0
        while (i < len && sb.length < 4_000_000) {
            val c = b[i].toInt() and 0xFF
            if (c in 0x20..0x7E || c == 0x09) {
                run.append(c.toChar())
            } else {
                if (run.trim().length >= 6) sb.append(run).append('\n')
                run.setLength(0)
            }
            i++
        }
        if (run.trim().length >= 6) sb.append(run).append('\n')
        return sb.toString()
    }

    fun parseCsv(text: String, maxRows: Int = 5000): List<List<String>> {
        val first = text.substringBefore('\n')
        val delim = listOf(',', ';', '\t', '|').maxByOrNull { c -> first.count { it == c } } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var q = false
        var i = 0
        while (i < text.length && rows.size < maxRows) {
            val c = text[i]
            if (q) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"'); i++
                    } else {
                        q = false
                    }
                } else {
                    cell.append(c)
                }
            } else if (c == '"') {
                q = true
            } else if (c == delim) {
                row.add(cell.toString()); cell.setLength(0)
            } else if (c == '\n') {
                row.add(cell.toString()); cell.setLength(0); rows.add(row); row = ArrayList()
            } else if (c != '\r') {
                cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row.add(cell.toString()); rows.add(row) }
        return rows
    }
}
