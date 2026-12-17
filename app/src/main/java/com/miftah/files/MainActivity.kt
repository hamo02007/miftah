package com.miftah.files

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.miftah.files.data.DocSource
import com.miftah.files.ui.Fonts
import com.miftah.files.ui.GroupScreen
import com.miftah.files.ui.HomeScreen
import com.miftah.files.ui.LuxBackground
import com.miftah.files.ui.MiftahTheme
import com.miftah.files.ui.OverlayHost
import com.miftah.files.ui.SharedScreen
import com.miftah.files.viewer.ViewerScreen
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        Fonts.init(this)
        if (savedInstanceState == null) handleIntent(intent, asRoot = true)
        setContent {
            MiftahTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AppRoot(vm) { finish() }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent, asRoot = false)
    }

    private fun sourcesFrom(i: Intent): List<DocSource> {
        when (i.action) {
            Intent.ACTION_VIEW -> {
                val u = i.data ?: return emptyList()
                return listOf(DocSource.of(this, u, i.type))
            }
            Intent.ACTION_SEND -> {
                val u: Uri? = IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: i.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                if (u != null) return listOf(DocSource.of(this, u, i.type))
                val t = i.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: return emptyList()
                val f = File(cacheDir, "نص مُشارك.txt")
                f.writeText(t)
                return listOf(DocSource.of(f))
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = ArrayList<Uri>()
                val extra: ArrayList<Uri>? = IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
                if (extra != null) list.addAll(extra)
                if (list.isEmpty()) {
                    val c = i.clipData
                    if (c != null) for (k in 0 until c.itemCount) c.getItemAt(k).uri?.let { list.add(it) }
                }
                return list.map { DocSource.of(this, it, null) }
            }
        }
        return emptyList()
    }

    private fun handleIntent(i: Intent?, asRoot: Boolean) {
        if (i == null) return
        val sources = try { sourcesFrom(i) } catch (_: Throwable) { emptyList() }
        if (sources.isNotEmpty()) vm.openExternal(sources, asRoot)
    }
}

private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

/** إذن كامل: قراءة + كتابة (عشان النسخ والنقل والحذف) */
fun hasAllFiles(ctx: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) {
        Environment.isExternalStorageManager()
    } else {
        granted(ctx, Manifest.permission.READ_EXTERNAL_STORAGE) && granted(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

@Composable
fun AppRoot(vm: AppViewModel, finish: () -> Unit) {
    val ctx = LocalContext.current
    var hasPerm by remember { mutableStateOf(hasAllFiles(ctx)) }

    LifecycleResumeEffect(Unit) {
        hasPerm = hasAllFiles(ctx)
        onPauseOrDispose { }
    }
    LaunchedEffect(hasPerm, vm.indexLoaded) {
        if (hasPerm && vm.indexLoaded && !vm.autoScanned) {
            vm.autoScanned = true
            vm.scan()
        }
    }

    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        hasPerm = hasAllFiles(ctx)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.open(DocSource.of(ctx, uri, null))
    }
    val grant: () -> Unit = {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName)))
            } catch (_: Throwable) {
                try { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) } catch (_: Throwable) {}
            }
        } else {
            legacy.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    // ترتيب الأولوية: النافذة السفلية ← التحديد ← الرجوع للشاشة اللي قبلها
    BackHandler(enabled = vm.stack.size > 1) { vm.pop() }
    BackHandler(enabled = vm.selected.isNotEmpty()) { vm.clearSelection() }
    val back: () -> Unit = {
        if (vm.stack.size > 1) vm.pop() else finish()
    }

    LuxBackground {
        AnimatedContent(
            targetState = vm.stack.last(),
            transitionSpec = {
                val spec = tween<IntOffset>(300, easing = FastOutSlowInEasing)
                if (targetState.depth >= initialState.depth) {
                    (slideInHorizontally(spec) { w -> -w } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(spec) { w -> w / 4 } + fadeOut(tween(220)))
                } else {
                    (slideInHorizontally(spec) { w -> w / 4 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(spec) { w -> -w } + fadeOut(tween(180)))
                }
            },
            contentKey = { it.id },
            label = "nav"
        ) { screen ->
            when (screen) {
                is Screen.Home -> HomeScreen(vm, hasPerm, grant) { picker.launch(arrayOf("*/*")) }
                is Screen.Group -> GroupScreen(screen.group, screen.list, vm, back)
                is Screen.Viewer -> ViewerScreen(
                    screen.source, back,
                    onOpenNested = { nested -> vm.open(nested) },
                    onMore = { vm.overlay = Overlay.Menu(listOf(screen.source)) }
                )
                is Screen.Shared -> SharedScreen(screen.sources, vm, back)
            }
        }
        OverlayHost(vm)
    }
}
