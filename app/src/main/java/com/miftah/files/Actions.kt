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
    fun uriFor(ctx: Context, s: DocSource): Uri {
        val p = s.path ?: return s.uri
        return try { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", File(p)) } catch (_: Throwable) { s.uri }
    }

    fun mime(s: DocSource): String = s.mime?.takeIf { it != "*/*" } ?: FileTypes.mimeOf(s.ext)

    fun openWith(ctx: Context, s: DocSource, mimeOverride: String? = null) {
        val uri = uriFor(ctx, s)
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOverride ?: mime(s))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(i, "فتح باستخدام")
        chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java)))
        start(ctx, chooser)
    }

    fun share(ctx: Context, s: DocSource) = shareMany(ctx, listOf(s))

    fun shareMany(ctx: Context, list: List<DocSource>) {
        if (list.isEmpty()) return
        val uris = ArrayList(list.map { uriFor(ctx, it) })
        val mimes = list.map { mime(it) }.distinct()
        val type = if (mimes.size == 1) {
            mimes[0]
        } else {
            val tops = mimes.map { it.substringBefore('/') }.distinct()
            if (tops.size == 1 && tops[0] != "*") tops[0] + "/*" else "*/*"
        }
        val i: Intent
        if (uris.size == 1) {
            i = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            i = Intent(Intent.ACTION_SEND_MULTIPLE).setType(type).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        val clip = ClipData.newRawUri(list[0].name, uris[0])
        for (k in 1 until uris.size) clip.addItem(ClipData.Item(uris[k]))
        i.clipData = clip
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(i, "مشاركة")
        chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(ctx, MainActivity::class.java)))
        start(ctx, chooser)
    }

    private fun start(ctx: Context, i: Intent) {
        try {
            ctx.startActivity(i)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, "مفيش تطبيق يقدر يفتح الملف ده", Toast.LENGTH_SHORT).show()
        } catch (e: Throwable) {
            Toast.makeText(ctx, e.message ?: "حدث خطأ", Toast.LENGTH_SHORT).show()
        }
    }
}
