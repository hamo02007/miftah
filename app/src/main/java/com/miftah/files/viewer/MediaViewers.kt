package com.miftah.files.viewer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.util.LruCache
import android.webkit.WebView
import android.widget.ImageView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.miftah.files.data.DocSource
import com.miftah.files.data.TextCodec
import com.miftah.files.data.readHead
import com.miftah.files.ui.IconTile
import com.miftah.files.ui.Loading
import com.miftah.files.ui.Lux
import com.miftah.files.ui.Ty
import com.miftah.files.ui.glass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/* ======================= الصور ======================= */

private fun decodeImage(ctx: Context, s: DocSource): Drawable {
    val max = 2560
    if (Build.VERSION.SDK_INT >= 28) {
        val src = ImageDecoder.createSource(ctx.contentResolver, s.uri)
        return ImageDecoder.decodeDrawable(src) { decoder, info, _ ->
            var k = 1
            while (info.size.width / k > max || info.size.height / k > max) k *= 2
            if (k > 1) decoder.setTargetSampleSize(k)
        }
    }
    val o = BitmapFactory.Options()
    o.inJustDecodeBounds = true
    ctx.contentResolver.openInputStream(s.uri)?.use { BitmapFactory.decodeStream(it, null, o) }
    var k = 1
    while (o.outWidth / k > max || o.outHeight / k > max) k *= 2
    val o2 = BitmapFactory.Options()
    o2.inSampleSize = k
    val bmp: Bitmap = ctx.contentResolver.openInputStream(s.uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
        ?: throw IllegalStateException("صيغة الصورة غير مدعومة")
    return BitmapDrawable(ctx.resources, bmp)
}

@Composable
fun ImageViewer(source: DocSource) {
    val ctx = LocalContext.current
    val res by produceState<Result<Drawable>?>(null, source.key) {
        value = withContext(Dispatchers.IO) { runCatching { decodeImage(ctx, source) } }
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val r = res
    if (r == null) {
        Loading()
        return
    }
    if (r.isFailure) {
        ErrorBox(r.exceptionOrNull())
        return
    }
    val d = r.getOrThrow()
    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { c -> ImageView(c).apply { scaleType = ImageView.ScaleType.FIT_CENTER } },
            update = { iv ->
                if (iv.drawable !== d) {
                    iv.setImageDrawable(d)
                    if (Build.VERSION.SDK_INT >= 28 && d is AnimatedImageDrawable) d.start()
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
        )
        Box(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 8f)
                        offset = if (scale == 1f) Offset.Zero else offset + pan
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    })
                }
        )
    }
}

/* ======================= PDF ======================= */

private val pdfExecutor: ExecutorService = Executors.newSingleThreadExecutor()
private val pdfThread: ExecutorCoroutineDispatcher = pdfExecutor.asCoroutineDispatcher()

private class PdfDoc(val pfd: ParcelFileDescriptor, val renderer: PdfRenderer) {
    @Volatile var closed = false
    val count: Int = renderer.pageCount
    fun close() {
        if (closed) return
        closed = true
        try { renderer.close() } catch (_: Throwable) {}
        try { pfd.close() } catch (_: Throwable) {}
    }
}

private object PdfCache {
    val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
}

@Composable
fun PdfViewer(source: DocSource) {
    val ctx = LocalContext.current
    val res by produceState<Result<PdfDoc>?>(null, source.key) {
        val r = withContext(pdfThread) {
            runCatching {
                val pfd = ctx.contentResolver.openFileDescriptor(source.uri, "r") ?: throw IllegalStateException("تعذّر فتح الملف")
                PdfDoc(pfd, PdfRenderer(pfd))
            }
        }
        value = r
        awaitDispose {
            val doc = r.getOrNull()
            if (doc != null) pdfExecutor.execute { doc.close() }
        }
    }
    val r = res
    if (r == null) {
        Loading("جارٍ فتح PDF…")
        return
    }
    if (r.isFailure) {
        val e = r.exceptionOrNull()
        ErrorBox(if (e is SecurityException) IllegalStateException("الملف محمي بكلمة سر") else e)
        return
    }
    PdfPages(r.getOrThrow(), source.key)
}

