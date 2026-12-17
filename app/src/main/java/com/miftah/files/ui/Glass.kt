package com.miftah.files.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ThumbnailUtils
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miftah.files.data.Category
import com.miftah.files.data.FileGroup
import com.miftah.files.data.FileItem
import com.miftah.files.data.Fmt
import com.miftah.files.data.GroupMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/*
 * الزجاج هنا "زجاج ذكي": تدرجات شفافة + حواف ذهبية بدل البلور الحي (Blur)،
 * لأن البلور الحي بيقتل المعالجات الضعيفة. الشكل نفسه تقريبًا والأداء أسرع بكتير.
 */
private val glassFill = Brush.verticalGradient(listOf(Color(0x1FFFFFFF), Color(0x08FFFFFF)))
private val glassFillStrong = Brush.verticalGradient(listOf(Color(0x2BFFFFFF), Color(0x10FFFFFF)))
private val glassEdge = Brush.verticalGradient(listOf(Color(0x8CD4AF37), Color(0x14FFFFFF), Color(0x40800020)))
private val selectedEdge = Brush.verticalGradient(listOf(Color(0xFFF1D98A), Color(0xFFD4AF37)))
private val glassTint = Color(0x8C18181B)
private val glassTintStrong = Color(0xEB141416)
private val selectedTint = Color(0x33D4AF37)

fun Modifier.glass(shape: Shape = RoundedCornerShape(20.dp), strong: Boolean = false): Modifier =
    this.clip(shape)
        .background(if (strong) glassTintStrong else glassTint)
        .background(if (strong) glassFillStrong else glassFill)
        .border(0.8.dp, glassEdge, shape)

private fun Modifier.glassSelected(shape: Shape): Modifier =
    this.clip(shape).background(glassTint).background(selectedTint).border(1.4.dp, selectedEdge, shape)

@Composable
fun LuxBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Lux.Bg)
            .drawWithCache {
                val r1 = size.maxDimension * 0.65f
                val c1 = Offset(size.width * 0.05f, size.height * 0.92f)
                val b1 = Brush.radialGradient(listOf(Lux.Burgundy.copy(alpha = 0.55f), Color.Transparent), c1, r1)
                val r2 = size.maxDimension * 0.5f
                val c2 = Offset(size.width * 0.98f, size.height * 0.02f)
                val b2 = Brush.radialGradient(listOf(Lux.Gold.copy(alpha = 0.16f), Color.Transparent), c2, r2)
                onDrawBehind {
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(brush = b2, radius = r2, center = c2)
                }
            },
        content = content
    )
}

/** ضغطة بإحساس iOS: تصغير خفيف بدل الموجة */
@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.965f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    return this
        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (pressed) 0.85f else 1f }
        .clickable(interactionSource = src, indication = null, onClick = onClick)
}

/** نفس الضغطة + ضغطة مطوّلة مع اهتزاز خفيف (للتحديد) */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressableLong(onClick: () -> Unit, onLongClick: () -> Unit): Modifier {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val s by animateFloatAsState(if (pressed) 0.965f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "press")
    return this
        .graphicsLayer { scaleX = s; scaleY = s; alpha = if (pressed) 0.85f else 1f }
        .combinedClickable(
            interactionSource = src,
            indication = null,
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongClick()
            },
            onClick = onClick
        )
}

@Composable
fun GlassIconButton(icon: ImageVector, desc: String, onClick: () -> Unit, tint: Color = Lux.Gold, size: Dp = 40.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0x14FFFFFF)).pressable(onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, desc, tint = tint, modifier = Modifier.size(size * 0.55f)) }
}

@Composable
fun GlassChip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    val base = if (selected) Modifier.clip(shape).background(Lux.goldPill) else Modifier.glass(shape)
    Box(base.pressable(onClick).padding(horizontal = 14.dp, vertical = 7.dp)) {
        Text(text, style = Ty.segment, color = if (selected) Lux.Bg else Lux.Cream, maxLines = 1)
    }
}

/** مفتاح مقسّم بنفس روح iOS — المؤشر الذهبي بيتزحلق بنعومة */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.fillMaxWidth().height(38.dp).glass(RoundedCornerShape(13.dp)).padding(3.dp)) {
        val w: Dp = maxWidth / options.size
        val x by animateDpAsState(w * selected, spring(dampingRatio = 0.82f, stiffness = 520f), label = "seg")
        Box(
            Modifier.offset { IntOffset(x.roundToPx(), 0) }.width(w).fillMaxHeight()
                .clip(RoundedCornerShape(10.dp)).background(Lux.goldPill)
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, s ->
                val src = remember { MutableInteractionSource() }
                Box(
                    Modifier.weight(1f).fillMaxHeight().clickable(interactionSource = src, indication = null) { onSelect(i) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(s, style = Ty.segment, color = if (i == selected) Lux.Bg else Lux.Cream, maxLines = 1, overflow = TextOverflow.Clip)
                }
            }
        }
    }
}

