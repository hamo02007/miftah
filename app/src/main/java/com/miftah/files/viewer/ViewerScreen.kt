package com.miftah.files.viewer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.miftah.files.Actions
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileTypes
import com.miftah.files.data.Fmt
import com.miftah.files.data.ViewerKind
import com.miftah.files.ui.GhostButton
import com.miftah.files.ui.GlassIconButton
import com.miftah.files.ui.Loading
import com.miftah.files.ui.Lux
import com.miftah.files.ui.NavBar
import com.miftah.files.ui.Notice
import com.miftah.files.ui.Segmented
import com.miftah.files.ui.Ty
import com.miftah.files.ui.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ViewerScreen(source: DocSource, onBack: () -> Unit, onOpenNested: (DocSource) -> Unit, onMore: () -> Unit) {
    val ctx = LocalContext.current
    var mode by remember(source.key) { mutableIntStateOf(0) }
    var showInfo by remember { mutableStateOf(false) }
    val kind by produceState<ViewerKind?>(null, source.key) {
        value = withContext(Dispatchers.IO) { FileTypes.resolve(ctx, source) }
    }
    Column(Modifier.fillMaxSize()) {
        NavBar(source.name, onBack) {
            GlassIconButton(Icons.Rounded.Info, "معلومات", { showInfo = true })
            GlassIconButton(Icons.Rounded.Share, "مشاركة", { Actions.share(ctx, source) })
            GlassIconButton(Icons.Rounded.MoreVert, "المزيد", onMore)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val k = kind
            if (k == null) {
                Loading()
            } else {
                when (mode) {
                    0 -> SmartView(k, source, onOpenNested) { mode = it }
                    1 -> TextViewer(source)
                    else -> HexViewer(source)
                }
            }
        }
        Segmented(
            listOf("عرض ذكي", "كنص", "سداسي Hex"), mode, { mode = it },
            Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
    if (showInfo) InfoDialog(source, kind) { showInfo = false }
}

@Composable
private fun SmartView(kind: ViewerKind, s: DocSource, onOpenNested: (DocSource) -> Unit, setMode: (Int) -> Unit) {
    when (kind) {
        ViewerKind.IMAGE -> ImageViewer(s)
        ViewerKind.SVG -> WebDoc(s, svg = true)
        ViewerKind.PDF -> PdfViewer(s)
        ViewerKind.VIDEO -> MediaViewer(s, audio = false)
        ViewerKind.AUDIO -> MediaViewer(s, audio = true)
        ViewerKind.TEXT -> TextViewer(s)
        ViewerKind.JSON -> TextViewer(s, json = true)
        ViewerKind.CSV -> CsvViewer(s)
        ViewerKind.HTML -> WebDoc(s, svg = false)
        ViewerKind.XLSX -> XlsxViewer(s)
        ViewerKind.DOCX, ViewerKind.PPTX, ViewerKind.ODF, ViewerKind.EPUB, ViewerKind.RTF, ViewerKind.LEGACY_OFFICE -> DocumentViewer(s, kind)
        ViewerKind.ZIP -> ArchiveViewer(s, tar = false, onOpenNested = onOpenNested)
        ViewerKind.TAR -> ArchiveViewer(s, tar = true, onOpenNested = onOpenNested)
        ViewerKind.GZIP -> GzipCard(s, onOpenNested)
        ViewerKind.APK -> ApkViewer(s, onOpenNested)
        ViewerKind.FONT -> FontViewer(s)
        ViewerKind.BINARY -> BinaryCard(s, setMode)
    }
}

@Composable
private fun BinaryCard(s: DocSource, setMode: (Int) -> Unit) {
    val ctx = LocalContext.current
    var strings by remember { mutableStateOf(false) }
    if (strings) {
        DocumentViewer(s, ViewerKind.LEGACY_OFFICE)
        return
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Notice(
            "ملف " + (if (s.ext.isEmpty()) "بدون امتداد" else "." + s.ext.uppercase()),
            "مفيش عارض مخصص للنوع ده، بس تقدر تشوفه كنص أو بالعرض السداسي، أو تستخرج النصوص اللي جواه، أو تفتحه بتطبيق متخصص.",
            Icons.Rounded.Description
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("استخراج النصوص", Icons.Rounded.TextFields) { strings = true }
                    GhostButton("كنص", Icons.Rounded.Notes) { setMode(1) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("سداسي", Icons.Rounded.Memory) { setMode(2) }
                    GhostButton("تطبيق آخر", Icons.Rounded.Launch) { Actions.openWith(ctx, s) }
                }
            }
        }
    }
}

@Composable
private fun InfoDialog(s: DocSource, kind: ViewerKind?, onDismiss: () -> Unit) {
    val file: File? = s.path?.let { File(it) }
    val size: Long = if (s.size >= 0) s.size else (file?.length() ?: -1L)
    Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(26.dp), strong = true).padding(20.dp)) {
            Text("معلومات الملف", style = Ty.heading)
            Spacer(Modifier.height(10.dp))
            InfoRow("الاسم", s.name)
            InfoRow("النوع", kind?.label ?: "—")
            InfoRow("الامتداد", if (s.ext.isEmpty()) "—" else "." + s.ext)
            InfoRow("الحجم", Fmt.size(size))
            InfoRow("MIME", Actions.mime(s))
            if (file != null) {
                InfoRow("آخر تعديل", Fmt.date(file.lastModified()))
                InfoRow("المسار", file.absolutePath)
            } else {
                InfoRow("المصدر", "ملف مُشارك من تطبيق آخر")
            }
            Spacer(Modifier.height(10.dp))
            GhostButton("تمام", null, onClick = onDismiss)
        }
    }
}

@Composable
private fun InfoRow(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(k, style = Ty.gold, modifier = Modifier.width(86.dp))
        Text(v, style = Ty.body.copy(color = Lux.Cream), modifier = Modifier.weight(1f))
    }
}
