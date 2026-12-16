package com.miftah.files.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miftah.files.data.DocBlock
import com.miftah.files.data.DocSource
import com.miftah.files.data.Office
import com.miftah.files.data.Sheet
import com.miftah.files.data.TextCodec
import com.miftah.files.data.ViewerKind
import com.miftah.files.data.openStream
import com.miftah.files.data.readHead
import com.miftah.files.ui.Fonts
import com.miftah.files.ui.GlassChip
import com.miftah.files.ui.Loading
import com.miftah.files.ui.Lux
import com.miftah.files.ui.Notice
import com.miftah.files.ui.Ty
import com.miftah.files.ui.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun ErrorBox(e: Throwable?) {
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        Notice("تعذّر عرض الملف بالطريقة دي", (e?.message ?: "خطأ غير معروف") + "\nجرّب «كنص» أو «سداسي» تحت، أو افتحه بتطبيق آخر.", Icons.Rounded.ErrorOutline)
    }
}

/* ======================= النصوص ======================= */

class TextDoc(val lines: List<String>, val charset: String, val truncated: Boolean)

private const val TEXT_LIMIT = 8 * 1024 * 1024

private fun splitLines(t: String): List<String> {
    val out = ArrayList<String>()
    var start = 0; val n = t.length
    while (start <= n) {
        var end = t.indexOf('\n', start)
        if (end < 0) end = n
        var line = t.substring(start, end).trimEnd('\r')
        while (line.length > 3000) { out.add(line.substring(0, 3000)); line = line.substring(3000) }
        out.add(line)
        start = end + 1
    }
    return out
}

private fun prettyJson(t: String): String = try {
    val s = t.trim()
    when {
        s.startsWith("{") -> JSONObject(s).toString(2).replace("\\/", "/")
        s.startsWith("[") -> JSONArray(s).toString(2).replace("\\/", "/")
        else -> t
    }
} catch (_: Throwable) { t }

@Composable
fun TextViewer(source: DocSource, json: Boolean = false) {
    val ctx = LocalContext.current
    var forced by remember(source.key) { mutableStateOf<String?>(null) }
    var size by remember { mutableFloatStateOf(15f) }
    var mono by remember { mutableStateOf(json) }
    val doc by produceState<Result<TextDoc>?>(null, source.key, forced) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ctx.readHead(source, TEXT_LIMIT + 1)
                val truncated = bytes.size > TEXT_LIMIT
                val data = if (truncated) bytes.copyOf(TEXT_LIMIT) else bytes
                val cs = forced ?: TextCodec.detect(data)
                var text = TextCodec.decode(data, cs)
                if (json && !truncated && text.length < 3_000_000) text = prettyJson(text)
                TextDoc(splitLines(text), cs, truncated)
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { GlassChip("A−") { size = (size - 1f).coerceAtLeast(10f) } }
            item { GlassChip("A+") { size = (size + 1f).coerceAtMost(30f) } }
            item { GlassChip(if (mono) "خط عادي" else "خط ثابت") { mono = !mono } }
            items(TextCodec.choices, key = { it.first }) { (cs, label) ->
                GlassChip(label, doc?.getOrNull()?.charset == cs) { forced = cs }
            }
        }
        val d = doc
        when {
            d == null -> Loading()
            d.isFailure -> ErrorBox(d.exceptionOrNull())
            else -> {
                val t = d.getOrThrow()
                val style = remember(size, mono) {
                    TextStyle(
                        color = Lux.Cream, fontFamily = if (mono) Fonts.mono else Fonts.body,
                        fontSize = size.sp, lineHeight = (size * 1.6f).sp, textDirection = TextDirection.Content
                    )
                }
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
                    if (t.truncated) item { Text("⚠️ الملف كبير — معروض أول 8 م.ب منه", style = Ty.gold, modifier = Modifier.padding(bottom = 8.dp)) }
                    items(t.lines.size) { i -> Text(t.lines[i], style = style) }
                }
            }
        }
    }
}

/* ======================= السداسي Hex ======================= */

private val HEX = "0123456789ABCDEF".toCharArray()

private fun hexRow(b: ByteArray, row: Int): String {
    val off = row * 16
    val sb = StringBuilder(80)
    for (s in 28 downTo 0 step 4) sb.append(HEX[(off ushr s) and 0xF])
    sb.append("  ")
    for (i in 0 until 16) {
        val k = off + i
        if (k < b.size) { val v = b[k].toInt() and 0xFF; sb.append(HEX[v shr 4]).append(HEX[v and 0xF]).append(' ') } else sb.append("   ")
        if (i == 7) sb.append(' ')
    }
    sb.append(' ')
    for (i in 0 until 16) {
        val k = off + i
        if (k >= b.size) break
        val v = b[k].toInt() and 0xFF
        sb.append(if (v in 0x20..0x7E) v.toChar() else '·')
    }
    return sb.toString()
}

