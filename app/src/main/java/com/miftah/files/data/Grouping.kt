package com.miftah.files.data

object Grouping {

    private val sizeBuckets: List<Pair<Long, String>> = listOf(
        100L * 1024 to "أقل من 100 ك.ب",
        1024L * 1024 to "من 100 ك.ب إلى 1 م.ب",
        10L * 1024 * 1024 to "من 1 إلى 10 م.ب",
        100L * 1024 * 1024 to "من 10 إلى 100 م.ب",
        1024L * 1024 * 1024 to "من 100 م.ب إلى 1 ج.ب",
        Long.MAX_VALUE to "أكبر من 1 ج.ب"
    )

    fun group(files: List<FileItem>, mode: GroupMode, rootHint: String): List<FileGroup> = when (mode) {
        GroupMode.TYPE -> files.groupBy { it.category }.entries.sortedBy { it.key.ordinal }.map { e ->
            FileGroup("t:${e.key.name}", e.key.label, null, mode, e.key, e.value, e.value.sumOf { it.size })
        }
        GroupMode.EXTENSION -> files.groupBy { it.ext }.entries.sortedByDescending { it.value.size }.map { e ->
            val cat = FileTypes.categoryOf(e.key)
            FileGroup("e:${e.key}", if (e.key.isEmpty()) "بدون امتداد" else ".${e.key.uppercase()}", cat.label, mode, cat, e.value, e.value.sumOf { it.size })
        }
        GroupMode.FOLDER -> files.groupBy { it.parent }.entries.sortedByDescending { it.value.size }.map { e ->
            val nice = e.key.replaceFirst(rootHint, "الذاكرة الداخلية")
            FileGroup("f:${e.key}", e.key.substringAfterLast('/').ifEmpty { "الجذر" }, nice, mode, null, e.value, e.value.sumOf { it.size })
        }
        GroupMode.SIZE -> files.groupBy { f -> sizeBuckets.indexOfFirst { f.size < it.first } }.entries.sortedBy { it.key }.map { e ->
            FileGroup("s:${e.key}", sizeBuckets[e.key.coerceAtLeast(0)].second, null, mode, null, e.value, e.value.sumOf { it.size })
        }
        GroupMode.NAME -> {
            val g: Map<Pair<Int, String>, List<FileItem>> = files.groupBy { letterKey(it.name) }
            g.keys.sortedWith(compareBy<Pair<Int, String>> { it.first }.thenBy { it.second }).map { k ->
                val l = g.getValue(k)
                FileGroup("n:${k.first}:${k.second}", k.second, null, mode, null, l, l.sumOf { it.size })
            }
        }
    }

    /** أول حرف: عربي ← إنجليزي ← أرقام ← رموز */
    private fun letterKey(name: String): Pair<Int, String> {
        val c = name.firstOrNull { it.isLetterOrDigit() } ?: return 3 to "رموز وأخرى"
        return when {
            c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' -> 0 to normalizeArabic(c).toString()
            c.isDigit() -> 2 to "أرقام 0-9"
            c.isLetter() -> 1 to c.uppercaseChar().toString()
            else -> 3 to "رموز وأخرى"
        }
    }

    fun normalizeArabic(c: Char): Char = when (c) {
        'أ', 'إ', 'آ', 'ٱ' -> 'ا'
        'ى' -> 'ي'
        'ة' -> 'ه'
        'ؤ' -> 'و'
        'ئ' -> 'ي'
        else -> c
    }

    /** تطبيع للبحث: يتجاهل التشكيل والهمزات وحالة الأحرف */
    fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            if (ch in '\u064B'..'\u065F' || ch == '\u0670' || ch == 'ـ') continue
            sb.append(normalizeArabic(ch).lowercaseChar())
        }
        return sb.toString()
    }

    fun sort(items: List<FileItem>, mode: SortMode, desc: Boolean, opened: Map<String, Long>): List<FileItem> {
        val cmp: Comparator<FileItem> = when (mode) {
            SortMode.NAME -> Comparator { a, b -> String.CASE_INSENSITIVE_ORDER.compare(a.name, b.name) }
            SortMode.SIZE -> compareBy<FileItem> { it.size }
            SortMode.OPENED -> compareBy<FileItem> { opened[it.path] ?: 0L }
            SortMode.MODIFIED -> compareBy<FileItem> { it.modified }
            SortMode.ADDED -> compareBy<FileItem> { it.created }
        }
        val sorted = items.sortedWith(if (desc) cmp.reversed() else cmp)
        if (mode != SortMode.OPENED) return sorted
        val (yes, no) = sorted.partition { (opened[it.path] ?: 0L) > 0 }
        return yes + no
    }
}
