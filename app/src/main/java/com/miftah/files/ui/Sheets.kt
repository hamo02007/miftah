package com.miftah.files.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Launch
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miftah.files.Actions
import com.miftah.files.AppViewModel
import com.miftah.files.Overlay
import com.miftah.files.data.Converter
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileOps
import com.miftah.files.data.FileTypes
import com.miftah.files.data.Scanner
import com.miftah.files.data.ViewerKind
import com.miftah.files.data.baseOf
import com.miftah.files.data.extOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

private val noRipple = MutableInteractionSource()

/** المضيف اللي بيعرض أي نافذة سفلية + شاشة التقدم فوق كل حاجة */
@Composable
fun OverlayHost(vm: AppViewModel) {
    val ov = vm.overlay
    val prog by vm.op.collectAsState()
    if (ov != null) BackHandler { vm.overlay = null }
    AnimatedContent(
        targetState = ov,
        transitionSpec = {
            (fadeIn(tween(180)) + slideInVertically(tween(260)) { h -> h / 5 }) togetherWith fadeOut(tween(140))
        },
        contentAlignment = Alignment.BottomCenter,
        label = "sheet"
    ) { o ->
        if (o != null) {
            Box(
                Modifier.fillMaxSize().background(Color(0x99000000))
                    .clickable(interactionSource = noRipple, indication = null) { vm.overlay = null },
                contentAlignment = Alignment.BottomCenter
            ) {
                when (o) {
                    is Overlay.Menu -> MenuSheet(vm, o.targets)
                    is Overlay.Rename -> RenameSheet(vm, o.target)
                    is Overlay.Delete -> DeleteSheet(vm, o.targets)
                    is Overlay.Type -> TypeSheet(vm, o.target)
                    is Overlay.Folder -> FolderSheet(vm, o.targets, o.move)
                }
            }
        }
    }
    val p = prog
    if (p != null) {
        BackHandler { }
        Box(
            Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(interactionSource = noRipple, indication = null) { },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier.padding(32.dp).fillMaxWidth().glass(RoundedCornerShape(26.dp), strong = true).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(p.title, style = Ty.heading)
                Spacer(Modifier.height(6.dp))
                Text(p.name, style = Ty.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                val overall = if (p.total > 0) ((p.done + p.fraction) / p.total).coerceIn(0f, 1f) else p.fraction
                LinearProgressIndicator(
                    progress = { overall },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = Lux.Gold,
                    trackColor = Color(0x22FFFFFF)
                )
                Spacer(Modifier.height(8.dp))
                Text(if (p.total > 1) "${p.done + 1} من ${p.total}" else "${(overall * 100).toInt()}٪", style = Ty.caption)
                Spacer(Modifier.height(14.dp))
                GhostButton("إلغاء") { vm.cancelOp() }
            }
        }
    }
}

/** إطار النافذة السفلية الزجاجية */
@Composable
private fun SheetFrame(title: String, subtitle: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(10.dp)
            .glass(RoundedCornerShape(28.dp), strong = true)
            .clickable(interactionSource = noRipple, indication = null) { }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).width(38.dp).height(4.dp).background(Color(0x44FFFFFF), RoundedCornerShape(2.dp)))
        Spacer(Modifier.height(10.dp))
        Text(title, style = Ty.title.copy(fontSize = 17.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (subtitle != null) Text(subtitle, style = Ty.caption)
        Spacer(Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun SheetItem(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp).glass(RoundedCornerShape(16.dp)).pressable(onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (danger) Lux.Danger else Lux.Gold, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = Ty.row.copy(color = if (danger) Lux.Danger else Lux.Cream), modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.ChevronLeft, null, tint = Lux.Faint, modifier = Modifier.size(18.dp))
    }
}

/* ==================== قائمة الأوامر ==================== */

@Composable
private fun MenuSheet(vm: AppViewModel, targets: List<DocSource>) {
    val ctx = LocalContext.current
    val one = targets.singleOrNull()
    val local = targets.all { it.path != null }
    SheetFrame(one?.name ?: "${targets.size} ملفات", if (!local) "ملف مُشارك من تطبيق آخر" else null) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (one != null) SheetItem(Icons.Rounded.Launch, "فتح بتطبيق آخر") { vm.overlay = null; Actions.openWith(ctx, one) }
            SheetItem(Icons.Rounded.Share, "مشاركة") { vm.overlay = null; Actions.shareMany(ctx, targets) }
            if (local) {
                SheetItem(Icons.Rounded.ContentCopy, "نسخ إلى…") { vm.overlay = Overlay.Folder(targets, move = false) }
                SheetItem(Icons.Rounded.ContentCut, "نقل إلى…") { vm.overlay = Overlay.Folder(targets, move = true) }
                if (one != null) SheetItem(Icons.Rounded.Edit, "إعادة التسمية") { vm.overlay = Overlay.Rename(one) }
            } else {
                SheetItem(Icons.Rounded.SaveAlt, "حفظ نسخة في…") { vm.overlay = Overlay.Folder(targets, move = false) }
            }
            if (one != null) SheetItem(Icons.Rounded.SwapHoriz, "تغيير النوع / تحويل") { vm.overlay = Overlay.Type(one) }
            if (local) SheetItem(Icons.Rounded.Delete, "حذف", danger = true) { vm.overlay = Overlay.Delete(targets) }
        }
    }
}