@Composable
fun HexViewer(source: DocSource) {
    val ctx = LocalContext.current
    var limit by remember(source.key) { mutableIntStateOf(128 * 1024) }
    val bytes by produceState<ByteArray?>(null, source.key, limit) {
        value = withContext(Dispatchers.IO) { runCatching { ctx.readHead(source, limit) }.getOrNull() }
    }
    val b = bytes
    if (b == null) { Loading(); return }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val rows = (b.size + 15) / 16
        val hs = rememberScrollState()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            items(rows) { r -> Text(hexRow(b, r), style = Ty.mono, maxLines = 1, softWrap = false, modifier = Modifier.horizontalScroll(hs)) }
            if (b.size >= limit) item {
                Box(Modifier.padding(12.dp)) { GlassChip("تحميل المزيد (+512 ك.ب)") { limit += 512 * 1024 } }
            }
        }
    }
}

/* ======================= المستندات (Word / PowerPoint / ODF / EPUB / RTF / القديمة) ======================= */

@Composable
fun DocumentViewer(source: DocSource, kind: ViewerKind) {
    val ctx = LocalContext.current
    var size by remember { mutableFloatStateOf(17f) }
    val res by produceState<Result<List<DocBlock>>?>(null, source.key, kind) {
        value = withContext(Dispatchers.IO) { runCatching { Office.load(ctx, source, kind) } }
    }
    val r = res
    when {
        r == null -> Loading("جارٍ قراءة المستند…")
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> {
            val blocks = r.getOrThrow()
            val body = remember(size) {
                TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontSize = size.sp, lineHeight = (size * 1.75f).sp, textDirection = TextDirection.Content)
            }
            val head = remember(size) { Ty.heading.copy(fontSize = (size + 5).sp, lineHeight = (size * 2f).sp) }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassChip("A−") { size = (size - 1f).coerceAtLeast(11f) }
                    GlassChip("A+") { size = (size + 1f).coerceAtMost(32f) }
                    Text("${blocks.size} فقرة", style = Ty.caption, modifier = Modifier.padding(top = 8.dp))
                }
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (blocks.isEmpty()) item { Notice("المستند فاضي", "مفيش نصوص قابلة للعرض.") }
                    items(blocks.size) { i ->
                        val b = blocks[i]
                        when (b.kind) {
                            1 -> Text(b.text, style = head, modifier = Modifier.padding(top = 8.dp))
                            2 -> Text(
                                b.text, style = body.copy(fontSize = (size - 2).sp),
                                modifier = Modifier.fillMaxWidth().glass(RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                            3 -> Text(
                                b.text, style = Ty.gold,
                                modifier = Modifier.padding(top = 14.dp).background(Color(0x22D4AF37), RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                            else -> if (b.text.isEmpty()) Spacer(Modifier.height(4.dp)) else Text(b.text, style = body)
                        }
                    }
                }
            }
        }
    }
}

/* ======================= الجداول ======================= */

@Composable
fun TableView(rows: List<List<String>>) {
    val h = rememberScrollState()
    val cols = remember(rows) { (rows.maxOfOrNull { it.size } ?: 0).coerceAtMost(80) }
    val cell = remember { TextStyle(color = Lux.Cream, fontFamily = Fonts.body, fontSize = 13.sp, textDirection = TextDirection.Content) }
    val headCell = remember { cell.copy(color = Lux.Gold, fontWeight = FontWeight.Bold) }
    if (rows.isEmpty()) { Box(Modifier.padding(16.dp)) { Notice("الجدول فاضي") }; return }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 4.dp, bottom = 32.dp)) {
        items(rows.size) { r ->
            val row = rows[r]
            Row(Modifier.horizontalScroll(h)) {
                Text(
                    "${r + 1}", style = Ty.caption, maxLines = 1,
                    modifier = Modifier.width(44.dp).border(0.5.dp, Lux.Line).padding(6.dp)
                )
                for (c in 0 until cols) {
                    Text(
                        row.getOrElse(c) { "" }, style = if (r == 0) headCell else cell, maxLines = 3, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.width(140.dp).border(0.5.dp, Lux.Line).padding(6.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun CsvViewer(source: DocSource) {
    val ctx = LocalContext.current
    val res by produceState<Result<List<List<String>>>?>(null, source.key) {
        value = withContext(Dispatchers.IO) {
            runCatching { Office.parseCsv(TextCodec.decodeAuto(ctx.readHead(source, 12 * 1024 * 1024))) }
        }
    }
    val r = res
    when {
        r == null -> Loading()
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> TableView(r.getOrThrow())
    }
}

@Composable
fun XlsxViewer(source: DocSource) {
    val ctx = LocalContext.current
    var sel by remember(source.key) { mutableIntStateOf(0) }
    val res by produceState<Result<List<Sheet>>?>(null, source.key) {
        value = withContext(Dispatchers.IO) { runCatching { ctx.openStream(source).use { Office.xlsx(it) } } }
    }
    val r = res
    when {
        r == null -> Loading("جارٍ قراءة الجدول…")
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> {
            val sheets = r.getOrThrow()
            if (sheets.isEmpty()) { ErrorBox(IllegalStateException("مفيش أوراق في الملف")); return }
            Column(Modifier.fillMaxSize()) {
                if (sheets.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sheets.size) { i -> GlassChip(sheets[i].name, i == sel) { sel = i } }
                }
                Spacer(Modifier.width(4.dp))
                TableView(sheets[sel.coerceIn(0, sheets.size - 1)].rows)
            }
        }
    }
}
