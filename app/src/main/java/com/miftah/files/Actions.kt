package com.miftah.files

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileTypes
import java.io.File

object Actions {
    fun uriFor(ctx: Context, s: DocSource): Uri =
        s.path?.let { runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(it)) }.getOrNull() } ?: s.uri

    fun mime(s: DocSource): String = s.mime?.takeIf { it != "*/*" } ?: FileTypes.mimeOf(s.ext)

    fun openWith(ctx: Context, s: DocSource, mimeOverride: String? = null) {
        val uri = uriFor(ctx, s)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOverride ?: mime(s))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(i, "فتح باستخدام").apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java)))
        }
        start(ctx, chooser)
    }

    fun share(ctx: Context, s: DocSource) {
        val uri = uriFor(ctx, s)
        val i = Intent(Intent.ACTION_SEND).setType(mime(s)).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri(s.name, uri)
        val chooser = Intent.createChooser(i, "مشاركة").apply {
            putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java)))
        }
        start(ctx, chooser)
    }

    private fun start(ctx: Context, i: Intent) {
        try { ctx.startActivity(i) } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, "مفيش تطبيق يقدر يفتح الملف ده", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            Toast.makeText(ctx, e.message ?: "حدث خطأ", Toast.LENGTH_SHORT).show()
        }
    }
}
