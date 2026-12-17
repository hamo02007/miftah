package com.miftah.files.data

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Fmt {
    private val locale: Locale = Locale.forLanguageTag("ar-EG-u-nu-latn")
    private val date by lazy { SimpleDateFormat("d MMM yyyy، h:mm a", locale) }
    private val num by lazy { NumberFormat.getIntegerInstance(Locale.US) }

    fun size(b: Long): String = when {
        b < 0 -> "—"
        b < 1024 -> "$b بايت"
        b < 1024L * 1024 -> String.format(Locale.US, "%.1f ك.ب", b / 1024.0)
        b < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f م.ب", b / (1024.0 * 1024))
        else -> String.format(Locale.US, "%.2f ج.ب", b / (1024.0 * 1024 * 1024))
    }

    fun date(ms: Long): String = if (ms <= 0) "—" else synchronized(this) { date.format(Date(ms)) }
    fun count(n: Int): String = synchronized(this) { num.format(n.toLong()) }
}