@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().height(44.dp).glass(RoundedCornerShape(14.dp)).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, null, tint = Lux.Dim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("ابحث في كل الملفات…", style = Ty.body.copy(color = Lux.Faint))
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = Ty.body, cursorBrush = SolidColor(Lux.Gold), modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) GlassIconButton(Icons.Rounded.Close, "مسح", { onChange("") }, Lux.Dim, 28.dp)
    }
}

/** حقل إدخال زجاجي (للتسمية والامتداد واسم المجلد) */
@Composable
fun GlassField(
    value: TextFieldValue,
    onChange: (TextFieldValue) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {}
) {
    Box(
        modifier.fillMaxWidth().height(50.dp).glass(RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.text.isEmpty()) Text(hint, style = Ty.body.copy(color = Lux.Faint))
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = Ty.body.copy(fontSize = 16.sp), cursorBrush = SolidColor(Lux.Gold),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun NavBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp)
            .glass(RoundedCornerShape(20.dp), strong = true).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIconButton(Icons.Rounded.ChevronRight, "رجوع", onBack)
        Text(title, Modifier.weight(1f).padding(horizontal = 6.dp), style = Ty.nav, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** شريط أعلى الشاشة وقت التحديد المتعدد */
@Composable
fun SelectionBar(count: Int, onClose: () -> Unit, onAll: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 10.dp, vertical = 6.dp)
            .glass(RoundedCornerShape(20.dp), strong = true).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIconButton(Icons.Rounded.Close, "إلغاء التحديد", onClose)
        Text("تم تحديد ${Fmt.count(count)}", Modifier.weight(1f).padding(horizontal = 6.dp), style = Ty.nav.copy(color = Lux.GoldLight))
        GlassIconButton(Icons.Rounded.SelectAll, "تحديد الكل", onAll)
    }
}

@Composable
fun LargeHeader(title: String, subtitle: String?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Ty.largeTitle)
            if (subtitle != null) Text(subtitle, style = Ty.caption)
        }
        actions()
    }
}

@Composable
fun TabBar(selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.navigationBarsPadding().padding(bottom = 12.dp)
            .glass(RoundedCornerShape(30.dp), strong = true).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        TabItem(Icons.Rounded.Folder, "المكتبة", selected == 0) { onSelect(0) }
        TabItem(Icons.Rounded.History, "الأخيرة", selected == 1) { onSelect(1) }
        TabItem(Icons.Rounded.FolderOpen, "فتح ملف", false) { onSelect(2) }
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(24.dp)).background(if (selected) Color(0x33D4AF37) else Color.Transparent)
            .pressable(onClick).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (selected) Lux.Gold else Lux.Dim, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = Ty.segment, color = if (selected) Lux.Gold else Lux.Dim)
    }
}

fun categoryIcon(c: Category?): ImageVector = when (c) {
    Category.IMAGE -> Icons.Rounded.Image
    Category.VIDEO -> Icons.Rounded.Movie
    Category.AUDIO -> Icons.Rounded.MusicNote
    Category.PDF -> Icons.Rounded.PictureAsPdf
    Category.DOCUMENT -> Icons.Rounded.Description
    Category.SHEET -> Icons.Rounded.TableChart
    Category.SLIDES -> Icons.Rounded.Slideshow
    Category.EBOOK -> Icons.Rounded.MenuBook
    Category.TEXT -> Icons.Rounded.Notes
    Category.CODE -> Icons.Rounded.Code
    Category.WEB -> Icons.Rounded.Language
    Category.ARCHIVE -> Icons.Rounded.Archive
    Category.APK -> Icons.Rounded.Android
    Category.FONT -> Icons.Rounded.FontDownload
    Category.OTHER -> Icons.Rounded.Description
    null -> Icons.Rounded.Folder
}

fun groupIcon(g: FileGroup): ImageVector = when (g.mode) {
    GroupMode.TYPE, GroupMode.EXTENSION -> categoryIcon(g.category)
    GroupMode.FOLDER -> Icons.Rounded.Folder
    GroupMode.SIZE -> Icons.Rounded.Storage
    GroupMode.NAME -> Icons.Rounded.SortByAlpha
}

