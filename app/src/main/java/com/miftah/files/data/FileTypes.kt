package com.miftah.files.data

import android.content.Context
import android.webkit.MimeTypeMap

enum class ViewerKind(val label: String) {
    IMAGE("صورة"), SVG("رسم متجهي SVG"), PDF("مستند PDF"), VIDEO("فيديو"), AUDIO("صوت"),
    TEXT("نص"), JSON("بيانات JSON"), CSV("جدول CSV"), HTML("صفحة ويب"),
    DOCX("مستند Word"), XLSX("جدول Excel"), PPTX("عرض PowerPoint"), ODF("مستند OpenDocument"),
    EPUB("كتاب EPUB"), RTF("نص منسق RTF"), LEGACY_OFFICE("مستند Office قديم"),
    ZIP("أرشيف ZIP"), TAR("أرشيف TAR"), GZIP("ملف GZIP"), APK("تطبيق أندرويد"),
    FONT("خط"), BINARY("ملف ثنائي")
}

object FileTypes {
    val imageView = setOf("jpg", "jpeg", "jfif", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "ico", "wbmp", "dng")
    private val imageCat = imageView + setOf("svg", "tif", "tiff", "psd", "raw", "cr2", "nef", "arw", "orf", "xcf")
    val video = setOf("mp4", "mkv", "webm", "3gp", "3g2", "mov", "avi", "m4v", "ts", "m2ts", "mts", "flv", "wmv", "mpg", "mpeg", "ogv", "vob", "rmvb", "rm", "divx", "asf")
    val audio = setOf("mp3", "m4a", "aac", "wav", "ogg", "oga", "opus", "flac", "amr", "awb", "mid", "midi", "xmf", "wma", "aiff", "aif", "ape", "mka", "m4b", "3ga", "weba")
    private val doc = setOf("doc", "docx", "docm", "dot", "dotx", "dotm", "odt", "rtf", "wps", "pages")
    private val sheet = setOf("xls", "xlsx", "xlsm", "xlsb", "xltx", "ods", "csv", "tsv", "numbers")
    private val slides = setOf("ppt", "pptx", "pptm", "pps", "ppsx", "potx", "odp", "key")
    private val ebook = setOf("epub", "mobi", "azw", "azw3", "fb2", "djvu", "cbz", "cbr")
    val text = setOf("txt", "log", "md", "markdown", "ini", "cfg", "conf", "properties", "srt", "vtt", "ass", "ssa", "sub", "lrc", "nfo", "tex", "bib", "rst", "org", "text", "csv", "tsv", "diff", "patch")
    val code = setOf(
        "kt", "kts", "java", "c", "h", "cpp", "hpp", "cc", "cxx", "cs", "py", "pyw", "js", "mjs", "cjs", "ts", "tsx", "jsx",
        "css", "scss", "sass", "less", "php", "rb", "go", "rs", "swift", "dart", "lua", "sh", "bash", "zsh", "bat", "cmd", "ps1",
        "gradle", "json", "jsonc", "json5", "geojson", "ipynb", "xml", "yaml", "yml", "toml", "sql", "pl", "r", "m", "mm", "vb", "asm", "s", "hs",
        "scala", "clj", "ex", "exs", "erl", "elm", "vue", "svelte", "gitignore", "env", "dockerfile", "makefile", "cmake", "pro",
        "smali", "proto", "graphql", "gql", "ino", "v", "sv", "vhdl", "f90", "jl", "nim", "zig", "kts", "plist", "manifest", "rc", "reg", "inf"
    )
    private val web = setOf("html", "htm", "xhtml", "mht", "mhtml", "url", "webloc")
    private val archive = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "lz", "lzma", "zst", "cab", "iso", "jar", "aar", "obb", "xapk", "apks")
    private val apk = setOf("apk", "apkm")
    private val font = setOf("ttf", "otf", "ttc", "woff", "woff2", "fnt")

    private val catMap: HashMap<String, Category> by lazy {
        val m = HashMap<String, Category>(512)
        fun put(s: Set<String>, c: Category) = s.forEach { if (!m.containsKey(it)) m[it] = c }
        put(setOf("pdf"), Category.PDF)
        put(imageCat, Category.IMAGE); put(video, Category.VIDEO); put(audio, Category.AUDIO)
        put(doc, Category.DOCUMENT); put(sheet, Category.SHEET); put(slides, Category.SLIDES)
        put(ebook, Category.EBOOK); put(web, Category.WEB); put(archive, Category.ARCHIVE)
        put(apk, Category.APK); put(font, Category.FONT); put(code, Category.CODE); put(text, Category.TEXT)
        m
    }

    fun categoryOf(ext: String): Category = catMap[ext] ?: Category.OTHER

    fun mimeOf(ext: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: when (ext) {
            "apk" -> "application/vnd.android.package-archive"
            else -> "*/*"
        }

    fun kindOf(name: String, ext: String, mime: String?): ViewerKind {
        val lower = name.lowercase()
        if (lower.endsWith(".tar.gz") || ext == "tgz") return ViewerKind.TAR
        return when (ext) {
            in imageView -> ViewerKind.IMAGE
            "svg" -> ViewerKind.SVG
            "pdf" -> ViewerKind.PDF
            in video -> ViewerKind.VIDEO
            in audio -> ViewerKind.AUDIO
            "json", "jsonc", "json5", "geojson", "ipynb" -> ViewerKind.JSON
            "csv", "tsv" -> ViewerKind.CSV
            "html", "htm", "xhtml" -> ViewerKind.HTML
            "docx", "docm", "dotx", "dotm" -> ViewerKind.DOCX
            "xlsx", "xlsm", "xltx" -> ViewerKind.XLSX
            "pptx", "pptm", "ppsx", "potx" -> ViewerKind.PPTX
            "odt", "ods", "odp", "odg" -> ViewerKind.ODF
            "epub" -> ViewerKind.EPUB
            "rtf" -> ViewerKind.RTF
            "doc", "dot", "xls", "xlt", "ppt", "pps", "msg", "wps" -> ViewerKind.LEGACY_OFFICE
            "zip", "jar", "aar", "cbz", "xapk", "apks", "apkm" -> ViewerKind.ZIP
            "apk" -> ViewerKind.APK
            "tar" -> ViewerKind.TAR
            "gz" -> ViewerKind.GZIP
            "ttf", "otf", "ttc" -> ViewerKind.FONT
            in text, in code -> ViewerKind.TEXT
            else -> when {
                mime == null -> ViewerKind.BINARY
                mime.startsWith("text/") -> ViewerKind.TEXT
                mime.startsWith("image/") -> ViewerKind.IMAGE
                mime.startsWith("video/") -> ViewerKind.VIDEO
                mime.startsWith("audio/") -> ViewerKind.AUDIO
                mime == "application/pdf" -> ViewerKind.PDF
                mime == "application/zip" -> ViewerKind.ZIP
                mime == "application/json" -> ViewerKind.JSON
                mime == "application/vnd.android.package-archive" -> ViewerKind.APK
                else -> ViewerKind.BINARY
            }
        }
    }

    /** يحدد طريقة العرض، ولو الامتداد مجهول يفحص "البصمة" الأولى من الملف */
    fun resolve(ctx: Context, s: DocSource): ViewerKind {
        val k = kindOf(s.name, s.ext, s.mime)
        if (k != ViewerKind.BINARY) return k
        return try { sniff(ctx.readHead(s, 4096)) } catch (_: Throwable) { ViewerKind.BINARY }
    }

    fun sniff(h: ByteArray): ViewerKind {
        val n = h.size
        fun at(i: Int, vararg b: Int): Boolean {
            if (n < i + b.size) return false
            for (k in b.indices) if ((h[i + k].toInt() and 0xFF) != b[k]) return false
            return true
        }
        return when {
            at(0, 0x25, 0x50, 0x44, 0x46) -> ViewerKind.PDF
            at(0, 0x50, 0x4B, 0x03, 0x04) -> ViewerKind.ZIP
            at(0, 0x89, 0x50, 0x4E, 0x47) || at(0, 0xFF, 0xD8, 0xFF) || at(0, 0x47, 0x49, 0x46, 0x38) ||
                (at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50)) -> ViewerKind.IMAGE
            at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x41, 0x56, 0x45) -> ViewerKind.AUDIO
            at(0, 0x49, 0x44, 0x33) || at(0, 0x66, 0x4C, 0x61, 0x43) || at(0, 0x4F, 0x67, 0x67, 0x53) -> ViewerKind.AUDIO
            at(4, 0x66, 0x74, 0x79, 0x70) || at(0, 0x1A, 0x45, 0xDF, 0xA3) -> ViewerKind.VIDEO
            at(0, 0x1F, 0x8B) -> ViewerKind.GZIP
            at(0, 0x7B, 0x5C, 0x72, 0x74, 0x66) -> ViewerKind.RTF
            at(0, 0xD0, 0xCF, 0x11, 0xE0) -> ViewerKind.LEGACY_OFFICE
            looksText(h) -> ViewerKind.TEXT
            else -> ViewerKind.BINARY
        }
    }

    private fun looksText(h: ByteArray): Boolean {
        if (h.isEmpty()) return true
        if (h.size >= 2 && ((h[0] == 0xFF.toByte() && h[1] == 0xFE.toByte()) || (h[0] == 0xFE.toByte() && h[1] == 0xFF.toByte()))) return true
        var bad = 0
        for (b in h) {
            val c = b.toInt() and 0xFF
            if (c == 0) return false
            if (c < 0x09 || (c in 0x0E..0x1F)) bad++
        }
        return bad * 50 < h.size
    }
}