@Composable
private fun PdfPages(doc: PdfDoc, key: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    val list = rememberLazyListState()
    val page by remember { derivedStateOf { list.firstVisibleItemIndex + 1 } }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.changes.size >= 2) {
                            val z = e.calculateZoom()
                            val p = e.calculatePan()
                            scale = (scale * z).coerceIn(1f, 5f)
                            val maxX = size.width * (scale - 1f) / 2f
                            offsetX = (offsetX + p.x).coerceIn(-maxX, maxX)
                            e.changes.forEach { it.consume() }
                        }
                    } while (e.changes.any { it.pressed })
                }
            }
        ) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }.coerceIn(200, 1600)
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                },
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(doc.count) { i -> PdfPage(doc, i, widthPx, key) }
            }
            Text(
                "صفحة $page من ${doc.count}", style = Ty.segment, color = Lux.Cream,
                modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                    .glass(RoundedCornerShape(50), strong = true).padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }
}

private fun renderPage(doc: PdfDoc, index: Int, widthPx: Int): Bitmap? {
    if (doc.closed) return null
    return try {
        val p = doc.renderer.openPage(index)
        try {
            val h = (widthPx.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
            val bm = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
            bm.eraseColor(android.graphics.Color.WHITE)
            p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bm
        } finally {
            p.close()
        }
    } catch (_: Throwable) {
        null
    }
}

@Composable
private fun PdfPage(doc: PdfDoc, index: Int, widthPx: Int, key: String) {
    val cacheKey = "$key#$index@$widthPx"
    val bmp by produceState<Bitmap?>(PdfCache.cache.get(cacheKey), cacheKey) {
        if (value == null) {
            val b = withContext(pdfThread) { renderPage(doc, index, widthPx) }
            if (b != null) {
                PdfCache.cache.put(cacheKey, b)
                value = b
            }
        }
    }
    val b = bmp
    val img = remember(b) { b?.asImageBitmap() }
    val ratio = if (b != null) b.width.toFloat() / b.height else 0.707f
    Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp).aspectRatio(ratio).background(Color.White)) {
        if (img != null) Image(bitmap = img, contentDescription = "صفحة ${index + 1}", modifier = Modifier.fillMaxSize())
    }
}

/* ======================= الفيديو والصوت ======================= */

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun MediaViewer(source: DocSource, audio: Boolean) {
    val ctx = LocalContext.current
    val player = remember(source.key) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(source.uri))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    Box(Modifier.fillMaxSize()) {
        if (audio) {
            Column(Modifier.align(Alignment.Center).padding(bottom = 140.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                IconTile(Icons.Rounded.MusicNote, 150.dp)
                Spacer(Modifier.height(16.dp))
                Text(source.name, style = Ty.title, modifier = Modifier.padding(horizontal = 24.dp), maxLines = 2)
            }
        }
        AndroidView(
            factory = { c ->
                PlayerView(c).apply {
                    this.player = player
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setBackgroundColor(android.graphics.Color.TRANSPARENT)
                    if (audio) {
                        setControllerShowTimeoutMs(0)
                        setControllerHideOnTouch(false)
                    }
                }
            },
            modifier = if (audio) Modifier.fillMaxWidth().height(170.dp).align(Alignment.BottomCenter) else Modifier.fillMaxSize()
        )
    }
}

/* ======================= HTML و SVG ======================= */

@Composable
fun WebDoc(source: DocSource, svg: Boolean) {
    val ctx = LocalContext.current
    val html by produceState<String?>(null, source.key) {
        value = withContext(Dispatchers.IO) {
            try {
                val b = ctx.readHead(source, 12 * 1024 * 1024)
                if (svg) {
                    val b64 = Base64.encodeToString(b, Base64.NO_WRAP)
                    "<html><head><meta name='viewport' content='width=device-width, initial-scale=1'></head>" +
                        "<body style='margin:0;background:#0B0B0D;display:flex;align-items:center;justify-content:center;min-height:100vh'>" +
                        "<img style='max-width:100%;height:auto' src='data:image/svg+xml;base64," + b64 + "'/></body></html>"
                } else {
                    TextCodec.decodeAuto(b)
                }
            } catch (_: Throwable) {
                "<p dir='rtl'>تعذّر تحميل الملف</p>"
            }
        }
    }
    val h = html
    if (h == null) {
        Loading()
        return
    }
    AndroidView(
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.defaultTextEncodingName = "utf-8"
                setBackgroundColor(if (svg) 0xFF0B0B0D.toInt() else android.graphics.Color.WHITE)
            }
        },
        update = { w ->
            if (w.tag != h) {
                w.tag = h
                w.loadDataWithBaseURL(null, h, "text/html", "UTF-8", null)
            }
        },
        onRelease = { w -> w.destroy() },
        modifier = Modifier.fillMaxSize()
    )
}