/* ==================== إعادة التسمية ==================== */

@Composable
private fun RenameSheet(vm: AppViewModel, target: DocSource) {
    val name = target.name
    val baseLen = baseOf(name).length
    var tf by remember { mutableStateOf(TextFieldValue(name, TextRange(0, baseLen))) }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(280)
        runCatching { fr.requestFocus() }
    }
    val parent = target.path?.let { File(it).parentFile }
    val newName = tf.text.trim()
    val err: String? = FileOps.nameError(newName)
        ?: if (newName != name && !newName.equals(name, ignoreCase = true) && parent != null && File(parent, newName).exists()) "فيه ملف بنفس الاسم في المجلد ده" else null
    val extChanged = extOf(newName) != extOf(name)
    fun save() {
        if (err != null) return
        if (newName == name) {
            vm.overlay = null
        } else {
            vm.rename(target, newName)
        }
    }
    SheetFrame("إعادة التسمية") {
        GlassField(tf, { tf = it }, "الاسم الجديد", Modifier.focusRequester(fr), onDone = { save() })
        Spacer(Modifier.height(6.dp))
        if (err != null && newName.isNotEmpty()) {
            Text(err, style = Ty.caption.copy(color = Lux.Danger))
        } else if (extChanged) {
            Text("تنبيه: إنت غيّرت الامتداد — المحتوى نفسه مش هيتحوّل.", style = Ty.caption.copy(color = Lux.GoldLight))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("إلغاء", modifier = Modifier.weight(1f)) { vm.overlay = null }
            GoldButton("حفظ", Icons.Rounded.Check, Modifier.weight(1f)) { save() }
        }
    }
}

/* ==================== الحذف ==================== */

@Composable
private fun DeleteSheet(vm: AppViewModel, targets: List<DocSource>) {
    val title = if (targets.size == 1) "حذف «${targets[0].name}»؟" else "حذف ${targets.size} ملفات؟"
    SheetFrame(title) {
        Text("الحذف نهائي ومفيش سلة محذوفات — الملف مش هيرجع تاني.", style = Ty.body.copy(color = Lux.Dim))
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("إلغاء", modifier = Modifier.weight(1f)) { vm.overlay = null }
            DangerButton("حذف نهائي", Icons.Rounded.Delete, Modifier.weight(1f)) { vm.delete(targets) }
        }
    }
}

/* ==================== تغيير النوع / التحويل ==================== */

