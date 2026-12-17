package com.miftah.files.data

import android.content.Context
import org.json.JSONObject

/** تاريخ آخر فتح لكل ملف (النظام مش بيحفظه بشكل موثوق، فبنحفظه احنا) */
class RecentStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("recent", Context.MODE_PRIVATE)
    private val map = HashMap<String, Long>()

    init {
        try {
            val o = JSONObject(prefs.getString("m", "{}") ?: "{}")
            val it = o.keys()
            while (it.hasNext()) { val k = it.next(); map[k] = o.getLong(k) }
        } catch (_: Throwable) {
        }
    }

    @Synchronized fun get(k: String): Long = map[k] ?: 0L
    @Synchronized fun copy(): HashMap<String, Long> = HashMap(map)

    @Synchronized fun mark(k: String) {
        map[k] = System.currentTimeMillis()
        if (map.size > 400) map.entries.sortedBy { it.value }.take(map.size - 400).map { it.key }.forEach { map.remove(it) }
        persist()
    }

    /** لما الملف يتنقل أو يتغير اسمه، تاريخ فتحه يفضل معاه */
    @Synchronized fun move(from: String, to: String) {
        val v = map.remove(from) ?: return
        map[to] = v
        persist()
    }

    @Synchronized fun remove(k: String) {
        if (map.remove(k) != null) persist()
    }

    private fun persist() {
        val o = JSONObject()
        map.forEach { (a, b) -> o.put(a, b) }
        prefs.edit().putString("m", o.toString()).apply()
    }

    @Synchronized fun ordered(): List<String> = map.entries.sortedByDescending { it.value }.map { it.key }
}
