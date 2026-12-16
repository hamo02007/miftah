package com.miftah.files.viewer

import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.graphics.drawable.toBitmap
import com.miftah.files.Actions
import com.miftah.files.data.ArcList
import com.miftah.files.data.Archives
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileTypes
import com.miftah.files.data.Fmt
import com.miftah.files.data.extOf
import com.miftah.files.data.localFile
import com.miftah.files.ui.GhostButton
import com.miftah.files.ui.GoldButton
import com.miftah.files.ui.IconTile
import com.miftah.files.ui.Loading
import com.miftah.files.ui.Lux
import com.miftah.files.ui.Notice
import com.miftah.files.ui.Ty
import com.miftah.files.ui.categoryIcon
import com.miftah.files.ui.glass
import com.miftah.files.ui.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Typeface as AndroidTypeface
import androidx.compose.ui.text.font.Typeface as ComposeTypeface

/* ======================= الأرشيفات ======================= */

@Composable
fun ArchiveViewer(source: DocSource, tar: Boolean, onOpenNested: (DocSource) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val gz = source.name.lowercase().let { it.endsWith(".tar.gz") || it.endsWith(".tgz") }
    var busy by remember { mutableStateOf(false) }
    val res by produceState<Result<ArcList>?>(null, source.key) {
        value = withContext(Dispatchers.IO) { runCatching { if (tar) Archives.listTar(ctx, source, gz) else Archives.listZip(ctx, source) } }
    }
    val r = res
    when {
        r == null -> Loading("جارٍ قراءة الأرشيف…")
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> {
            val arc = r.getOrThrow()
            val files = remember(arc) { arc.entries.filter { !it.dir }.sortedBy { it.name.lowercase() } }
            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Text(
                            "${Fmt.count(files.size)} ملف" + (if (arc.truncated) " (أول ${Fmt.count(arc.entries.size)} فقط)" else "") +
                                " • ترميز الأسماء: ${arc.charset}",
                            style = Ty.gold
                        )
                    }
                    items(files.size) { i ->
                        val e = files[i]
                        Row(
                            Modifier.fillMaxWidth().glass(RoundedCornerShape(16.dp)).pressable {
                                if (busy) return@pressable
                                busy = true
                                scope.launch {
                                    val f = withContext(Dispatchers.IO) {
                                        runCatching { if (tar) Archives.extractTar(ctx, source, gz, e.name) else Archives.extractZip(ctx, source, e.name, arc.charset) }
                                    }
                                    busy = false
                                    f.onSuccess { onOpenNested(DocSource.of(it)) }
                                        .onFailure { Toast.makeText(ctx, it.message ?: "تعذّر الاستخراج", Toast.LENGTH_SHORT).show() }
                                }
                            }.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconTile(categoryIcon(FileTypes.categoryOf(extOf(e.name))), 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.name.substringAfterLast('/'), style = Ty.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val dir = e.name.substringBeforeLast('/', "")
                                Text((if (dir.isNotEmpty()) "$dir • " else "") + Fmt.size(e.size), style = Ty.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
                if (busy) Box(Modifier.align(Alignment.Center).glass(RoundedCornerShape(20.dp), strong = true).padding(24.dp)) { Loading("جارٍ الاستخراج…") }
            }
        }
    }
}

@Composable
fun GzipCard(source: DocSource, onOpenNested: (DocSource) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().padding(16.dp)) {
        Notice("ملف مضغوط GZIP", "هفك الضغط وأفتح الملف اللي جواه مباشرة.", Icons.Rounded.FolderZip) {
            if (busy) Loading("جارٍ فك الضغط…") else GoldButton("فك الضغط والفتح", Icons.Rounded.Unarchive) {
                busy = true
                scope.launch {
                    val f = withContext(Dispatchers.IO) { runCatching { Archives.gunzip(ctx, source) } }
                    busy = false
                    f.onSuccess { onOpenNested(DocSource.of(it)) }
                        .onFailure { Toast.makeText(ctx, it.message ?: "ملف تالف", Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }
}

/* ======================= APK ======================= */

private class ApkInfo(
    val label: String, val pkg: String, val version: String, val code: Long,
    val minSdk: Int, val targetSdk: Int, val icon: Bitmap?, val perms: List<String>, val file: java.io.File
)

@Composable
fun ApkViewer(source: DocSource, onOpenNested: (DocSource) -> Unit) {
    val ctx = LocalContext.current
    var showFiles by remember { mutableStateOf(false) }
    val res by produceState<Result<ApkInfo>?>(null, source.key) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val f = ctx.localFile(source)
                val pm = ctx.packageManager
                @Suppress("DEPRECATION")
                val pi = pm.getPackageArchiveInfo(f.absolutePath, PackageManager.GET_PERMISSIONS) ?: error("الحزمة تالفة أو غير مدعومة")
                val ai = pi.applicationInfo ?: error("الحزمة تالفة")
                ai.sourceDir = f.absolutePath
                ai.publicSourceDir = f.absolutePath
                ApkInfo(
                    ai.loadLabel(pm).toString(), pi.packageName ?: "", pi.versionName ?: "",
                    PackageInfoCompat.getLongVersionCode(pi), ai.minSdkVersion, ai.targetSdkVersion,
                    runCatching { ai.loadIcon(pm).toBitmap(160, 160) }.getOrNull(),
                    pi.requestedPermissions?.map { it.substringAfterLast('.') } ?: emptyList(), f
                )
            }
        }
    }
    if (showFiles) { ArchiveViewer(source, tar = false, onOpenNested = onOpenNested); return }
    val r = res
    when {
        r == null -> Loading("جارٍ قراءة التطبيق…")
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> {
            val a = r.getOrThrow()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(24.dp)).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val icon = a.icon
                    if (icon != null) Image(icon.asImageBitmap(), null, Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
                    else IconTile(Icons.Rounded.Android, 84.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(a.label, style = Ty.title)
                    Text(a.pkg, style = Ty.caption)
                    Spacer(Modifier.height(8.dp))
                    Text("الإصدار ${a.version} (${a.code}) • أندرويد ${a.minSdk}+ • الهدف ${a.targetSdk}", style = Ty.caption)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GoldButton("تثبيت", Icons.Rounded.InstallMobile) {
                            Actions.openWith(ctx, DocSource.of(a.file), "application/vnd.android.package-archive")
                        }
                        GhostButton("المحتويات", Icons.Rounded.FolderOpen) { showFiles = true }
                    }
                }
                if (a.perms.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).padding(16.dp)) {
                        Text("الأذونات المطلوبة (${a.perms.size})", style = Ty.gold)
                        Spacer(Modifier.height(6.dp))
                        a.perms.forEach { Text("• $it", style = Ty.caption) }
                    }
                }
            }
        }
    }
}

/* ======================= الخطوط ======================= */

@Composable
fun FontViewer(source: DocSource) {
    val ctx = LocalContext.current
    val res by produceState<Result<FontFamily>?>(null, source.key) {
        value = withContext(Dispatchers.IO) {
            runCatching { FontFamily(ComposeTypeface(AndroidTypeface.createFromFile(ctx.localFile(source)))) }
        }
    }
    val r = res
    when {
        r == null -> Loading()
        r.isFailure -> ErrorBox(r.exceptionOrNull())
        else -> {
            val fam = r.getOrThrow()
            val samples = listOf(
                "بسم الله الرحمن الرحيم",
                "أبجد هوز حطي كلمن سعفص قرشت ثخذ ضظغ",
                "The quick brown fox jumps over the lazy dog",
                "0123456789  ٠١٢٣٤٥٦٧٨٩  !@#؟،؛"
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(14, 20, 28, 40).forEach { sz ->
                    item {
                        Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(14.dp)) {
                            Text("${sz}sp", style = Ty.gold)
                            samples.forEach {
                                Text(it, style = TextStyle(color = Lux.Cream, fontFamily = fam, fontSize = sz.sp, textDirection = TextDirection.Content))
                            }
                        }
                    }
                }
            }
        }
    }
}