@Composable
fun IconTile(icon: ImageVector, size: Dp = 46.dp) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        Modifier.size(size).clip(shape).background(Lux.tileBrush).border(0.6.dp, Lux.Line, shape),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Lux.Gold, modifier = Modifier.size(size * 0.5f)) }
}

/* ===== المصغّرات: محملة في الخلفية + كاش في الذاكرة + خيطين بس عشان المعالج الضعيف ===== */
private object Thumbs {
    val cache = object : LruCache<String, ImageBitmap>((Runtime.getRuntime().maxMemory() / 1024 / 12).toInt()) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 2 / 1024 + 1
    }
    val dispatcher: CoroutineDispatcher = Executors.newFixedThreadPool(2).asCoroutineDispatcher()

    fun load(item: FileItem): ImageBitmap? = try {
        val px = 144
        when (item.category) {
            Category.IMAGE -> {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(item.path, o)
                var s = 1
                while (o.outWidth / (s * 2) >= px && o.outHeight / (s * 2) >= px) s *= 2
                val o2 = BitmapFactory.Options().apply { inSampleSize = s; inPreferredConfig = Bitmap.Config.RGB_565 }
                BitmapFactory.decodeFile(item.path, o2)?.asImageBitmap()
            }
            Category.VIDEO -> if (Build.VERSION.SDK_INT >= 29) {
                ThumbnailUtils.createVideoThumbnail(File(item.path), Size(px, px), null).asImageBitmap()
            } else {
                null
            }
            else -> null
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
fun FileThumb(item: FileItem, size: Dp = 46.dp) {
    val wants = item.category == Category.IMAGE || (item.category == Category.VIDEO && Build.VERSION.SDK_INT >= 29)
    if (!wants) {
        IconTile(categoryIcon(item.category), size)
        return
    }
    val key = item.path + "#" + item.modified
    val bmp by produceState<ImageBitmap?>(Thumbs.cache.get(key), key) {
        if (value == null) {
            val b = withContext(Thumbs.dispatcher) { Thumbs.load(item) }
            if (b != null) {
                Thumbs.cache.put(key, b)
                value = b
            }
        }
    }
    val b = bmp
    if (b == null) {
        IconTile(categoryIcon(item.category), size)
    } else {
        val shape = RoundedCornerShape(size * 0.28f)
        Image(
            bitmap = b, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(shape).border(0.6.dp, Lux.Line, shape)
        )
    }
}

@Composable
fun FileRow(
    item: FileItem,
    info: String,
    selected: Boolean = false,
    selecting: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val base = if (selected) Modifier.fillMaxWidth().glassSelected(shape) else Modifier.fillMaxWidth().glass(shape)
    val click = if (onLongClick != null) base.pressableLong(onClick, onLongClick) else base.pressable(onClick)
    Row(click.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        FileThumb(item)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.name, style = Ty.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(info, style = Ty.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selecting) {
            Spacer(Modifier.width(8.dp))
            Icon(
                if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                null, tint = if (selected) Lux.Gold else Lux.Faint, modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
fun GroupRow(g: FileGroup, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(20.dp)).pressable(onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(groupIcon(g))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(g.title, style = Ty.row, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                (if (g.subtitle != null) g.subtitle + " • " else "") + "${Fmt.count(g.items.size)} ملف • ${Fmt.size(g.totalSize)}",
                style = Ty.caption, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Icon(Icons.Rounded.ChevronLeft, null, tint = Lux.Faint)
    }
}

@Composable
fun Loading(text: String = "جارٍ التحميل…") {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = Lux.Gold, strokeWidth = 2.5.dp, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, style = Ty.caption)
    }
}

@Composable
fun Notice(title: String, body: String? = null, icon: ImageVector = Icons.Rounded.Info, action: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().glass(RoundedCornerShape(22.dp)).padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconTile(icon, 52.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, style = Ty.title.copy(fontSize = 17.sp), textAlign = TextAlign.Center)
        if (body != null) {
            Spacer(Modifier.height(4.dp))
            Text(body, style = Ty.caption, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            action()
        }
    }
}

@Composable
fun GoldButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Lux.goldPill).pressable(onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Lux.Bg, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Ty.segment.copy(fontSize = 14.sp), color = Lux.Bg)
    }
}

@Composable
fun DangerButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.clip(RoundedCornerShape(16.dp)).background(Lux.wineBrush).pressable(onClick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Lux.Cream, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Ty.segment.copy(fontSize = 14.sp), color = Lux.Cream)
    }
}

@Composable
fun GhostButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.glass(RoundedCornerShape(16.dp)).pressable(onClick).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Lux.Gold, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = Ty.segment.copy(fontSize = 14.sp), color = Lux.Cream)
    }
}