private val commonExts = listOf(
    "txt", "pdf", "jpg", "png", "webp", "gif", "mp4", "mkv", "mp3", "m4a", "wav",
    "zip", "apk", "html", "json", "xml", "csv", "md", "docx", "xlsx", "pptx", "epub", "srt"
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TypeSheet(vm: AppViewModel, target: DocSource) {
    val ctx = LocalContext.current
    val kind by produceState<ViewerKind?>(null, target.key) {
        value = withContext(Dispatchers.IO) { FileTypes.resolve(ctx, target) }
    }
    val k = kind
    val conv: List<Converter.Target> = if (k == null) emptyList() else Converter.targetsFor(k)
    var ext by remember { mutableStateOf(TextFieldValue(target.ext)) }
    val local = target.path != null
    SheetFrame("تغيير النوع", target.name) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("تحويل حقيقي للمحتوى", style = Ty.gold)
            Text(
                if (k == null) "جارٍ التعرف على الملف…" else "النوع الحالي: ${k.label}. الناتج بيتحفظ كملف جديد والأصل زي ما هو.",
                style = Ty.caption
            )
            Spacer(Modifier.height(8.dp))
            if (k != null && conv.isEmpty()) {
                Text("مفيش تحويل متاح على الجهاز للنوع ده.", style = Ty.caption.copy(color = Lux.Faint))
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                conv.forEach { t ->
                    Row(
                        Modifier.glass(RoundedCornerShape(14.dp)).pressable { if (k != null) vm.convert(target, k, t) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, null, tint = Lux.Gold, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(t.label, style = Ty.segment, color = Lux.Cream)
                    }
                }
            }
            if (local) {
                Spacer(Modifier.height(18.dp))
                Text("تغيير الامتداد فقط", style = Ty.gold)
                Text(
                    "بيغيّر اسم الامتداد بس (زي .txt ← .srt). مفيد لو الملف امتداده غلط، لكنه مش بيحوّل المحتوى.",
                    style = Ty.caption
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(".", style = Ty.title, modifier = Modifier.padding(end = 6.dp))
                    GlassField(ext, { v -> ext = v.copy(text = v.text.replace(".", "").replace(" ", "")) }, "الامتداد", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
                    items(commonExts) { e -> GlassChip(".$e", ext.text.equals(e, ignoreCase = true)) { ext = TextFieldValue(e, TextRange(e.length)) } }
                }
                Spacer(Modifier.height(12.dp))
                val e = ext.text.trim().lowercase()
                val newName = baseOf(target.name) + if (e.isEmpty()) "" else ".$e"
                val err = FileOps.nameError(newName)
                Text("الاسم هيبقى: $newName", style = Ty.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GhostButton("إلغاء", modifier = Modifier.weight(1f)) { vm.overlay = null }
                    GoldButton("تطبيق", Icons.Rounded.Check, Modifier.weight(1f)) {
                        if (err == null && e != target.ext) {
                            vm.changeExtension(target, e)
                        } else {
                            vm.overlay = null
                        }
                        Unit
                    }
                }
            }
        }
    }
}

/* ==================== اختيار المجلد (للنسخ والنقل) ==================== */

@Composable
private fun FolderSheet(vm: AppViewModel, targets: List<DocSource>, move: Boolean) {
    val ctx = LocalContext.current
    val roots = remember { Scanner.roots(ctx) }
    var dir by remember { mutableStateOf(vm.lastDir()) }
    var refresh by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(TextFieldValue("")) }
    var error by remember { mutableStateOf<String?>(null) }
    val subs by produceState<List<File>?>(null, dir, refresh) {
        value = null
        value = withContext(Dispatchers.IO) {
            (dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") } ?: emptyArray())
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    }
    val rootOf = roots.firstOrNull { dir.absolutePath.startsWith(it.absolutePath) }
    val pretty = if (rootOf == null) dir.absolutePath else {
        val label = if (roots.indexOf(rootOf) == 0) "الذاكرة الداخلية" else "كارت الذاكرة"
        label + dir.absolutePath.removePrefix(rootOf.absolutePath)
    }
    val verb = if (move) "نقل" else if (targets.any { it.path == null }) "حفظ" else "نسخ"
    SheetFrame("$verb ${if (targets.size == 1) "«${targets[0].name}»" else "${targets.size} ملفات"} إلى…", modifier = Modifier.fillMaxHeight(0.82f)) {
        if (roots.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(roots.size) { i ->
                    val r = roots[i]
                    GlassChip(if (i == 0) "الذاكرة الداخلية" else "كارت الذاكرة", dir.absolutePath.startsWith(r.absolutePath)) { dir = r }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val canUp = rootOf != null && dir.absolutePath != rootOf.absolutePath && dir.parentFile != null
            GlassIconButton(Icons.Rounded.ArrowUpward, "للأعلى", { if (canUp) dir.parentFile?.let { dir = it } }, if (canUp) Lux.Gold else Lux.Faint)
            Spacer(Modifier.width(8.dp))
            Text(pretty, style = Ty.caption.copy(color = Lux.Cream), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            GlassIconButton(Icons.Rounded.CreateNewFolder, "مجلد جديد", { creating = !creating; error = null })
        }
        if (creating) {
            Spacer(Modifier.height(8.dp))
            fun create() {
                val n = newFolder.text.trim()
                val e = FileOps.nameError(n)
                if (e != null) {
                    error = e
                } else {
                    val f = File(dir, n)
                    if (f.exists()) {
                        error = "فيه مجلد بالاسم ده"
                    } else if (f.mkdirs()) {
                        creating = false
                        newFolder = TextFieldValue("")
                        dir = f
                    } else {
                        error = "تعذّر إنشاء المجلد — اتأكد من الإذن"
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassField(newFolder, { newFolder = it; error = null }, "اسم المجلد الجديد", Modifier.weight(1f), onDone = { create() })
                Spacer(Modifier.width(8.dp))
                GoldButton("إنشاء") { create() }
            }
            error?.let { Text(it, style = Ty.caption.copy(color = Lux.Danger)) }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = subs
            if (list == null) {
                Loading()
            } else if (list.isEmpty()) {
                Text(
                    "مفيش مجلدات فرعية هنا — تقدر ت${verb} هنا مباشرة أو تعمل مجلد جديد.",
                    style = Ty.caption, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(16.dp)
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.absolutePath }) { f ->
                        Row(
                            Modifier.fillMaxWidth().glass(RoundedCornerShape(14.dp)).pressable { dir = f }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, null, tint = Lux.Gold, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(f.name, style = Ty.row, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Icon(Icons.Rounded.ChevronLeft, null, tint = Lux.Faint, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GhostButton("إلغاء", modifier = Modifier.weight(1f)) { vm.overlay = null }
            GoldButton("$verb هنا", if (move) Icons.Rounded.ContentCut else Icons.Rounded.ContentCopy, Modifier.weight(1f)) {
                if (!dir.canWrite()) {
                    error = "المجلد ده للقراءة فقط"
                    creating = true
                } else if (move) {
                    vm.moveTo(targets, dir)
                } else {
                    vm.copyTo(targets, dir)
                }
                Unit
            }
        }
    }
}
